package dev.tedbin.vetra.feature.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.Presentations
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.vaultapi.VaultHandle

/**
 * Android 15–17 AutofillService for Vetra.
 *
 * Security & performance invariants:
 * - Self-package ignore: immediately returns `null` when filling Vetra's own package.
 * - Binder 1MB cap: strictly bounds datasets to [AutofillUrlMatcher.MAX_AUTOFILL_DATASETS] (12).
 * - Locked vault: returns a single authentication dataset launching [AutofillPickerActivity].
 * - Secret hygiene: password byte buffers are zeroized immediately in `finally`.
 */
class VetraAutofillService : AutofillService() {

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

        val sessionController = sessionProvider?.invoke()
        val handle = sessionController?.session?.value?.vaultHandle
        if (handle == null || handle.isLocked()) {
            val response = buildLockedAuthResponse(this, parsed)
            callback.onSuccess(response)
            return
        }

        val matches = runCatching {
            handle.matchAutofill(parsed.packageName, parsed.webDomain)
                .take(AutofillUrlMatcher.MAX_AUTOFILL_DATASETS)
        }.getOrElse {
            callback.onSuccess(null)
            return
        }

        if (matches.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val responseBuilder = FillResponse.Builder()
        for (entry in matches) {
            val dataset = buildEntryDataset(this, parsed, handle, entry) ?: continue
            responseBuilder.addDataset(dataset)
        }
        callback.onSuccess(responseBuilder.build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onSuccess()
    }

    private fun buildLockedAuthResponse(
        context: Context,
        form: ParsedAutofillForm,
    ): FillResponse {
        val authIntent = Intent(context, AutofillPickerActivity::class.java).apply {
            putExtra(AutofillPickerActivity.EXTRA_PACKAGE_NAME, form.packageName)
            putExtra(AutofillPickerActivity.EXTRA_WEB_DOMAIN, form.webDomain)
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
        for (id in form.allTargetIds) {
            datasetBuilder.setValue(id, null)
        }
        return FillResponse.Builder()
            .addDataset(datasetBuilder.build())
            .build()
    }

    private fun buildEntryDataset(
        context: Context,
        form: ParsedAutofillForm,
        handle: VaultHandle,
        entry: EntrySummary,
    ): Dataset? {
        val presentation = buildFallbackRemoteView(context, entry.title, entry.subtitle)
        val presentations = Presentations.Builder()
            .setMenuPresentation(presentation)
            .build()
        val builder = Dataset.Builder(presentations)
        var filledAny = false

        if (form.usernameIds.isNotEmpty() && entry.subtitle.isNotEmpty()) {
            val usernameValue = AutofillValue.forText(entry.subtitle)
            form.usernameIds.forEach { builder.setValue(it, usernameValue) }
            filledAny = true
        }
        if (form.passwordIds.isNotEmpty()) {
            val pwBytes = runCatching {
                handle.revealSecretUtf8(entry.uuid, SecretFieldKey.Password)
            }.getOrNull()
            if (pwBytes != null) {
                try {
                    val pwValue = AutofillValue.forText(pwBytes.decodeToString())
                    form.passwordIds.forEach { builder.setValue(it, pwValue) }
                    filledAny = true
                } finally {
                    pwBytes.fill(0)
                }
            }
        }
        if (form.otpIds.isNotEmpty() && entry.hasTotp) {
            val otp = runCatching {
                handle.computeOtpBatch(listOf(entry.uuid), System.currentTimeMillis() / 1000L, 0L)
                    .firstOrNull()?.code
            }.getOrNull()
            if (!otp.isNullOrEmpty()) {
                val otpValue = AutofillValue.forText(otp)
                form.otpIds.forEach { builder.setValue(it, otpValue) }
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

    companion object {
        @Volatile
        var sessionProvider: (() -> VaultSessionController?)? = null
    }
}
