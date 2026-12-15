package dev.tedbin.vetra.feature.passkey

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.MonicaActionStrip
import dev.tedbin.vetra.core.designsystem.MonicaActionStripItem
import dev.tedbin.vetra.core.designsystem.MonicaDetailGroupItem
import dev.tedbin.vetra.core.designsystem.MonicaDetailSectionLayout
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.PasskeyMatch
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * Dedicated Passkey Detail screen aligned with Monica Pass `PasskeyDetailScreen`:
 * transparent TopAppBar, 68.dp rounded hero emblem, grouped `MonicaDetailSectionLayout`
 * frosted cards, and bottom-end floating `MonicaActionStrip`.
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

    val rpName = remember(passkey.entryTitle, passkey.rpId) { passkey.entryTitle.ifBlank { passkey.rpId } }
    val primaryUser = remember(passkey.userName, passkey.userDisplayName) { passkey.userName.ifBlank { passkey.userDisplayName } }
    val createdFormatted = remember(passkey.createdAtEpochSec) {
        if (passkey.createdAtEpochSec > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(passkey.createdAtEpochSec * 1000L))
        } else null
    }

    val emptyDash = stringResource(R.string.passkey_detail_empty_value)
    val rpIdLabel = stringResource(R.string.passkey_detail_rp_id_label)
    val usernameLabel = stringResource(R.string.passkey_detail_username_label)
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
                    title = { Text(stringResource(R.string.passkey_detail_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            MonicaActionStrip(actions = stripActions, modifier = Modifier.padding(bottom = effectiveBottomClearance))
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
        ) {
            PasskeyDetailHeroSection(rpName = rpName, rpId = passkey.rpId, username = primaryUser)

            MonicaDetailSectionLayout(title = stringResource(R.string.passkey_detail_section_identity)) {
                MonicaDetailGroupItem(index = 0, count = 2) {
                    PasskeyDetailCopyableField(
                        label = stringResource(R.string.passkey_detail_rp_label),
                        primaryValue = rpName,
                        secondaryLabel = if (passkey.rpId.isNotBlank() && passkey.rpId != rpName) rpIdLabel else null,
                        secondaryValue = passkey.rpId.takeIf { it.isNotBlank() && it != rpName },
                        forceLtr = true,
                        onCopy = passkey.rpId.takeIf { it.isNotBlank() }?.let { rpId -> { copyField(rpIdLabel, rpId) } },
                        copyContentDescription = stringResource(R.string.passkey_detail_copy_value, rpIdLabel),
                    )
                }
                MonicaDetailGroupItem(index = 1, count = 2) {
                    val hasDistinctDisplayName = passkey.userDisplayName.isNotBlank() && passkey.userDisplayName != passkey.userName
                    PasskeyDetailCopyableField(
                        label = stringResource(R.string.passkey_detail_account_label),
                        primaryValue = passkey.userName.ifBlank { passkey.userDisplayName.ifBlank { emptyDash } },
                        secondaryLabel = if (hasDistinctDisplayName) stringResource(R.string.passkey_detail_display_name_label) else null,
                        secondaryValue = passkey.userDisplayName.takeIf { hasDistinctDisplayName },
                        forceLtr = false,
                        onCopy = primaryUser.takeIf { it.isNotBlank() }?.let { user -> { copyField(usernameLabel, user) } },
                        copyContentDescription = stringResource(R.string.passkey_detail_copy_value, usernameLabel),
                    )
                }
            }

            MonicaDetailSectionLayout(title = stringResource(R.string.passkey_detail_section_credential)) {
                MonicaDetailGroupItem(index = 0, count = 2) {
                    PasskeyCredentialIdRow(
                        credentialId = passkey.credentialIdB64Url,
                        createdFormatted = createdFormatted,
                        isScreenRecordingActive = isScreenRecordingActive,
                        onCopy = { copyField(credentialIdLabel, passkey.credentialIdB64Url) },
                    )
                }
                MonicaDetailGroupItem(index = 1, count = 2, onClick = onOpenParentEntry, enabled = !isBusy) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.passkey_detail_parent_entry_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = passkey.entryTitle.ifBlank { passkey.rpId },
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.passkey_detail_parent_entry_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = VetraIcons.ChevronRight,
                            contentDescription = stringResource(R.string.passkey_detail_action_open_parent),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                }
            }

            MonicaDetailSectionLayout(title = stringResource(R.string.passkey_detail_section_portability)) {
                MonicaDetailGroupItem(index = 0, count = 1) {
                    VetraStatusPill(text = stringResource(R.string.passkey_detail_portability_badge))
                    Text(
                        text = stringResource(R.string.passkey_detail_portability_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(scrollBottomPadding))
        }
    }
}

@Composable
private fun PasskeyDetailHeroSection(rpName: String, rpId: String, username: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(68.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = VetraIcons.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = rpName,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (rpId.isNotBlank() && rpId != rpName) {
                VetraForceLtr {
                    Text(
                        text = rpId,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (username.isNotBlank()) {
                Text(
                    text = username,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PasskeyDetailCopyableField(
    label: String,
    primaryValue: String,
    secondaryLabel: String?,
    secondaryValue: String?,
    forceLtr: Boolean,
    onCopy: (() -> Unit)?,
    copyContentDescription: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val primaryText = @Composable {
                SelectionContainer {
                    Text(text = primaryValue, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            if (forceLtr) VetraForceLtr { primaryText() } else primaryText()
            if (!secondaryLabel.isNullOrBlank() && !secondaryValue.isNullOrBlank()) {
                val secondaryText = @Composable {
                    Text(
                        text = "$secondaryLabel: $secondaryValue",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (forceLtr) VetraForceLtr { secondaryText() } else secondaryText()
            }
        }
        if (onCopy != null) {
            IconButton(onClick = onCopy, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(
                    imageVector = VetraIcons.Copy,
                    contentDescription = copyContentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
        }
    }
}

@Composable
private fun PasskeyCredentialIdRow(
    credentialId: String,
    createdFormatted: String?,
    isScreenRecordingActive: Boolean,
    onCopy: () -> Unit,
) {
    val credentialIdLabel = stringResource(R.string.passkey_detail_credential_id_label)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = credentialIdLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(maskText = "••••••••••••")
            } else {
                VetraForceLtr {
                    SelectionContainer {
                        Text(
                            text = credentialId.ifBlank { stringResource(R.string.passkey_detail_empty_value) },
                            style = VetraSecretTypography.passwordMono,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            if (!createdFormatted.isNullOrBlank()) {
                Text(
                    text = "${stringResource(R.string.passkey_detail_created_label)}: $createdFormatted",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (credentialId.isNotBlank()) {
            IconButton(
                enabled = !isScreenRecordingActive,
                onClick = onCopy,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = VetraIcons.Copy,
                    contentDescription = stringResource(R.string.passkey_detail_copy_value, credentialIdLabel),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
        }
    }
}

private fun copyPasskeyValueToClipboard(context: Context, label: String, value: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, value).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
    }
    cm.setPrimaryClip(clip)
}
