package dev.tedbin.vetra.feature.passkey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.MonicaActionStrip
import dev.tedbin.vetra.core.designsystem.MonicaActionStripItem
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.PasskeyMatch
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * Dedicated Passkey Detail screen aligned 1:1 with Monica Pass `PasskeyDetailScreen` &
 * `PasskeyDetailPanes`: item title in TopAppBar, `28.dp` Hero card, `24.dp` frosted section cards
 * with internal icon+title headers (Activity, Linked Password, Security & Storage, Technical
 * Details), bottom `24.dp` errorContainer delete card, and floating `tertiaryContainer` ActionStrip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasskeyDetailScreen(
    passkey: PasskeyMatch,
    isReadOnly: Boolean,
    isBusy: Boolean,
    isScreenRecordingActive: Boolean = false,
    onBackClick: () -> Unit,
    onOpenParentEntry: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val displayTitle = remember(passkey.entryTitle, passkey.rpId) { passkey.entryTitle.ifBlank { passkey.rpId } }
    val primaryUser = remember(passkey.userName, passkey.userDisplayName) { passkey.userName.ifBlank { passkey.userDisplayName } }
    val createdFormatted = remember(passkey.createdAtEpochSec) {
        if (passkey.createdAtEpochSec > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(passkey.createdAtEpochSec * 1000L))
        } else null
    }

    val emptyDash = stringResource(R.string.passkey_detail_empty_value)
    val rpIdLabel = stringResource(R.string.passkey_detail_rp_id_label)
    val usernameLabel = stringResource(R.string.passkey_detail_username_label)
    val displayNameLabel = stringResource(R.string.passkey_detail_display_name_label)
    val credentialIdLabel = stringResource(R.string.passkey_detail_credential_id_label)

    fun copyField(label: String, value: String) {
        if (value.isBlank()) return
        haptics.confirm()
        copyPasskeyValueToClipboard(context, label, value)
        val message = context.getString(R.string.passkey_detail_copied, label)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        }
    }

    val dockClearance = LocalVetraBottomDockClearance.current
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveBottomClearance = maxOf(dockClearance, navBarBottom)
    val scrollBottomPadding = effectiveBottomClearance + 88.dp

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBackClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                            Icon(VetraIcons.Back, stringResource(R.string.passkey_manager_back), modifier = Modifier.size(VetraIconSize.Action))
                        }
                    },
                    title = { Text(displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                VetraScreenRecordingBanner(
                    visible = isScreenRecordingActive,
                    message = stringResource(R.string.passkey_host_screen_recording_warning),
                )
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(bottom = effectiveBottomClearance)) },
        floatingActionButton = {
            val stripActions = buildList {
                add(
                    MonicaActionStripItem(
                        icon = VetraIcons.OpenInNew,
                        contentDescription = stringResource(R.string.passkey_detail_action_open_parent),
                        onClick = onOpenParentEntry,
                        enabled = !isBusy,
                    ),
                )
                add(
                    MonicaActionStripItem(
                        icon = VetraIcons.Copy,
                        contentDescription = stringResource(R.string.passkey_detail_action_copy_credential_id),
                        onClick = { copyField(credentialIdLabel, passkey.credentialIdB64Url) },
                        enabled = !isBusy && !isScreenRecordingActive && passkey.credentialIdB64Url.isNotBlank(),
                    ),
                )
                if (!isReadOnly) {
                    add(
                        MonicaActionStripItem(
                            icon = VetraActionIcons.Delete,
                            contentDescription = stringResource(R.string.passkey_detail_action_delete),
                            onClick = { haptics.reject(); onRequestDelete() },
                            tint = MaterialTheme.colorScheme.error,
                            enabled = !isBusy,
                        ),
                    )
                }
            }
            MonicaActionStrip(
                actions = stripActions,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(bottom = effectiveBottomClearance),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VetraM3eTokens.ListHorizontalPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PasskeyHeroCard(
                title = displayTitle,
                rpId = passkey.rpId,
                primaryUser = primaryUser,
                onCopyRpId = passkey.rpId.takeIf { it.isNotBlank() }?.let { rpId -> { copyField(rpIdLabel, rpId) } },
            )

            PasskeySectionCard(
                title = stringResource(R.string.passkey_detail_section_activity),
                icon = VetraIcons.Authenticator,
            ) {
                PasskeyInfoField(
                    label = stringResource(R.string.passkey_detail_created_label),
                    value = createdFormatted ?: emptyDash,
                )
            }

            PasskeySectionCard(
                title = stringResource(R.string.passkey_detail_section_binding),
                icon = VetraIcons.Vault,
            ) {
                Text(
                    text = stringResource(R.string.passkey_detail_binding_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FilledTonalButton(
                    enabled = !isBusy,
                    onClick = onOpenParentEntry,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.passkey_detail_action_open_parent), maxLines = 1)
                }
            }

            PasskeySectionCard(
                title = stringResource(R.string.passkey_detail_section_security),
                icon = VetraIcons.Security,
            ) {
                PasskeyInfoField(
                    label = stringResource(R.string.passkey_detail_storage_label),
                    value = stringResource(R.string.passkey_detail_storage_value),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.passkey_detail_portability_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    VetraStatusPill(text = stringResource(R.string.passkey_detail_portability_badge))
                    Text(
                        text = stringResource(R.string.passkey_detail_portability_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            PasskeySectionCard(
                title = stringResource(R.string.passkey_detail_section_technical),
                icon = VetraActionIcons.Description,
            ) {
                PasskeyCopyableField(
                    label = rpIdLabel,
                    value = passkey.rpId.ifBlank { emptyDash },
                    forceLtr = true,
                    onCopy = passkey.rpId.takeIf { it.isNotBlank() }?.let { { copyField(rpIdLabel, it) } },
                    copyContentDescription = stringResource(R.string.passkey_detail_copy_value, rpIdLabel),
                )
                PasskeyCopyableField(
                    label = usernameLabel,
                    value = passkey.userName.ifBlank { emptyDash },
                    forceLtr = false,
                    onCopy = passkey.userName.takeIf { it.isNotBlank() }?.let { { copyField(usernameLabel, it) } },
                    copyContentDescription = stringResource(R.string.passkey_detail_copy_value, usernameLabel),
                )
                if (passkey.userDisplayName.isNotBlank() && passkey.userDisplayName != passkey.userName) {
                    PasskeyCopyableField(
                        label = displayNameLabel,
                        value = passkey.userDisplayName,
                        forceLtr = false,
                        onCopy = { copyField(displayNameLabel, passkey.userDisplayName) },
                        copyContentDescription = stringResource(R.string.passkey_detail_copy_value, displayNameLabel),
                    )
                }
                PasskeyInfoField(
                    label = stringResource(R.string.passkey_detail_algorithm_label),
                    value = stringResource(R.string.passkey_detail_algorithm_value),
                )
                PasskeyCredentialIdRow(
                    credentialId = passkey.credentialIdB64Url,
                    isScreenRecordingActive = isScreenRecordingActive,
                    onCopy = { copyField(credentialIdLabel, passkey.credentialIdB64Url) },
                )
            }

            if (!isReadOnly) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = VetraActionIcons.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                            Text(
                                text = stringResource(R.string.passkey_detail_delete_section),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.passkey_detail_delete_desc,
                                displayTitle,
                                primaryUser.ifBlank { emptyDash },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Button(
                            enabled = !isBusy,
                            onClick = { haptics.reject(); onRequestDelete() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.passkey_manager_confirm_delete), maxLines = 1)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(scrollBottomPadding))
        }
    }
}
