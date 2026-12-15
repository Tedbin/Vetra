package dev.tedbin.vetra.core.iconloader

import java.util.Locale

enum class CardNetwork {
    VISA,
    MASTERCARD,
    AMERICAN_EXPRESS,
    UNIONPAY,
    JCB,
    DISCOVER,
}

data class CardNetworkVectorPath(
    val pathData: String,
    val colorArgb: Long,
)

data class CardNetworkVectorSpec(
    val network: CardNetwork,
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val primaryColorArgb: Long,
    val secondaryColorArgb: Long,
    val viewportWidth: Float = 48f,
    val viewportHeight: Float = 32f,
    val vectorPaths: List<CardNetworkVectorPath>,
    val vectorPathData: String,
    val aliases: Set<String>,
)

/**
 * Offline payment card network vector catalog for Wallet Cards (Visa, Mastercard,
 * American Express, UnionPay, JCB, Discover).
 *
 * 100% offline: supports IIN/BIN prefix detection from card numbers, name/alias matching
 * (including localized Chinese names), and multi-layer vector emblems compatible with
 * Compose `PathParser`.
 */
object CardNetworkCatalog {

    private val specs: List<CardNetworkVectorSpec> = listOf(
        CardNetworkVectorSpec(
            network = CardNetwork.VISA,
            id = "visa",
            displayName = "Visa",
            shortLabel = "VISA",
            primaryColorArgb = 0xFF1A1F71,
            secondaryColorArgb = 0xFFF7B600,
            vectorPaths = listOf(
                // Iconic slanted Visa V-chevron in deep navy
                CardNetworkVectorPath(
                    pathData = "M12.4 8.5L17.2 23.5H21.2L26.9 8.5H23.1L19.4 18.9L16.3 8.5H12.4Z",
                    colorArgb = 0xFF1A1F71,
                ),
                // Signature gold wing accent at upper left of V
                CardNetworkVectorPath(
                    pathData = "M9.5 8.5L14.2 11.4L13.1 8.5H9.5Z",
                    colorArgb = 0xFFF7B600,
                ),
                // Clean I-bar & geometric S-mark balance on right
                CardNetworkVectorPath(
                    pathData = "M28.6 8.5H32.1L29.6 23.5H26.1L28.6 8.5ZM34.5 11.6C34.5 9.6 36.4 8.3 39.2 8.3C40.7 8.3 41.9 8.6 42.7 9L42 11.8C41.2 11.4 40.3 11.1 39.2 11.1C38.2 11.1 37.7 11.5 37.7 12C37.7 12.6 38.4 12.9 39.7 13.5C41.8 14.4 42.9 15.6 42.9 17.5C42.9 20.3 40.6 23.7 36.5 23.7C34.8 23.7 33.4 23.3 32.5 22.8L33.2 19.9C34.2 20.4 35.4 20.8 36.7 20.8C38 20.8 39 20.2 39 19.2C39 18.4 38.4 17.9 37 17.3C35.1 16.4 34.5 15.1 34.5 11.6Z",
                    colorArgb = 0xFF1A1F71,
                ),
            ),
            vectorPathData = "M4.5 6L9.8 18H13.4L19.5 6H15.8L11.7 14.8L8.4 6H4.5Z",
            aliases = setOf("visa", "visa card", "维萨"),
        ),
        CardNetworkVectorSpec(
            network = CardNetwork.MASTERCARD,
            id = "mastercard",
            displayName = "Mastercard",
            shortLabel = "MC",
            primaryColorArgb = 0xFFEB001B,
            secondaryColorArgb = 0xFFF79E1B,
            vectorPaths = listOf(
                // Left red disc
                CardNetworkVectorPath(
                    pathData = "M18.5 6C12.98 6 8.5 10.48 8.5 16C8.5 21.52 12.98 26 18.5 26C24.02 26 28.5 21.52 28.5 16C28.5 10.48 24.02 6 18.5 6Z",
                    colorArgb = 0xFFEB001B,
                ),
                // Right amber disc
                CardNetworkVectorPath(
                    pathData = "M29.5 6C23.98 6 19.5 10.48 19.5 16C19.5 21.52 23.98 26 29.5 26C35.02 26 39.5 21.52 39.5 16C39.5 10.48 35.02 6 29.5 6Z",
                    colorArgb = 0xFFF79E1B,
                ),
                // Overlapping orange lens
                CardNetworkVectorPath(
                    pathData = "M24 8.02C21.29 9.81 19.5 12.7 19.5 16C19.5 19.3 21.29 22.19 24 23.98C26.71 22.19 28.5 19.3 28.5 16C28.5 12.7 26.71 9.81 24 8.02Z",
                    colorArgb = 0xFFFF5F00,
                ),
            ),
            vectorPathData = "M8.5 6C5.46 6 3 8.69 3 12C3 15.31 5.46 18 8.5 18C9.92 18 11.21 17.41 12 16.45C12.79 17.41 14.08 18 15.5 18C18.54 18 21 15.31 21 12C21 8.69 18.54 6 15.5 6C14.08 6 12.79 6.59 12 7.55C11.21 6.59 9.92 6 8.5 6Z",
            aliases = setOf("mastercard", "master card", "mc", "万事达", "万事达卡"),
        ),
        CardNetworkVectorSpec(
            network = CardNetwork.AMERICAN_EXPRESS,
            id = "amex",
            displayName = "American Express",
            shortLabel = "AMEX",
            primaryColorArgb = 0xFF006FCF,
            secondaryColorArgb = 0xFF002663,
            vectorPaths = listOf(
                // Signature Amex rounded blue plaque
                CardNetworkVectorPath(
                    pathData = "M8 4H40C42.21 4 44 5.79 44 8V24C44 26.21 42.21 28 40 28H8C5.79 28 4 26.21 4 24V8C4 5.79 5.79 4 8 4Z",
                    colorArgb = 0xFF006FCF,
                ),
                // Crisp geometric "A X" chevron emblem inside plaque
                CardNetworkVectorPath(
                    pathData = "M14.5 10L10 22H13L13.9 19.4H18.1L19 22H22L17.5 10H14.5ZM14.7 16.9L16 13.1L17.3 16.9H14.7ZM25.2 10L29.6 15.9L25 22H28.3L31.3 17.9L34.3 22H37.6L33 15.9L37.4 10H34.1L31.3 13.9L28.5 10H25.2Z",
                    colorArgb = 0xFFFFFFFF,
                ),
            ),
            vectorPathData = "M4 4H20C21.1 4 22 4.9 22 6V18C22 19.1 21.1 20 20 20H4C2.9 20 2 19.1 2 18V6C2 4.9 2.9 4 4 4ZM8.5 8L6 16H8L8.6 14H11.4L12 16H14L11.5 8H8.5ZM15 8L17.2 12L15 16H17.2L18.5 13.6L19.8 16H21L19.2 12L21 8H19.8L18.5 10.4L17.2 8H15Z",
            aliases = setOf("amex", "american express", "americanexpress", "运通", "美国运通"),
        ),
        CardNetworkVectorSpec(
            network = CardNetwork.UNIONPAY,
            id = "unionpay",
            displayName = "UnionPay",
            shortLabel = "UnionPay",
            primaryColorArgb = 0xFFE21836,
            secondaryColorArgb = 0xFF00447C,
            vectorPaths = listOf(
                // Left crimson tilted parallelogram
                CardNetworkVectorPath(
                    pathData = "M9.5 6H19.5L15.5 26H5.5L9.5 6Z",
                    colorArgb = 0xFFE21836,
                ),
                // Center deep navy tilted parallelogram
                CardNetworkVectorPath(
                    pathData = "M20 6H30L26 26H16L20 6Z",
                    colorArgb = 0xFF00447C,
                ),
                // Right teal tilted parallelogram
                CardNetworkVectorPath(
                    pathData = "M30.5 6H40.5L36.5 26H26.5L30.5 6Z",
                    colorArgb = 0xFF007B84,
                ),
            ),
            vectorPathData = "M5 5H10.5L8.2 19H2.7L5 5ZM11.5 5H17L14.7 19H9.2L11.5 5ZM18 5H21.5L19.2 19H15.7L18 5Z",
            aliases = setOf("unionpay", "china unionpay", "cup", "银联", "中国银联", "云闪付"),
        ),
        CardNetworkVectorSpec(
            network = CardNetwork.JCB,
            id = "jcb",
            displayName = "JCB",
            shortLabel = "JCB",
            primaryColorArgb = 0xFF0B4EA2,
            secondaryColorArgb = 0xFF007B43,
            vectorPaths = listOf(
                // Left JCB blue rounded pillar
                CardNetworkVectorPath(
                    pathData = "M10.5 5H16.5V23.5C16.5 25.43 14.93 27 13 27H7.5V8C7.5 6.34 8.84 5 10.5 5Z",
                    colorArgb = 0xFF0B4EA2,
                ),
                // Center JCB red rounded pillar
                CardNetworkVectorPath(
                    pathData = "M22 5H28V23.5C28 25.43 26.43 27 24.5 27H19V8C19 6.34 20.34 5 22 5Z",
                    colorArgb = 0xFFC8102E,
                ),
                // Right JCB green rounded pillar
                CardNetworkVectorPath(
                    pathData = "M33.5 5H39.5V23.5C39.5 25.43 37.93 27 36 27H30.5V8C30.5 6.34 31.84 5 33.5 5Z",
                    colorArgb = 0xFF007B43,
                ),
            ),
            vectorPathData = "M4 5H8.5V19H4V5ZM9.75 5H14.25V19H9.75V5ZM15.5 5H20V19H15.5V5Z",
            aliases = setOf("jcb", "jcb card"),
        ),
        CardNetworkVectorSpec(
            network = CardNetwork.DISCOVER,
            id = "discover",
            displayName = "Discover",
            shortLabel = "Discover",
            primaryColorArgb = 0xFFFF6000,
            secondaryColorArgb = 0xFF231F20,
            vectorPaths = listOf(
                // Clean dark card frame bar
                CardNetworkVectorPath(
                    pathData = "M6 8H32V12H6V8ZM6 14H20V18H6V14Z",
                    colorArgb = 0xFF231F20,
                ),
                // Signature Discover orange sun/orb
                CardNetworkVectorPath(
                    pathData = "M29 10C25.69 10 23 12.69 23 16C23 19.31 25.69 22 29 22C32.31 22 35 19.31 35 16C35 12.69 32.31 10 29 10Z",
                    colorArgb = 0xFFFF6000,
                ),
                // Signature lower-right orange corner swoop
                CardNetworkVectorPath(
                    pathData = "M22 26C30.5 26 37.5 22.8 42 18V26H22Z",
                    colorArgb = 0xFFFF6000,
                ),
            ),
            vectorPathData = "M12 5C8.13 5 5 8.13 5 12C5 15.87 8.13 19 12 19C15.87 19 19 15.87 19 12C19 8.13 15.87 5 12 5Z",
            aliases = setOf("discover", "discover card", "发现卡"),
        ),
    )

    private val byNetwork: Map<CardNetwork, CardNetworkVectorSpec> = specs.associateBy { it.network }
    private val byId: Map<String, CardNetworkVectorSpec> = specs.associateBy { it.id }

    fun all(): List<CardNetworkVectorSpec> = specs

    fun findByNetwork(network: CardNetwork): CardNetworkVectorSpec = byNetwork.getValue(network)

    fun findById(id: String): CardNetworkVectorSpec? = byId[id.trim().lowercase(Locale.ROOT)]

    fun matchName(name: String?): CardNetworkVectorSpec? {
        val raw = name?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (raw.isEmpty()) return null
        byId[raw]?.let { return it }
        // Exact alias or word/substring match
        for (spec in specs) {
            if (spec.aliases.any { alias ->
                    if (alias.length <= 3 && alias.all { it.code < 128 }) {
                        raw == alias || raw.split(' ', '-', '_', '/').any { it == alias }
                    } else {
                        alias in raw
                    }
                }
            ) {
                return spec
            }
        }
        return null
    }

    /**
     * Detects the payment card network from standard IIN/BIN prefixes (100% offline).
     */
    fun detectFromCardNumber(rawNumber: String?): CardNetworkVectorSpec? {
        val digits = rawNumber?.filter { it.isDigit() } ?: return null
        if (digits.isEmpty()) return null

        val prefix4 = digits.take(4).toIntOrNull()
        val prefix3 = digits.take(3).toIntOrNull()
        val prefix2 = digits.take(2).toIntOrNull()

        return when {
            // JCB: 3528-3589
            prefix4 != null && prefix4 in 3528..3589 -> findByNetwork(CardNetwork.JCB)
            // Mastercard: 2221-2720 or 51-55
            prefix4 != null && prefix4 in 2221..2720 -> findByNetwork(CardNetwork.MASTERCARD)
            prefix2 != null && prefix2 in 51..55 -> findByNetwork(CardNetwork.MASTERCARD)
            // American Express: 34, 37
            prefix2 == 34 || prefix2 == 37 -> findByNetwork(CardNetwork.AMERICAN_EXPRESS)
            // Discover: 6011, 644-649, 65
            prefix4 == 6011 -> findByNetwork(CardNetwork.DISCOVER)
            prefix3 != null && prefix3 in 644..649 -> findByNetwork(CardNetwork.DISCOVER)
            prefix2 == 65 -> findByNetwork(CardNetwork.DISCOVER)
            // UnionPay: 62, 81
            prefix2 == 62 || prefix2 == 81 -> findByNetwork(CardNetwork.UNIONPAY)
            // Visa: 4
            digits.startsWith('4') -> findByNetwork(CardNetwork.VISA)
            else -> null
        }
    }

    /**
     * Resolves a card network spec using BIN prefix detection first, then falling back
     * to a textual network/issuer hint (useful when the card number is masked or omitted).
     */
    fun resolve(
        cardNumber: String? = null,
        networkHint: String? = null,
    ): CardNetworkVectorSpec? {
        return detectFromCardNumber(cardNumber) ?: matchName(networkHint)
    }
}
