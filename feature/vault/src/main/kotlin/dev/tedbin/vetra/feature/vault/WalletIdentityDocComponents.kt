package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.MonicaItemCardShape
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.model.EntryDetail
import java.util.Locale

internal data class IdentityDocVisualStyle(
    val containerColor: Color,
    val contentColor: Color,
    val icon: ImageVector,
)

@Composable
internal fun resolveIdentityDocVisualStyle(docType: String): IdentityDocVisualStyle {
    val scheme = MaterialTheme.colorScheme
    val norm = docType.trim().lowercase(Locale.ROOT)
    return when {
        "passport" in norm || "护照" in norm -> IdentityDocVisualStyle(
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer,
            icon = VetraExtraIcons.Globe,
        )
        "driver" in norm || "license" in norm || "licence" in norm || "驾" in norm -> IdentityDocVisualStyle(
            containerColor = scheme.tertiaryContainer,
            contentColor = scheme.onTertiaryContainer,
            icon = VetraActionIcons.CreditCard,
        )
        "id" in norm || "national" in norm || "identity" in norm || "身份" in norm -> IdentityDocVisualStyle(
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            icon = VetraActionIcons.Badge,
        )
        else -> IdentityDocVisualStyle(
            containerColor = scheme.surfaceVariant,
            contentColor = scheme.onSurfaceVariant,
            icon = VetraActionIcons.Description,
        )
    }
}

@Composable
internal fun IdentityDocHeaderCard(
    detail: EntryDetail,
    docType: String,
    fullName: String,
    revealedDocNum: String?,
    isScreenRecordingActive: Boolean,
    expiryInfo: CardExpiryInfo?,
    showExpiryAlert: Boolean,
    onToggleRevealField: (String) -> Unit,
    onQuickCopyProtected: (String) -> Unit,
    onCopyPlain: (label: String, value: String) -> Unit,
) {
    val docStyle = resolveIdentityDocVisualStyle(docType)
    val docNumLabel = stringResource(R.string.id_doc_number)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = docStyle.containerColor,
        contentColor = docStyle.contentColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(VetraSpacing.HeroCardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = docStyle.icon,
                        contentDescription = null,
                        tint = docStyle.contentColor,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = docType,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = docStyle.contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showExpiryAlert && expiryInfo != null) {
                    CardExpiryStatusBadge(expiryInfo = expiryInfo)
                }
            }
            if (fullName.isNotBlank()) {
                val fullNameLabel = stringResource(R.string.id_full_name)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = fullName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = docStyle.contentColor,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { onCopyPlain(fullNameLabel, fullName) },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = VetraIcons.Copy,
                            contentDescription = stringResource(R.string.wallet_copy_field_desc, fullNameLabel),
                            tint = docStyle.contentColor,
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isScreenRecordingActive) {
                    VetraMaskedSecretBox(
                        accessibilityDescription = stringResource(R.string.wallet_doc_number_hidden),
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = docNumLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = docStyle.contentColor.copy(alpha = 0.78f),
                        )
                        VetraForceLtr {
                            Text(
                                text = revealedDocNum ?: extractMaskedDocLastFour(detail),
                                style = VetraSecretTypography.passwordMono,
                                color = docStyle.contentColor,
                            )
                        }
                    }
                }
                if (detail.hasProtectedField("DocNumber")) {
                    if (!isScreenRecordingActive) {
                        IconButton(
                            onClick = { onToggleRevealField("DocNumber") },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = if (revealedDocNum != null) VetraIcons.VisibilityOff else VetraIcons.VisibilityOn,
                                contentDescription = stringResource(R.string.wallet_reveal_field_desc, docNumLabel),
                                tint = docStyle.contentColor,
                                modifier = Modifier.size(VetraIconSize.Action),
                            )
                        }
                    }
                    IconButton(
                        onClick = { onQuickCopyProtected("DocNumber") },
                        enabled = !isScreenRecordingActive,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = VetraIcons.Copy,
                            contentDescription = stringResource(R.string.wallet_copy_field_desc, docNumLabel),
                            tint = docStyle.contentColor,
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun IdentityDocSemanticDetailsSection(
    issueDate: String,
    expiryDate: String,
    authority: String,
    country: String,
    nationality: String,
    birthDate: String,
    onCopyPlain: (label: String, value: String) -> Unit,
) {
    val hasAny = issueDate.isNotBlank() || expiryDate.isNotBlank() || authority.isNotBlank() ||
        country.isNotBlank() || nationality.isNotBlank() || birthDate.isNotBlank()
    if (!hasAny) return

    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    WalletDetailSectionCard(
        icon = VetraActionIcons.Description,
        title = stringResource(R.string.wallet_doc_section_details),
    ) {
        var needsDivider = false
        if (issueDate.isNotBlank() || expiryDate.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (issueDate.isNotBlank()) {
                    val issueLabel = stringResource(R.string.id_issue_date)
                    WalletCopyableAttributeRow(
                        label = issueLabel,
                        value = issueDate,
                        isMonospace = true,
                        onCopy = { onCopyPlain(issueLabel, issueDate) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (expiryDate.isNotBlank()) {
                    val expiryLabel = stringResource(R.string.id_expiry_date)
                    WalletCopyableAttributeRow(
                        label = expiryLabel,
                        value = expiryDate,
                        isMonospace = true,
                        onCopy = { onCopyPlain(expiryLabel, expiryDate) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            needsDivider = true
        }
        val rows = listOfNotNull(
            authority.takeIf { it.isNotBlank() }?.let { Triple(stringResource(R.string.id_authority), it, false) },
            country.takeIf { it.isNotBlank() }?.let { Triple(stringResource(R.string.id_country), it, false) },
            nationality.takeIf { it.isNotBlank() }?.let { Triple(stringResource(R.string.wallet_doc_nationality), it, false) },
            birthDate.takeIf { it.isNotBlank() }?.let { Triple(stringResource(R.string.id_birth_date), it, true) },
        )
        rows.forEach { (label, value, mono) ->
            if (needsDivider) HorizontalDivider(color = dividerColor)
            WalletCopyableAttributeRow(
                label = label,
                value = value,
                isMonospace = mono,
                onCopy = { onCopyPlain(label, value) },
            )
            needsDivider = true
        }
    }
}

@Composable
internal fun WalletIdentityStackCard(
    cover: EntryDetail,
    count: Int,
    isScreenRecordingActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        WalletStackBackplates(layerCount = (count - 1).coerceAtMost(3), modifier = Modifier.matchParentSize())
        Box(modifier = Modifier.fillMaxWidth()) {
            WalletIdentityDocCard(
                detail = cover,
                index = 0,
                count = 1,
                isScreenRecordingActive = isScreenRecordingActive,
                onClick = onClick,
            )
            WalletStackControls(
                cardCount = count,
                onToggleExpand = onClick,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            )
        }
    }
}

@Composable
internal fun WalletIdentityDocCard(
    detail: EntryDetail,
    @Suppress("UNUSED_PARAMETER") index: Int,
    @Suppress("UNUSED_PARAMETER") count: Int,
    isScreenRecordingActive: Boolean,
    onClick: () -> Unit,
) {
    val docType = detail.plainField("DocType").ifBlank { detail.summary.title }
    val holder = detail.plainField("DocFullName")
    val country = detail.plainField("DocIssuingCountry")
    val validUntil = detail.plainFieldAny("DocExpiryDate", "Expiry Date")
    val expiryInfo = remember(detail) { parseCardOrDocExpiry(detail) }
    val showExpiryAlert = expiryInfo != null && expiryInfo.status != WalletExpiryStatus.VALID
    val docStyle = resolveIdentityDocVisualStyle(docType)

    MonicaItemCard(shape = MonicaItemCardShape, onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(docType, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (country.isNotBlank()) {
                        Text(country, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(docStyle.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Icon(
                        imageVector = if (detail.summary.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = null,
                        tint = if (detail.summary.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Icon(VetraIcons.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.id_doc_number),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isScreenRecordingActive) {
                    VetraMaskedSecretBox(accessibilityDescription = stringResource(R.string.wallet_doc_number_hidden))
                } else {
                    VetraForceLtr {
                        Text(
                            text = extractMaskedDocLastFour(detail),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                if (holder.isNotBlank()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.card_holder), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(holder, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (validUntil.isNotBlank() || showExpiryAlert) {
                    Column(horizontalAlignment = Alignment.End) {
                        if (validUntil.isNotBlank()) {
                            Text(stringResource(R.string.card_expiry), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(validUntil, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (showExpiryAlert) CardExpiryStatusBadge(expiryInfo = expiryInfo)
                    }
                }
            }
        }
    }
}
