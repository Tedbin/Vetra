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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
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
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.MonicaBankCardShape
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.MonicaItemCardShape
import dev.tedbin.vetra.core.designsystem.VETRA_ID1_CARD_ASPECT_RATIO
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraCardNetworkBadge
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
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.model.EntryDetail
import java.util.Locale

@Composable
internal fun WalletEmptyState(
    isExtensionSlot: Boolean,
    canCreate: Boolean,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VetraElevatedCardSurface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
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
 * Decorative layered cards behind a stacked wallet cover clipped to [MonicaBankCardShape] (`6%`),
 * with `scaleX = 1f - layer * 0.035f`, `translationY = (layer * 4).dp`, `TransformOrigin(0.5f, 1f)`,
 * and `shadow(2.dp, MonicaBankCardShape)`.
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
                    .shadow(2.dp, MonicaBankCardShape)
                    .clip(MonicaBankCardShape)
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
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = monicaFrostedCardBorder(),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = if (onToggleExpand != null) 6.dp else 10.dp, top = 5.dp, bottom = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.wallet_stack_card_count, cardCount), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            if (onToggleExpand != null) {
                Icon(VetraIcons.MoreVert, contentDescription = null, modifier = Modifier.size(16.dp))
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
        Box(modifier = Modifier.fillMaxWidth()) {
            WalletStackBackplates(layerCount = (cardCount - 1).coerceAtMost(3), modifier = Modifier.matchParentSize())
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
 * Monica `BankCardCard` / `CustomCardFaceCard` aligned wallet bank card:
 * - Default (`photoBytes == null`): crisp [MonicaItemCard] clipped to [MonicaBankCardShape] (`6%`),
 *   Title + Bank Name, trailing Favorite + MoreVert, masked number (`titleLarge` Bold `2.sp`),
 *   bottom `CardBrandIcon` + Expiry.
 * - Custom photo (`photoBytes != null`): ID-1 tactile artwork clipped to [MonicaBankCardShape].
 * - Floating [WalletStackControls] pill positioned at `Alignment.TopEnd` when stacked.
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
    val bankName = detail.plainFieldAny("CardBank", "Bank Name")
    val bankOrIssuer = bankName.ifBlank { detail.summary.title }
    val holder = detail.plainFieldAny("CardHolder", "Card Holder")
    val expiryText = detail.plainFieldAny("CardExpiry", "Card Expiry", "Expiry Date")
    val networkBrand = remember(explicitBrand, bankOrIssuer) { detectCardBrand(explicitBrand.ifBlank { bankOrIssuer }, "") }
    val networkSpec = remember(detail) { resolveWalletCardNetworkSpec(detail) }
    val displayNumber = if (isScreenRecordingActive) "•••• •••• •••• ••••" else extractMaskedLastFour(detail)
    val isStacked = stackBadgeCount != null && stackBadgeCount > 1

    Box(modifier = Modifier.fillMaxWidth()) {
        if (photoBytes != null && photoBytes.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(VETRA_ID1_CARD_ASPECT_RATIO)
                    .clip(MonicaBankCardShape),
            ) {
                VetraTactileCardSurface(
                    gradientColors = listOf(networkBrand.startColor, networkBrand.endColor),
                    cornerRadius = 14.dp,
                    contentPadding = 18.dp,
                    modifier = Modifier.combinedClickable(onClick = onOpenDetail, onLongClick = onImportPhotoClick, role = Role.Button),
                    backgroundContent = { CardPhotoBackgroundLayer(photoBytes = photoBytes, isScreenRecordingActive = isScreenRecordingActive) },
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
                            if (networkSpec != null) {
                                Surface(shape = RoundedCornerShape(8.dp), color = Color.White.copy(alpha = 0.94f)) {
                                    VetraCardNetworkBadge(spec = networkSpec, width = 44.dp, height = 26.dp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            VetraEmvChipVector(width = 38.dp, height = 28.dp)
                            VetraForceLtr {
                                Text(text = displayNumber, style = VetraSecretTypography.cardNumberMono, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = holder.ifBlank { detail.summary.title }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.92f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (expiryText.isNotBlank()) VetraForceLtr { Text(expiryText, style = VetraSecretTypography.otpInline, color = Color.White.copy(alpha = 0.86f)) }
                            }
                            if (showExpiryAlert) CardExpiryStatusBadge(expiryInfo = expiryInfo)
                        }
                    }
                }
            }
        } else {
            MonicaItemCard(
                shape = MonicaBankCardShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onOpenDetail, onLongClick = onImportPhotoClick, role = Role.Button),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = if (isStacked) 96.dp else 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = detail.summary.title.ifBlank { bankOrIssuer },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (bankName.isNotBlank() && !bankName.equals(detail.summary.title, ignoreCase = true)) {
                                Text(
                                    text = bankName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!isStacked) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(
                                    imageVector = if (detail.summary.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (detail.summary.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                if (onQuickCopyClick != null && !isScreenRecordingActive) {
                                    IconButton(onClick = onQuickCopyClick, modifier = Modifier.size(32.dp)) {
                                        Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), modifier = Modifier.size(18.dp))
                                    }
                                } else {
                                    Icon(VetraIcons.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }

                    VetraForceLtr {
                        Text(
                            text = displayNumber,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (networkSpec != null) {
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                VetraCardNetworkBadge(
                                    spec = networkSpec,
                                    width = 52.dp,
                                    height = 34.dp,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        } else {
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                Text(
                                    text = explicitBrand.ifBlank { networkBrand.displayName }.uppercase(Locale.ROOT),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (expiryText.isNotBlank()) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = stringResource(R.string.card_expiry),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    VetraForceLtr {
                                        Text(
                                            text = expiryText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                            if (showExpiryAlert) CardExpiryStatusBadge(expiryInfo = expiryInfo)
                        }
                    }
                }
            }
        }

        if (isStacked) {
            WalletStackControls(
                cardCount = stackBadgeCount!!,
                onToggleExpand = onToggleStack,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            )
        }
    }
}

