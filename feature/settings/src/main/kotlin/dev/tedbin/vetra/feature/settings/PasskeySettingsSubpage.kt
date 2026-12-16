package dev.tedbin.vetra.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraAmbientBackdrop
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSettingsActionRow
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource
import kotlinx.coroutines.launch

@Composable
internal fun PasskeySettingsSubpage(
    savedPasskeyCount: Int = 0,
    onOpenCredentialProviderSettings: () -> Unit,
    onBackClick: () -> Unit,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClick)

    val context = LocalContext.current
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeightDp = if (measuredTopBarHeightPx > 0) {
        with(density) { measuredTopBarHeightPx.toDp() }
    } else {
        statusBarTop + VetraTopBarTokens.ContentHeight * density.fontScale.coerceAtLeast(1f)
    }

    val sdkInt = Build.VERSION.SDK_INT
    val isCredentialManagerSupported = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    var strictUserVerification by remember(context) {
        mutableStateOf(SettingsSubpagePreferences.loadPasskeyStrictUv(context))
    }

    val extendedColors = LocalVetraExtendedColors.current
    val statusBg = if (isCredentialManagerSupported) {
        extendedColors.strengthStrong.copy(alpha = 0.16f)
    } else {
        extendedColors.strengthFair.copy(alpha = 0.16f)
    }
    val statusFg = if (isCredentialManagerSupported) extendedColors.strengthStrong else extendedColors.strengthFair

    val apiStatusText = stringResource(
        if (isCredentialManagerSupported) R.string.subpage_passkey_status_supported else R.string.subpage_passkey_status_unsupported,
    )
    val strictUvStateText = stringResource(
        if (strictUserVerification) R.string.subpage_passkey_state_enabled else R.string.subpage_passkey_state_disabled,
    )
    val diagnosticSummary = stringResource(
        R.string.subpage_passkey_diag_summary_format,
        sdkInt,
        apiStatusText,
        savedPasskeyCount.coerceAtLeast(0),
        strictUvStateText,
    )
    val copiedMessage = stringResource(R.string.subpage_passkey_diag_copied)
    val diagTitle = stringResource(R.string.subpage_passkey_section_diagnostics)

    VetraAmbientBackdrop(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
            ) {
                Spacer(modifier = Modifier.height(topBarHeightDp + 4.dp))

                VetraSegmentedCard(index = 0, count = 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            VetraIconBadge(
                                icon = if (isCredentialManagerSupported) VetraIcons.Key else VetraActionIcons.Warning,
                                containerColor = statusBg,
                                contentColor = statusFg,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stringResource(R.string.settings_passkeys), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = stringResource(
                                        if (isCredentialManagerSupported) R.string.subpage_passkey_status_supported_desc else R.string.subpage_passkey_status_unsupported_desc,
                                        sdkInt,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            VetraStatusPill(text = apiStatusText, containerColor = statusBg, contentColor = statusFg)
                        }
                        Button(
                            onClick = onOpenCredentialProviderSettings,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.subpage_passkey_open_system_btn))
                        }
                    }
                }

                VetraSegmentedCard(index = 0, count = 1) {
                    VetraSettingsActionRow(
                        icon = VetraIcons.Vault,
                        title = stringResource(R.string.subpage_passkey_saved_count_title),
                        subtitle = stringResource(R.string.subpage_passkey_saved_count_desc, savedPasskeyCount.coerceAtLeast(0)),
                        trailing = {
                            VetraStatusPill(
                                text = savedPasskeyCount.coerceAtLeast(0).toString(),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        },
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionHeader(stringResource(R.string.subpage_passkey_section_security))
                    VetraSegmentedCard(
                        index = 0,
                        count = 1,
                        onClick = {
                            val next = !strictUserVerification
                            strictUserVerification = next
                            SettingsSubpagePreferences.savePasskeyStrictUv(context, next)
                        },
                    ) {
                        VetraSettingsActionRow(
                            icon = VetraActionIcons.Fingerprint,
                            title = stringResource(R.string.subpage_passkey_strict_uv_title),
                            subtitle = stringResource(R.string.subpage_passkey_strict_uv_desc),
                            trailing = {
                                Switch(
                                    checked = strictUserVerification,
                                    onCheckedChange = {
                                        strictUserVerification = it
                                        SettingsSubpagePreferences.savePasskeyStrictUv(context, it)
                                    },
                                )
                            },
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionHeader(diagTitle)
                    VetraSegmentedCard(index = 0, count = 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.subpage_passkey_diag_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = diagnosticSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val cm = context.getSystemService(ClipboardManager::class.java)
                                        cm?.setPrimaryClip(ClipData.newPlainText(diagTitle, diagnosticSummary))
                                    }
                                    scope.launch { snackbarHostState.showSnackbar(copiedMessage) }
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(VetraIconSize.InlineStatus))
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(stringResource(R.string.subpage_passkey_copy_diag_btn))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.navigationBarsPadding().height(20.dp))
            }

            VetraSimpleGlassTopBar(
                glassState = glassState,
                title = stringResource(R.string.subpage_passkey_title),
                scrolled = scrollState.value > 0,
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = VetraIcons.Back,
                            contentDescription = stringResource(R.string.settings_back),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { measuredTopBarHeightPx = it.height },
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
            )
        }
    }
}
