package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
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

private enum class CardNetworkBrand(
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

private fun detectCardBrand(explicitBrand: String, numberDigits: String): CardNetworkBrand {
    val combined = explicitBrand.lowercase(Locale.ROOT)
    return when {
        "visa" in combined -> CardNetworkBrand.VISA
        "master" in combined -> CardNetworkBrand.MASTERCARD
        "amex" in combined || "american express" in combined -> CardNetworkBrand.AMEX
        "unionpay" in combined || "银联" in combined -> CardNetworkBrand.UNIONPAY
        "discover" in combined -> CardNetworkBrand.DISCOVER
        "jcb" in combined -> CardNetworkBrand.JCB
        numberDigits.startsWith("4") -> CardNetworkBrand.VISA
        numberDigits.startsWith("34") || numberDigits.startsWith("37") -> CardNetworkBrand.AMEX
        numberDigits.startsWith("62") -> CardNetworkBrand.UNIONPAY
        numberDigits.startsWith("35") -> CardNetworkBrand.JCB
        numberDigits.startsWith("6011") || numberDigits.startsWith("65") -> CardNetworkBrand.DISCOVER
        numberDigits.take(2).toIntOrNull() in 51..55 -> CardNetworkBrand.MASTERCARD
        numberDigits.take(4).toIntOrNull() in 2221..2720 -> CardNetworkBrand.MASTERCARD
        else -> CardNetworkBrand.GENERIC
    }
}

private fun formatGroupedCardNumber(digits: String, brand: CardNetworkBrand): String {
    if (brand == CardNetworkBrand.AMEX && digits.length == 15) {
        return "${digits.substring(0, 4)} ${digits.substring(4, 10)} ${digits.substring(10)}"
    }
    return digits.chunked(4).joinToString(" ")
}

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
) {
    val explicitBrand = detail.plainFieldAny("CardBrand", "Brand")
    val bank = detail.plainFieldAny("CardBank", "Bank Name")
    val holder = detail.plainFieldAny("CardHolder", "Card Holder")
    val expiry = detail.plainFieldAny("CardExpiry", "Card Expiry", "Expiry Date")
    val billing = detail.plainField("CardBillingAddress")
    val expiryInfo = remember(detail) { parseCardOrDocExpiry(detail) }

    val revealedNumber = if (isScreenRecordingActive) null else revealedProtectedFields["CardNumber"]
    val digitsOnly = remember(revealedNumber) { revealedNumber?.filter { it.isDigit() }.orEmpty() }
    val networkBrand = remember(explicitBrand, digitsOnly) { detectCardBrand(explicitBrand, digitsOnly) }
    val maskedFallback = remember(detail, networkBrand) {
        val lastFour = extractMaskedLastFour(detail)
        when {
            !lastFour.endsWith("••••") -> "•••• •••• •••• ${lastFour.takeLast(4)}"
            networkBrand == CardNetworkBrand.AMEX -> "•••• •••••• •••••"
            else -> "•••• •••• •••• ••••"
        }
    }
    val maskedNumber = when {
        revealedNumber != null && digitsOnly.isNotEmpty() -> formatGroupedCardNumber(digitsOnly, networkBrand)
        revealedNumber != null -> revealedNumber
        else -> maskedFallback
    }
    val gradient = Brush.linearGradient(colors = listOf(networkBrand.startColor, networkBrand.endColor))

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ID1_CARD_ASPECT_RATIO)
                .clip(RoundedCornerShape(22.dp))
                .background(gradient)
                .clickable {
                    if (!isScreenRecordingActive && detail.hasProtectedField("CardNumber")) {
                        onToggleRevealField("CardNumber")
                    }
                },
        ) {
            CardPhotoBackgroundLayer(
                photoBytes = cardPhotoBytes,
                isScreenRecordingActive = isScreenRecordingActive,
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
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
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (expiryInfo != null) {
                            CardExpiryStatusBadge(expiryInfo = expiryInfo)
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.16f),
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    EmvChipGraphic()
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = maskedNumber,
                            style = VetraSecretTypography.cardNumberMono,
                            color = Color.White,
                        )
                        if (revealedNumber == null && !isScreenRecordingActive) {
                            Text(
                                text = stringResource(R.string.card_tap_reveal),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.card_holder),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                        Text(
                            text = holder.ifBlank { "-" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = stringResource(R.string.card_expiry),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                        Text(
                            text = expiry.ifBlank { "--/--" },
                            style = VetraSecretTypography.otpInline,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        if (onImportCardPhoto != null) {
            OutlinedButton(
                onClick = onImportCardPhoto,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(VetraActionIcons.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.wallet_photo_import_action))
            }
        }

        val hasNumber = detail.hasProtectedField("CardNumber")
        val hasCvv = detail.hasProtectedField("CardCvv")
        val hasPin = detail.hasProtectedField("CardPin")
        val revealedCvv = if (isScreenRecordingActive) null else revealedProtectedFields["CardCvv"]
        val revealedPin = if (isScreenRecordingActive) null else revealedProtectedFields["CardPin"]

        if (hasNumber || hasCvv || hasPin || billing.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    var needsDivider = false
                    if (hasNumber) {
                        BankCardCopyRow(
                            label = stringResource(R.string.card_number),
                            value = maskedNumber,
                            canReveal = !isScreenRecordingActive,
                            isRevealed = revealedNumber != null,
                            onToggleReveal = { onToggleRevealField("CardNumber") },
                            onCopy = { onQuickCopyProtected("CardNumber") },
                        )
                        needsDivider = true
                    }
                    if (hasCvv) {
                        if (needsDivider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        BankCardCopyRow(
                            label = stringResource(R.string.card_cvv),
                            value = revealedCvv ?: "•••",
                            canReveal = !isScreenRecordingActive,
                            isRevealed = revealedCvv != null,
                            onToggleReveal = { onToggleRevealField("CardCvv") },
                            onCopy = { onQuickCopyProtected("CardCvv") },
                        )
                        needsDivider = true
                    }
                    if (hasPin) {
                        if (needsDivider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        BankCardCopyRow(
                            label = stringResource(R.string.card_pin),
                            value = revealedPin ?: "••••",
                            canReveal = !isScreenRecordingActive,
                            isRevealed = revealedPin != null,
                            onToggleReveal = { onToggleRevealField("CardPin") },
                            onCopy = { onQuickCopyProtected("CardPin") },
                        )
                        needsDivider = true
                    }
                    if (billing.isNotBlank()) {
                        if (needsDivider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        BankCardCopyRow(
                            label = stringResource(R.string.card_billing),
                            value = billing,
                            canReveal = false,
                            isRevealed = true,
                            onToggleReveal = {},
                            onCopy = { onCopyPlain("Billing", billing) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmvChipGraphic(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = 40.dp, height = 30.dp)) {
        val goldBrush = Brush.linearGradient(colors = listOf(Color(0xFFF3D58D), Color(0xFFD1A44B)))
        drawRoundRect(brush = goldBrush, cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()))
        val lineColor = Color(0xFF7B5B1C).copy(alpha = 0.55f)
        val stroke = 1.dp.toPx()
        drawLine(lineColor, Offset(size.width * 0.34f, 0f), Offset(size.width * 0.34f, size.height), stroke)
        drawLine(lineColor, Offset(size.width * 0.66f, 0f), Offset(size.width * 0.66f, size.height), stroke)
        drawLine(lineColor, Offset(0f, size.height * 0.5f), Offset(size.width * 0.34f, size.height * 0.5f), stroke)
        drawLine(lineColor, Offset(size.width * 0.66f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), stroke)
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(size.width * 0.25f, size.height * 0.25f),
            size = Size(size.width * 0.5f, size.height * 0.5f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            style = Stroke(width = stroke),
        )
    }
}

@Composable
private fun BankCardCopyRow(
    label: String,
    value: String,
    canReveal: Boolean,
    isRevealed: Boolean,
    onToggleReveal: () -> Unit,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = value, style = VetraSecretTypography.passwordMono)
        }
        if (canReveal) {
            FilledTonalIconButton(onClick = onToggleReveal) {
                Icon(
                    imageVector = VetraActionIcons.Visibility,
                    contentDescription = stringResource(if (isRevealed) R.string.detail_hide else R.string.detail_reveal),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        FilledTonalIconButton(onClick = onCopy) {
            Icon(
                imageVector = VetraIcons.Copy,
                contentDescription = stringResource(R.string.detail_copy),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
