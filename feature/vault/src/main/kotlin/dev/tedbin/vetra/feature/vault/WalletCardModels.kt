package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.tedbin.vetra.core.designsystem.VetraCardExpiryStatus
import dev.tedbin.vetra.core.designsystem.VetraExpiryPill
import dev.tedbin.vetra.core.iconloader.CardNetworkCatalog
import dev.tedbin.vetra.core.iconloader.CardNetworkVectorSpec
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

enum class WalletCardCategory(val labelRes: Int) {
    ALL(R.string.wallet_category_all),
    BANK_CARD(R.string.wallet_category_bank),
    IDENTITY_DOC(R.string.wallet_category_identity),
    BILLING_ADDRESSES(R.string.wallet_category_billing_address),
    MEMBERSHIP(R.string.wallet_category_membership),
    LOYALTY(R.string.wallet_category_loyalty),
    BOARDING_PASS(R.string.wallet_category_boarding),
}

enum class WalletExpiryStatus {
    VALID,
    EXPIRING_SOON,
    EXPIRED,
}

data class CardExpiryInfo(
    val expiryEpochDay: Long,
    val daysRemaining: Long,
    val status: WalletExpiryStatus,
)

data class WalletExpiryAlert(
    val entryUuid: String,
    val title: String,
    val kind: EntryKind,
    val expiryInfo: CardExpiryInfo,
)

fun WalletExpiryStatus.toVetraCardExpiryStatus(): VetraCardExpiryStatus = when (this) {
    WalletExpiryStatus.VALID -> VetraCardExpiryStatus.VALID
    WalletExpiryStatus.EXPIRING_SOON -> VetraCardExpiryStatus.EXPIRING_SOON
    WalletExpiryStatus.EXPIRED -> VetraCardExpiryStatus.EXPIRED
}

fun classifyWalletCardCategory(entry: EntrySummary): WalletCardCategory {
    val tags = entry.tags.map { it.trim().lowercase(Locale.ROOT) }
    val titleLower = entry.title.lowercase(Locale.ROOT)
    return when {
        tags.any { it in setOf("billing", "address", "billing_address", "billing-address") } ||
            "billing" in titleLower -> WalletCardCategory.BILLING_ADDRESSES
        tags.any { it in setOf("boarding", "boarding_pass", "pass", "flight", "ticket") } ||
            "boarding" in titleLower -> WalletCardCategory.BOARDING_PASS
        tags.any { it in setOf("loyalty", "rewards", "points") } -> WalletCardCategory.LOYALTY
        tags.any { it in setOf("membership", "member", "club", "gym") } -> WalletCardCategory.MEMBERSHIP
        entry.kind == EntryKind.IdentityDoc -> WalletCardCategory.IDENTITY_DOC
        else -> WalletCardCategory.BANK_CARD
    }
}

fun parseExpiryDateToEpochDay(raw: String?): Long? {
    val text = raw?.trim().orEmpty()
    if (text.isBlank()) return null
    val normalized = text.replace('/', '-').replace('.', '-')
    val isoParts = normalized.split('-').mapNotNull { it.trim().toIntOrNull() }
    if (isoParts.size == 3) {
        val (y, m, d) = when {
            isoParts[0] >= 1000 -> Triple(isoParts[0], isoParts[1], isoParts[2])
            isoParts[2] >= 1000 -> Triple(isoParts[2], isoParts[0], isoParts[1])
            else -> return null
        }
        return runCatching { LocalDate.of(y, m, d).toEpochDay() }.getOrNull()
    }
    return parseMonthYearExpiryToEpochDay(text)
}

fun parseMonthYearExpiryToEpochDay(raw: String?): Long? {
    val text = raw?.trim().orEmpty()
    if (text.isBlank()) return null
    val match = Regex("""^(\d{1,2})\s*[/\-.\s]\s*(\d{2,4})$""").find(text) ?: return null
    val month = match.groupValues[1].toIntOrNull() ?: return null
    if (month !in 1..12) return null
    val rawYear = match.groupValues[2].toIntOrNull() ?: return null
    val fullYear = if (rawYear < 100) 2000 + rawYear else rawYear
    return runCatching { YearMonth.of(fullYear, month).atEndOfMonth().toEpochDay() }.getOrNull()
}

fun parseCardOrDocExpiry(
    detail: EntryDetail,
    todayEpochDay: Long = LocalDate.now().toEpochDay(),
    soonThresholdDays: Long = 30L,
): CardExpiryInfo? {
    val candidateStrings = listOf(
        detail.plainField("CardExpiry"),
        detail.plainField("Card Expiry"),
        detail.plainField("Expiry Date"),
        detail.plainField("DocExpiryDate"),
        detail.plainField("ExpiryDate"),
        detail.plainField("Expiration"),
    )
    val parsedFromField = candidateStrings.firstNotNullOfOrNull { parseExpiryDateToEpochDay(it) }
    val epochDay = parsedFromField
        ?: detail.summary.expiryTimeEpochSec?.takeIf { detail.summary.expires && it > 0L }?.div(86_400L)
        ?: return null
    val daysRemaining = epochDay - todayEpochDay
    val status = when {
        daysRemaining < 0L -> WalletExpiryStatus.EXPIRED
        daysRemaining <= soonThresholdDays -> WalletExpiryStatus.EXPIRING_SOON
        else -> WalletExpiryStatus.VALID
    }
    return CardExpiryInfo(expiryEpochDay = epochDay, daysRemaining = daysRemaining, status = status)
}

fun collectExpiringWalletAlerts(
    details: List<EntryDetail>,
    todayEpochDay: Long = LocalDate.now().toEpochDay(),
    soonThresholdDays: Long = 30L,
): List<WalletExpiryAlert> = details
    .filter { it.summary.kind == EntryKind.BankCard || it.summary.kind == EntryKind.IdentityDoc }
    .mapNotNull { detail ->
        val info = parseCardOrDocExpiry(detail, todayEpochDay, soonThresholdDays) ?: return@mapNotNull null
        if (info.status == WalletExpiryStatus.VALID) return@mapNotNull null
        WalletExpiryAlert(
            entryUuid = detail.summary.uuid,
            title = detail.summary.title,
            kind = detail.summary.kind,
            expiryInfo = info,
        )
    }
    .sortedBy { it.expiryInfo.daysRemaining }

/**
 * Resolves the offline vector card network badge specification from BIN digits or brand/issuer hint
 * via [CardNetworkCatalog] (Visa, Mastercard, Amex, UnionPay, JCB, Discover).
 */
internal fun resolveWalletCardNetworkSpec(
    detail: EntryDetail,
    cardNumberDigits: String? = null,
): CardNetworkVectorSpec? {
    val candidateNumber = cardNumberDigits?.takeIf { it.isNotBlank() }
        ?: detail.plainFieldAny("CardNumber", "CardBin")
            .takeIf { it.isNotBlank() }
    val explicitBrand = detail.plainFieldAny("CardBrand", "Brand")
    val bank = detail.plainFieldAny("CardBank", "Bank Name")
    val hint = listOf(explicitBrand, bank, detail.summary.title)
        .filter { it.isNotBlank() }
        .joinToString(" ")
    return CardNetworkCatalog.resolve(
        cardNumber = candidateNumber,
        networkHint = hint.ifBlank { null },
    )
}

internal fun extractMaskedLastFour(detail: EntryDetail): String {
    val explicit = listOf(
        detail.plainField("CardLast4"),
        detail.plainField("Last4"),
        detail.summary.subtitle,
    ).firstNotNullOfOrNull { candidate ->
        val digits = candidate.filter { it.isDigit() }
        digits.takeIf { it.length >= 4 }?.takeLast(4)
    }
    return if (explicit != null) "•••• •••• •••• $explicit" else "•••• •••• •••• ••••"
}

internal fun extractMaskedDocLastFour(detail: EntryDetail): String {
    val explicit = listOf(
        detail.plainField("DocLast4"),
        detail.plainField("Last4"),
        detail.summary.subtitle,
    ).firstNotNullOfOrNull { candidate ->
        val alnum = candidate.filter { it.isLetterOrDigit() }
        alnum.takeIf { it.length >= 4 }?.takeLast(4)
    }
    return if (explicit != null) "•••• •••• $explicit" else "•••• ••••"
}

@Composable
internal fun CardExpiryStatusBadge(
    expiryInfo: CardExpiryInfo,
    modifier: Modifier = Modifier,
) {
    val label = when (expiryInfo.status) {
        WalletExpiryStatus.EXPIRED -> stringResource(R.string.expiry_badge_expired)
        WalletExpiryStatus.EXPIRING_SOON -> stringResource(
            R.string.expiry_badge_expiring_soon,
            expiryInfo.daysRemaining.coerceAtLeast(0L),
        )
        WalletExpiryStatus.VALID -> stringResource(R.string.expiry_badge_valid)
    }
    VetraExpiryPill(
        status = expiryInfo.status.toVetraCardExpiryStatus(),
        label = label,
        modifier = modifier,
    )
}
