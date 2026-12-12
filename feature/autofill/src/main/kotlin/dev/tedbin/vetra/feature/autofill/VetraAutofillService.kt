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
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import androidx.fragment.app.FragmentActivity
import dev.tedbin.vetra.core.dalverifier.TrustedBrowserRegistry
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraPreferencesStore
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.Arrays

/**
 * Android 15–17 AutofillService for Vetra.
 *
 * Security & performance invariants:
 * - Self-package & excluded-package ignore: immediately returns `null` for Vetra or excluded packages.
 * - Origin trust boundary: `webDomain` is only honored when `webScheme == "https"` AND
 *   the calling package's signing certificate SHA-256 matches [TrustedBrowserRegistry].
 * - Keyboard Inline Suggestions (`InlinePresentation`) with dropdown fallback (`RemoteViews`).
 * - `SaveInfo` & `onSaveRequest` saving new credentials into unlocked KDBX 4.1 with immediate zeroization.
 * - Binder 1MB cap: strictly bounds datasets to [AutofillUrlMatcher.MAX_AUTOFILL_DATASETS] (12).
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
        val prefs = VetraPreferencesStore(this).read()
        if (
            AutofillUrlMatcher.isSelfPackage(parsed.packageName, packageName) ||
            AutofillUrlMatcher.isExcludedPackage(parsed.packageName, prefs.autofillExcludedPackages) ||
            !parsed.hasFillableFields
        ) {
            callback.onSuccess(null)
            return
        }

        val inlineReq = request.inlineSuggestionsRequest
        val job = serviceScope.launch {
            if (cancellationSignal.isCanceled) {
                callback.onSuccess(null)
                return@launch
            }
            val trustedWebDomain = resolveTrustedWebDomain(parsed)
            val sessionController = sessionProvider?.invoke()
            val handle = sessionController?.session?.value?.vaultHandle
            if (handle == null || handle.isLocked()) {
                val response = buildLockedAuthResponse(
                    context = this@VetraAutofillService,
                    form = parsed,
                    trustedWebDomain = trustedWebDomain,
                    inlineSuggestionsRequest = inlineReq,
                )
                callback.onSuccess(response)
                return@launch
            }

            val response = buildFillResponseForUnlockedVault(
                context = this@VetraAutofillService,
                form = parsed,
                handle = handle,
                trustedWebDomain = trustedWebDomain,
                allowSubdomains = prefs.autofillSubdomainMatch,
                inlineSuggestionsRequest = inlineReq,
                attachSaveInfo = !handle.isReadOnlyLegacyKdbx3(),
                isCancelled = { cancellationSignal.isCanceled },
            )
            callback.onSuccess(response)
        }
        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess()
            return
        }
        val creds = AutofillStructureParser.parseSaveValues(structure)
        if (creds == null) {
            callback.onSuccess()
            return
        }
        val prefs = VetraPreferencesStore(this).read()
        if (
            AutofillUrlMatcher.isSelfPackage(creds.packageName, packageName) ||
            AutofillUrlMatcher.isExcludedPackage(creds.packageName, prefs.autofillExcludedPackages)
        ) {
            creds.clearSecrets()
            callback.onSuccess()
            return
        }

        serviceScope.launch {
            var pwBytes: ByteArray? = null
            try {
                val handle = sessionProvider?.invoke()?.session?.value?.vaultHandle
                if (handle == null || handle.isLocked() || handle.isReadOnlyLegacyKdbx3()) {
                    callback.onFailure("Unlock Vetra vault before saving credentials")
                    return@launch
                }
                val trustedDomain = if (!creds.webDomain.isNullOrBlank() && creds.webScheme.equals("https", true)) {
                    val pkg = creds.packageName?.takeIf { it.isNotBlank() }
                    val cert = pkg?.let { resolveSigningCertSha256(it) }
                    if (pkg != null && cert != null && TrustedBrowserRegistry.isTrustedBrowser(pkg, cert)) {
                        AutofillUrlMatcher.extractNormalizedHost(creds.webDomain)
                    } else {
                        null
                    }
                } else {
                    null
                }
                val targetUrl = when {
                    trustedDomain != null -> "https://$trustedDomain"
                    !creds.packageName.isNullOrBlank() -> "androidapp://${creds.packageName}"
                    else -> ""
                }
                val title = trustedDomain ?: creds.packageName?.substringAfterLast('.') ?: "Saved Login"
                pwBytes = creds.passwordChars.toZeroizableUtf8Bytes()
                handle.createEntry(
                    EntryDraft(
                        groupUuid = handle.listGroups().firstOrNull { !it.isRecycleBin }?.uuid.orEmpty(),
                        kind = EntryKind.Login,
                        title = title,
                        username = creds.username,
                        passwordUtf8 = pwBytes,
                        urls = listOfNotNull(targetUrl.takeIf { it.isNotBlank() }),
                    ),
                )
                persistMutationProvider?.invoke()
                callback.onSuccess()
            } catch (t: Throwable) {
                callback.onFailure(t.message ?: "Failed to save credential")
            } finally {
                creds.clearSecrets()
                if (pwBytes != null) Arrays.fill(pwBytes, 0.toByte())
            }
        }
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
        inlineSuggestionsRequest: InlineSuggestionsRequest?,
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
        val unlockTitle = context.getString(R.string.autofill_unlock_title)
        val unlockSub = context.getString(R.string.autofill_unlock_subtitle)
        val presentation = buildFallbackRemoteView(context, unlockTitle, unlockSub)
        val presentationsBuilder = Presentations.Builder()
            .setMenuPresentation(presentation)
        AutofillInlineHelper.resolveInlineSpec(inlineSuggestionsRequest, 0)?.let { spec ->
            AutofillInlineHelper.buildInlinePresentation(
                context = context,
                spec = spec,
                title = unlockTitle,
                subtitle = unlockSub,
                attributionPendingIntent = pendingIntent,
            )?.let { presentationsBuilder.setInlinePresentation(it) }
        }

        val datasetBuilder = Dataset.Builder(presentationsBuilder.build())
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

        @Volatile
        var hasBiometricSlotProvider: (() -> Boolean)? = null

        @Volatile
        var biometricUnlockProvider: ((FragmentActivity, () -> Unit, (String) -> Unit) -> Unit)? = null

        @Volatile
        var persistMutationProvider: (suspend () -> Unit)? = null

        internal fun buildFillResponseForUnlockedVault(
            context: Context,
            form: ParsedAutofillForm,
            handle: VaultHandle,
            trustedWebDomain: String?,
            allowSubdomains: Boolean = true,
            inlineSuggestionsRequest: InlineSuggestionsRequest? = null,
            attachSaveInfo: Boolean = false,
            isCancelled: () -> Boolean = { false },
        ): FillResponse? {
            val matches = runCatching {
                val candidates = handle.matchAutofill(form.packageName, trustedWebDomain)
                AutofillUrlMatcher.filterAndCapMatches(
                    entries = candidates,
                    packageName = form.packageName,
                    webDomain = trustedWebDomain,
                    maxResults = AutofillUrlMatcher.MAX_AUTOFILL_DATASETS,
                    allowSubdomains = allowSubdomains,
                )
            }.getOrDefault(emptyList())

            val responseBuilder = FillResponse.Builder()
            var addedDatasets = 0
            for ((idx, entry) in matches.withIndex()) {
                if (isCancelled()) return null
                val dataset = buildEntryDataset(
                    context = context,
                    usernameIds = form.usernameIds,
                    passwordIds = form.passwordIds,
                    otpIds = form.otpIds,
                    handle = handle,
                    entry = entry,
                    inlineSuggestionsRequest = inlineSuggestionsRequest,
                    datasetIndex = idx,
                ) ?: continue
                responseBuilder.addDataset(dataset)
                addedDatasets += 1
            }

            val saveInfo = if (attachSaveInfo && form.passwordIds.isNotEmpty()) {
                val requiredIds = (form.usernameIds.take(1) + form.passwordIds.take(1)).toTypedArray()
                val type = if (form.usernameIds.isNotEmpty()) {
                    SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
                } else {
                    SaveInfo.SAVE_DATA_TYPE_PASSWORD
                }
                runCatching { SaveInfo.Builder(type, requiredIds).build() }.getOrNull()
            } else {
                null
            }
            if (saveInfo != null) {
                responseBuilder.setSaveInfo(saveInfo)
            }
            return if (addedDatasets == 0 && saveInfo == null) null else responseBuilder.build()
        }

        internal fun buildEntryDataset(
            context: Context,
            usernameIds: List<AutofillId>,
            passwordIds: List<AutofillId>,
            otpIds: List<AutofillId>,
            handle: VaultHandle,
            entry: EntrySummary,
            inlineSuggestionsRequest: InlineSuggestionsRequest? = null,
            datasetIndex: Int = 0,
        ): Dataset? {
            val username = runCatching { handle.getEntryDetail(entry.uuid).username }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: ""
            val displaySubtitle = username.ifBlank { entry.subtitle }
            val presentation = buildFallbackRemoteView(context, entry.title, displaySubtitle)
            val presentationsBuilder = Presentations.Builder()
                .setMenuPresentation(presentation)
            AutofillInlineHelper.resolveInlineSpec(inlineSuggestionsRequest, datasetIndex)?.let { spec ->
                AutofillInlineHelper.buildInlinePresentation(
                    context = context,
                    spec = spec,
                    title = entry.title,
                    subtitle = displaySubtitle,
                )?.let { presentationsBuilder.setInlinePresentation(it) }
            }
            val builder = Dataset.Builder(presentationsBuilder.build())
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
