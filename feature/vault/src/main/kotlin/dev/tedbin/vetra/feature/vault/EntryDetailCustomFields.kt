package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraGroupedFieldRow
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail

@Immutable
internal data class PartitionedDetailCustomFields(
    val regularFields: List<CustomFieldMeta>,
    val technicalFields: List<CustomFieldMeta>,
)

internal fun isTechnicalCustomFieldKey(
    key: String,
    hasParsedTotp: Boolean,
): Boolean {
    if (key.equals("MonicaLocalId", ignoreCase = true)) return true
    if (!hasParsedTotp) return false
    return key.equals("otp", ignoreCase = true) ||
        key.startsWith("TimeOtp-", ignoreCase = true) ||
        key.startsWith("TOTP ", ignoreCase = true)
}

/**
 * Filters custom fields for detail display using the entry-kind-specific reserved key set
 * (never hiding BankCard/IdentityDoc keys on Login entries), plus `VETRA_BLOCK_ORDER`,
 * underlying Passkey fields (rendered in [EntryDetailPasskeyInfoCard]), and special blocks.
 */
internal fun filterVisibleDetailCustomFields(
    detail: EntryDetail,
    excludedKeys: Set<String> = emptySet(),
): List<CustomFieldMeta> {
    val reservedKeys = reservedCustomFieldKeysFor(detail.summary.kind)
    return detail.customFields.filter { field ->
        field.key != BLOCK_ORDER_FIELD_KEY &&
            field.key !in reservedKeys &&
            field.key !in excludedKeys &&
            !isPasskeyUnderlyingFieldKey(field.key) &&
            (field.isProtected || !field.plainValue.isNullOrBlank())
    }
}

internal fun partitionDetailCustomFields(
    detail: EntryDetail,
    excludedKeys: Set<String> = emptySet(),
    hasParsedTotp: Boolean = detail.summary.hasTotp,
): PartitionedDetailCustomFields {
    val visible = filterVisibleDetailCustomFields(detail, excludedKeys)
    val (technical, regular) = visible.partition { isTechnicalCustomFieldKey(it.key, hasParsedTotp) }
    return PartitionedDetailCustomFields(
        regularFields = regular,
        technicalFields = technical,
    )
}

@Composable
internal fun EntryDetailCustomFieldsCard(
    detail: EntryDetail,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    hasParsedTotp: Boolean = detail.summary.hasTotp,
    excludedKeys: Set<String> = emptySet(),
    onEvent: (EntryDetailEvent) -> Unit,
    onCopyWithFeedback: (label: String, secret: String) -> Unit,
) {
    val passkeyInfo = remember(detail) { extractPasskeyDetailInfo(detail) }
    if (passkeyInfo != null) {
        EntryDetailPasskeyInfoCard(
            entryUuid = detail.summary.uuid,
            info = passkeyInfo,
            revealedProtectedFields = revealedProtectedFields,
            isScreenRecordingActive = isScreenRecordingActive,
            onToggleRevealProtectedField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
            onQuickCopyProtectedField = { key ->
                onEvent(EntryDetailEvent.QuickCopyProtectedField(key, onCopyWithFeedback))
            },
            onCopyWithFeedback = onCopyWithFeedback,
        )
    }

    val partitioned = remember(detail, excludedKeys, hasParsedTotp) {
        partitionDetailCustomFields(detail, excludedKeys, hasParsedTotp)
    }
    if (partitioned.regularFields.isEmpty() && partitioned.technicalFields.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (partitioned.regularFields.isNotEmpty()) {
            var expanded by remember(detail.summary.uuid) { mutableStateOf(true) }
            VetraConnectedCardGroup(
                title = "${stringResource(R.string.detail_section_custom_fields)} (${partitioned.regularFields.size})",
                headerTrailing = {
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = if (expanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                            contentDescription = stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            ) {
                if (expanded) {
                    CustomFieldRowsCard(
                        fields = partitioned.regularFields,
                        revealedProtectedFields = revealedProtectedFields,
                        isScreenRecordingActive = isScreenRecordingActive,
                        onEvent = onEvent,
                        onCopyWithFeedback = onCopyWithFeedback,
                    )
                }
            }
        }

        if (partitioned.technicalFields.isNotEmpty()) {
            var techExpanded by remember(detail.summary.uuid) { mutableStateOf(false) }
            VetraConnectedCardGroup(
                title = stringResource(R.string.detail_technical_fields_header, partitioned.technicalFields.size),
                headerTrailing = {
                    IconButton(
                        onClick = { techExpanded = !techExpanded },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = if (techExpanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                            contentDescription = stringResource(if (techExpanded) R.string.detail_collapse else R.string.detail_expand),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            ) {
                if (techExpanded) {
                    CustomFieldRowsCard(
                        fields = partitioned.technicalFields,
                        revealedProtectedFields = revealedProtectedFields,
                        isScreenRecordingActive = isScreenRecordingActive,
                        onEvent = onEvent,
                        onCopyWithFeedback = onCopyWithFeedback,
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomFieldRowsCard(
    fields: List<CustomFieldMeta>,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    onEvent: (EntryDetailEvent) -> Unit,
    onCopyWithFeedback: (label: String, secret: String) -> Unit,
) {
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        fields.forEachIndexed { index, field ->
            val showDivider = index < fields.lastIndex
            if (field.isProtected) {
                val revealed = if (isScreenRecordingActive) null else revealedProtectedFields[field.key]
                val copyAction = {
                    if (revealed != null) {
                        onCopyWithFeedback(field.key, revealed)
                    } else {
                        onEvent(EntryDetailEvent.QuickCopyProtectedField(field.key, onCopyWithFeedback))
                    }
                }
                VetraGroupedFieldRow(
                    label = "${field.key} · ${stringResource(R.string.detail_protected_badge)}",
                    value = "",
                    leadingIcon = VetraIcons.Key,
                    showBottomDivider = showDivider,
                    onRowClick = copyAction,
                    valueContent = {
                        when {
                            isScreenRecordingActive -> VetraMaskedSecretBox(maskText = "••••••••••••")
                            revealed != null -> VetraForceLtr {
                                SelectionContainer {
                                    Text(text = revealed, style = VetraSecretTypography.passwordMono)
                                }
                            }
                            else -> VetraForceLtr {
                                Text(text = "••••••••••••", style = VetraSecretTypography.passwordMono)
                            }
                        }
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = !isScreenRecordingActive,
                                onClick = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(field.key)) },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = if (revealed != null) VetraActionIcons.VisibilityOff else VetraActionIcons.Visibility,
                                    contentDescription = stringResource(if (revealed == null) R.string.detail_reveal else R.string.detail_hide),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = copyAction,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.Copy,
                                    contentDescription = stringResource(R.string.detail_copy_field, field.key),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                )
            } else {
                val plain = field.plainValue.orEmpty()
                VetraGroupedFieldRow(
                    label = field.key,
                    value = plain,
                    leadingIcon = VetraActionIcons.Badge,
                    showBottomDivider = showDivider,
                    onRowClick = { onCopyWithFeedback(field.key, plain) },
                    trailingActionIcon = VetraIcons.Copy,
                    trailingActionContentDescription = stringResource(R.string.detail_copy_field, field.key),
                    onTrailingActionClick = { onCopyWithFeedback(field.key, plain) },
                )
            }
        }
    }
}
