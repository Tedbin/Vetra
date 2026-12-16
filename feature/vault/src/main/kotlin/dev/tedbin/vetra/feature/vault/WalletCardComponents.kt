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
import androidx.compose.foundation.layout.sizeIn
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
import dev.tedbin.vetra.core.designsystem.VETRA_ID1_CARD_ASPECT_RATIO
import dev.tedbin.vetra.core.designsystem.VetraCardNetworkBadge
import dev.tedbin.vetra.core.designsystem.VetraElevatedCardSurface
import dev.tedbin.vetra.core.designsystem.VetraEmvChipVector
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraTactileCardSurface
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.model.EntryDetail
import java.util.Locale

private val WalletBankCardShape = RoundedCornerShape(20.dp)

@Composable
internal fun WalletEmptyState(
    isExtensionSlot: Boolean,
    canCreate: Boolean,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VetraElevatedCardSurface(
        modifier = modifier,
        shape = WalletBankCardShape,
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
 * Decorative layered cards behind a stacked wallet cover clipped to [WalletBankCardShape] (`20.dp`).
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
                    .shadow(2.dp, WalletBankCardShape)
                    .clip(WalletBankCardShape)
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
 * Monica `BankCardCard` aligned wallet bank card:
 * - Default (`photoBytes == null`): rich `primaryContainer` surface (`20.dp` corners),
 *   high-contrast `onPrimaryContainer` typography, card title + bank/issuer subtitle top-left,
 *   `MoreVert` overflow top-right, large spaced masked number, crisp white rounded network badge
 *   bottom-left, and `Expires` + `MM/YY` bottom-right.
 * - Custom photo (`photoBytes != null`): ID-1 tactile artwork clipped to `20.dp` corners,
 *   respecting `vetra_card_face_mode` (`ALL` / `CARD_NUMBER_ONLY` / `HIDDEN`).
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
    val scheme = MaterialTheme.colorScheme
    val expiryInfo = remember(detail) { parseCardOrDocExpiry(detail) }
    val showExpiryAlert = expiryInfo != null && expiryInfo.status != WalletExpiryStatus.VALID
    val explicitBrand = detail.plainFieldAny("CardBrand", "Brand")
    val bankName = detail.plainFieldAny("CardBank", "Bank Name")
    val bankOrIssuer = bankName.ifBlank { detail.summary.title }
    val holder = detail.plainFieldAny("CardHolder", "Card Holder")
    val expiryText = detail.plainFieldAny("CardExpiry", "Card Expiry", "Expiry Date")
    val faceMode = remember(detail.customFields) {
        CardFaceDisplayMode.fromRaw(detail.plainField(CARD_FACE_MODE_FIELD))
    }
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
                    .clip(WalletBankCardShape),
            ) {
                VetraTactileCardSurface(
                    gradientColors = listOf(networkBrand.startColor, networkBrand.endColor),
                    cornerRadius = 20.dp,
                    contentPadding = 18.dp,
                    modifier = Modifier.combinedClickable(onClick = onOpenDetail, onLongClick = onImportPhotoClick, role = Role.Button),
                    backgroundContent = { CardPhotoBackgroundLayer(photoBytes = photoBytes, isScreenRecordingActive = isScreenRecordingActive) },
                ) {
                    if (faceMode != CardFaceDisplayMode.HIDDEN) {
                        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                            if (faceMode == CardFaceDisplayMode.ALL) {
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
                            } else {
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                VetraEmvChipVector(width = 38.dp, height = 28.dp)
                                VetraForceLtr {
                                    Text(text = displayNumber, style = VetraSecretTypography.cardNumberMono, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (faceMode == CardFaceDisplayMode.ALL) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(text = holder.ifBlank { detail.summary.title }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.92f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (expiryText.isNotBlank()) VetraForceLtr { Text(expiryText, style = VetraSecretTypography.otpInline, color = Color.White.copy(alpha = 0.86f)) }
                                    }
                                    if (showExpiryAlert) CardExpiryStatusBadge(expiryInfo = expiryInfo)
                                }
                            } else {
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }
        } else {
            Surface(
                shape = WalletBankCardShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(WalletBankCardShape)
                    .combinedClickable(onClick = onOpenDetail, onLongClick = onImportPhotoClick, role = Role.Button),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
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
                                color = scheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (bankName.isNotBlank() && !bankName.equals(detail.summary.title, ignoreCase = true)) {
                                Text(
                                    text = bankName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!isStacked) {
                            if (onQuickCopyClick != null && !isScreenRecordingActive) {
                                IconButton(onClick = onQuickCopyClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                                    Icon(
                                        imageVector = VetraIcons.Copy,
                                        contentDescription = stringResource(R.string.detail_copy),
                                        tint = scheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = VetraIcons.MoreVert,
                                    contentDescription = null,
                                    tint = scheme.onPrimaryContainer.copy(alpha = 0.82f),
                                    modifier = Modifier.size(20.dp),
                                )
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
                            color = scheme.onPrimaryContainer,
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
                            Surface(shape = RoundedCornerShape(8.dp), color = Color.White) {
                                VetraCardNetworkBadge(
                                    spec = networkSpec,
                                    width = 52.dp,
                                    height = 34.dp,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        } else {
                            Surface(shape = RoundedCornerShape(8.dp), color = Color.White) {
                                Text(
                                    text = explicitBrand.ifBlank { networkBrand.displayName }.uppercase(Locale.ROOT),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (expiryText.isNotBlank()) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = stringResource(R.string.wallet_card_expires),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onPrimaryContainer.copy(alpha = 0.75f),
                                    )
                                    VetraForceLtr {
                                        Text(
                                            text = expiryText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onPrimaryContainer,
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
                cardCount = stackBadgeCount,
                onToggleExpand = onToggleStack,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            )
        }
    }
}
