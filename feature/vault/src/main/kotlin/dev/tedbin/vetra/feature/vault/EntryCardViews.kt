package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraCardNetworkBadge
import dev.tedbin.vetra.core.designsystem.VetraEmvChipVector
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraTactileCardSurface
import dev.tedbin.vetra.core.iconloader.CardNetwork
import dev.tedbin.vetra.core.iconloader.CardNetworkCatalog
import dev.tedbin.vetra.core.model.EntryDetail
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal fun formatByteSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.getDefault(), "%.2f MB", bytes / (1024.0 * 1024.0))
}

internal fun formatEpochTimestamp(epochSec: Long): String {
    if (epochSec <= 0L) return "-"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
        .format(Date(epochSec * 1000L))
}

internal fun EntryDetail.plainField(key: String): String =
    customFields.firstOrNull { it.key == key && !it.isProtected }?.plainValue.orEmpty()

internal fun EntryDetail.plainFieldAny(vararg keys: String): String =
    keys.firstNotNullOfOrNull { k -> plainField(k).takeIf { it.isNotBlank() } }.orEmpty()

internal fun EntryDetail.hasProtectedField(key: String): Boolean =
    customFields.any { it.key == key && it.isProtected }

internal enum class CardNetworkBrand(
    val displayName: String,
    val startColor: Color,
    val endColor: Color,
) {
    VISA("VISA", Color(0xFF14286E), Color(0xFF2855A8)),
    MASTERCARD("MASTERCARD", Color(0xFF231F20), Color(0xFF8C3A14)),
    AMEX("AMEX", Color(0xFF0E4D5C), Color(0xFF1E7E8C)),
    UNIONPAY("UNIONPAY", Color(0xFF7A1C24), Color(0xFF114B7A)),
    DISCOVER("DISCOVER", Color(0xFF2B2D38), Color(0xFF9E531A)),
    JCB("JCB", Color(0xFF12453B), Color(0xFF1C3F78)),
    GENERIC("CARD", Color(0xFF26334D), Color(0xFF3E4C6E)),
}

internal fun detectCardBrand(explicitBrand: String, numberDigits: String): CardNetworkBrand {
    val resolved = CardNetworkCatalog.resolve(
        cardNumber = numberDigits.ifBlank { null },
        networkHint = explicitBrand.ifBlank { null },
    )
    return when (resolved?.network) {
        CardNetwork.VISA -> CardNetworkBrand.VISA
        CardNetwork.MASTERCARD -> CardNetworkBrand.MASTERCARD
        CardNetwork.AMERICAN_EXPRESS -> CardNetworkBrand.AMEX
        CardNetwork.UNIONPAY -> CardNetworkBrand.UNIONPAY
        CardNetwork.DISCOVER -> CardNetworkBrand.DISCOVER
        CardNetwork.JCB -> CardNetworkBrand.JCB
        null -> CardNetworkBrand.GENERIC
    }
}

private fun formatGroupedCardNumber(digits: String, brand: CardNetworkBrand): String {
    if (brand == CardNetworkBrand.AMEX && digits.length == 15) {
        return "${digits.substring(0, 4)} ${digits.substring(4, 10)} ${digits.substring(10)}"
    }
    return digits.chunked(4).joinToString(" ")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BankCardWalletView(
    detail: EntryDetail,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    onToggleRevealField: (String) -> Unit,
    onQuickCopyProtected: (String) -> Unit,
    onCopyPlain: (label: String, value: String) -> Unit,
    cardPhotoBytes: ByteArray? = null,
    onImportCardPhoto: (() -> Unit)? = null,
    cardBackPhotoBytes: ByteArray? = null,
    onImportCardBackPhoto: (() -> Unit)? = null,
    onPreviewAttachment: ((String) -> Unit)? = null,
    cardFaceMode: CardFaceDisplayMode? = null,
    onCardFaceModeChange: ((CardFaceDisplayMode) -> Unit)? = null,
) {
    val explicitBrand = detail.plainFieldAny("CardBrand", "Brand")
    val bank = detail.plainFieldAny("CardBank", "Bank Name")
    val holder = detail.plainFieldAny("CardHolder", "Card Holder")
    val expiry = detail.plainFieldAny("CardExpiry", "Card Expiry", "Expiry Date")
    val billing = detail.plainFieldAny("CardBillingAddress", "Billing Address")
    val cardType = detail.plainFieldAny("CardType", "Card Type")
    val persistedMode = remember(detail.summary.uuid, detail.customFields) {
        CardFaceDisplayMode.fromRaw(detail.plainField(CARD_FACE_MODE_FIELD))
    }
    var localFaceMode by remember(detail.summary.uuid, persistedMode) { mutableStateOf(persistedMode) }
    val activeFaceMode = cardFaceMode ?: localFaceMode
    val expiryInfo = remember(detail) { parseCardOrDocExpiry(detail) }
    val showExpiryAlert = expiryInfo != null && expiryInfo.status != WalletExpiryStatus.VALID

    val revealedNumber = if (isScreenRecordingActive) null else revealedProtectedFields["CardNumber"]
    val digitsOnly = remember(revealedNumber) { revealedNumber?.filter { it.isDigit() }.orEmpty() }
    val networkBrand = remember(explicitBrand, digitsOnly) { detectCardBrand(explicitBrand, digitsOnly) }
    val networkSpec = remember(detail, digitsOnly) {
        resolveWalletCardNetworkSpec(detail = detail, cardNumberDigits = digitsOnly)
    }
    val maskedFallback = remember(detail, networkBrand) {
        val groupedLastFour = extractMaskedLastFour(detail)
        when {
            !groupedLastFour.endsWith("••••") -> groupedLastFour
            networkBrand == CardNetworkBrand.AMEX -> "•••• •••••• •••••"
            else -> "•••• •••• •••• ••••"
        }
    }
    val displayNumber = when {
        isScreenRecordingActive -> "•••• •••• •••• ••••"
        revealedNumber != null && digitsOnly.isNotEmpty() -> formatGroupedCardNumber(digitsOnly, networkBrand)
        revealedNumber != null -> revealedNumber
        else -> maskedFallback
    }

    val hasNumber = detail.hasProtectedField("CardNumber")
    val hasCvv = detail.hasProtectedField("CardCvv")
    val hasPin = detail.hasProtectedField("CardPin")
    val revealedCvv = if (isScreenRecordingActive) null else revealedProtectedFields["CardCvv"]
    val revealedPin = if (isScreenRecordingActive) null else revealedProtectedFields["CardPin"]

    Column(verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap)) {
        VetraTactileCardSurface(
            gradientColors = listOf(networkBrand.startColor, networkBrand.endColor),
            cornerRadius = 20.dp,
            contentPadding = 20.dp,
            modifier = Modifier.combinedClickable(
                enabled = (!isScreenRecordingActive && hasNumber) || onImportCardPhoto != null,
                onClick = {
                    if (!isScreenRecordingActive && hasNumber) {
                        onToggleRevealField("CardNumber")
                    }
                },
                onLongClick = onImportCardPhoto,
                role = Role.Button,
            ),
            backgroundContent = if (cardPhotoBytes != null && cardPhotoBytes.isNotEmpty()) {
                { CardPhotoBackgroundLayer(photoBytes = cardPhotoBytes, isScreenRecordingActive = isScreenRecordingActive) }
            } else {
                null
            },
        ) {
            if (activeFaceMode != CardFaceDisplayMode.HIDDEN) {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    if (activeFaceMode == CardFaceDisplayMode.ALL) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = bank.ifBlank { detail.summary.title },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            CardFaceNetworkBadge(
                                networkSpec = networkSpec,
                                fallbackLabel = explicitBrand.ifBlank { networkBrand.displayName },
                            )
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            CardFaceNetworkBadge(
                                networkSpec = networkSpec,
                                fallbackLabel = explicitBrand.ifBlank { networkBrand.displayName },
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        VetraEmvChipVector(width = 40.dp, height = 30.dp)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            VetraForceLtr {
                                Text(
                                    text = displayNumber,
                                    style = VetraSecretTypography.cardNumberMono,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (revealedNumber == null && !isScreenRecordingActive && hasNumber) {
                                Text(
                                    text = stringResource(R.string.card_tap_reveal),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                )
                            }
                        }
                        if (!isScreenRecordingActive && hasNumber) {
                            IconButton(
                                onClick = { onQuickCopyProtected("CardNumber") },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.Copy,
                                    contentDescription = stringResource(R.string.card_copy_number),
                                    tint = Color.White,
                                    modifier = Modifier.size(VetraIconSize.InlineStatus),
                                )
                            }
                        }
                    }
                    if (activeFaceMode == CardFaceDisplayMode.ALL) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.card_holder),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.74f),
                                )
                                Text(
                                    text = holder.ifBlank { "-" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = stringResource(R.string.card_expiry),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.74f),
                                    )
                                    VetraForceLtr {
                                        Text(
                                            text = expiry.ifBlank { "--/--" },
                                            style = VetraSecretTypography.otpInline,
                                            color = Color.White,
                                        )
                                    }
                                }
                                if (showExpiryAlert) {
                                    CardExpiryStatusBadge(expiryInfo = expiryInfo)
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.size(4.dp))
                    }
                }
            }
        }

        BankCardFaceModeBar(
            activeMode = activeFaceMode,
            onModeChange = { nextMode ->
                localFaceMode = nextMode
                onCardFaceModeChange?.invoke(nextMode)
            },
            onCustomizeCardFace = onImportCardPhoto,
        )

        BankCardSemanticDetailsSection(
            hasNumber = hasNumber,
            displayNumber = displayNumber,
            isNumberRevealed = revealedNumber != null,
            expiry = expiry,
            hasCvv = hasCvv,
            revealedCvv = revealedCvv,
            hasPin = hasPin,
            revealedPin = revealedPin,
            holder = holder,
            bank = bank,
            cardType = cardType,
            billing = billing,
            isScreenRecordingActive = isScreenRecordingActive,
            onToggleRevealField = onToggleRevealField,
            onQuickCopyProtected = onQuickCopyProtected,
            onCopyPlain = onCopyPlain,
        )

        WalletDualPhotoDetailSection(
            sectionTitle = stringResource(R.string.wallet_section_card_photos),
            frontAttachmentName = CARD_FRONT_PHOTO_ATTACHMENT,
            backAttachmentName = CARD_BACK_PHOTO_ATTACHMENT,
            attachments = detail.attachments,
            frontPhotoBytes = cardPhotoBytes,
            backPhotoBytes = cardBackPhotoBytes,
            isScreenRecordingActive = isScreenRecordingActive,
            onImportFrontPhoto = onImportCardPhoto,
            onImportBackPhoto = onImportCardBackPhoto,
            onPreviewAttachment = onPreviewAttachment,
        )
    }
}

@Composable
private fun CardFaceNetworkBadge(
    networkSpec: dev.tedbin.vetra.core.iconloader.CardNetworkVectorSpec?,
    fallbackLabel: String,
) {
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
                text = fallbackLabel.uppercase(Locale.ROOT),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}
