package dev.tedbin.vetra.feature.vault

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors

private val WALLET_SECTION_CARD_SHAPE = RoundedCornerShape(24.dp)

@Composable
internal fun WalletDetailSectionCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    trailingHeader: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = WALLET_SECTION_CARD_SHAPE,
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                trailingHeader?.invoke()
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BankCardFaceModeBar(
    activeMode: CardFaceDisplayMode,
    onModeChange: (CardFaceDisplayMode) -> Unit,
    onCustomizeCardFace: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CardFaceDisplayMode.entries.forEach { mode ->
                val labelRes = when (mode) {
                    CardFaceDisplayMode.ALL -> R.string.wallet_face_mode_all
                    CardFaceDisplayMode.CARD_NUMBER_ONLY -> R.string.wallet_face_mode_number_only
                    CardFaceDisplayMode.HIDDEN -> R.string.wallet_face_mode_hidden
                }
                FilterChip(
                    selected = activeMode == mode,
                    onClick = { onModeChange(mode) },
                    label = { Text(stringResource(labelRes)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        if (onCustomizeCardFace != null) {
            val customizeDesc = stringResource(R.string.wallet_customize_card_face_desc)
            FilledTonalButton(
                onClick = onCustomizeCardFace,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = customizeDesc },
            ) {
                Icon(
                    imageVector = VetraIcons.Palette,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.wallet_customize_card_face),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun WalletCopyableAttributeRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    isProtected: Boolean = false,
    isMonospace: Boolean = false,
    isScreenRecordingActive: Boolean = false,
    canReveal: Boolean = false,
    isRevealed: Boolean = true,
    onToggleReveal: (() -> Unit)? = null,
) {
    val copyDesc = stringResource(R.string.wallet_copy_field_desc, label)
    val revealDesc = stringResource(R.string.wallet_reveal_field_desc, label)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = !isScreenRecordingActive || !isProtected, role = Role.Button, onClick = onCopy)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isProtected && isScreenRecordingActive) {
            VetraMaskedSecretBox(label = label, modifier = Modifier.weight(1f))
        } else {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isMonospace) {
                    VetraForceLtr {
                        Text(
                            text = value,
                            style = VetraSecretTypography.passwordMono,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (canReveal && onToggleReveal != null) {
            IconButton(
                onClick = onToggleReveal,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = if (isRevealed) VetraIcons.VisibilityOff else VetraIcons.VisibilityOn,
                    contentDescription = revealDesc,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
        }
        IconButton(
            onClick = onCopy,
            enabled = !isScreenRecordingActive || !isProtected,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(
                imageVector = VetraIcons.Copy,
                contentDescription = copyDesc,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(VetraIconSize.Action),
            )
        }
    }
}

@Composable
internal fun BankCardSemanticDetailsSection(
    hasNumber: Boolean,
    displayNumber: String,
    isNumberRevealed: Boolean,
    expiry: String,
    hasCvv: Boolean,
    revealedCvv: String?,
    hasPin: Boolean,
    revealedPin: String?,
    holder: String,
    bank: String,
    cardType: String,
    billing: String,
    isScreenRecordingActive: Boolean,
    onToggleRevealField: (String) -> Unit,
    onQuickCopyProtected: (String) -> Unit,
    onCopyPlain: (label: String, value: String) -> Unit,
) {
    val hasCardDetails = hasNumber || expiry.isNotBlank() || hasCvv || hasPin ||
        holder.isNotBlank() || bank.isNotBlank() || cardType.isNotBlank()
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    if (hasCardDetails) {
        WalletDetailSectionCard(
            icon = VetraActionIcons.CreditCard,
            title = stringResource(R.string.wallet_section_card_details),
        ) {
            var needsDivider = false
            if (hasNumber) {
                WalletCopyableAttributeRow(
                    label = stringResource(R.string.card_number),
                    value = displayNumber,
                    isProtected = true,
                    isMonospace = true,
                    isScreenRecordingActive = isScreenRecordingActive,
                    canReveal = !isScreenRecordingActive,
                    isRevealed = isNumberRevealed,
                    onToggleReveal = { onToggleRevealField("CardNumber") },
                    onCopy = { onQuickCopyProtected("CardNumber") },
                )
                needsDivider = true
            }
            if (expiry.isNotBlank() || hasCvv) {
                if (needsDivider) HorizontalDivider(color = dividerColor)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (expiry.isNotBlank()) {
                        val expiryLabel = stringResource(R.string.card_expiry)
                        WalletCopyableAttributeRow(
                            label = expiryLabel,
                            value = expiry,
                            isMonospace = true,
                            onCopy = { onCopyPlain(expiryLabel, expiry) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (hasCvv) {
                        WalletCopyableAttributeRow(
                            label = stringResource(R.string.card_cvv),
                            value = revealedCvv ?: "•••",
                            isProtected = true,
                            isMonospace = true,
                            isScreenRecordingActive = isScreenRecordingActive,
                            canReveal = !isScreenRecordingActive,
                            isRevealed = revealedCvv != null,
                            onToggleReveal = { onToggleRevealField("CardCvv") },
                            onCopy = { onQuickCopyProtected("CardCvv") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                needsDivider = true
            }
            if (hasPin) {
                if (needsDivider) HorizontalDivider(color = dividerColor)
                WalletCopyableAttributeRow(
                    label = stringResource(R.string.card_pin),
                    value = revealedPin ?: "••••",
                    isProtected = true,
                    isMonospace = true,
                    isScreenRecordingActive = isScreenRecordingActive,
                    canReveal = !isScreenRecordingActive,
                    isRevealed = revealedPin != null,
                    onToggleReveal = { onToggleRevealField("CardPin") },
                    onCopy = { onQuickCopyProtected("CardPin") },
                )
                needsDivider = true
            }
            if (holder.isNotBlank()) {
                if (needsDivider) HorizontalDivider(color = dividerColor)
                val holderLabel = stringResource(R.string.card_holder)
                WalletCopyableAttributeRow(
                    label = holderLabel,
                    value = holder,
                    onCopy = { onCopyPlain(holderLabel, holder) },
                )
                needsDivider = true
            }
            if (bank.isNotBlank()) {
                if (needsDivider) HorizontalDivider(color = dividerColor)
                val bankLabel = stringResource(R.string.card_bank)
                WalletCopyableAttributeRow(
                    label = bankLabel,
                    value = bank,
                    onCopy = { onCopyPlain(bankLabel, bank) },
                )
                needsDivider = true
            }
            if (cardType.isNotBlank()) {
                if (needsDivider) HorizontalDivider(color = dividerColor)
                val typeLabel = stringResource(R.string.wallet_card_type_label)
                WalletCopyableAttributeRow(
                    label = typeLabel,
                    value = cardType,
                    onCopy = { onCopyPlain(typeLabel, cardType) },
                )
            }
        }
    }

    if (billing.isNotBlank()) {
        val formattedBilling = formatStructuredBillingAddress(billing)
        val billingLabel = stringResource(R.string.wallet_section_billing_address)
        WalletDetailSectionCard(
            icon = VetraActionIcons.Description,
            title = billingLabel,
        ) {
            WalletCopyableAttributeRow(
                label = billingLabel,
                value = formattedBilling,
                onCopy = { onCopyPlain(billingLabel, formattedBilling) },
            )
        }
    }
}

internal fun formatStructuredBillingAddress(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.contains('\n')) return trimmed
    val parts = trimmed.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    return if (parts.size >= 3) parts.joinToString("\n") else trimmed
}

internal fun copySensitiveFallbackToClipboard(context: Context, label: String, value: String) {
    if (value.isBlank()) return
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText(label, value)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    manager.setPrimaryClip(clip)
}
