package dev.tedbin.vetra.feature.settings

import android.view.autofill.AutofillManager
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

@Composable
internal fun AutofillSettingsSubpage(
    subdomainMatch: Boolean,
    autoCopyTotp: Boolean,
    excludedPackages: Set<String>,
    onSubdomainMatchChanged: (Boolean) -> Unit,
    onAutoCopyTotpChanged: (Boolean) -> Unit,
    onAddExcludedPackage: (String) -> Unit,
    onRemoveExcludedPackage: (String) -> Unit,
    onOpenSystemAutofillSettings: () -> Unit,
    onBackClick: () -> Unit,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClick)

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

    var isServiceActive by remember {
        mutableStateOf(
            runCatching {
                context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true
            }.getOrDefault(false),
        )
    }
    var strictDomainMatch by remember(context) { mutableStateOf(SettingsSubpagePreferences.loadAutofillStrictMatch(context)) }
    var preFillAuth by remember(context) { mutableStateOf(SettingsSubpagePreferences.loadAutofillPreFillAuth(context)) }
    var savePromptEnabled by remember(context) { mutableStateOf(SettingsSubpagePreferences.loadAutofillSavePrompt(context)) }

    val extendedColors = LocalVetraExtendedColors.current
    val statusBg = if (isServiceActive) extendedColors.strengthStrong.copy(alpha = 0.16f) else extendedColors.strengthFair.copy(alpha = 0.16f)
    val statusFg = if (isServiceActive) extendedColors.strengthStrong else extendedColors.strengthFair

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
                                icon = if (isServiceActive) VetraActionIcons.Check else VetraActionIcons.Warning,
                                containerColor = statusBg,
                                contentColor = statusFg,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stringResource(R.string.settings_autofill), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = stringResource(
                                        if (isServiceActive) R.string.subpage_autofill_status_active_desc else R.string.subpage_autofill_status_inactive_desc,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            VetraStatusPill(
                                text = stringResource(
                                    if (isServiceActive) R.string.subpage_autofill_status_active else R.string.subpage_autofill_status_inactive,
                                ),
                                containerColor = statusBg,
                                contentColor = statusFg,
                            )
                        }
                        Button(
                            onClick = onOpenSystemAutofillSettings,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.subpage_autofill_open_system_btn))
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionHeader(stringResource(R.string.subpage_autofill_section_matching))
                    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                        VetraSegmentedCard(index = 0, count = 2, onClick = { onSubdomainMatchChanged(!subdomainMatch) }) {
                            VetraSettingsActionRow(
                                icon = VetraActionIcons.Tune,
                                title = stringResource(R.string.settings_autofill_subdomain),
                                subtitle = stringResource(R.string.settings_autofill_subdomain_desc),
                                trailing = { Switch(checked = subdomainMatch, onCheckedChange = onSubdomainMatchChanged) },
                            )
                        }
                        VetraSegmentedCard(
                            index = 1,
                            count = 2,
                            onClick = {
                                val next = !strictDomainMatch
                                strictDomainMatch = next
                                SettingsSubpagePreferences.saveAutofillStrictMatch(context, next)
                            },
                        ) {
                            VetraSettingsActionRow(
                                icon = VetraIcons.Security,
                                title = stringResource(R.string.subpage_autofill_strict_match_title),
                                subtitle = stringResource(R.string.subpage_autofill_strict_match_desc),
                                trailing = {
                                    Switch(
                                        checked = strictDomainMatch,
                                        onCheckedChange = {
                                            strictDomainMatch = it
                                            SettingsSubpagePreferences.saveAutofillStrictMatch(context, it)
                                        },
                                    )
                                },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionHeader(stringResource(R.string.subpage_autofill_section_behavior))
                    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                        VetraSegmentedCard(
                            index = 0,
                            count = 3,
                            onClick = {
                                val next = !preFillAuth
                                preFillAuth = next
                                SettingsSubpagePreferences.saveAutofillPreFillAuth(context, next)
                            },
                        ) {
                            VetraSettingsActionRow(
                                icon = VetraActionIcons.Fingerprint,
                                title = stringResource(R.string.subpage_autofill_prefill_auth_title),
                                subtitle = stringResource(R.string.subpage_autofill_prefill_auth_desc),
                                trailing = {
                                    Switch(
                                        checked = preFillAuth,
                                        onCheckedChange = {
                                            preFillAuth = it
                                            SettingsSubpagePreferences.saveAutofillPreFillAuth(context, it)
                                        },
                                    )
                                },
                            )
                        }
                        VetraSegmentedCard(index = 1, count = 3, onClick = { onAutoCopyTotpChanged(!autoCopyTotp) }) {
                            VetraSettingsActionRow(
                                icon = VetraIcons.Authenticator,
                                title = stringResource(R.string.settings_autofill_auto_totp),
                                subtitle = stringResource(R.string.settings_autofill_auto_totp_desc),
                                trailing = { Switch(checked = autoCopyTotp, onCheckedChange = onAutoCopyTotpChanged) },
                            )
                        }
                        VetraSegmentedCard(
                            index = 2,
                            count = 3,
                            onClick = {
                                val next = !savePromptEnabled
                                savePromptEnabled = next
                                SettingsSubpagePreferences.saveAutofillSavePrompt(context, next)
                            },
                        ) {
                            VetraSettingsActionRow(
                                icon = VetraIcons.Add,
                                title = stringResource(R.string.subpage_autofill_save_prompt_title),
                                subtitle = stringResource(R.string.subpage_autofill_save_prompt_desc),
                                trailing = {
                                    Switch(
                                        checked = savePromptEnabled,
                                        onCheckedChange = {
                                            savePromptEnabled = it
                                            SettingsSubpagePreferences.saveAutofillSavePrompt(context, it)
                                        },
                                    )
                                },
                            )
                        }
                    }
                }

                AutofillInstalledAppsBlacklistSection(
                    excludedPackages = excludedPackages,
                    onAddExcludedPackage = onAddExcludedPackage,
                    onRemoveExcludedPackage = onRemoveExcludedPackage,
                )

                Spacer(modifier = Modifier.navigationBarsPadding().height(20.dp))
            }

            VetraSimpleGlassTopBar(
                glassState = glassState,
                title = stringResource(R.string.subpage_autofill_title),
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
                actions = {
                    IconButton(
                        onClick = {
                            isServiceActive = runCatching {
                                context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true
                            }.getOrDefault(false)
                        },
                    ) {
                        Icon(
                            imageVector = VetraActionIcons.Sync,
                            contentDescription = stringResource(R.string.subpage_autofill_refresh),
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
