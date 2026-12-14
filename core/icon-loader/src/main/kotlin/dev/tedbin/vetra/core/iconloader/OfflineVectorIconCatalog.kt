package dev.tedbin.vetra.core.iconloader

import java.net.URI

enum class OfflineIconCategory {
    DEVELOPER,
    CLOUD,
    BANKING,
    SOCIAL,
    GENERAL,
}

data class OfflineVectorIconSpec(
    val id: String,
    val displayName: String,
    val category: OfflineIconCategory,
    val accentColorArgb: Long,
    val monogram: String,
    val vectorPathData: String,
    val domains: Set<String>,
)

/**
 * Tier 2 embedded open-source offline vector icon catalog inspired by Stratum Auth.
 * Covers major web, cloud, banking, social, and developer domains with 100% offline matching
 * (exact domain and subdomain suffix matching) and compact 24x24 vector path primitives.
 */
object OfflineVectorIconCatalog {

    private const val PATH_CODE = "M8 7L3 12L8 17M16 7L21 12L16 17M14 4L10 20"
    private const val PATH_CLOUD = "M6 19H18C20.2 19 22 17.2 22 15C22 13 20.5 11.3 18.6 11C18 7.6 15.1 5 11.5 5C8.5 5 5.9 6.8 4.8 9.4C2.6 10 1 12 1 14.5C1 17 3.2 19 6 19Z"
    private const val PATH_BANK = "M3 10H21M5 10V18M10 10V18M14 10V18M19 10V18M2 20H22M12 3L2 8H22L12 3Z"
    private const val PATH_SOCIAL = "M20 4H4C2.9 4 2 4.9 2 6V16C2 17.1 2.9 18 4 18H8L12 21L16 18H20C21.1 18 22 17.1 22 16V6C22 4.9 21.1 4 20 4Z"
    private const val PATH_SHIELD = "M12 2L4 5V11C4 16.5 7.4 21.6 12 23C16.6 21.6 20 16.5 20 11V5L12 2Z"
    private const val PATH_GLOBE = "M12 2C6.5 2 2 6.5 2 12C2 17.5 6.5 22 12 22C17.5 22 22 17.5 22 12C22 6.5 17.5 2 12 2ZM2 12H22"

    private val catalogItems: List<OfflineVectorIconSpec> = listOf(
        // Developer & DevOps
        spec("github", "GitHub", OfflineIconCategory.DEVELOPER, 0xFF24292F, "GH", PATH_CODE, "github.com", "github.io"),
        spec("gitlab", "GitLab", OfflineIconCategory.DEVELOPER, 0xFFFC6D26, "GL", PATH_CODE, "gitlab.com"),
        spec("bitbucket", "Bitbucket", OfflineIconCategory.DEVELOPER, 0xFF0052CC, "BB", PATH_CODE, "bitbucket.org"),
        spec("docker", "Docker", OfflineIconCategory.DEVELOPER, 0xFF2496ED, "DK", PATH_CODE, "docker.com", "hub.docker.com"),
        spec("npm", "npm", OfflineIconCategory.DEVELOPER, 0xFFCB3837, "NP", PATH_CODE, "npmjs.com"),
        spec("pypi", "PyPI", OfflineIconCategory.DEVELOPER, 0xFF3775A9, "PY", PATH_CODE, "pypi.org"),
        spec("jetbrains", "JetBrains", OfflineIconCategory.DEVELOPER, 0xFF000000, "JB", PATH_CODE, "jetbrains.com"),
        spec("vercel", "Vercel", OfflineIconCategory.DEVELOPER, 0xFF111111, "VC", PATH_CODE, "vercel.com"),
        spec("linear", "Linear", OfflineIconCategory.DEVELOPER, 0xFF5E6AD2, "LN", PATH_CODE, "linear.app"),
        spec("atlassian", "Atlassian", OfflineIconCategory.DEVELOPER, 0xFF0052CC, "AT", PATH_CODE, "atlassian.com", "jira.com", "trello.com"),
        spec("stackoverflow", "Stack Overflow", OfflineIconCategory.DEVELOPER, 0xFFF48024, "SO", PATH_CODE, "stackoverflow.com"),
        spec("figma", "Figma", OfflineIconCategory.DEVELOPER, 0xFFA259FF, "FG", PATH_CODE, "figma.com"),
        spec("gitee", "Gitee", OfflineIconCategory.DEVELOPER, 0xFFC71D23, "GT", PATH_CODE, "gitee.com"),
        // Cloud & Infrastructure
        spec("aws", "AWS", OfflineIconCategory.CLOUD, 0xFFFF9900, "AW", PATH_CLOUD, "aws.amazon.com", "amazon.com"),
        spec("google", "Google", OfflineIconCategory.CLOUD, 0xFF4285F4, "G", PATH_CLOUD, "google.com", "gmail.com", "youtube.com"),
        spec("microsoft", "Microsoft", OfflineIconCategory.CLOUD, 0xFF0078D4, "MS", PATH_CLOUD, "microsoft.com", "live.com", "outlook.com", "azure.com"),
        spec("apple", "Apple", OfflineIconCategory.CLOUD, 0xFF1D1D1F, "AP", PATH_CLOUD, "apple.com", "icloud.com"),
        spec("cloudflare", "Cloudflare", OfflineIconCategory.CLOUD, 0xFFF38020, "CF", PATH_CLOUD, "cloudflare.com"),
        spec("digitalocean", "DigitalOcean", OfflineIconCategory.CLOUD, 0xFF0080FF, "DO", PATH_CLOUD, "digitalocean.com"),
        spec("hetzner", "Hetzner", OfflineIconCategory.CLOUD, 0xFFD50C2D, "HZ", PATH_CLOUD, "hetzner.com", "hetzner.de"),
        spec("oracle", "Oracle Cloud", OfflineIconCategory.CLOUD, 0xFFC74634, "OC", PATH_CLOUD, "oracle.com"),
        spec("aliyun", "Alibaba Cloud", OfflineIconCategory.CLOUD, 0xFFFF6A00, "AL", PATH_CLOUD, "aliyun.com", "alibabacloud.com"),
        spec("tencentcloud", "Tencent Cloud", OfflineIconCategory.CLOUD, 0xFF00A4FF, "TC", PATH_CLOUD, "cloud.tencent.com", "qq.com"),
        spec("huaweicloud", "Huawei Cloud", OfflineIconCategory.CLOUD, 0xFFC7000B, "HW", PATH_CLOUD, "huaweicloud.com"),
        spec("nextcloud", "Nextcloud", OfflineIconCategory.CLOUD, 0xFF0082C9, "NC", PATH_CLOUD, "nextcloud.com"),
        spec("synology", "Synology", OfflineIconCategory.CLOUD, 0xFF0072CE, "SY", PATH_CLOUD, "synology.com"),
        spec("tailscale", "Tailscale", OfflineIconCategory.CLOUD, 0xFF242424, "TS", PATH_SHIELD, "tailscale.com"),
        spec("dropbox", "Dropbox", OfflineIconCategory.CLOUD, 0xFF0061FF, "DB", PATH_CLOUD, "dropbox.com"),
        // Banking & Finance
        spec("stripe", "Stripe", OfflineIconCategory.BANKING, 0xFF635BFF, "ST", PATH_BANK, "stripe.com"),
        spec("paypal", "PayPal", OfflineIconCategory.BANKING, 0xFF003087, "PP", PATH_BANK, "paypal.com"),
        spec("chase", "Chase", OfflineIconCategory.BANKING, 0xFF117ACA, "CH", PATH_BANK, "chase.com"),
        spec("bofa", "Bank of America", OfflineIconCategory.BANKING, 0xFFE31837, "BA", PATH_BANK, "bankofamerica.com"),
        spec("citi", "Citibank", OfflineIconCategory.BANKING, 0xFF003B70, "CT", PATH_BANK, "citi.com", "citibank.com"),
        spec("hsbc", "HSBC", OfflineIconCategory.BANKING, 0xFFDB0011, "HS", PATH_BANK, "hsbc.com", "hsbc.com.hk"),
        spec("amex", "American Express", OfflineIconCategory.BANKING, 0xFF2E77BC, "AX", PATH_BANK, "americanexpress.com"),
        spec("wise", "Wise", OfflineIconCategory.BANKING, 0xFF9FE870, "WS", PATH_BANK, "wise.com"),
        spec("revolut", "Revolut", OfflineIconCategory.BANKING, 0xFF191C1F, "RV", PATH_BANK, "revolut.com"),
        spec("icbc", "ICBC", OfflineIconCategory.BANKING, 0xFFC7000B, "IC", PATH_BANK, "icbc.com.cn"),
        spec("cmb", "China Merchants Bank", OfflineIconCategory.BANKING, 0xFFD9232E, "CM", PATH_BANK, "cmbchina.com"),
        spec("boc", "Bank of China", OfflineIconCategory.BANKING, 0xFFA71E32, "BC", PATH_BANK, "boc.cn"),
        spec("ccb", "China Construction Bank", OfflineIconCategory.BANKING, 0xFF003B8F, "CC", PATH_BANK, "ccb.com"),
        spec("alipay", "Alipay", OfflineIconCategory.BANKING, 0xFF1677FF, "ZF", PATH_BANK, "alipay.com"),
        spec("coinbase", "Coinbase", OfflineIconCategory.BANKING, 0xFF0052FF, "CB", PATH_BANK, "coinbase.com"),
        // Social & Communication
        spec("discord", "Discord", OfflineIconCategory.SOCIAL, 0xFF5865F2, "DC", PATH_SOCIAL, "discord.com", "discord.gg"),
        spec("x", "X / Twitter", OfflineIconCategory.SOCIAL, 0xFF0F1419, "X", PATH_SOCIAL, "x.com", "twitter.com"),
        spec("reddit", "Reddit", OfflineIconCategory.SOCIAL, 0xFFFF4500, "RD", PATH_SOCIAL, "reddit.com"),
        spec("telegram", "Telegram", OfflineIconCategory.SOCIAL, 0xFF26A5E4, "TG", PATH_SOCIAL, "telegram.org", "t.me"),
        spec("signal", "Signal", OfflineIconCategory.SOCIAL, 0xFF3A76F0, "SG", PATH_SOCIAL, "signal.org"),
        spec("whatsapp", "WhatsApp", OfflineIconCategory.SOCIAL, 0xFF25D366, "WA", PATH_SOCIAL, "whatsapp.com"),
        spec("wechat", "WeChat", OfflineIconCategory.SOCIAL, 0xFF07C160, "WX", PATH_SOCIAL, "weixin.qq.com", "wechat.com"),
        spec("instagram", "Instagram", OfflineIconCategory.SOCIAL, 0xFFE4405F, "IG", PATH_SOCIAL, "instagram.com"),
        spec("facebook", "Facebook", OfflineIconCategory.SOCIAL, 0xFF1877F2, "FB", PATH_SOCIAL, "facebook.com", "meta.com"),
        spec("linkedin", "LinkedIn", OfflineIconCategory.SOCIAL, 0xFF0A66C2, "IN", PATH_SOCIAL, "linkedin.com"),
        spec("slack", "Slack", OfflineIconCategory.SOCIAL, 0xFF4A154B, "SL", PATH_SOCIAL, "slack.com"),
        spec("bilibili", "Bilibili", OfflineIconCategory.SOCIAL, 0xFF00A1D6, "BL", PATH_SOCIAL, "bilibili.com"),
        spec("zhihu", "Zhihu", OfflineIconCategory.SOCIAL, 0xFF0066FF, "ZH", PATH_SOCIAL, "zhihu.com"),
        // General Web, Gaming, Productivity & Security
        spec("proton", "Proton", OfflineIconCategory.GENERAL, 0xFF6D4AFF, "PR", PATH_SHIELD, "proton.me", "protonmail.com"),
        spec("bitwarden", "Bitwarden", OfflineIconCategory.GENERAL, 0xFF175DDC, "BW", PATH_SHIELD, "bitwarden.com"),
        spec("1password", "1Password", OfflineIconCategory.GENERAL, 0xFF0094F5, "1P", PATH_SHIELD, "1password.com"),
        spec("steam", "Steam", OfflineIconCategory.GENERAL, 0xFF1B2838, "SM", PATH_GLOBE, "steampowered.com", "steamcommunity.com"),
        spec("epicgames", "Epic Games", OfflineIconCategory.GENERAL, 0xFF2A2A2A, "EG", PATH_GLOBE, "epicgames.com"),
        spec("nintendo", "Nintendo", OfflineIconCategory.GENERAL, 0xFFE60012, "NT", PATH_GLOBE, "nintendo.com"),
        spec("playstation", "PlayStation", OfflineIconCategory.GENERAL, 0xFF003791, "PS", PATH_GLOBE, "playstation.com"),
        spec("netflix", "Netflix", OfflineIconCategory.GENERAL, 0xFFE50914, "NF", PATH_GLOBE, "netflix.com"),
        spec("spotify", "Spotify", OfflineIconCategory.GENERAL, 0xFF1DB954, "SP", PATH_GLOBE, "spotify.com"),
        spec("notion", "Notion", OfflineIconCategory.GENERAL, 0xFF191919, "NO", PATH_GLOBE, "notion.so", "notion.site"),
        spec("taobao", "Taobao", OfflineIconCategory.GENERAL, 0xFFFF5000, "TB", PATH_GLOBE, "taobao.com", "tmall.com"),
        spec("jd", "JD.com", OfflineIconCategory.GENERAL, 0xFFE1251B, "JD", PATH_GLOBE, "jd.com"),
        spec("baidu", "Baidu", OfflineIconCategory.GENERAL, 0xFF2932E1, "BD", PATH_GLOBE, "baidu.com"),
    )

    private val domainIndex: Map<String, OfflineVectorIconSpec> = buildMap {
        for (item in catalogItems) {
            for (domain in item.domains) {
                put(domain.lowercase(), item)
            }
        }
    }

    fun all(): List<OfflineVectorIconSpec> = catalogItems

    fun findById(id: String): OfflineVectorIconSpec? =
        catalogItems.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }

    fun matchHost(rawUrlOrDomain: String): OfflineVectorIconSpec? {
        val host = extractHost(rawUrlOrDomain) ?: return null
        domainIndex[host]?.let { return it }
        var remainder = host
        while (true) {
            val dot = remainder.indexOf('.')
            if (dot < 0 || dot + 1 >= remainder.length) break
            remainder = remainder.substring(dot + 1)
            domainIndex[remainder]?.let { return it }
        }
        return null
    }

    fun extractHost(rawUrlOrDomain: String): String? {
        val trimmed = rawUrlOrDomain.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("android://", ignoreCase = true) ||
            trimmed.startsWith("androidapp://", ignoreCase = true)
        ) {
            return null
        }
        val normalized = if ("://" in trimmed) trimmed else "https://$trimmed"
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.trim()?.trimEnd('.') ?: return null
        if (host.isEmpty() || '.' !in host) return null
        return host.removePrefix("www.")
    }

    private fun spec(
        id: String,
        displayName: String,
        category: OfflineIconCategory,
        accentColorArgb: Long,
        monogram: String,
        vectorPathData: String,
        vararg domains: String,
    ) = OfflineVectorIconSpec(
        id = id,
        displayName = displayName,
        category = category,
        accentColorArgb = accentColorArgb,
        monogram = monogram,
        vectorPathData = vectorPathData,
        domains = domains.toSet(),
    )
}
