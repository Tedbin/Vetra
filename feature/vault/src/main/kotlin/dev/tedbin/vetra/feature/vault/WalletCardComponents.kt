package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VETRA_ID1_CARD_ASPECT_RATIO
import dev.tedbin.vetra.core.designsystem.VetraCardNetworkBadge
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraElevatedCardSurface
import dev.tedbin.vetra.core.designsystem.VetraEmvChipVector
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraTactileCardSurface
import dev.tedbin.vetra.core.model.EntryDetail
import java.util.Locale

private val MonicaCardCornerRadius = 20.dp
private val MonicaCardShape = RoundedCornerShape(MonicaCardCornerRadius)

@Composable
internal fun WalletEmptyState(
    isExtensionSlot: Boolean,
    canCreate: Boolean,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VetraElevatedCardSurface(
        modifier = modifier,
        shape = MonicaCardShape,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VetraEmptyIllustration(kind = VetraEmptyIllustrationKind.EMPTY_WALLET, size = 88.dp)
            Text(stringResource(R.string.wallet_empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                text = stringResource(if (isExtensionSlot) R.string.wallet_extension_slot_hint else R.string.wallet_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (canCreate) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onCreate, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.edit_new_entry))
                }
            }
        }
    }
}

/**
 * Monica `WalletStackBackplates` port:
 * Decorative layered cards behind a stacked wallet cover with `scaleX = 1f - layer * 0.035f`,
 * `translationY = (layer * 4).dp`, `TransformOrigin(0.5f, 1f)`, and color-lerped toward `outlineVariant`.
 */
@Composable
internal fun WalletStackBackplates(
    layerCount: Int,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    val edge = MaterialTheme.colorScheme.outlineVariant
    Box(modifier = modifier) {
        for (layer in layerCount.coerceIn(0, 3) downTo 1) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1f - layer * 0.035f
                        translationY = (layer * 4).dp.toPx()
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .clip(MonicaCardShape)
                    .background(lerp(color, edge, layer * 0.14f)),
            )
        }
    }
}

@Composable
internal fun WalletStackControls(
    cardCount: Int,
    onToggleExpand: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = { onToggleExpand?.invoke() },
        enabled = onToggleExpand != null,
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = if (onToggleExpand != null) 4.dp else 10.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(VetraIconSize.InlineStatus))
            Text(cardCount.toString(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            if (onToggleExpand != null) {
                Icon(VetraIcons.MoreVert, contentDescription = null, modifier = Modifier.size(VetraIconSize.InlineStatus))
            }
        }
    }
}

@Composable
internal fun WalletStackCard(
    cover: EntryDetail,
    cardCount: Int,
    photoBytes: ByteArray?,
    isScreenRecordingActive: Boolean,
    onOpenDetail: () -> Unit,
    onToggleExpand: () -> Unit,
    onImportPhotoClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(VETRA_ID1_CARD_ASPECT_RATIO)) {
            WalletStackBackplates(layerCount = (cardCount - 1).coerceAtMost(3), modifier = Modifier.fillMaxSize())
            WalletHeroCardFace(
                detail = cover,
                photoBytes = photoBytes,
                isScreenRecordingActive = isScreenRecordingActive,
                onOpenDetail = onOpenDetail,
                onImportPhotoClick = onImportPhotoClick,
                stackBadgeCount = cardCount,
                onToggleStack = onToggleExpand,
            )
        }
    }
}

/**
 * Monica `BankCardFaceArtwork`-aligned physical-ratio wallet card face:
 * - `RoundedCornerShape(20.dp)` crisp gradient or photo card (scrim applied ONLY for photos).
 * - Tap card to open details; long-press (when editable) to import card photo; zero bulky button chrome.
 * - Suppresses default `• Valid` noise badge (status pill shown ONLY when expiring soon or expired).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WalletHeroCardFace(
    detail: EntryDetail,
    photoBytes: ByteArray?,
    isScreenRecordingActive: Boolean,
    onOpenDetail: () -> Unit,
    onImportPhotoClick: (() -> Unit)?,
    onQuickCopyClick: (() -> Unit)? = null,
    stackBadgeCount: Int? = null,
    onToggleStack: (() -> Unit)? = null,
) {
    val expiryInfo = remember(detail) { parseCardOrDocExpiry(detail) }
    val showExpiryAlert = expiryInfo != null && expiryInfo.status != WalletExpiryStatus.VALID
    val explicitBrand = detail.plainFieldAny("CardBrand", "Brand")
    val bankOrIssuer = detail.plainFieldAny("CardBank", "Bank Name").ifBlank { detail.summary.title }
    val holder = detail.plainFieldAny("CardHolder", "Card Holder")
    val expiryText = detail.plainFieldAny("CardExpiry", "Card Expiry", "Expiry Date")
    val networkBrand = remember(explicitBrand, bankOrIssuer) { detectCardBrand(explicitBrand.ifBlank { bankOrIssuer }, "") }
    val networkSpec = remember(detail) { resolveWalletCardNetworkSpec(detail) }
    val displayNumber = if (isScreenRecordingActive) "•••• •••• •••• ••••" else extractMaskedLastFour(detail)

    VetraTactileCardSurface(
        gradientColors = listOf(networkBrand.startColor, networkBrand.endColor),
        cornerRadius = MonicaCardCornerRadius,
        contentPadding = 18.dp,
        modifier = Modifier.combinedClickable(onClick = onOpenDetail, onLongClick = onImportPhotoClick, role = Role.Button),
        backgroundContent = if (photoBytes != null && photoBytes.isNotEmpty()) {
            { CardPhotoBackgroundLayer(photoBytes = photoBytes, isScreenRecordingActive = isScreenRecordingActive) }
        } else {
            null
        },
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bankOrIssuer,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (stackBadgeCount != null && stackBadgeCount > 1) {
                        WalletStackControls(cardCount = stackBadgeCount, onToggleExpand = onToggleStack)
                    }
                    if (networkSpec != null) {
                        Surface(shape = RoundedCornerShape(8.dp), color = Color.White.copy(alpha = 0.94f)) {
                            VetraCardNetworkBadge(
                                spec = networkSpec,
                                width = 44.dp,
                                height = 26.dp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    } else {
                        Surface(shape = RoundedCornerShape(8.dp), color = Color.White.copy(alpha = 0.18f)) {
                            Text(
                                text = explicitBrand.ifBlank { networkBrand.displayName }.uppercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VetraEmvChipVector(width = 38.dp, height = 28.dp)
                VetraForceLtr {
                    Text(
                        text = displayNumber,
                        style = VetraSecretTypography.cardNumberMono,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (onQuickCopyClick != null && !isScreenRecordingActive) {
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = onQuickCopyClick, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = VetraIcons.Copy,
                            contentDescription = stringResource(R.string.detail_copy),
                            tint = Color.White,
                            modifier = Modifier.size(VetraIconSize.InlineStatus),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = holder.ifBlank { detail.summary.title },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (expiryText.isNotBlank()) {
                        VetraForceLtr {
                            Text(expiryText, style = VetraSecretTypography.otpInline, color = Color.White.copy(alpha = 0.86f))
                        }
                    }
                }
                if (showExpiryAlert) CardExpiryStatusBadge(expiryInfo = expiryInfo)
            }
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
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            )
        }
    }
}

@Composable
internal fun WalletIdentityDocCard(
    detail: EntryDetail,
    index: Int,
    count: Int,
    isScreenRecordingActive: Boolean,
    onClick: () -> Unit,
) {
    val docType = detail.plainField("DocType").ifBlank { detail.summary.title }
    val holder = detail.plainField("DocFullName")
    val country = detail.plainField("DocIssuingCountry")
    val expiryInfo = remember(detail) { parseCardOrDocExpiry(detail) }
    val showExpiryAlert = expiryInfo != null && expiryInfo.status != WalletExpiryStatus.VALID
    val subtitle = listOf(holder, country).filter { it.isNotBlank() }.joinToString(" · ")

    VetraConnectedCard(index = index, count = count, onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(docType, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (showExpiryAlert) CardExpiryStatusBadge(expiryInfo = expiryInfo)
            }
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(accessibilityDescription = stringResource(R.string.wallet_doc_number_hidden))
            } else {
                VetraForceLtr {
                    Text(
                        text = extractMaskedDocLastFour(detail),
                        style = VetraSecretTypography.otpInline,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
