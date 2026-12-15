package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraGroupedSection
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography

@Composable
internal fun EntryDetailSpecialBlocksSection(
    blocks: List<SpecialReadonlyBlock>,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    onToggleRevealProtectedField: (String) -> Unit,
    onQuickCopyProtectedField: (String) -> Unit,
    onCopyPlain: (label: String, value: String) -> Unit,
    onShowQr: (DetailQrPayload) -> Unit,
) {
    if (blocks.isEmpty()) return
    var localRevealedKeys by remember(blocks) { mutableStateOf<Set<String>>(emptySet()) }

    blocks.forEach { block ->
        val headerTitle = when (block.kind) {
            SpecialReadonlyKind.WIFI -> stringResource(R.string.detail_special_wifi)
            SpecialReadonlyKind.SSH -> stringResource(R.string.detail_special_ssh)
            SpecialReadonlyKind.GPG -> stringResource(R.string.detail_special_gpg)
            SpecialReadonlyKind.AI_KEY -> stringResource(R.string.detail_special_ai_key)
            SpecialReadonlyKind.BARCODE -> stringResource(R.string.detail_special_barcode)
            SpecialReadonlyKind.STRUCTURED_JSON -> "${stringResource(R.string.detail_special_structured_json)} · ${block.sourceKey}"
        }
        val preferredFormat = if (block.kind == SpecialReadonlyKind.BARCODE) {
            DetailCodeFormat.Code128
        } else {
            DetailCodeFormat.QrCode
        }
        VetraConnectedCardGroup(
            title = headerTitle,
            headerTrailing = {
                Text(
                    text = stringResource(R.string.detail_special_readonly_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        ) {
            VetraGroupedSection {
                block.fields.forEachIndexed { index, field ->
                    val protectedKey = field.protectedVaultKey
                    val localKey = "${block.sourceKey}::${field.label}"
                    val isRevealed = when {
                        isScreenRecordingActive -> false
                        protectedKey != null -> revealedProtectedFields.containsKey(protectedKey)
                        field.isSensitive -> localKey in localRevealedKeys
                        else -> true
                    }
                    val displayValue = when {
                        !isRevealed -> "••••••••••••"
                        protectedKey != null -> revealedProtectedFields[protectedKey].orEmpty()
                        else -> field.value.orEmpty()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = field.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            when {
                                field.isSensitive && isScreenRecordingActive -> {
                                    VetraMaskedSecretBox(maskText = "••••••••••••")
                                }
                                field.isSensitive -> {
                                    VetraForceLtr {
                                        if (isRevealed) {
                                            SelectionContainer {
                                                Text(text = displayValue, style = VetraSecretTypography.passwordMono)
                                            }
                                        } else {
                                            Text(text = displayValue, style = VetraSecretTypography.passwordMono)
                                        }
                                    }
                                }
                                else -> {
                                    SelectionContainer {
                                        Text(text = displayValue, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        if (field.isSensitive) {
                            IconButton(
                                enabled = !isScreenRecordingActive,
                                onClick = {
                                    if (protectedKey != null) {
                                        onToggleRevealProtectedField(protectedKey)
                                    } else {
                                        localRevealedKeys = if (localKey in localRevealedKeys) {
                                            localRevealedKeys - localKey
                                        } else {
                                            localRevealedKeys + localKey
                                        }
                                    }
                                },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = if (isRevealed) VetraIcons.VisibilityOff else VetraIcons.VisibilityOn,
                                    contentDescription = stringResource(if (isRevealed) R.string.detail_hide else R.string.detail_reveal),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (block.kind == SpecialReadonlyKind.BARCODE && !isScreenRecordingActive && isRevealed && displayValue.isNotBlank()) {
                            IconButton(
                                onClick = { onShowQr(DetailQrPayload(field.label, displayValue, preferredFormat)) },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    VetraIcons.QrCode,
                                    contentDescription = stringResource(R.string.detail_show_qr),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (protectedKey != null) {
                                    onQuickCopyProtectedField(protectedKey)
                                } else if (!field.value.isNullOrBlank()) {
                                    onCopyPlain(field.label, field.value)
                                }
                            },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                VetraIcons.Copy,
                                contentDescription = stringResource(R.string.detail_copy_field, field.label),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (index < block.fields.lastIndex) {
                        VetraHairlineDivider(startIndent = 16.dp)
                    }
                }
            }
        }
    }
}
