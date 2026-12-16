package dev.tedbin.vetra.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraAmbientBackdrop
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSectionHeader
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource
import dev.tedbin.vetra.core.session.TemporaryScreenshotAllowance
import dev.tedbin.vetra.core.session.findTemporaryScreenshotHost
import kotlinx.coroutines.delay

@Composable
fun PermissionDiagnosticsScreen(
    boundSafUri: String? = null,
    onOpenAutofillSettings: () -> Unit = {},
    onOpenCredentialProviderSettings: () -> Unit = {},
    onRebindSafVault: () -> Unit = {},
    onAllowTemporaryScreenshot: (() -> Unit)? = null,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    glassState: VetraGlassState = rememberVetraGlassState(),
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeightDp = if (measuredTopBarHeightPx > 0) {
        with(density) { measuredTopBarHeightPx.toDp() }
    } else {
        statusBarTop + VetraTopBarTokens.ContentHeight * density.fontScale.coerceAtLeast(1f)
    }

    var snapshot by remember(boundSafUri) { mutableStateOf(collectPermissionDiagnosticsSnapshot(context, boundSafUri)) }
    var notifPermissionAttempted by remember { mutableStateOf(false) }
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

    fun openNotificationSettings() {
        launchSystemIntent(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notifPermissionAttempted = true
        snapshot = collectPermissionDiagnosticsSnapshot(context, boundSafUri)
        if (!granted) {
            openNotificationSettings()
        }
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

    fun handleNotificationAction() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifPermissionAttempted) {
            val isGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!isGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        openNotificationSettings()
    }

    fun handleEntryAction(entryId: String) {
        when (entryId) {
            "autofill" -> onOpenAutofillSettings()
            "credman" -> onOpenCredentialProviderSettings()
            "notifications", "live_updates" -> handleNotificationAction()
            "saf" -> onRebindSafVault()
            "battery" -> launchSystemIntent(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            "biometric" -> launchSystemIntent(Intent(Settings.ACTION_SECURITY_SETTINGS))
            "nfc" -> launchSystemIntent(Intent(Settings.ACTION_NFC_SETTINGS))
            else -> launchSystemIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }
    }

    VetraAmbientBackdrop(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
            ) {
                Spacer(modifier = Modifier.height(topBarHeightDp + 4.dp))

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

            VetraSimpleGlassTopBar(
                glassState = glassState,
                title = stringResource(R.string.m5_t4_perm_screen_title),
                scrolled = scrollState.value > 0,
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = VetraIcons.Back,
                            contentDescription = stringResource(R.string.m5_t4_perm_back),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { snapshot = collectPermissionDiagnosticsSnapshot(context, boundSafUri) }) {
                        Icon(
                            imageVector = VetraActionIcons.Sync,
                            contentDescription = stringResource(R.string.m5_t4_perm_refresh),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { measuredTopBarHeightPx = it.height },
            )
        }
    }
}

@Composable
private fun resolvePermissionStatusColors(status: PermissionCheckStatus): Pair<Color, Color> {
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
