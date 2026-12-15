package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraCardNetworkBadge
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraElevatedCardSurface
import dev.tedbin.vetra.core.designsystem.VetraEmvChipVector
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraTactileCardSurface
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
        shape = RoundedCornerShape(VetraM3eTokens.ConnectedCardOuterRadius),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VetraEmptyIllustration(kind = VetraEmptyIllustrationKind.EMPTY_WALLET, size = 88.dp)
            Text(
                text = stringResource(R.string.wallet_empty_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(
                    if (isExtensionSlot) R.string.wallet_extension_slot_hint else R.string.wallet_empty_subtitle,
                ),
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
 * Clean physical-ratio wallet card face (§2.4):
 * - No heavy button strip beneath the card; tap anywhere on the card face to open details.
 * - Sleek inline overlay affordances for photo upload and optional quick copy.
 * - Renders crisp [VetraCardNetworkBadge] vector emblems resolved via `CardNetworkCatalog`.
 * - Non-photo cards render crisp brand-accented gradients without muddy dark scrims.
 */
@Composable
internal fun WalletHeroCardFace(
    detail: EntryDetail,
    photoBytes: ByteArray?,
    isScreenRecordingActive: Boolean,
    onOpenDetail: () -> Unit,
    onImportPhotoClick: (() -> Unit)?,
    onQuickCopyClick: (() -> Unit)? = null,
) {
    val expiryInfo = remember(detail) { parseCardOrDocExpiry(detail) }
    val explicitBrand = detail.plainFieldAny("CardBrand", "Brand")
    val bankOrIssuer = detail.plainFieldAny("CardBank", "Bank Name").ifBlank { detail.summary.title }
    val holder = detail.plainFieldAny("CardHolder", "Card Holder")
    val expiryText = detail.plainFieldAny("CardExpiry", "Card Expiry", "Expiry Date")
    val networkBrand = remember(explicitBrand, bankOrIssuer) {
        detectCardBrand(explicitBrand.ifBlank { bankOrIssuer }, "")
    }
    val networkSpec = remember(detail) { resolveWalletCardNetworkSpec(detail) }
    val displayNumber = if (isScreenRecordingActive) "•••• •••• •••• ••••" else extractMaskedLastFour(detail)

    VetraTactileCardSurface(
        gradientColors = listOf(networkBrand.startColor, networkBrand.endColor),
        cornerRadius = 22.dp,
        contentPadding = 18.dp,
        modifier = Modifier.clickable(onClick = onOpenDetail),
        backgroundContent = if (photoBytes != null && photoBytes.isNotEmpty()) {
            { CardPhotoBackgroundLayer(photoBytes = photoBytes, isScreenRecordingActive = isScreenRecordingActive) }
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onImportPhotoClick != null) {
                        Surface(
                            onClick = onImportPhotoClick,
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.18f),
                            contentColor = Color.White,
                        ) {
                            Icon(
                                imageVector = VetraActionIcons.Upload,
                                contentDescription = stringResource(R.string.wallet_photo_import_action),
                                modifier = Modifier
                                    .padding(7.dp)
                                    .size(VetraIconSize.InlineStatus),
                            )
                        }
                    }
                    if (networkSpec != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.94f),
                        ) {
                            VetraCardNetworkBadge(
                                spec = networkSpec,
                                width = 44.dp,
                                height = 26.dp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.18f),
                        ) {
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
                    Surface(
                        onClick = onQuickCopyClick,
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White,
                    ) {
                        Icon(
                            imageVector = VetraIcons.Copy,
                            contentDescription = stringResource(R.string.detail_copy),
                            modifier = Modifier
                                .padding(7.dp)
                                .size(VetraIconSize.InlineStatus),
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
                            Text(
                                text = expiryText,
                                style = VetraSecretTypography.otpInline,
                                color = Color.White.copy(alpha = 0.86f),
                            )
                        }
                    }
                }
                if (expiryInfo != null) {
                    CardExpiryStatusBadge(expiryInfo = expiryInfo)
                }
            }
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
    val subtitle = listOf(holder, country).filter { it.isNotBlank() }.joinToString(" · ")

    VetraConnectedCard(
        index = index,
        count = count,
        onClick = onClick,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = docType,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (expiryInfo != null) {
                    CardExpiryStatusBadge(expiryInfo = expiryInfo)
                }
            }
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    accessibilityDescription = stringResource(R.string.wallet_doc_number_hidden),
                )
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
