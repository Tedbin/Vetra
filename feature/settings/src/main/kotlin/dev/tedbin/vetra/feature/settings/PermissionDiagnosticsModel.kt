package dev.tedbin.vetra.feature.settings

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager as FrameworkBiometricManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.PowerManager
import android.view.autofill.AutofillManager
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationManagerCompat

enum class PermissionDiagnosticGroup(@param:StringRes val titleRes: Int) {
    CREDENTIALS_AND_AUTOFILL(R.string.m5_t4_perm_group_credentials),
    NOTIFICATIONS_AND_LIVE_UPDATES(R.string.m5_t4_perm_group_notifications),
    STORAGE_AND_BACKGROUND_SYNC(R.string.m5_t4_perm_group_storage),
    BIOMETRIC_AND_HARDWARE_SECURITY(R.string.m5_t4_perm_group_hardware),
}

enum class PermissionCheckStatus {
    GRANTED,
    ACTION_REQUIRED,
    UNAVAILABLE,
}

@Immutable
data class PermissionDiagnosticsSnapshot(
    val autofillEnabled: Boolean = false,
    val credentialManagerSupported: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val liveUpdatesReady: Boolean = false,
    val safUriPersisted: Boolean = false,
    val ignoringBatteryOptimizations: Boolean = false,
    val biometricHardwareAvailable: Boolean = false,
    val biometricEnrolled: Boolean = false,
    val nfcSupported: Boolean = false,
    val nfcEnabled: Boolean = false,
    val usbHostSupported: Boolean = false,
    val chromeThirdPartyAutofillStatus: ChromeThirdPartyAutofillStatus = ChromeThirdPartyAutofillStatus.UNAVAILABLE,
    val chromePackageName: String? = null,
)

@Immutable
data class PermissionDiagnosticEntry(
    val id: String,
    val group: PermissionDiagnosticGroup,
    @param:StringRes val titleRes: Int,
    @param:StringRes val detailRes: Int,
    val status: PermissionCheckStatus,
    @param:StringRes val actionLabelRes: Int? = null,
)

fun buildPermissionDiagnosticEntries(
    snapshot: PermissionDiagnosticsSnapshot,
): Map<PermissionDiagnosticGroup, List<PermissionDiagnosticEntry>> {
    val items = listOf(
        PermissionDiagnosticEntry(
            id = "autofill",
            group = PermissionDiagnosticGroup.CREDENTIALS_AND_AUTOFILL,
            titleRes = R.string.m5_t4_perm_autofill_title,
            detailRes = if (snapshot.autofillEnabled) R.string.m5_t4_perm_autofill_ok else R.string.m5_t4_perm_autofill_needed,
            status = if (snapshot.autofillEnabled) PermissionCheckStatus.GRANTED else PermissionCheckStatus.ACTION_REQUIRED,
            actionLabelRes = R.string.m5_t4_perm_open_settings,
        ),
        PermissionDiagnosticEntry(
            id = "credman",
            group = PermissionDiagnosticGroup.CREDENTIALS_AND_AUTOFILL,
            titleRes = R.string.m5_t4_perm_credman_title,
            detailRes = if (snapshot.credentialManagerSupported) R.string.m5_t4_perm_credman_ok else R.string.m5_t4_perm_credman_needed,
            status = if (snapshot.credentialManagerSupported) PermissionCheckStatus.GRANTED else PermissionCheckStatus.ACTION_REQUIRED,
            actionLabelRes = R.string.m5_t4_perm_open_settings,
        ),
        PermissionDiagnosticEntry(
            id = "notifications",
            group = PermissionDiagnosticGroup.NOTIFICATIONS_AND_LIVE_UPDATES,
            titleRes = R.string.m5_t4_perm_notif_title,
            detailRes = if (snapshot.notificationsEnabled) R.string.m5_t4_perm_notif_ok else R.string.m5_t4_perm_notif_needed,
            status = if (snapshot.notificationsEnabled) PermissionCheckStatus.GRANTED else PermissionCheckStatus.ACTION_REQUIRED,
            actionLabelRes = if (snapshot.notificationsEnabled) R.string.m5_t4_perm_open_settings else R.string.perm_request_notif_action,
        ),
        PermissionDiagnosticEntry(
            id = "live_updates",
            group = PermissionDiagnosticGroup.NOTIFICATIONS_AND_LIVE_UPDATES,
            titleRes = R.string.m5_t4_perm_live_title,
            detailRes = if (snapshot.liveUpdatesReady) R.string.m5_t4_perm_live_ok else R.string.m5_t4_perm_live_needed,
            status = if (snapshot.liveUpdatesReady) PermissionCheckStatus.GRANTED else PermissionCheckStatus.ACTION_REQUIRED,
            actionLabelRes = if (snapshot.liveUpdatesReady) R.string.m5_t4_perm_open_settings else R.string.perm_request_notif_action,
        ),
        PermissionDiagnosticEntry(
            id = "saf",
            group = PermissionDiagnosticGroup.STORAGE_AND_BACKGROUND_SYNC,
            titleRes = R.string.m5_t4_perm_saf_title,
            detailRes = if (snapshot.safUriPersisted) R.string.m5_t4_perm_saf_ok else R.string.m5_t4_perm_saf_needed,
            status = if (snapshot.safUriPersisted) PermissionCheckStatus.GRANTED else PermissionCheckStatus.ACTION_REQUIRED,
            actionLabelRes = R.string.m5_t4_perm_rebind_saf,
        ),
        PermissionDiagnosticEntry(
            id = "battery",
            group = PermissionDiagnosticGroup.STORAGE_AND_BACKGROUND_SYNC,
            titleRes = R.string.m5_t4_perm_battery_title,
            detailRes = if (snapshot.ignoringBatteryOptimizations) R.string.m5_t4_perm_battery_ok else R.string.m5_t4_perm_battery_needed,
            status = if (snapshot.ignoringBatteryOptimizations) PermissionCheckStatus.GRANTED else PermissionCheckStatus.ACTION_REQUIRED,
            actionLabelRes = R.string.m5_t4_perm_open_settings,
        ),
        PermissionDiagnosticEntry(
            id = "biometric",
            group = PermissionDiagnosticGroup.BIOMETRIC_AND_HARDWARE_SECURITY,
            titleRes = R.string.m5_t4_perm_bio_title,
            detailRes = when {
                !snapshot.biometricHardwareAvailable -> R.string.m5_t4_perm_bio_unavail
                snapshot.biometricEnrolled -> R.string.m5_t4_perm_bio_ok
                else -> R.string.m5_t4_perm_bio_needed
            },
            status = when {
                !snapshot.biometricHardwareAvailable -> PermissionCheckStatus.UNAVAILABLE
                snapshot.biometricEnrolled -> PermissionCheckStatus.GRANTED
                else -> PermissionCheckStatus.ACTION_REQUIRED
            },
            actionLabelRes = if (snapshot.biometricHardwareAvailable) R.string.m5_t4_perm_open_settings else null,
        ),
        PermissionDiagnosticEntry(
            id = "nfc",
            group = PermissionDiagnosticGroup.BIOMETRIC_AND_HARDWARE_SECURITY,
            titleRes = R.string.m5_t4_perm_nfc_title,
            detailRes = when {
                !snapshot.nfcSupported -> R.string.m5_t4_perm_nfc_unavail
                snapshot.nfcEnabled -> R.string.m5_t4_perm_nfc_ok
                else -> R.string.m5_t4_perm_nfc_needed
            },
            status = when {
                !snapshot.nfcSupported -> PermissionCheckStatus.UNAVAILABLE
                snapshot.nfcEnabled -> PermissionCheckStatus.GRANTED
                else -> PermissionCheckStatus.ACTION_REQUIRED
            },
            actionLabelRes = if (snapshot.nfcSupported) R.string.m5_t4_perm_open_settings else null,
        ),
        PermissionDiagnosticEntry(
            id = "usb",
            group = PermissionDiagnosticGroup.BIOMETRIC_AND_HARDWARE_SECURITY,
            titleRes = R.string.m5_t4_perm_usb_title,
            detailRes = if (snapshot.usbHostSupported) R.string.m5_t4_perm_usb_ok else R.string.m5_t4_perm_usb_unavail,
            status = if (snapshot.usbHostSupported) PermissionCheckStatus.GRANTED else PermissionCheckStatus.UNAVAILABLE,
        ),
    )
    return PermissionDiagnosticGroup.entries.associateWith { group -> items.filter { it.group == group } }
}

fun collectPermissionDiagnosticsSnapshot(
    context: Context,
    boundSafUri: String?,
): PermissionDiagnosticsSnapshot {
    val autofillEnabled = runCatching { context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true }.getOrDefault(false)
    val notificationsEnabled = runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(false)
    val safPersisted = runCatching {
        !boundSafUri.isNullOrBlank() && context.contentResolver.persistedUriPermissions.any { it.uri.toString() == boundSafUri && it.isReadPermission && it.isWritePermission }
    }.getOrDefault(false)
    val ignoringBattery = runCatching { context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true }.getOrDefault(false)
    val (bioAvailable, bioEnrolled) = detectBiometricStatus(context)
    val nfcAdapter = runCatching { NfcAdapter.getDefaultAdapter(context) }.getOrNull()
    val usbHost = runCatching { context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST) }.getOrDefault(false)
    val chromeDiag = ChromeAutofillProviderReader.inspectInstalledChromeAutofill(context)
    return PermissionDiagnosticsSnapshot(
        autofillEnabled = autofillEnabled,
        credentialManagerSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        notificationsEnabled = notificationsEnabled,
        liveUpdatesReady = notificationsEnabled,
        safUriPersisted = safPersisted,
        ignoringBatteryOptimizations = ignoringBattery,
        biometricHardwareAvailable = bioAvailable,
        biometricEnrolled = bioEnrolled,
        nfcSupported = nfcAdapter != null,
        nfcEnabled = nfcAdapter?.isEnabled == true,
        usbHostSupported = usbHost,
        chromeThirdPartyAutofillStatus = chromeDiag.status,
        chromePackageName = chromeDiag.packageName,
    )
}

private fun detectBiometricStatus(context: Context): Pair<Boolean, Boolean> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val code = runCatching {
            context.getSystemService(FrameworkBiometricManager::class.java)
                ?.canAuthenticate(FrameworkBiometricManager.Authenticators.BIOMETRIC_STRONG)
        }.getOrNull()
        if (code != null) {
            val available = code != FrameworkBiometricManager.BIOMETRIC_ERROR_NO_HARDWARE &&
                code != FrameworkBiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE
            return available to (code == FrameworkBiometricManager.BIOMETRIC_SUCCESS)
        }
    }
    val hasFingerprint = runCatching { context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) }.getOrDefault(false)
    return hasFingerprint to false
}
