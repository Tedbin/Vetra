package dev.tedbin.vetra.feature.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager as FrameworkBiometricManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSectionHeader
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.session.TemporaryScreenshotAllowance
import dev.tedbin.vetra.core.session.findTemporaryScreenshotHost
import kotlinx.coroutines.delay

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
            actionLabelRes = R.string.m5_t4_perm_open_settings,
        ),
        PermissionDiagnosticEntry(
            id = "live_updates",
            group = PermissionDiagnosticGroup.NOTIFICATIONS_AND_LIVE_UPDATES,
            titleRes = R.string.m5_t4_perm_live_title,
            detailRes = if (snapshot.liveUpdatesReady) R.string.m5_t4_perm_live_ok else R.string.m5_t4_perm_live_needed,
            status = if (snapshot.liveUpdatesReady) PermissionCheckStatus.GRANTED else PermissionCheckStatus.ACTION_REQUIRED,
            actionLabelRes = R.string.m5_t4_perm_open_settings,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionDiagnosticsScreen(
    boundSafUri: String? = null,
    onOpenAutofillSettings: () -> Unit = {},
    onOpenCredentialProviderSettings: () -> Unit = {},
    onRebindSafVault: () -> Unit = {},
    onAllowTemporaryScreenshot: (() -> Unit)? = null,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var snapshot by remember(boundSafUri) { mutableStateOf(collectPermissionDiagnosticsSnapshot(context, boundSafUri)) }
    val grouped = remember(snapshot) { buildPermissionDiagnosticEntries(snapshot) }
    val allEntries = remember(grouped) { grouped.values.flatten() }
    val readyCount = remember(allEntries) { allEntries.count { it.status == PermissionCheckStatus.GRANTED } }
    val screenshotHost = remember(context) { context.findTemporaryScreenshotHost() }
    var tempScreenshotRemainingSec by remember { mutableLongStateOf((screenshotHost?.temporaryScreenshotRemainingMs() ?: 0L) / 1_000L) }
    LaunchedEffect(tempScreenshotRemainingSec) {
        if (tempScreenshotRemainingSec > 0L) {
            delay(1_000L)
            tempScreenshotRemainingSec = ((screenshotHost?.temporaryScreenshotRemainingMs() ?: ((tempScreenshotRemainingSec - 1L) * 1_000L)) + 999L) / 1_000L
        }
    }

    fun launchSystemIntent(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openChromeAutofillPreferences(pkg: String) {
        val prefIntent = ChromeAutofillProviderReader.buildChromeAutofillPreferencesIntent(pkg)
        val launched = runCatching {
            if (prefIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(prefIntent)
                true
            } else false
        }.getOrDefault(false)
        if (!launched) launchSystemIntent(ChromeAutofillProviderReader.buildChromeAppDetailsFallbackIntent(pkg))
    }

    fun handleEntryAction(entryId: String) {
        when (entryId) {
            "autofill" -> onOpenAutofillSettings()
            "credman" -> onOpenCredentialProviderSettings()
            "notifications", "live_updates" -> launchSystemIntent(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            "saf" -> onRebindSafVault()
            "battery" -> launchSystemIntent(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            "biometric" -> launchSystemIntent(Intent(Settings.ACTION_SECURITY_SETTINGS))
            "nfc" -> launchSystemIntent(Intent(Settings.ACTION_NFC_SETTINGS))
            else -> launchSystemIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.m5_t4_perm_screen_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(VetraIcons.Back, contentDescription = stringResource(R.string.m5_t4_perm_back))
                    }
                },
                actions = {
                    IconButton(onClick = { snapshot = collectPermissionDiagnosticsSnapshot(context, boundSafUri) }) {
                        Icon(VetraActionIcons.Sync, contentDescription = stringResource(R.string.m5_t4_perm_refresh))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = VetraM3eTokens.ListHorizontalPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
        ) {
            VetraSegmentedCard(index = 0, count = 1) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VetraIconBadge(icon = VetraIcons.Security)
                    Text(stringResource(R.string.m5_t4_perm_summary_ready, readyCount, allEntries.size), style = MaterialTheme.typography.titleSmall)
                }
            }

            if (onAllowTemporaryScreenshot != null || screenshotHost != null) {
                VetraSegmentedCard(index = 0, count = 1) {
                    Text(stringResource(R.string.settings_screen_capture_title), style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (tempScreenshotRemainingSec > 0L) {
                            "${stringResource(R.string.settings_screen_capture_off_desc)} (${tempScreenshotRemainingSec}s)"
                        } else {
                            stringResource(R.string.settings_screen_capture_on_desc)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            if (onAllowTemporaryScreenshot != null) onAllowTemporaryScreenshot()
                            else screenshotHost?.allowTemporaryScreenshot(TemporaryScreenshotAllowance.DEFAULT_DURATION_MS)
                            tempScreenshotRemainingSec = TemporaryScreenshotAllowance.DEFAULT_DURATION_MS / 1_000L
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        val secs = TemporaryScreenshotAllowance.DEFAULT_DURATION_MS / 1_000L
                        Text(
                            if (tempScreenshotRemainingSec > 0L) {
                                stringResource(R.string.perm_allow_temp_screenshot_countdown, tempScreenshotRemainingSec)
                            } else {
                                stringResource(R.string.perm_allow_temp_screenshot_action, secs)
                            },
                        )
                    }
                }
            }

            if (snapshot.chromeThirdPartyAutofillStatus == ChromeThirdPartyAutofillStatus.DISABLED && !snapshot.chromePackageName.isNullOrBlank()) {
                ChromeThirdPartyAutofillGuideCard(
                    chromePackageName = snapshot.chromePackageName!!,
                    onOpenChromePreferences = { openChromeAutofillPreferences(snapshot.chromePackageName!!) },
                )
            }

            grouped.forEach { (group, entries) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VetraSectionHeader(stringResource(group.titleRes))
                    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                        entries.forEachIndexed { idx, entry ->
                            val (badgeBg, badgeFg) = resolvePermissionStatusColors(entry.status)
                            VetraSegmentedCard(index = idx, count = entries.size) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    VetraIconBadge(
                                        icon = when (entry.status) {
                                            PermissionCheckStatus.GRANTED -> VetraActionIcons.Check
                                            PermissionCheckStatus.ACTION_REQUIRED -> VetraActionIcons.Warning
                                            PermissionCheckStatus.UNAVAILABLE -> VetraIcons.Security
                                        },
                                        containerColor = badgeBg,
                                        contentColor = badgeFg,
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(stringResource(entry.titleRes), style = MaterialTheme.typography.titleSmall)
                                        Text(stringResource(entry.detailRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    StatusPill(status = entry.status)
                                }
                                entry.actionLabelRes?.let { labelRes ->
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = { handleEntryAction(entry.id) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) { Text(stringResource(labelRes)) }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun resolvePermissionStatusColors(status: PermissionCheckStatus): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    val ext = LocalVetraExtendedColors.current
    return when (status) {
        PermissionCheckStatus.GRANTED -> ext.strengthStrong.copy(alpha = 0.16f) to ext.strengthStrong
        PermissionCheckStatus.ACTION_REQUIRED -> ext.strengthFair.copy(alpha = 0.16f) to ext.strengthFair
        PermissionCheckStatus.UNAVAILABLE -> cs.surfaceContainerHighest to cs.onSurfaceVariant
    }
}

@Composable
private fun StatusPill(status: PermissionCheckStatus) {
    val labelRes = when (status) {
        PermissionCheckStatus.GRANTED -> R.string.m5_t4_perm_status_ok
        PermissionCheckStatus.ACTION_REQUIRED -> R.string.m5_t4_perm_status_action
        PermissionCheckStatus.UNAVAILABLE -> R.string.m5_t4_perm_status_unavailable
    }
    val (containerColor, contentColor) = resolvePermissionStatusColors(status)
    Surface(shape = CircleShape, color = containerColor, contentColor = contentColor) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}
