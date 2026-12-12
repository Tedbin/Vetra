package dev.tedbin.vetra.feature.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.Presentations
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import dev.tedbin.vetra.core.dalverifier.TrustedBrowserRegistry
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * Android 15–17 AutofillService for Vetra.
 *
 * Security & performance invariants:
 * - Self-package ignore: immediately returns `null` when filling Vetra's own package.
 * - Origin trust boundary: `webDomain` is only honored when `webScheme == "https"` AND
 *   the calling package's signing certificate SHA-256 matches [TrustedBrowserRegistry].
 * - Binder 1MB cap: strictly bounds datasets to [AutofillUrlMatcher.MAX_AUTOFILL_DATASETS] (12).
 * - Offloads Rust FFI calls off the Binder thread onto `Dispatchers.IO` with cancellation support.
 * - Uses non-deprecated `Dataset.Builder.setField(...)` and guards against empty `FillResponse`.
 * - Secret hygiene: password byte buffers are zeroized immediately in `finally`.
 */
class VetraAutofillService : AutofillService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onSuccess(null)
            return
        }
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }
        val parsed = AutofillStructureParser.parse(structure)
        if (AutofillUrlMatcher.isSelfPackage(parsed.packageName, packageName) || !parsed.hasFillableFields) {
            callback.onSuccess(null)
            return
        }

        val job = serviceScope.launch {
            if (cancellationSignal.isCanceled) {
                callback.onSuccess(null)
                return@launch
            }
            val trustedWebDomain = resolveTrustedWebDomain(parsed)
            val sessionController = sessionProvider?.invoke()
            val handle = sessionController?.session?.value?.vaultHandle
            if (handle == null || handle.isLocked()) {
                val response = buildLockedAuthResponse(this@VetraAutofillService, parsed, trustedWebDomain)
                callback.onSuccess(response)
                return@launch
            }

            val response = buildFillResponseForUnlockedVault(
                context = this@VetraAutofillService,
                form = parsed,
                handle = handle,
                trustedWebDomain = trustedWebDomain,
                isCancelled = { cancellationSignal.isCanceled },
            )
            callback.onSuccess(response)
        }
        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onSuccess()
    }

    private fun resolveTrustedWebDomain(form: ParsedAutofillForm): String? {
        if (!form.isHttpsWebDomain) return null
        val pkg = form.packageName?.takeIf { it.isNotBlank() } ?: return null
        val certSha256 = resolveSigningCertSha256(pkg) ?: return null
        return if (TrustedBrowserRegistry.isTrustedBrowser(pkg, certSha256)) {
            AutofillUrlMatcher.extractNormalizedHost(form.webDomain)
        } else {
            null
        }
    }

    private fun resolveSigningCertSha256(targetPackage: String): String? = runCatching {
        val pkgInfo = packageManager.getPackageInfo(
            targetPackage,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
        )
        val signer = pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
        digest.joinToString("") { "%02X".format(it) }
    }.getOrNull()

    private fun buildLockedAuthResponse(
        context: Context,
        form: ParsedAutofillForm,
        trustedWebDomain: String?,
    ): FillResponse {
        val authIntent = Intent(context, AutofillPickerActivity::class.java).apply {
            putExtra(AutofillPickerActivity.EXTRA_PACKAGE_NAME, form.packageName)
            putExtra(AutofillPickerActivity.EXTRA_WEB_DOMAIN, trustedWebDomain)
            putParcelableArrayListExtra(AutofillPickerActivity.EXTRA_USERNAME_IDS, ArrayList(form.usernameIds))
            putParcelableArrayListExtra(AutofillPickerActivity.EXTRA_PASSWORD_IDS, ArrayList(form.passwordIds))
            putParcelableArrayListExtra(AutofillPickerActivity.EXTRA_OTP_IDS, ArrayList(form.otpIds))
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1001,
            authIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val presentation = buildFallbackRemoteView(context, "Unlock Vetra", "Tap to unlock vault")
        val presentations = Presentations.Builder()
            .setMenuPresentation(presentation)
            .build()

        val datasetBuilder = Dataset.Builder(presentations)
            .setAuthentication(pendingIntent.intentSender)
        val emptyField = Field.Builder().build()
        for (id in form.allTargetIds) {
            datasetBuilder.setField(id, emptyField)
        }
        return FillResponse.Builder()
            .addDataset(datasetBuilder.build())
            .build()
    }

    companion object {
        @Volatile
        var sessionProvider: (() -> VaultSessionController?)? = null

        @Volatile
        var unlockWithPasswordProvider: (suspend (CharArray) -> Result<Unit>)? = null

        internal fun buildFillResponseForUnlockedVault(
            context: Context,
            form: ParsedAutofillForm,
            handle: VaultHandle,
            trustedWebDomain: String?,
            isCancelled: () -> Boolean = { false },
        ): FillResponse? {
            val matches = runCatching {
                val candidates = handle.matchAutofill(form.packageName, trustedWebDomain)
                AutofillUrlMatcher.filterAndCapMatches(
                    entries = candidates,
                    packageName = form.packageName,
                    webDomain = trustedWebDomain,
                    maxResults = AutofillUrlMatcher.MAX_AUTOFILL_DATASETS,
                )
            }.getOrDefault(emptyList())

            if (matches.isEmpty()) return null

            val responseBuilder = FillResponse.Builder()
            var addedDatasets = 0
            for (entry in matches) {
                if (isCancelled()) return null
                val dataset = buildEntryDataset(
                    context = context,
                    usernameIds = form.usernameIds,
                    passwordIds = form.passwordIds,
                    otpIds = form.otpIds,
                    handle = handle,
                    entry = entry,
                ) ?: continue
                responseBuilder.addDataset(dataset)
                addedDatasets += 1
            }
            return if (addedDatasets == 0) null else responseBuilder.build()
        }

        internal fun buildEntryDataset(
            context: Context,
            usernameIds: List<AutofillId>,
            passwordIds: List<AutofillId>,
            otpIds: List<AutofillId>,
            handle: VaultHandle,
            entry: EntrySummary,
        ): Dataset? {
            val username = runCatching { handle.getEntryDetail(entry.uuid).username }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: ""
            val displaySubtitle = username.ifBlank { entry.subtitle }
            val presentation = buildFallbackRemoteView(context, entry.title, displaySubtitle)
            val presentations = Presentations.Builder()
                .setMenuPresentation(presentation)
                .build()
            val builder = Dataset.Builder(presentations)
            var filledAny = false

            if (usernameIds.isNotEmpty() && username.isNotEmpty()) {
                val field = Field.Builder()
                    .setValue(AutofillValue.forText(username))
                    .build()
                usernameIds.forEach { builder.setField(it, field) }
                filledAny = true
            }
            if (passwordIds.isNotEmpty()) {
                val pwBytes = runCatching {
                    handle.revealSecretUtf8(entry.uuid, SecretFieldKey.Password)
                }.getOrNull()
                if (pwBytes != null) {
                    try {
                        val field = Field.Builder()
                            .setValue(AutofillValue.forText(pwBytes.decodeToString()))
                            .build()
                        passwordIds.forEach { builder.setField(it, field) }
                        filledAny = true
                    } finally {
                        pwBytes.fill(0)
                    }
                }
            }
            if (otpIds.isNotEmpty() && entry.hasTotp) {
                val otp = runCatching {
                    handle.computeOtpBatch(listOf(entry.uuid), System.currentTimeMillis() / 1000L, 0L)
                        .firstOrNull()?.code
                }.getOrNull()
                if (!otp.isNullOrEmpty()) {
                    val field = Field.Builder()
                        .setValue(AutofillValue.forText(otp))
                        .build()
                    otpIds.forEach { builder.setField(it, field) }
                    filledAny = true
                }
            }
            return if (filledAny) builder.build() else null
        }

        private fun buildFallbackRemoteView(
            context: Context,
            title: String,
            subtitle: String,
        ): RemoteViews = RemoteViews(context.packageName, android.R.layout.simple_list_item_2).apply {
            setTextViewText(android.R.id.text1, title)
            setTextViewText(android.R.id.text2, subtitle)
        }
    }
}
