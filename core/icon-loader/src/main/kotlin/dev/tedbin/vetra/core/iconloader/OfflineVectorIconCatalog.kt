package dev.tedbin.vetra.core.iconloader

import java.net.URI
import java.util.Locale

enum class OfflineIconCategory {
    DEVELOPER,
    CLOUD,
    BANKING,
    SOCIAL,
    GENERAL,
    AI_TECH,
    CRYPTO,
    ECOMMERCE,
    GAMING,
    STREAMING,
    PRODUCTIVITY,
    EMAIL,
    SECURITY,
    TRAVEL,
    TELECOM,
    EDUCATION,
}

data class OfflineVectorIconSpec(
    val id: String,
    val displayName: String,
    val category: OfflineIconCategory,
    val accentColorArgb: Long,
    val monogram: String,
    val vectorPathData: String,
    val domains: Set<String>,
    val aliases: Set<String> = emptySet(),
    val packageNames: Set<String> = emptySet(),
)

/**
 * Tier 2 embedded open-source offline brand vector icon catalog.
 *
 * Covers 320+ high-frequency global and APAC/Chinese services across developer tools, cloud,
 * banking, payments, crypto, social, e-commerce, gaming, streaming, productivity, email,
 * security, travel, telecom, and AI platforms with 100% offline matching by URL domain,
 * Android package name, or entry title.
 *
 * All [OfflineVectorIconSpec.vectorPathData] entries are closed, solid-fill 24x24 SVG paths
 * compatible with Android/Compose `PathParser`.
 */
object OfflineVectorIconCatalog {

    // --- Distinctive Flagship Brand Emblems (24x24 solid-fill SVG paths) ---
    private const val PATH_GITHUB = "M12 2C6.48 2 2 6.58 2 12.26C2 16.8 4.87 20.64 8.84 22C9.34 22.09 9.52 21.78 9.52 21.51C9.52 21.27 9.51 20.47 9.51 19.62C7 20.09 6.35 19 6.15 18.43C6.04 18.14 5.55 17.24 5.12 17C4.77 16.81 4.27 16.34 5.11 16.33C5.9 16.32 6.46 17.07 6.65 17.38C7.55 18.92 8.99 18.49 9.56 18.22C9.65 17.56 9.91 17.11 10.2 16.85C7.98 16.59 5.65 15.72 5.65 11.83C5.65 10.72 6.04 9.81 6.68 9.1C6.58 8.84 6.23 7.8 6.78 6.39C6.78 6.39 7.62 6.12 9.53 7.43C10.33 7.2 11.18 7.09 12.03 7.09C12.88 7.09 13.73 7.2 14.53 7.43C16.44 6.11 17.28 6.39 17.28 6.39C17.83 7.8 17.48 8.84 17.38 9.1C18.02 9.81 18.41 10.71 18.41 11.83C18.41 15.73 16.07 16.59 13.84 16.85C14.21 17.17 14.53 17.79 14.53 18.75C14.53 20.13 14.52 21.24 14.52 21.51C14.52 21.78 14.7 22.1 15.2 22C19.15 20.64 22 16.8 22 12.26C22 6.58 17.52 2 12 2Z"
    private const val PATH_GITLAB = "M22.65 14.39L12 22.13L1.35 14.39C0.9 14.06 0.72 13.48 0.89 12.95L2.12 9.16L4.57 1.62C4.7 1.22 5.26 1.22 5.39 1.62L7.84 9.16H16.16L18.61 1.62C18.74 1.22 19.3 1.22 19.43 1.62L21.88 9.16L23.11 12.95C23.28 13.48 23.1 14.06 22.65 14.39Z"
    private const val PATH_GOOGLE = "M21.35 11.1H12.18V13.83H18.69C18.36 17.64 15.19 19.27 12.19 19.27C8.36 19.27 5 16.25 5 12C5 7.9 8.2 4.73 12.2 4.73C15.29 4.73 17.1 6.7 17.1 6.7L19 4.72C19 4.72 16.56 2 12.1 2C6.42 2 2.03 6.8 2.03 12C2.03 17.05 6.16 22 12.25 22C17.6 22 21.5 18.33 21.5 12.91C21.5 11.76 21.35 11.1 21.35 11.1Z"
    private const val PATH_APPLE = "M18.71 19.5C17.88 20.74 17 21.95 15.66 21.97C14.32 22 13.89 21.18 12.37 21.18C10.84 21.18 10.37 21.95 9.1 22C7.79 22.05 6.8 20.68 5.96 19.47C4.25 17 2.94 12.45 4.7 9.39C5.57 7.87 7.13 6.91 8.82 6.88C10.1 6.86 11.32 7.75 12.11 7.75C12.89 7.75 14.37 6.68 15.92 6.84C16.57 6.87 18.39 7.1 19.56 8.82C19.47 8.88 17.39 10.1 17.41 12.63C17.44 15.65 20.06 16.66 20.09 16.67C20.06 16.74 19.67 18.11 18.71 19.5ZM13 3.5C13.73 2.67 14.94 2.04 15.94 2C16.07 3.17 15.6 4.35 14.9 5.19C14.21 6.04 13.07 6.7 11.95 6.61C11.8 5.46 12.36 4.26 13 3.5Z"
    private const val PATH_MICROSOFT = "M3 3H11.4V11.4H3V3ZM12.6 3H21V11.4H12.6V3ZM3 12.6H11.4V21H3V12.6ZM12.6 12.6H21V21H12.6V12.6Z"
    private const val PATH_VERCEL = "M12 3L22 20H2L12 3Z"
    private const val PATH_X = "M18.24 2.25H21.55L14.33 10.51L22.83 21.75H16.17L10.96 14.93L4.99 21.75H1.68L9.41 12.92L1.25 2.25H8.08L12.79 8.48L18.24 2.25ZM17.08 19.77H18.92L7.08 4.13H5.12L17.08 19.77Z"
    private const val PATH_TELEGRAM = "M21.9 4.3L18.7 19.4C18.46 20.47 17.83 20.73 16.94 20.23L12.06 16.63L9.7 18.9C9.44 19.16 9.22 19.38 8.71 19.38L9.06 14.42L18.08 6.27C18.47 5.92 18 5.73 17.47 6.08L6.32 13.1L1.52 11.6C0.48 11.27 0.46 10.56 1.74 10.06L20.5 2.83C21.37 2.51 22.13 3.04 21.9 4.3Z"
    private const val PATH_DISCORD = "M19.27 5.33C17.94 4.71 16.5 4.26 15 4C14.81 4.33 14.6 4.77 14.45 5.12C12.84 4.88 11.25 4.88 9.67 5.12C9.52 4.77 9.3 4.33 9.11 4C7.6 4.26 6.16 4.72 4.83 5.34C2.12 9.4 1.39 13.36 1.75 17.26C3.54 18.58 5.27 19.39 6.98 19.91C7.4 19.34 7.77 18.73 8.1 18.09C7.48 17.86 6.89 17.57 6.33 17.24C6.48 17.13 6.62 17.01 6.76 16.9C10.17 18.48 13.87 18.48 17.24 16.9C17.38 17.02 17.53 17.13 17.67 17.24C17.11 17.57 16.52 17.86 15.9 18.09C16.23 18.73 16.6 19.34 17.02 19.91C18.73 19.39 20.46 18.58 22.25 17.26C22.68 12.74 21.52 8.82 19.27 5.33ZM8.68 14.81C7.66 14.81 6.83 13.87 6.83 12.72C6.83 11.57 7.64 10.63 8.68 10.63C9.72 10.63 10.55 11.57 10.53 12.72C10.53 13.87 9.72 14.81 8.68 14.81ZM15.32 14.81C14.3 14.81 13.47 13.87 13.47 12.72C13.47 11.57 14.28 10.63 15.32 10.63C16.36 10.63 17.19 11.57 17.17 12.72C17.17 13.87 16.36 14.81 15.32 14.81Z"
    private const val PATH_YOUTUBE = "M21.58 7.19C21.35 6.33 20.67 5.65 19.81 5.42C18.25 5 12 5 12 5C12 5 5.75 5 4.19 5.42C3.33 5.65 2.65 6.33 2.42 7.19C2 8.75 2 12 2 12C2 12 2 15.25 2.42 16.81C2.65 17.67 3.33 18.35 4.19 18.58C5.75 19 12 19 12 19C12 19 18.25 19 19.81 18.58C20.67 18.35 21.35 17.67 21.58 16.81C22 15.25 22 12 22 12C22 12 22 8.75 21.58 7.19ZM10 15V9L15.2 12L10 15Z"
    private const val PATH_SPOTIFY = "M12 2C6.48 2 2 6.48 2 12C2 17.52 6.48 22 12 22C17.52 22 22 17.52 22 12C22 6.48 17.52 2 12 2ZM16.59 16.43C16.41 16.72 16.03 16.81 15.74 16.63C13.42 15.21 10.5 14.89 7.06 15.68C6.73 15.75 6.4 15.55 6.32 15.22C6.25 14.89 6.45 14.56 6.78 14.48C10.55 13.62 13.78 13.99 16.39 15.58C16.68 15.76 16.77 16.14 16.59 16.43ZM17.81 13.7C17.58 14.07 17.1 14.18 16.73 13.96C14.08 12.33 10.04 11.86 6.91 12.81C6.5 12.93 6.07 12.7 5.95 12.29C5.83 11.88 6.06 11.45 6.47 11.33C10.05 10.24 14.5 10.77 17.55 12.64C17.92 12.87 18.04 13.34 17.81 13.7ZM17.92 10.86C14.74 8.97 9.49 8.8 6.45 9.72C5.96 9.87 5.45 9.59 5.3 9.1C5.15 8.61 5.43 8.1 5.92 7.95C9.41 6.89 15.21 7.09 18.86 9.26C19.3 9.52 19.44 10.09 19.18 10.53C18.92 10.97 18.36 11.12 17.92 10.86Z"
    private const val PATH_NETFLIX = "M6 3H9.8L14.2 15.4V3H18V21H14.2L9.8 8.6V21H6V3Z"
    private const val PATH_STEAM = "M12 2C6.48 2 2 6.48 2 12C2 12.48 2.04 12.96 2.11 13.42L7.47 15.63C7.92 15.32 8.46 15.14 9.05 15.14C9.15 15.14 9.25 15.15 9.35 15.16L11.73 11.71V11.66C11.73 9.59 13.41 7.91 15.48 7.91C17.55 7.91 19.23 9.59 19.23 11.66C19.23 13.73 17.55 15.41 15.48 15.41H15.39L12 17.84C12 17.9 12.01 17.97 12.01 18.04C12.01 19.6 10.74 20.86 9.18 20.86C7.81 20.86 6.67 19.89 6.41 18.6L2.68 17.06C4.29 20.01 7.9 22 12 22C17.52 22 22 17.52 22 12C22 6.48 17.52 2 12 2ZM15.48 9.66C14.38 9.66 13.48 10.56 13.48 11.66C13.48 12.76 14.38 13.66 15.48 13.66C16.58 13.66 17.48 12.76 17.48 11.66C17.48 10.56 16.58 9.66 15.48 9.66Z"
    private const val PATH_SLACK = "M6 15C4.9 15 4 15.9 4 17C4 18.1 4.9 19 6 19C7.1 19 8 18.1 8 17V15H6ZM6 14C7.1 14 8 13.1 8 12C8 10.9 7.1 10 6 10H2C0.9 10 0 10.9 0 12C0 13.1 0.9 14 2 14H6ZM9 6C9 4.9 8.1 4 7 4C5.9 4 5 4.9 5 6C5 7.1 5.9 8 7 8H9V6ZM10 6C10 7.1 10.9 8 12 8C13.1 8 14 7.1 14 6V2C14 0.9 13.1 0 12 0C10.9 0 10 0.9 10 2V6ZM18 9C19.1 9 20 8.1 20 7C20 5.9 19.1 5 18 5C16.9 5 16 5.9 16 7V9H18ZM18 10C16.9 10 16 10.9 16 12C16 13.1 16.9 14 18 14H22C23.1 14 24 13.1 24 12C24 10.9 23.1 10 22 10H18ZM15 18C15 19.1 15.9 20 17 20C18.1 20 19 19.1 19 18C19 16.9 18.1 16 17 16H15V18ZM14 18C14 16.9 13.1 16 12 16C10.9 16 10 16.9 10 18V22C10 23.1 10.9 24 12 24C13.1 24 14 23.1 14 22V18Z"
    private const val PATH_FIGMA = "M8.5 2H12V9H8.5C6.57 9 5 7.43 5 5.5C5 3.57 6.57 2 8.5 2ZM12 2H15.5C17.43 2 19 3.57 19 5.5C19 7.43 17.43 9 15.5 9H12V2ZM8.5 9H12V16H8.5C6.57 16 5 14.43 5 12.5C5 10.57 6.57 9 8.5 9ZM15.5 9C17.43 9 19 10.57 19 12.5C19 14.43 17.43 16 15.5 16C13.57 16 12 14.43 12 12.5C12 10.57 13.57 9 15.5 9ZM8.5 16H12V19C12 20.66 10.66 22 9 22C7.34 22 6 20.66 6 19C6 17.34 7.12 16 8.5 16Z"
    private const val PATH_DROPBOX = "M6 3L12 6.8L6 10.6L0 6.8L6 3ZM18 3L24 6.8L18 10.6L12 6.8L18 3ZM0 14.4L6 10.6L12 14.4L6 18.2L0 14.4ZM18 10.6L24 14.4L18 18.2L12 14.4L18 10.6ZM6 19.4L12 15.6L18 19.4L12 23.2L6 19.4Z"
    private const val PATH_WECHAT = "M9.5 4C5.36 4 2 6.86 2 10.4C2 12.4 3.07 14.18 4.74 15.35L4 18L6.77 16.58C7.63 16.72 8.55 16.8 9.5 16.8C9.79 16.8 10.08 16.79 10.37 16.76C10.13 16.12 10 15.43 10 14.7C10 11.4 13.05 8.72 16.82 8.72C16.95 8.72 17.07 8.73 17.2 8.74C16.43 6.02 13.28 4 9.5 4ZM7.1 8.8C6.55 8.8 6.1 8.35 6.1 7.8C6.1 7.25 6.55 6.8 7.1 6.8C7.65 6.8 8.1 7.25 8.1 7.8C8.1 8.35 7.65 8.8 7.1 8.8ZM11.9 8.8C11.35 8.8 10.9 8.35 10.9 7.8C10.9 7.25 11.35 6.8 11.9 6.8C12.45 6.8 12.9 7.25 12.9 7.8C12.9 8.35 12.45 8.8 11.9 8.8ZM16.8 10C13.6 10 11 12.15 11 14.8C11 17.45 13.6 19.6 16.8 19.6C17.57 19.6 18.31 19.47 18.98 19.24L21.3 20.5L20.68 18.28C21.86 17.41 22.6 16.18 22.6 14.8C22.6 12.15 20 10 16.8 10ZM15 14C14.56 14 14.2 13.64 14.2 13.2C14.2 12.76 14.56 12.4 15 12.4C15.44 12.4 15.8 12.76 15.8 13.2C15.8 13.64 15.44 14 15 14ZM18.6 14C18.16 14 17.8 13.64 17.8 13.2C17.8 12.76 18.16 12.4 18.6 12.4C19.04 12.4 19.4 12.76 19.4 13.2C19.4 13.64 19.04 14 18.6 14Z"
    private const val PATH_BILIBILI = "M17.81 4.65L16.4 3.24L13.64 6H10.36L7.6 3.24L6.19 4.65L7.54 6H5C3.34 6 2 7.34 2 9V17C2 18.66 3.34 20 5 20H19C20.66 20 22 18.66 22 17V9C22 7.34 20.66 6 19 6H16.46L17.81 4.65ZM20 17C20 17.55 19.55 18 19 18H5C4.45 18 4 17.55 4 17V9C4 8.45 4.45 8 5 8H19C19.55 8 20 8.45 20 9V17ZM7.5 11H9.5V14.5H7.5V11ZM14.5 11H16.5V14.5H14.5V11Z"
    private const val PATH_ALIPAY = "M19 3H5C3.9 3 3 3.9 3 5V19C3 20.1 3.9 21 5 21H19C20.1 21 21 20.1 21 19V5C21 3.9 20.1 3 19 3ZM17.6 16.4C16.2 15.8 14.7 15.2 13.4 14.7C12.3 16.2 10.6 17.3 8.6 17.3C6.8 17.3 5.5 16.3 5.5 14.7C5.5 13.1 6.8 12.1 8.8 12.1C10.2 12.1 11.4 12.5 12.5 13C13.1 12.1 13.6 11.1 13.9 10H7.5V8.6H11.1V7.3H6.7V5.9H11.1V4.5H12.9V5.9H17.3V7.3H12.9V8.6H16.2C15.8 10.5 15 12.2 14 13.6C15.5 14.2 17 14.8 18.4 15.3L17.6 16.4ZM8.8 13.4C7.7 13.4 7 13.9 7 14.7C7 15.5 7.7 16 8.8 16C10.1 16 11.1 15.2 11.8 14.1C10.8 13.7 9.8 13.4 8.8 13.4Z"
    private const val PATH_PAYPAL = "M7.6 20H4.5C4.1 20 3.8 19.6 3.9 19.2L6.6 4.7C6.7 4.3 7 4 7.4 4H13.9C17.2 4 19.1 5.6 18.6 8.7C18.1 11.9 15.8 13.6 12.4 13.6H10.2L9.2 19.3C9.1 19.7 8.8 20 8.4 20H7.6ZM10.9 10.8H12.6C14.4 10.8 15.5 9.9 15.8 8.3C16 7 15.2 6.5 13.6 6.5H11.6L10.9 10.8Z"
    private const val PATH_REDDIT = "M12 2C6.48 2 2 6.48 2 12C2 17.52 6.48 22 12 22C17.52 22 22 17.52 22 12C22 6.48 17.52 2 12 2ZM18.67 13.15C18.71 13.39 18.73 13.64 18.73 13.9C18.73 16.82 15.72 19.19 12 19.19C8.28 19.19 5.27 16.82 5.27 13.9C5.27 13.65 5.29 13.4 5.33 13.16C4.76 12.9 4.36 12.33 4.36 11.66C4.36 10.74 5.11 10 6.02 10C6.46 10 6.86 10.17 7.16 10.46C8.32 9.65 9.9 9.13 11.66 9.07L12.53 5.01C12.57 4.82 12.76 4.69 12.95 4.73L15.77 5.33C16.05 4.78 16.62 4.4 17.28 4.4C18.2 4.4 18.95 5.15 18.95 6.07C18.95 6.99 18.2 7.74 17.28 7.74C16.38 7.74 15.64 7.03 15.61 6.14L13.19 5.62L12.46 9.06C14.19 9.14 15.73 9.66 16.87 10.46C17.17 10.17 17.57 10 18.01 10C18.92 10 19.67 10.74 19.67 11.66C19.67 12.33 19.26 12.9 18.67 13.15ZM9.25 12.25C8.56 12.25 8 12.81 8 13.5C8 14.19 8.56 14.75 9.25 14.75C9.94 14.75 10.5 14.19 10.5 13.5C10.5 12.81 9.94 12.25 9.25 12.25ZM14.75 12.25C14.06 12.25 13.5 12.81 13.5 13.5C13.5 14.19 14.06 14.75 14.75 14.75C15.44 14.75 16 14.19 16 13.5C16 12.81 15.44 12.25 14.75 12.25Z"
    private const val PATH_OPENAI = "M12 2L15.5 4.02V8.05L19 10.07V14.1L15.5 16.12V20.15L12 22.17L8.5 20.15V16.12L5 14.1V10.07L8.5 8.05V4.02L12 2ZM12 8.2L8.7 10.1V13.9L12 15.8L15.3 13.9V10.1L12 8.2Z"
    private const val PATH_SPARKLE = "M12 2L14.4 9.6L22 12L14.4 14.4L12 22L9.6 14.4L2 12L9.6 9.6L12 2Z"
    private const val PATH_NINTENDO = "M6 3H10.5V21H6C4.34 21 3 19.66 3 18V6C3 4.34 4.34 3 6 3ZM13.5 3H18C19.66 3 21 4.34 21 6V18C21 19.66 19.66 21 18 21H13.5V3ZM6.75 8.5C5.92 8.5 5.25 9.17 5.25 10C5.25 10.83 5.92 11.5 6.75 11.5C7.58 11.5 8.25 10.83 8.25 10C8.25 9.17 7.58 8.5 6.75 8.5ZM17.25 12.5C16.42 12.5 15.75 13.17 15.75 14C15.75 14.83 16.42 15.5 17.25 15.5C18.08 15.5 18.75 14.83 18.75 14C18.75 13.17 18.08 12.5 17.25 12.5Z"
    private const val PATH_BINANCE = "M12 2L15.8 5.8L14 7.6L12 5.6L10 7.6L8.2 5.8L12 2ZM5.8 8.2L7.6 10L5.6 12L7.6 14L5.8 15.8L2 12L5.8 8.2ZM18.2 8.2L22 12L18.2 15.8L16.4 14L18.4 12L16.4 10L18.2 8.2ZM12 9.4L14.6 12L12 14.6L9.4 12L12 9.4ZM12 18.4L14 16.4L15.8 18.2L12 22L8.2 18.2L10 16.4L12 18.4Z"
    private const val PATH_BITWARDEN = "M12 2L4 5V11.2C4 16.6 7.42 21.55 12 23C16.58 21.55 20 16.6 20 11.2V5L12 2ZM12 4.2L18 6.45V11.2C18 15.52 15.46 19.45 12 20.84V4.2Z"
    private const val PATH_NOTION = "M5 3H16L20 7V21H7L5 19V3ZM8 8V17H10.2V11.6L14 17H16.2V8H14V13.4L10.2 8H8Z"
    private const val PATH_INSTAGRAM = "M7.8 2H16.2C19.4 2 22 4.6 22 7.8V16.2C22 19.4 19.4 22 16.2 22H7.8C4.6 22 2 19.4 2 16.2V7.8C2 4.6 4.6 2 7.8 2ZM7.6 4C5.61 4 4 5.61 4 7.6V16.4C4 18.39 5.61 20 7.6 20H16.4C18.39 20 20 18.39 20 16.4V7.6C20 5.61 18.39 4 16.4 4H7.6ZM12 7C14.76 7 17 9.24 17 12C17 14.76 14.76 17 12 17C9.24 17 7 14.76 7 12C7 9.24 9.24 7 12 7ZM12 9C10.34 9 9 10.34 9 12C9 13.66 10.34 15 12 15C13.66 15 15 13.66 15 12C15 10.34 13.66 9 12 9ZM17.25 5.5C17.94 5.5 18.5 6.06 18.5 6.75C18.5 7.44 17.94 8 17.25 8C16.56 8 16 7.44 16 6.75C16 6.06 16.56 5.5 17.25 5.5Z"
    private const val PATH_LINKEDIN = "M19 3H5C3.9 3 3 3.9 3 5V19C3 20.1 3.9 21 5 21H19C20.1 21 21 20.1 21 19V5C21 3.9 20.1 3 19 3ZM8.5 18H6V10H8.5V18ZM7.25 8.85C6.45 8.85 5.8 8.2 5.8 7.4C5.8 6.6 6.45 5.95 7.25 5.95C8.05 5.95 8.7 6.6 8.7 7.4C8.7 8.2 8.05 8.85 7.25 8.85ZM18 18H15.5V13.8C15.5 12.7 15.1 12 14.1 12C13.3 12 12.85 12.55 12.65 13.08C12.58 13.25 12.55 13.5 12.55 13.75V18H10.05V10H12.55V11.15C12.92 10.58 13.6 9.8 15.05 9.8C16.85 9.8 18 10.95 18 13.45V18Z"

    // --- Crisp Geometric Category Emblems (24x24 solid-fill SVG paths) ---
    private const val PATH_CODE = "M9.4 16.6L4.8 12L9.4 7.4L8 6L2 12L8 18L9.4 16.6ZM14.6 16.6L19.2 12L14.6 7.4L16 6L22 12L16 18L14.6 16.6Z"
    private const val PATH_TERMINAL = "M4 4H20C21.1 4 22 4.9 22 6V18C22 19.1 21.1 20 20 20H4C2.9 20 2 19.1 2 18V6C2 4.9 2.9 4 4 4ZM4 8V18H20V8H4ZM6.5 10.5L10 13L6.5 15.5L5.5 14.3L7.5 13L5.5 11.7L6.5 10.5ZM11 14.5H17V16H11V14.5Z"
    private const val PATH_DATABASE = "M12 3C7.58 3 4 4.79 4 7V17C4 19.21 7.58 21 12 21C16.42 21 20 19.21 20 17V7C20 4.79 16.42 3 12 3ZM12 5C15.31 5 18 6.12 18 7C18 7.88 15.31 9 12 9C8.69 9 6 7.88 6 7C6 6.12 8.69 5 12 5ZM18 17C18 17.88 15.31 19 12 19C8.69 19 6 17.88 6 17V14.5C7.64 15.44 9.73 16 12 16C14.27 16 16.36 15.44 18 14.5V17ZM18 12C18 12.88 15.31 14 12 14C8.69 14 6 12.88 6 12V9.5C7.64 10.44 9.73 11 12 11C14.27 11 16.36 10.44 18 9.5V12Z"
    private const val PATH_CLOUD = "M19.35 10.04C18.67 6.59 15.64 4 12 4C9.11 4 6.6 5.64 5.35 8.04C2.34 8.36 0 10.91 0 14C0 17.31 2.69 20 6 20H19C21.76 20 24 17.76 24 15C24 12.36 21.95 10.22 19.35 10.04Z"
    private const val PATH_SERVER = "M4 4H20C21.1 4 22 4.9 22 6V9C22 10.1 21.1 11 20 11H4C2.9 11 2 10.1 2 9V6C2 4.9 2.9 4 4 4ZM6 6.5V8.5H8V6.5H6ZM4 13H20C21.1 13 22 13.9 22 15V18C22 19.1 21.1 20 20 20H4C2.9 20 2 19.1 2 18V15C2 13.9 2.9 13 4 13ZM6 15.5V17.5H8V15.5H6Z"
    private const val PATH_BANK = "M4 10V17H7V10H4ZM10.5 10V17H13.5V10H10.5ZM2 22H22V19H2V22ZM17 10V17H20V10H17ZM12 2L2 7V9H22V7L12 2Z"
    private const val PATH_CARD = "M20 4H4C2.89 4 2.01 4.89 2.01 6L2 18C2 19.11 2.89 20 4 20H20C21.11 20 22 19.11 22 18V6C22 4.89 21.11 4 20 4ZM20 18H4V12H20V18ZM20 8H4V6H20V8Z"
    private const val PATH_WALLET = "M21 7H5C4.45 7 4 6.55 4 6C4 5.45 4.45 5 5 5H19V3H5C3.34 3 2 4.34 2 6V18C2 19.66 3.34 21 5 21H21C22.1 21 23 20.1 23 19V9C23 7.9 22.1 7 21 7ZM18 15.5C17.17 15.5 16.5 14.83 16.5 14C16.5 13.17 17.17 12.5 18 12.5C18.83 12.5 19.5 13.17 19.5 14C19.5 14.83 18.83 15.5 18 15.5Z"
    private const val PATH_CRYPTO = "M12 2L3 7V17L12 22L21 17V7L12 2ZM12 4.3L18.5 7.9L12 11.5L5.5 7.9L12 4.3ZM5 10L11 13.3V19.6L5 16.3V10ZM13 19.6V13.3L19 10V16.3L13 19.6Z"
    private const val PATH_SOCIAL = "M20 2H4C2.9 2 2 2.9 2 4V22L6 18H20C21.1 18 22 17.1 22 16V4C22 2.9 21.1 2 20 2ZM7 9H17V11H7V9ZM14 14H7V12H14V14ZM17 8H7V6H17V8Z"
    private const val PATH_SHIELD = "M12 2L4 5V11.09C4 16.14 7.41 20.85 12 22C16.59 20.85 20 16.14 20 11.09V5L12 2ZM10 16.5L6.5 13L7.91 11.59L10 13.67L16.09 7.58L17.5 9L10 16.5Z"
    private const val PATH_KEY = "M12.65 10C11.83 7.67 9.61 6 7 6C3.69 6 1 8.69 1 12C1 15.31 3.69 18 7 18C9.61 18 11.83 16.33 12.65 14H17V18H21V14H23V10H12.65ZM7 14C5.9 14 5 13.1 5 12C5 10.9 5.9 10 7 10C8.1 10 9 10.9 9 12C9 13.1 8.1 14 7 14Z"
    private const val PATH_SHOP = "M18 6H16C16 3.79 14.21 2 12 2C9.79 2 8 3.79 8 6H6C4.9 6 4 6.9 4 8V20C4 21.1 4.9 22 6 22H18C19.1 22 20 21.1 20 20V8C20 6.9 19.1 6 18 6ZM12 4C13.1 4 14 4.9 14 6H10C10 4.9 10.9 4 12 4ZM12 13C9.24 13 7 10.76 7 8H9C9 9.66 10.34 11 12 11C13.66 11 15 9.66 15 8H17C17 10.76 14.76 13 12 13Z"
    private const val PATH_GAME = "M21 6H3C1.9 6 1 6.9 1 8V16C1 17.1 1.9 18 3 18H21C22.1 18 23 17.1 23 16V8C23 6.9 22.1 6 21 6ZM11 13H8V16H6V13H3V11H6V8H8V11H11V13ZM15.5 15C14.67 15 14 14.33 14 13.5C14 12.67 14.67 12 15.5 12C16.33 12 17 12.67 17 13.5C17 14.33 16.33 15 15.5 15ZM19.5 12C18.67 12 18 11.33 18 10.5C18 9.67 18.67 9 19.5 9C20.33 9 21 9.67 21 10.5C21 11.33 20.33 12 19.5 12Z"
    private const val PATH_PLAY = "M12 2C6.48 2 2 6.48 2 12C2 17.52 6.48 22 12 22C17.52 22 22 17.52 22 12C22 6.48 17.52 2 12 2ZM10 16.5V7.5L16 12L10 16.5Z"
    private const val PATH_MUSIC = "M12 3V13.55C11.41 13.21 10.73 13 10 13C7.79 13 6 14.79 6 17C6 19.21 7.79 21 10 21C12.21 21 14 19.21 14 17V7H18V3H12Z"
    private const val PATH_MAIL = "M20 4H4C2.9 4 2 4.9 2 6V18C2 19.1 2.9 20 4 20H20C21.1 20 22 19.1 22 18V6C22 4.9 21.1 4 20 4ZM20 8L12 13L4 8V6L12 11L20 6V8Z"
    private const val PATH_DOC = "M14 2H6C4.9 2 4 2.9 4 4V20C4 21.1 4.9 22 6 22H18C19.1 22 20 21.1 20 20V8L14 2ZM16 18H8V16H16V18ZM16 14H8V12H16V14ZM13 9V3.5L18.5 9H13Z"
    private const val PATH_TRAVEL = "M21 16V14L13 9V3.5C13 2.67 12.33 2 11.5 2C10.67 2 10 2.67 10 3.5V9L2 14V16L10 13.5V19L8 20.5V22L11.5 21L15 22V20.5L13 19V13.5L21 16Z"
    private const val PATH_HOTEL = "M7 13C8.66 13 10 11.66 10 10C10 8.34 8.66 7 7 7C5.34 7 4 8.34 4 10C4 11.66 5.34 13 7 13ZM19 7H11V14H3V5H1V20H3V17H21V20H23V11C23 8.79 21.21 7 19 7Z"
    private const val PATH_CAR = "M18.92 6.01C18.72 5.42 18.16 5 17.5 5H6.5C5.84 5 5.29 5.42 5.08 6.01L3 12V20C3 20.55 3.45 21 4 21H5C5.55 21 6 20.55 6 20V19H18V20C18 20.55 18.45 21 19 21H20C20.55 21 21 20.55 21 20V12L18.92 6.01ZM6.5 16C5.67 16 5 15.33 5 14.5C5 13.67 5.67 13 6.5 13C7.33 13 8 13.67 8 14.5C8 15.33 7.33 16 6.5 16ZM17.5 16C16.67 16 16 15.33 16 14.5C16 13.67 16.67 13 17.5 13C18.33 13 19 13.67 19 14.5C19 15.33 18.33 16 17.5 16ZM5 11L6.5 6.5H17.5L19 11H5Z"
    private const val PATH_TELECOM = "M12 2C6.48 2 2 6.48 2 12C2 17.52 6.48 22 12 22C17.52 22 22 17.52 22 12C22 6.48 17.52 2 12 2ZM12 6C15.31 6 18 8.69 18 12H16C16 9.79 14.21 8 12 8C9.79 8 8 9.79 8 12H6C6 8.69 8.69 6 12 6ZM12 10C13.1 10 14 10.9 14 12C14 13.1 13.1 14 12 14C10.9 14 10 13.1 10 12C10 10.9 10.9 10 12 10Z"
    private const val PATH_BOOK = "M18 2H6C4.9 2 4 2.9 4 4V20C4 21.1 4.9 22 6 22H18C19.1 22 20 21.1 20 20V4C20 2.9 19.1 2 18 2ZM6 4H11V12L8.5 10.5L6 12V4Z"
    private const val PATH_GLOBE = "M12 2C6.48 2 2 6.48 2 12C2 17.52 6.48 22 12 22C17.52 22 22 17.52 22 12C22 6.48 17.52 2 12 2ZM11 19.93C7.05 19.44 4 16.08 4 12C4 11.38 4.08 10.79 4.21 10.21L9 15V16C9 17.1 9.9 18 11 18V19.93ZM17.9 17.39C17.64 16.58 16.9 16 16 16H15V13C15 12.45 14.55 12 14 12H8V10H10C10.55 10 11 9.55 11 9V7H13C14.1 7 15 6.1 15 5V4.59C17.93 5.78 20 8.65 20 12C20 14.08 19.2 15.97 17.9 17.39Z"
    private const val PATH_DEVICE = "M17 1.01L7 1C5.9 1 5 1.9 5 3V21C5 22.1 5.9 23 7 23H17C18.1 23 19 22.1 19 21V3C19 1.9 18.1 1.01 17 1.01ZM17 19H7V5H17V19Z"
    private const val PATH_VIDEO = "M17 10.5V7C17 6.45 16.55 6 16 6H4C3.45 6 3 6.45 3 7V17C3 17.55 3.45 18 4 18H16C16.55 18 17 17.55 17 17V13.5L21 17.5V6.5L17 10.5Z"
    private const val PATH_FOOD = "M11 9H9V2H7V9H5V2H3V9C3 11.12 4.66 12.84 6.75 12.97V22H9.25V12.97C11.34 12.84 13 11.12 13 9V2H11V9ZM16 6V14H18.5V22H21V2C18.24 2 16 4.24 16 6Z"
    private const val PATH_VPN = "M12 1L3 5V11C3 16.55 6.84 21.74 12 23C17.16 21.74 21 16.55 21 11V5L12 1ZM12 7C13.66 7 15 8.34 15 10V11H16V17H8V11H9V10C9 8.34 10.34 7 12 7ZM12 8.8C11.34 8.8 10.8 9.34 10.8 10V11H13.2V10C13.2 9.34 12.66 8.8 12 8.8Z"

    private val catalogItems: List<OfflineVectorIconSpec> = buildList {
        addAll(developerSpecs())
        addAll(cloudSpecs())
        addAll(bankingSpecs())
        addAll(cryptoSpecs())
        addAll(socialSpecs())
        addAll(ecommerceSpecs())
        addAll(gamingSpecs())
        addAll(streamingSpecs())
        addAll(productivitySpecs())
        addAll(emailSpecs())
        addAll(securitySpecs())
        addAll(travelSpecs())
        addAll(telecomAndEducationSpecs())
        addAll(techAndAiSpecs())
    }

    private fun developerSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("github", "GitHub", OfflineIconCategory.DEVELOPER, 0xFF24292F, "G", PATH_GITHUB, setOf("github.com", "github.io", "githubusercontent.com"), setOf("github", "github enterprise", "gh"), setOf("com.github.android")),
        spec("gitlab", "GitLab", OfflineIconCategory.DEVELOPER, 0xFFFC6D26, "G", PATH_GITLAB, setOf("gitlab.com", "gitlab.io"), setOf("gitlab", "gitlab enterprise")),
        spec("bitbucket", "Bitbucket", OfflineIconCategory.DEVELOPER, 0xFF0052CC, "B", PATH_CODE, setOf("bitbucket.org"), setOf("bitbucket")),
        spec("gitee", "Gitee", OfflineIconCategory.DEVELOPER, 0xFFC71D23, "G", PATH_CODE, setOf("gitee.com"), setOf("gitee", "码云")),
        spec("codeberg", "Codeberg", OfflineIconCategory.DEVELOPER, 0xFF2185D0, "C", PATH_CODE, setOf("codeberg.org"), setOf("codeberg")),
        spec("sourcehut", "SourceHut", OfflineIconCategory.DEVELOPER, 0xFF2B2B2B, "S", PATH_TERMINAL, setOf("sr.ht", "sourcehut.org"), setOf("sourcehut")),
        spec("docker", "Docker", OfflineIconCategory.DEVELOPER, 0xFF2496ED, "D", PATH_SERVER, setOf("docker.com", "hub.docker.com"), setOf("docker", "docker hub")),
        spec("kubernetes", "Kubernetes", OfflineIconCategory.DEVELOPER, 0xFF326CE5, "K", PATH_SERVER, setOf("kubernetes.io", "k8s.io"), setOf("kubernetes", "k8s")),
        spec("npm", "npm", OfflineIconCategory.DEVELOPER, 0xFFCB3837, "N", PATH_CODE, setOf("npmjs.com", "npmjs.org"), setOf("npm", "npmjs")),
        spec("pypi", "PyPI", OfflineIconCategory.DEVELOPER, 0xFF3775A9, "P", PATH_CODE, setOf("pypi.org", "python.org"), setOf("pypi", "python")),
        spec("crates", "Crates.io", OfflineIconCategory.DEVELOPER, 0xFFDEA584, "R", PATH_CODE, setOf("crates.io", "rust-lang.org"), setOf("crates.io", "rust", "cargo")),
        spec("maven", "Maven Central", OfflineIconCategory.DEVELOPER, 0xFFC71A36, "M", PATH_CODE, setOf("mvnrepository.com", "central.sonatype.com", "sonatype.org"), setOf("maven", "sonatype")),
        spec("rubygems", "RubyGems", OfflineIconCategory.DEVELOPER, 0xFFE9573F, "R", PATH_CODE, setOf("rubygems.org"), setOf("rubygems")),
        spec("nuget", "NuGet", OfflineIconCategory.DEVELOPER, 0xFF004880, "N", PATH_CODE, setOf("nuget.org"), setOf("nuget")),
        spec("packagist", "Packagist", OfflineIconCategory.DEVELOPER, 0xFFF28D1A, "P", PATH_CODE, setOf("packagist.org"), setOf("packagist", "composer")),
        spec("jetbrains", "JetBrains", OfflineIconCategory.DEVELOPER, 0xFF000000, "J", PATH_TERMINAL, setOf("jetbrains.com"), setOf("jetbrains", "intellij", "pycharm", "webstorm")),
        spec("vscode", "VS Code", OfflineIconCategory.DEVELOPER, 0xFF007ACC, "V", PATH_CODE, setOf("code.visualstudio.com", "visualstudio.com"), setOf("vs code", "visual studio", "vscode")),
        spec("cursor", "Cursor", OfflineIconCategory.DEVELOPER, 0xFF1F2328, "C", PATH_TERMINAL, setOf("cursor.com", "cursor.sh"), setOf("cursor", "cursor ai")),
        spec("replit", "Replit", OfflineIconCategory.DEVELOPER, 0xFFF26207, "R", PATH_CODE, setOf("replit.com"), setOf("replit")),
        spec("codesandbox", "CodeSandbox", OfflineIconCategory.DEVELOPER, 0xFF151515, "C", PATH_CODE, setOf("codesandbox.io"), setOf("codesandbox")),
        spec("stackblitz", "StackBlitz", OfflineIconCategory.DEVELOPER, 0xFF1389FD, "S", PATH_CODE, setOf("stackblitz.com"), setOf("stackblitz")),
        spec("vercel", "Vercel", OfflineIconCategory.DEVELOPER, 0xFF111111, "V", PATH_VERCEL, setOf("vercel.com", "vercel.app"), setOf("vercel")),
        spec("netlify", "Netlify", OfflineIconCategory.DEVELOPER, 0xFF00C7B7, "N", PATH_CLOUD, setOf("netlify.com", "netlify.app"), setOf("netlify")),
        spec("render", "Render", OfflineIconCategory.DEVELOPER, 0xFF46E3B7, "R", PATH_CLOUD, setOf("render.com"), setOf("render")),
        spec("flyio", "Fly.io", OfflineIconCategory.DEVELOPER, 0xFF7B3FE4, "F", PATH_CLOUD, setOf("fly.io"), setOf("fly.io", "flyio")),
        spec("railway", "Railway", OfflineIconCategory.DEVELOPER, 0xFF0B0D0E, "R", PATH_SERVER, setOf("railway.app", "railway.com"), setOf("railway")),
        spec("heroku", "Heroku", OfflineIconCategory.DEVELOPER, 0xFF430098, "H", PATH_CLOUD, setOf("heroku.com"), setOf("heroku")),
        spec("supabase", "Supabase", OfflineIconCategory.DEVELOPER, 0xFF3ECF8E, "S", PATH_DATABASE, setOf("supabase.com", "supabase.io"), setOf("supabase")),
        spec("firebase", "Firebase", OfflineIconCategory.DEVELOPER, 0xFFFFCA28, "F", PATH_DATABASE, setOf("firebase.google.com", "firebase.com"), setOf("firebase")),
        spec("planetscale", "PlanetScale", OfflineIconCategory.DEVELOPER, 0xFF111111, "P", PATH_DATABASE, setOf("planetscale.com"), setOf("planetscale")),
        spec("neon", "Neon", OfflineIconCategory.DEVELOPER, 0xFF00E599, "N", PATH_DATABASE, setOf("neon.tech"), setOf("neon db", "neon")),
        spec("mongodb", "MongoDB", OfflineIconCategory.DEVELOPER, 0xFF47A248, "M", PATH_DATABASE, setOf("mongodb.com"), setOf("mongodb", "mongo")),
        spec("redis", "Redis", OfflineIconCategory.DEVELOPER, 0xFFDC382D, "R", PATH_DATABASE, setOf("redis.io", "redis.com"), setOf("redis")),
        spec("elastic", "Elastic", OfflineIconCategory.DEVELOPER, 0xFF005571, "E", PATH_DATABASE, setOf("elastic.co"), setOf("elastic", "elasticsearch")),
        spec("sentry", "Sentry", OfflineIconCategory.DEVELOPER, 0xFF362D59, "S", PATH_SHIELD, setOf("sentry.io"), setOf("sentry")),
        spec("datadog", "Datadog", OfflineIconCategory.DEVELOPER, 0xFF632CA6, "D", PATH_SERVER, setOf("datadoghq.com"), setOf("datadog")),
        spec("grafana", "Grafana", OfflineIconCategory.DEVELOPER, 0xFFF46800, "G", PATH_SERVER, setOf("grafana.com"), setOf("grafana")),
        spec("pagerduty", "PagerDuty", OfflineIconCategory.DEVELOPER, 0xFF06AC38, "P", PATH_TELECOM, setOf("pagerduty.com"), setOf("pagerduty")),
        spec("linear", "Linear", OfflineIconCategory.DEVELOPER, 0xFF5E6AD2, "L", PATH_CODE, setOf("linear.app"), setOf("linear")),
        spec("atlassian", "Atlassian", OfflineIconCategory.DEVELOPER, 0xFF0052CC, "A", PATH_CODE, setOf("atlassian.com", "jira.com", "trello.com", "atlassian.net"), setOf("atlassian", "jira", "trello", "confluence")),
        spec("stackoverflow", "Stack Overflow", OfflineIconCategory.DEVELOPER, 0xFFF48024, "S", PATH_CODE, setOf("stackoverflow.com", "stackexchange.com"), setOf("stack overflow", "stackoverflow")),
        spec("figma", "Figma", OfflineIconCategory.DEVELOPER, 0xFFA259FF, "F", PATH_FIGMA, setOf("figma.com"), setOf("figma"), setOf("com.figma.mirror")),
        spec("framer", "Framer", OfflineIconCategory.DEVELOPER, 0xFF0055FF, "F", PATH_CODE, setOf("framer.com"), setOf("framer")),
        spec("postman", "Postman", OfflineIconCategory.DEVELOPER, 0xFFFF6C37, "P", PATH_TERMINAL, setOf("postman.com", "getpostman.com"), setOf("postman")),
        spec("hashicorp", "HashiCorp", OfflineIconCategory.DEVELOPER, 0xFF7B42BC, "H", PATH_SERVER, setOf("hashicorp.com", "terraform.io"), setOf("hashicorp", "terraform")),
        spec("circleci", "CircleCI", OfflineIconCategory.DEVELOPER, 0xFF343434, "C", PATH_TERMINAL, setOf("circleci.com"), setOf("circleci")),
        spec("algolia", "Algolia", OfflineIconCategory.DEVELOPER, 0xFF003DFF, "A", PATH_DATABASE, setOf("algolia.com"), setOf("algolia")),
        spec("twilio", "Twilio", OfflineIconCategory.DEVELOPER, 0xFFF22F46, "T", PATH_TELECOM, setOf("twilio.com"), setOf("twilio")),
        spec("sendgrid", "SendGrid", OfflineIconCategory.DEVELOPER, 0xFF1A82E2, "S", PATH_MAIL, setOf("sendgrid.com"), setOf("sendgrid")),
        spec("resend", "Resend", OfflineIconCategory.DEVELOPER, 0xFF111111, "R", PATH_MAIL, setOf("resend.com"), setOf("resend")),
        spec("deno", "Deno", OfflineIconCategory.DEVELOPER, 0xFF111111, "D", PATH_TERMINAL, setOf("deno.com", "deno.land"), setOf("deno")),
        spec("launchdarkly", "LaunchDarkly", OfflineIconCategory.DEVELOPER, 0xFF3DD6F5, "L", PATH_CODE, setOf("launchdarkly.com"), setOf("launchdarkly")),
        spec("csdn", "CSDN", OfflineIconCategory.DEVELOPER, 0xFFFC5531, "C", PATH_CODE, setOf("csdn.net"), setOf("csdn")),
        spec("juejin", "Juejin", OfflineIconCategory.DEVELOPER, 0xFF1E80FF, "J", PATH_CODE, setOf("juejin.cn"), setOf("juejin", "掘金")),
        spec("cnblogs", "CNBlogs", OfflineIconCategory.DEVELOPER, 0xFF2B6CB0, "C", PATH_CODE, setOf("cnblogs.com"), setOf("cnblogs", "博客园")),
    )

    private fun cloudSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("aws", "AWS", OfflineIconCategory.CLOUD, 0xFFFF9900, "A", PATH_CLOUD, setOf("aws.amazon.com", "amazonaws.com"), setOf("aws", "amazon web services")),
        spec("google", "Google", OfflineIconCategory.CLOUD, 0xFF4285F4, "G", PATH_GOOGLE, setOf("google.com", "google.co.jp", "google.co.uk", "google.com.sg", "google.com.hk", "accounts.google.com"), setOf("google", "google account"), setOf("com.google.android.googlequicksearchbox", "com.google.android.apps.docs")),
        spec("gcp", "Google Cloud", OfflineIconCategory.CLOUD, 0xFF4285F4, "G", PATH_CLOUD, setOf("cloud.google.com", "console.cloud.google.com"), setOf("google cloud", "gcp")),
        spec("microsoft", "Microsoft", OfflineIconCategory.CLOUD, 0xFF0078D4, "M", PATH_MICROSOFT, setOf("microsoft.com", "live.com", "azure.com", "office.com", "microsoftonline.com"), setOf("microsoft", "azure", "microsoft 365", "onedrive"), setOf("com.microsoft.skydrive", "com.microsoft.office.officehubrow")),
        spec("apple", "Apple", OfflineIconCategory.CLOUD, 0xFF1D1D1F, "A", PATH_APPLE, setOf("apple.com", "icloud.com", "appleid.apple.com"), setOf("apple", "apple id", "icloud")),
        spec("cloudflare", "Cloudflare", OfflineIconCategory.CLOUD, 0xFFF38020, "C", PATH_CLOUD, setOf("cloudflare.com", "dash.cloudflare.com", "pages.dev"), setOf("cloudflare")),
        spec("digitalocean", "DigitalOcean", OfflineIconCategory.CLOUD, 0xFF0080FF, "D", PATH_CLOUD, setOf("digitalocean.com"), setOf("digitalocean")),
        spec("hetzner", "Hetzner", OfflineIconCategory.CLOUD, 0xFFD50C2D, "H", PATH_SERVER, setOf("hetzner.com", "hetzner.de", "hetzner.cloud"), setOf("hetzner")),
        spec("linode", "Linode", OfflineIconCategory.CLOUD, 0xFF00A95C, "L", PATH_SERVER, setOf("linode.com", "akamai.com"), setOf("linode", "akamai")),
        spec("vultr", "Vultr", OfflineIconCategory.CLOUD, 0xFF007BFC, "V", PATH_SERVER, setOf("vultr.com"), setOf("vultr")),
        spec("ovhcloud", "OVHcloud", OfflineIconCategory.CLOUD, 0xFF123F6D, "O", PATH_CLOUD, setOf("ovhcloud.com", "ovh.com"), setOf("ovh", "ovhcloud")),
        spec("oracle", "Oracle Cloud", OfflineIconCategory.CLOUD, 0xFFC74634, "O", PATH_CLOUD, setOf("oracle.com"), setOf("oracle", "oracle cloud", "oci")),
        spec("ibm", "IBM Cloud", OfflineIconCategory.CLOUD, 0xFF052FAD, "I", PATH_CLOUD, setOf("ibm.com"), setOf("ibm", "ibm cloud")),
        spec("scaleway", "Scaleway", OfflineIconCategory.CLOUD, 0xFF4F0599, "S", PATH_CLOUD, setOf("scaleway.com"), setOf("scaleway")),
        spec("aliyun", "Alibaba Cloud", OfflineIconCategory.CLOUD, 0xFFFF6A00, "A", PATH_CLOUD, setOf("aliyun.com", "alibabacloud.com"), setOf("aliyun", "alibaba cloud", "阿里云"), setOf("com.alibaba.aliyun")),
        spec("tencentcloud", "Tencent Cloud", OfflineIconCategory.CLOUD, 0xFF00A4FF, "T", PATH_CLOUD, setOf("cloud.tencent.com", "dnspod.cn"), setOf("tencent cloud", "腾讯云", "dnspod")),
        spec("huaweicloud", "Huawei Cloud", OfflineIconCategory.CLOUD, 0xFFC7000B, "H", PATH_CLOUD, setOf("huaweicloud.com"), setOf("huawei cloud", "华为云")),
        spec("volcengine", "Volcengine", OfflineIconCategory.CLOUD, 0xFF1664FF, "V", PATH_CLOUD, setOf("volcengine.com"), setOf("volcengine", "火山引擎")),
        spec("qiniu", "Qiniu Cloud", OfflineIconCategory.CLOUD, 0xFF00AAE7, "Q", PATH_CLOUD, setOf("qiniu.com"), setOf("qiniu", "七牛云")),
        spec("upyun", "Upyun", OfflineIconCategory.CLOUD, 0xFF00B4F0, "U", PATH_CLOUD, setOf("upyun.com"), setOf("upyun", "又拍云")),
        spec("namecheap", "Namecheap", OfflineIconCategory.CLOUD, 0xFFDE3723, "N", PATH_GLOBE, setOf("namecheap.com"), setOf("namecheap")),
        spec("godaddy", "GoDaddy", OfflineIconCategory.CLOUD, 0xFF1BDBDB, "G", PATH_GLOBE, setOf("godaddy.com"), setOf("godaddy")),
        spec("porkbun", "Porkbun", OfflineIconCategory.CLOUD, 0xFFEF7878, "P", PATH_GLOBE, setOf("porkbun.com"), setOf("porkbun")),
        spec("gandi", "Gandi", OfflineIconCategory.CLOUD, 0xFF42B5E5, "G", PATH_GLOBE, setOf("gandi.net"), setOf("gandi")),
        spec("nextcloud", "Nextcloud", OfflineIconCategory.CLOUD, 0xFF0082C9, "N", PATH_CLOUD, setOf("nextcloud.com"), setOf("nextcloud"), setOf("com.nextcloud.client")),
        spec("synology", "Synology", OfflineIconCategory.CLOUD, 0xFF0072CE, "S", PATH_SERVER, setOf("synology.com", "quickconnect.to"), setOf("synology", "群晖"), setOf("com.synology.dsfinder")),
        spec("qnap", "QNAP", OfflineIconCategory.CLOUD, 0xFF0066B3, "Q", PATH_SERVER, setOf("qnap.com", "myqnapcloud.com"), setOf("qnap", "威联通")),
        spec("proxmox", "Proxmox", OfflineIconCategory.CLOUD, 0xFFE57000, "P", PATH_SERVER, setOf("proxmox.com"), setOf("proxmox")),
        spec("unraid", "Unraid", OfflineIconCategory.CLOUD, 0xFFF15A2C, "U", PATH_SERVER, setOf("unraid.net"), setOf("unraid")),
        spec("truenas", "TrueNAS", OfflineIconCategory.CLOUD, 0xFF0095D5, "T", PATH_SERVER, setOf("truenas.com"), setOf("truenas")),
        spec("tailscale", "Tailscale", OfflineIconCategory.CLOUD, 0xFF242424, "T", PATH_VPN, setOf("tailscale.com"), setOf("tailscale"), setOf("com.tailscale.ipn")),
        spec("zerotier", "ZeroTier", OfflineIconCategory.CLOUD, 0xFFFFB441, "Z", PATH_VPN, setOf("zerotier.com"), setOf("zerotier")),
        spec("dropbox", "Dropbox", OfflineIconCategory.CLOUD, 0xFF0061FF, "D", PATH_DROPBOX, setOf("dropbox.com"), setOf("dropbox"), setOf("com.dropbox.android")),
        spec("box", "Box", OfflineIconCategory.CLOUD, 0xFF0061D5, "B", PATH_CLOUD, setOf("box.com"), setOf("box", "box.com")),
        spec("mega", "MEGA", OfflineIconCategory.CLOUD, 0xFFD9272E, "M", PATH_CLOUD, setOf("mega.nz", "mega.io"), setOf("mega", "mega.nz"), setOf("mega.privacy.android.app")),
        spec("pcloud", "pCloud", OfflineIconCategory.CLOUD, 0xFF17BECB, "P", PATH_CLOUD, setOf("pcloud.com"), setOf("pcloud")),
        spec("baidupan", "Baidu Netdisk", OfflineIconCategory.CLOUD, 0xFF06A7FF, "B", PATH_CLOUD, setOf("pan.baidu.com"), setOf("baidu netdisk", "百度网盘"), setOf("com.baidu.netdisk")),
        spec("aliyundrive", "Aliyun Drive", OfflineIconCategory.CLOUD, 0xFF637DFF, "A", PATH_CLOUD, setOf("alipan.com", "aliyundrive.com"), setOf("aliyun drive", "阿里云盘"), setOf("com.alicloud.databox")),
        spec("quark", "Quark Drive", OfflineIconCategory.CLOUD, 0xFF3E64FF, "Q", PATH_CLOUD, setOf("pan.quark.cn", "quark.cn"), setOf("quark", "夸克网盘"), setOf("com.quark.browser")),
        spec("pikpak", "PikPak", OfflineIconCategory.CLOUD, 0xFF306EFF, "P", PATH_CLOUD, setOf("mypikpak.com", "pikpak.me"), setOf("pikpak")),
        spec("cloud115", "115 Cloud", OfflineIconCategory.CLOUD, 0xFF2777F8, "1", PATH_CLOUD, setOf("115.com"), setOf("115", "115网盘")),
        spec("terabox", "TeraBox", OfflineIconCategory.CLOUD, 0xFF237BFF, "T", PATH_CLOUD, setOf("terabox.com"), setOf("terabox")),
    )

    private fun bankingSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("stripe", "Stripe", OfflineIconCategory.BANKING, 0xFF635BFF, "S", PATH_CARD, setOf("stripe.com"), setOf("stripe")),
        spec("paypal", "PayPal", OfflineIconCategory.BANKING, 0xFF003087, "P", PATH_PAYPAL, setOf("paypal.com", "paypal.me"), setOf("paypal"), setOf("com.paypal.android.p2pmobile")),
        spec("alipay", "Alipay", OfflineIconCategory.BANKING, 0xFF1677FF, "A", PATH_ALIPAY, setOf("alipay.com", "alipay.hk"), setOf("alipay", "支付宝"), setOf("com.eg.android.AlipayGphone")),
        spec("unionpay", "UnionPay", OfflineIconCategory.BANKING, 0xFF00447C, "U", PATH_CARD, setOf("unionpay.com", "95516.com"), setOf("unionpay", "银联", "云闪付"), setOf("com.unionpay")),
        spec("wise", "Wise", OfflineIconCategory.BANKING, 0xFF9FE870, "W", PATH_WALLET, setOf("wise.com", "transferwise.com"), setOf("wise", "transferwise"), setOf("com.transferwise.android")),
        spec("revolut", "Revolut", OfflineIconCategory.BANKING, 0xFF191C1F, "R", PATH_WALLET, setOf("revolut.com"), setOf("revolut"), setOf("com.revolut.revolut")),
        spec("payoneer", "Payoneer", OfflineIconCategory.BANKING, 0xFFFF4800, "P", PATH_WALLET, setOf("payoneer.com"), setOf("payoneer")),
        spec("venmo", "Venmo", OfflineIconCategory.BANKING, 0xFF008CFF, "V", PATH_WALLET, setOf("venmo.com"), setOf("venmo"), setOf("com.venmo")),
        spec("cashapp", "Cash App", OfflineIconCategory.BANKING, 0xFF00D632, "C", PATH_WALLET, setOf("cash.app"), setOf("cash app", "cashapp"), setOf("com.squareup.cash")),
        spec("square", "Square", OfflineIconCategory.BANKING, 0xFF1F2328, "S", PATH_CARD, setOf("squareup.com"), setOf("square")),
        spec("klarna", "Klarna", OfflineIconCategory.BANKING, 0xFFFFB3C7, "K", PATH_WALLET, setOf("klarna.com"), setOf("klarna")),
        spec("chase", "Chase", OfflineIconCategory.BANKING, 0xFF117ACA, "C", PATH_BANK, setOf("chase.com"), setOf("chase", "jpmorgan"), setOf("com.chase.sig.android")),
        spec("bofa", "Bank of America", OfflineIconCategory.BANKING, 0xFFE31837, "B", PATH_BANK, setOf("bankofamerica.com", "bofa.com"), setOf("bank of america", "bofa")),
        spec("wellsfargo", "Wells Fargo", OfflineIconCategory.BANKING, 0xFFD71E28, "W", PATH_BANK, setOf("wellsfargo.com"), setOf("wells fargo")),
        spec("citi", "Citibank", OfflineIconCategory.BANKING, 0xFF003B70, "C", PATH_BANK, setOf("citi.com", "citibank.com"), setOf("citi", "citibank", "花旗银行")),
        spec("capitalone", "Capital One", OfflineIconCategory.BANKING, 0xFF004977, "C", PATH_BANK, setOf("capitalone.com"), setOf("capital one")),
        spec("amex", "American Express", OfflineIconCategory.BANKING, 0xFF2E77BC, "A", PATH_CARD, setOf("americanexpress.com", "amex.com"), setOf("american express", "amex", "美国运通")),
        spec("visa", "Visa", OfflineIconCategory.BANKING, 0xFF1A1F71, "V", PATH_CARD, setOf("visa.com"), setOf("visa")),
        spec("mastercard", "Mastercard", OfflineIconCategory.BANKING, 0xFFEB001B, "M", PATH_CARD, setOf("mastercard.com"), setOf("mastercard", "万事达")),
        spec("discover", "Discover", OfflineIconCategory.BANKING, 0xFFFF6000, "D", PATH_CARD, setOf("discover.com"), setOf("discover")),
        spec("jcb", "JCB", OfflineIconCategory.BANKING, 0xFF0B4EA2, "J", PATH_CARD, setOf("global.jcb", "jcb.co.jp"), setOf("jcb")),
        spec("hsbc", "HSBC", OfflineIconCategory.BANKING, 0xFFDB0011, "H", PATH_BANK, setOf("hsbc.com", "hsbc.com.hk", "hsbc.com.sg", "hsbc.co.uk"), setOf("hsbc", "汇丰银行")),
        spec("scb", "Standard Chartered", OfflineIconCategory.BANKING, 0xFF0072AA, "S", PATH_BANK, setOf("sc.com"), setOf("standard chartered", "渣打银行")),
        spec("barclays", "Barclays", OfflineIconCategory.BANKING, 0xFF00AEEF, "B", PATH_BANK, setOf("barclays.co.uk", "barclays.com"), setOf("barclays")),
        spec("monzo", "Monzo", OfflineIconCategory.BANKING, 0xFFFF4D4D, "M", PATH_BANK, setOf("monzo.com"), setOf("monzo")),
        spec("n26", "N26", OfflineIconCategory.BANKING, 0xFF36A18B, "N", PATH_BANK, setOf("n26.com"), setOf("n26")),
        spec("ing", "ING", OfflineIconCategory.BANKING, 0xFFFF6200, "I", PATH_BANK, setOf("ing.com", "ing.nl"), setOf("ing", "ing bank")),
        spec("deutschebank", "Deutsche Bank", OfflineIconCategory.BANKING, 0xFF0018A8, "D", PATH_BANK, setOf("db.com", "deutsche-bank.de"), setOf("deutsche bank")),
        spec("ubs", "UBS", OfflineIconCategory.BANKING, 0xFFE60000, "U", PATH_BANK, setOf("ubs.com"), setOf("ubs")),
        spec("dbs", "DBS Bank", OfflineIconCategory.BANKING, 0xFFFF3333, "D", PATH_BANK, setOf("dbs.com", "dbs.com.sg", "dbs.com.hk", "posb.com.sg"), setOf("dbs", "dbs bank", "posb", "星展银行"), setOf("com.dbs.sg.dbsmbanking")),
        spec("ocbc", "OCBC Bank", OfflineIconCategory.BANKING, 0xFFED1C24, "O", PATH_BANK, setOf("ocbc.com"), setOf("ocbc", "华侨银行"), setOf("com.ocbc.mobile")),
        spec("uob", "UOB", OfflineIconCategory.BANKING, 0xFF0033A0, "U", PATH_BANK, setOf("uob.com.sg", "uobgroup.com"), setOf("uob", "大华银行")),
        spec("icbc", "ICBC", OfflineIconCategory.BANKING, 0xFFC7000B, "I", PATH_BANK, setOf("icbc.com.cn", "icbc.com"), setOf("icbc", "工商银行", "中国工商银行"), setOf("com.icbc")),
        spec("cmb", "China Merchants Bank", OfflineIconCategory.BANKING, 0xFFD9232E, "C", PATH_BANK, setOf("cmbchina.com"), setOf("cmb", "china merchants bank", "招商银行", "招行"), setOf("cmb.pb")),
        spec("boc", "Bank of China", OfflineIconCategory.BANKING, 0xFFA71E32, "B", PATH_BANK, setOf("boc.cn", "bankofchina.com", "bochk.com"), setOf("boc", "bank of china", "中国银行", "中银香港"), setOf("com.chinamworld.bocmbci")),
        spec("ccb", "China Construction Bank", OfflineIconCategory.BANKING, 0xFF003B8F, "C", PATH_BANK, setOf("ccb.com"), setOf("ccb", "建设银行", "中国建设银行"), setOf("com.chinamworld.main")),
        spec("abchina", "Agricultural Bank of China", OfflineIconCategory.BANKING, 0xFF009B72, "A", PATH_BANK, setOf("abchina.com", "abchina.com.cn"), setOf("abc bank", "农业银行", "中国农业银行")),
        spec("bankcomm", "Bank of Communications", OfflineIconCategory.BANKING, 0xFF003680, "B", PATH_BANK, setOf("bankcomm.com"), setOf("bankcomm", "交通银行")),
        spec("psbc", "PSBC", OfflineIconCategory.BANKING, 0xFF007D3F, "P", PATH_BANK, setOf("psbc.com"), setOf("psbc", "邮储银行", "中国邮政储蓄银行")),
        spec("pingan", "Ping An Bank", OfflineIconCategory.BANKING, 0xFFFF6600, "P", PATH_BANK, setOf("bank.pingan.com", "pingan.com"), setOf("pingan", "平安银行")),
        spec("citicbank", "CITIC Bank", OfflineIconCategory.BANKING, 0xFFD7000F, "C", PATH_BANK, setOf("citicbank.com"), setOf("citic bank", "中信银行")),
        spec("spdb", "SPDB", OfflineIconCategory.BANKING, 0xFF00338D, "S", PATH_BANK, setOf("spdb.com.cn"), setOf("spdb", "浦发银行")),
        spec("cib", "Industrial Bank", OfflineIconCategory.BANKING, 0xFF004098, "I", PATH_BANK, setOf("cib.com.cn"), setOf("兴业银行")),
        spec("schwab", "Charles Schwab", OfflineIconCategory.BANKING, 0xFF00A0DF, "S", PATH_BANK, setOf("schwab.com"), setOf("charles schwab", "schwab")),
        spec("fidelity", "Fidelity", OfflineIconCategory.BANKING, 0xFF4D8B31, "F", PATH_BANK, setOf("fidelity.com"), setOf("fidelity")),
        spec("vanguard", "Vanguard", OfflineIconCategory.BANKING, 0xFF96151D, "V", PATH_BANK, setOf("vanguard.com"), setOf("vanguard")),
        spec("robinhood", "Robinhood", OfflineIconCategory.BANKING, 0xFF00C805, "R", PATH_WALLET, setOf("robinhood.com"), setOf("robinhood")),
        spec("ibkr", "Interactive Brokers", OfflineIconCategory.BANKING, 0xFFD81222, "I", PATH_BANK, setOf("interactivebrokers.com", "ibkr.com"), setOf("interactive brokers", "ibkr", "盈透证券")),
        spec("futu", "Futu / Moomoo", OfflineIconCategory.BANKING, 0xFF0066FF, "F", PATH_WALLET, setOf("futunn.com", "moomoo.com"), setOf("futu", "moomoo", "富途牛牛")),
        spec("tigerbrokers", "Tiger Brokers", OfflineIconCategory.BANKING, 0xFFFFC300, "T", PATH_WALLET, setOf("itiger.com", "tigerbrokers.com"), setOf("tiger brokers", "老虎证券")),
        spec("kakaobank", "KakaoBank", OfflineIconCategory.BANKING, 0xFFFFE600, "K", PATH_BANK, setOf("kakaobank.com"), setOf("kakaobank")),
        spec("toss", "Toss", OfflineIconCategory.BANKING, 0xFF0064FF, "T", PATH_WALLET, setOf("toss.im"), setOf("toss")),
    )

    private fun cryptoSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("coinbase", "Coinbase", OfflineIconCategory.CRYPTO, 0xFF0052FF, "C", PATH_CRYPTO, setOf("coinbase.com"), setOf("coinbase"), setOf("com.coinbase.android")),
        spec("binance", "Binance", OfflineIconCategory.CRYPTO, 0xFFF3BA2F, "B", PATH_BINANCE, setOf("binance.com", "binance.us"), setOf("binance", "币安"), setOf("com.binance.dev")),
        spec("kraken", "Kraken", OfflineIconCategory.CRYPTO, 0xFF5741D9, "K", PATH_CRYPTO, setOf("kraken.com"), setOf("kraken")),
        spec("okx", "OKX", OfflineIconCategory.CRYPTO, 0xFF111111, "O", PATH_CRYPTO, setOf("okx.com"), setOf("okx", "欧易"), setOf("com.okinc.okex.gp")),
        spec("bybit", "Bybit", OfflineIconCategory.CRYPTO, 0xFFF7A600, "B", PATH_CRYPTO, setOf("bybit.com"), setOf("bybit")),
        spec("bitget", "Bitget", OfflineIconCategory.CRYPTO, 0xFF00F0FF, "B", PATH_CRYPTO, setOf("bitget.com"), setOf("bitget")),
        spec("gateio", "Gate.io", OfflineIconCategory.CRYPTO, 0xFF2354E6, "G", PATH_CRYPTO, setOf("gate.io"), setOf("gate.io", "gateio")),
        spec("kucoin", "KuCoin", OfflineIconCategory.CRYPTO, 0xFF24AE8F, "K", PATH_CRYPTO, setOf("kucoin.com"), setOf("kucoin")),
        spec("gemini", "Gemini Exchange", OfflineIconCategory.CRYPTO, 0xFF00DCFA, "G", PATH_CRYPTO, setOf("gemini.com"), setOf("gemini exchange")),
        spec("cryptocom", "Crypto.com", OfflineIconCategory.CRYPTO, 0xFF002D74, "C", PATH_CRYPTO, setOf("crypto.com"), setOf("crypto.com")),
        spec("metamask", "MetaMask", OfflineIconCategory.CRYPTO, 0xFFF6851B, "M", PATH_WALLET, setOf("metamask.io"), setOf("metamask"), setOf("io.metamask")),
        spec("ledger", "Ledger", OfflineIconCategory.CRYPTO, 0xFF141414, "L", PATH_KEY, setOf("ledger.com"), setOf("ledger")),
        spec("trezor", "Trezor", OfflineIconCategory.CRYPTO, 0xFF00854D, "T", PATH_KEY, setOf("trezor.io"), setOf("trezor")),
        spec("phantom", "Phantom", OfflineIconCategory.CRYPTO, 0xFFAB9FF2, "P", PATH_WALLET, setOf("phantom.app"), setOf("phantom")),
        spec("etherscan", "Etherscan", OfflineIconCategory.CRYPTO, 0xFF21325B, "E", PATH_CRYPTO, setOf("etherscan.io"), setOf("etherscan")),
    )

    private fun socialSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("discord", "Discord", OfflineIconCategory.SOCIAL, 0xFF5865F2, "D", PATH_DISCORD, setOf("discord.com", "discord.gg", "discordapp.com"), setOf("discord"), setOf("com.discord")),
        spec("x", "X / Twitter", OfflineIconCategory.SOCIAL, 0xFF0F1419, "X", PATH_X, setOf("x.com", "twitter.com"), setOf("x", "twitter", "x / twitter"), setOf("com.twitter.android")),
        spec("reddit", "Reddit", OfflineIconCategory.SOCIAL, 0xFFFF4500, "R", PATH_REDDIT, setOf("reddit.com", "redd.it"), setOf("reddit"), setOf("com.reddit.frontpage")),
        spec("telegram", "Telegram", OfflineIconCategory.SOCIAL, 0xFF26A5E4, "T", PATH_TELEGRAM, setOf("telegram.org", "t.me", "web.telegram.org"), setOf("telegram", "电报"), setOf("org.telegram.messenger", "org.telegram.messenger.web")),
        spec("signal", "Signal", OfflineIconCategory.SOCIAL, 0xFF3A76F0, "S", PATH_SOCIAL, setOf("signal.org"), setOf("signal"), setOf("org.thoughtcrime.securesms")),
        spec("whatsapp", "WhatsApp", OfflineIconCategory.SOCIAL, 0xFF25D366, "W", PATH_SOCIAL, setOf("whatsapp.com", "wa.me"), setOf("whatsapp"), setOf("com.whatsapp")),
        spec("wechat", "WeChat", OfflineIconCategory.SOCIAL, 0xFF07C160, "W", PATH_WECHAT, setOf("weixin.qq.com", "wechat.com", "wx.qq.com"), setOf("wechat", "weixin", "微信"), setOf("com.tencent.mm")),
        spec("qq", "QQ", OfflineIconCategory.SOCIAL, 0xFF12B7F5, "Q", PATH_SOCIAL, setOf("qq.com", "im.qq.com"), setOf("qq", "腾讯qq"), setOf("com.tencent.mobileqq")),
        spec("instagram", "Instagram", OfflineIconCategory.SOCIAL, 0xFFE4405F, "I", PATH_INSTAGRAM, setOf("instagram.com"), setOf("instagram"), setOf("com.instagram.android")),
        spec("facebook", "Facebook", OfflineIconCategory.SOCIAL, 0xFF1877F2, "F", PATH_SOCIAL, setOf("facebook.com", "fb.com", "meta.com", "messenger.com"), setOf("facebook", "meta", "messenger"), setOf("com.facebook.katana", "com.facebook.orca")),
        spec("threads", "Threads", OfflineIconCategory.SOCIAL, 0xFF101010, "T", PATH_SOCIAL, setOf("threads.net"), setOf("threads"), setOf("com.instagram.barcelona")),
        spec("bluesky", "Bluesky", OfflineIconCategory.SOCIAL, 0xFF0085FF, "B", PATH_SOCIAL, setOf("bsky.app", "bsky.social"), setOf("bluesky", "bsky")),
        spec("mastodon", "Mastodon", OfflineIconCategory.SOCIAL, 0xFF6364FF, "M", PATH_SOCIAL, setOf("mastodon.social", "joinmastodon.org"), setOf("mastodon")),
        spec("linkedin", "LinkedIn", OfflineIconCategory.SOCIAL, 0xFF0A66C2, "L", PATH_LINKEDIN, setOf("linkedin.com"), setOf("linkedin", "领英"), setOf("com.linkedin.android")),
        spec("slack", "Slack", OfflineIconCategory.SOCIAL, 0xFF4A154B, "S", PATH_SLACK, setOf("slack.com"), setOf("slack"), setOf("com.Slack")),
        spec("teams", "Microsoft Teams", OfflineIconCategory.SOCIAL, 0xFF6264A7, "T", PATH_VIDEO, setOf("teams.microsoft.com", "teams.live.com"), setOf("microsoft teams", "teams"), setOf("com.microsoft.teams")),
        spec("zoom", "Zoom", OfflineIconCategory.SOCIAL, 0xFF2D8CFF, "Z", PATH_VIDEO, setOf("zoom.us", "zoom.com"), setOf("zoom"), setOf("us.zoom.videomeetings")),
        spec("matrix", "Element / Matrix", OfflineIconCategory.SOCIAL, 0xFF0DBD8B, "E", PATH_SOCIAL, setOf("element.io", "matrix.org"), setOf("element", "matrix")),
        spec("snapchat", "Snapchat", OfflineIconCategory.SOCIAL, 0xFFFFFC00, "S", PATH_SOCIAL, setOf("snapchat.com"), setOf("snapchat"), setOf("com.snapchat.android")),
        spec("pinterest", "Pinterest", OfflineIconCategory.SOCIAL, 0xFFE60023, "P", PATH_SOCIAL, setOf("pinterest.com"), setOf("pinterest"), setOf("com.pinterest")),
        spec("tumblr", "Tumblr", OfflineIconCategory.SOCIAL, 0xFF36465D, "T", PATH_SOCIAL, setOf("tumblr.com"), setOf("tumblr")),
        spec("tiktok", "TikTok", OfflineIconCategory.SOCIAL, 0xFF010101, "T", PATH_MUSIC, setOf("tiktok.com"), setOf("tiktok"), setOf("com.zhiliaoapp.musically")),
        spec("douyin", "Douyin", OfflineIconCategory.SOCIAL, 0xFF111111, "D", PATH_MUSIC, setOf("douyin.com"), setOf("douyin", "抖音"), setOf("com.ss.android.ugc.aweme")),
        spec("xiaohongshu", "Xiaohongshu", OfflineIconCategory.SOCIAL, 0xFFFF2442, "X", PATH_SOCIAL, setOf("xiaohongshu.com", "xhslink.com"), setOf("xiaohongshu", "rednote", "小红书"), setOf("com.xingin.xhs")),
        spec("weibo", "Weibo", OfflineIconCategory.SOCIAL, 0xFFE6162D, "W", PATH_SOCIAL, setOf("weibo.com", "weibo.cn"), setOf("weibo", "微博"), setOf("com.sina.weibo")),
        spec("bilibili", "Bilibili", OfflineIconCategory.SOCIAL, 0xFF00A1D6, "B", PATH_BILIBILI, setOf("bilibili.com", "b23.tv"), setOf("bilibili", "哔哩哔哩", "b站"), setOf("tv.danmaku.bili")),
        spec("zhihu", "Zhihu", OfflineIconCategory.SOCIAL, 0xFF0066FF, "Z", PATH_SOCIAL, setOf("zhihu.com"), setOf("zhihu", "知乎"), setOf("com.zhihu.android")),
        spec("douban", "Douban", OfflineIconCategory.SOCIAL, 0xFF007722, "D", PATH_BOOK, setOf("douban.com"), setOf("douban", "豆瓣"), setOf("com.douban.frodo")),
        spec("v2ex", "V2EX", OfflineIconCategory.SOCIAL, 0xFF333344, "V", PATH_SOCIAL, setOf("v2ex.com"), setOf("v2ex")),
        spec("linuxdo", "LINUX DO", OfflineIconCategory.SOCIAL, 0xFF1F2937, "L", PATH_TERMINAL, setOf("linux.do"), setOf("linux.do", "linuxdo")),
        spec("nodeseek", "NodeSeek", OfflineIconCategory.SOCIAL, 0xFF2563EB, "N", PATH_SERVER, setOf("nodeseek.com"), setOf("nodeseek")),
        spec("line", "LINE", OfflineIconCategory.SOCIAL, 0xFF06C755, "L", PATH_SOCIAL, setOf("line.me", "linecorp.com"), setOf("line"), setOf("jp.naver.line.android")),
        spec("kakaotalk", "KakaoTalk", OfflineIconCategory.SOCIAL, 0xFFFEE500, "K", PATH_SOCIAL, setOf("kakao.com", "kakaocorp.com"), setOf("kakaotalk", "kakao"), setOf("com.kakao.talk")),
        spec("viber", "Viber", OfflineIconCategory.SOCIAL, 0xFF7360F2, "V", PATH_SOCIAL, setOf("viber.com"), setOf("viber")),
        spec("dingtalk", "DingTalk", OfflineIconCategory.SOCIAL, 0xFF0089FF, "D", PATH_SOCIAL, setOf("dingtalk.com"), setOf("dingtalk", "钉钉"), setOf("com.alibaba.android.rimet")),
        spec("feishu", "Feishu / Lark", OfflineIconCategory.SOCIAL, 0xFF3370FF, "F", PATH_SOCIAL, setOf("feishu.cn", "larksuite.com"), setOf("feishu", "lark", "飞书"), setOf("com.ss.android.lark")),
        spec("wecom", "WeCom", OfflineIconCategory.SOCIAL, 0xFF2782D7, "W", PATH_SOCIAL, setOf("work.weixin.qq.com"), setOf("wecom", "企业微信"), setOf("com.tencent.wework")),
        spec("kuaishou", "Kuaishou", OfflineIconCategory.SOCIAL, 0xFFFF4906, "K", PATH_VIDEO, setOf("kuaishou.com"), setOf("kuaishou", "快手"), setOf("com.smile.gifmaker")),
    )

    private fun ecommerceSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("amazon", "Amazon", OfflineIconCategory.ECOMMERCE, 0xFFFF9900, "A", PATH_SHOP, setOf("amazon.com", "amazon.co.jp", "amazon.co.uk", "amazon.de", "amazon.sg", "amazon.cn"), setOf("amazon", "亚马逊"), setOf("com.amazon.mShop.android.shopping")),
        spec("ebay", "eBay", OfflineIconCategory.ECOMMERCE, 0xFFE53238, "E", PATH_SHOP, setOf("ebay.com"), setOf("ebay"), setOf("com.ebay.mobile")),
        spec("walmart", "Walmart", OfflineIconCategory.ECOMMERCE, 0xFF0071CE, "W", PATH_SHOP, setOf("walmart.com"), setOf("walmart")),
        spec("target", "Target", OfflineIconCategory.ECOMMERCE, 0xFFCC0000, "T", PATH_SHOP, setOf("target.com"), setOf("target")),
        spec("bestbuy", "Best Buy", OfflineIconCategory.ECOMMERCE, 0xFF0046BE, "B", PATH_SHOP, setOf("bestbuy.com"), setOf("best buy", "bestbuy")),
        spec("costco", "Costco", OfflineIconCategory.ECOMMERCE, 0xFFE31837, "C", PATH_SHOP, setOf("costco.com"), setOf("costco", "开市客")),
        spec("shopify", "Shopify", OfflineIconCategory.ECOMMERCE, 0xFF96BF48, "S", PATH_SHOP, setOf("shopify.com", "myshopify.com"), setOf("shopify")),
        spec("etsy", "Etsy", OfflineIconCategory.ECOMMERCE, 0xFFF1641E, "E", PATH_SHOP, setOf("etsy.com"), setOf("etsy")),
        spec("aliexpress", "AliExpress", OfflineIconCategory.ECOMMERCE, 0xFFFF4747, "A", PATH_SHOP, setOf("aliexpress.com"), setOf("aliexpress", "速卖通")),
        spec("temu", "Temu", OfflineIconCategory.ECOMMERCE, 0xFFFB7701, "T", PATH_SHOP, setOf("temu.com"), setOf("temu")),
        spec("shein", "SHEIN", OfflineIconCategory.ECOMMERCE, 0xFF222222, "S", PATH_SHOP, setOf("shein.com"), setOf("shein")),
        spec("ikea", "IKEA", OfflineIconCategory.ECOMMERCE, 0xFF0051BA, "I", PATH_SHOP, setOf("ikea.com"), setOf("ikea", "宜家")),
        spec("nike", "Nike", OfflineIconCategory.ECOMMERCE, 0xFF111111, "N", PATH_SHOP, setOf("nike.com"), setOf("nike", "耐克")),
        spec("uniqlo", "UNIQLO", OfflineIconCategory.ECOMMERCE, 0xFFFF0000, "U", PATH_SHOP, setOf("uniqlo.com"), setOf("uniqlo", "优衣库")),
        spec("taobao", "Taobao", OfflineIconCategory.ECOMMERCE, 0xFFFF5000, "T", PATH_SHOP, setOf("taobao.com", "tmall.com"), setOf("taobao", "tmall", "淘宝", "天猫"), setOf("com.taobao.taobao")),
        spec("jd", "JD.com", OfflineIconCategory.ECOMMERCE, 0xFFE1251B, "J", PATH_SHOP, setOf("jd.com", "360buy.com"), setOf("jd", "jd.com", "京东"), setOf("com.jingdong.app.mall")),
        spec("pinduoduo", "Pinduoduo", OfflineIconCategory.ECOMMERCE, 0xFFE02E24, "P", PATH_SHOP, setOf("pinduoduo.com", "yangkeduo.com"), setOf("pinduoduo", "拼多多"), setOf("com.xunmeng.pinduoduo")),
        spec("xianyu", "Xianyu", OfflineIconCategory.ECOMMERCE, 0xFFFFD100, "X", PATH_SHOP, setOf("goofish.com", "2.taobao.com"), setOf("xianyu", "闲鱼"), setOf("com.taobao.idlefish")),
        spec("meituan", "Meituan", OfflineIconCategory.ECOMMERCE, 0xFFFFC300, "M", PATH_FOOD, setOf("meituan.com"), setOf("meituan", "美团"), setOf("com.sankuai.meituan")),
        spec("eleme", "Ele.me", OfflineIconCategory.ECOMMERCE, 0xFF0085FF, "E", PATH_FOOD, setOf("ele.me"), setOf("eleme", "饿了么"), setOf("me.ele")),
        spec("dianping", "Dianping", OfflineIconCategory.ECOMMERCE, 0xFFFF6633, "D", PATH_FOOD, setOf("dianping.com"), setOf("dianping", "大众点评")),
        spec("shopee", "Shopee", OfflineIconCategory.ECOMMERCE, 0xFFEE4D2D, "S", PATH_SHOP, setOf("shopee.sg", "shopee.com", "shopee.tw", "shopee.com.my"), setOf("shopee", "虾皮"), setOf("com.shopee.sg")),
        spec("lazada", "Lazada", OfflineIconCategory.ECOMMERCE, 0xFF0F146D, "L", PATH_SHOP, setOf("lazada.sg", "lazada.com"), setOf("lazada")),
        spec("rakuten", "Rakuten", OfflineIconCategory.ECOMMERCE, 0xFFBF0000, "R", PATH_SHOP, setOf("rakuten.co.jp", "rakuten.com"), setOf("rakuten", "乐天")),
        spec("mercari", "Mercari", OfflineIconCategory.ECOMMERCE, 0xFFFF0211, "M", PATH_SHOP, setOf("mercari.com", "mercari.jp"), setOf("mercari")),
        spec("coupang", "Coupang", OfflineIconCategory.ECOMMERCE, 0xFFE60A15, "C", PATH_SHOP, setOf("coupang.com"), setOf("coupang")),
        spec("carousell", "Carousell", OfflineIconCategory.ECOMMERCE, 0xFFD9232E, "C", PATH_SHOP, setOf("carousell.sg", "carousell.com"), setOf("carousell")),
        spec("grab", "Grab", OfflineIconCategory.ECOMMERCE, 0xFF00B14F, "G", PATH_CAR, setOf("grab.com"), setOf("grab", "grabpay"), setOf("com.grabtaxi.passenger")),
        spec("doordash", "DoorDash", OfflineIconCategory.ECOMMERCE, 0xFFFF3008, "D", PATH_FOOD, setOf("doordash.com"), setOf("doordash")),
        spec("ubereats", "Uber Eats", OfflineIconCategory.ECOMMERCE, 0xFF06C167, "U", PATH_FOOD, setOf("ubereats.com"), setOf("uber eats", "ubereats")),
        spec("instacart", "Instacart", OfflineIconCategory.ECOMMERCE, 0xFF43B02A, "I", PATH_SHOP, setOf("instacart.com"), setOf("instacart")),
    )

    private fun gamingSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("steam", "Steam", OfflineIconCategory.GAMING, 0xFF1B2838, "S", PATH_STEAM, setOf("steampowered.com", "steamcommunity.com", "store.steampowered.com"), setOf("steam", "steam guard"), setOf("com.valvesoftware.android.steam.community")),
        spec("epicgames", "Epic Games", OfflineIconCategory.GAMING, 0xFF2A2A2A, "E", PATH_GAME, setOf("epicgames.com"), setOf("epic", "epic games")),
        spec("nintendo", "Nintendo", OfflineIconCategory.GAMING, 0xFFE60012, "N", PATH_NINTENDO, setOf("nintendo.com", "nintendo.co.jp", "accounts.nintendo.com"), setOf("nintendo", "任天堂", "switch")),
        spec("playstation", "PlayStation", OfflineIconCategory.GAMING, 0xFF003791, "P", PATH_GAME, setOf("playstation.com", "sonyentertainmentnetwork.com"), setOf("playstation", "psn", "ps5"), setOf("com.scee.psxandroid")),
        spec("xbox", "Xbox", OfflineIconCategory.GAMING, 0xFF107C10, "X", PATH_GAME, setOf("xbox.com"), setOf("xbox", "xbox live"), setOf("com.microsoft.xboxone.smartglass")),
        spec("battlenet", "Battle.net", OfflineIconCategory.GAMING, 0xFF00AEFF, "B", PATH_GAME, setOf("battle.net", "blizzard.com"), setOf("battle.net", "blizzard", "战网")),
        spec("riotgames", "Riot Games", OfflineIconCategory.GAMING, 0xFFD32936, "R", PATH_GAME, setOf("riotgames.com", "leagueoflegends.com", "playvalorant.com"), setOf("riot", "riot games", "valorant", "league of legends")),
        spec("ea", "EA", OfflineIconCategory.GAMING, 0xFFFF4747, "E", PATH_GAME, setOf("ea.com", "origin.com"), setOf("ea", "electronic arts", "ea games")),
        spec("ubisoft", "Ubisoft", OfflineIconCategory.GAMING, 0xFF0070FF, "U", PATH_GAME, setOf("ubisoft.com", "ubi.com"), setOf("ubisoft", "育碧")),
        spec("gog", "GOG", OfflineIconCategory.GAMING, 0xFF86328A, "G", PATH_GAME, setOf("gog.com"), setOf("gog")),
        spec("rockstar", "Rockstar Games", OfflineIconCategory.GAMING, 0xFFFCAB10, "R", PATH_GAME, setOf("rockstargames.com"), setOf("rockstar", "rockstar games")),
        spec("minecraft", "Minecraft", OfflineIconCategory.GAMING, 0xFF62B47A, "M", PATH_GAME, setOf("minecraft.net", "mojang.com"), setOf("minecraft", "mojang")),
        spec("roblox", "Roblox", OfflineIconCategory.GAMING, 0xFF232527, "R", PATH_GAME, setOf("roblox.com"), setOf("roblox"), setOf("com.roblox.client")),
        spec("twitch", "Twitch", OfflineIconCategory.GAMING, 0xFF9146FF, "T", PATH_VIDEO, setOf("twitch.tv"), setOf("twitch"), setOf("tv.twitch.android.app")),
        spec("hoyoverse", "HoYoverse", OfflineIconCategory.GAMING, 0xFF3E6CE6, "H", PATH_GAME, setOf("hoyoverse.com", "mihoyo.com", "hoyolab.com"), setOf("hoyoverse", "mihoyo", "米哈游", "原神")),
        spec("taptap", "TapTap", OfflineIconCategory.GAMING, 0xFF15C5CE, "T", PATH_GAME, setOf("taptap.cn", "taptap.io"), setOf("taptap")),
        spec("wegame", "WeGame", OfflineIconCategory.GAMING, 0xFFFFC800, "W", PATH_GAME, setOf("wegame.com.cn"), setOf("wegame")),
        spec("nexusmods", "Nexus Mods", OfflineIconCategory.GAMING, 0xFFDA8E35, "N", PATH_GAME, setOf("nexusmods.com"), setOf("nexus mods", "nexusmods")),
        spec("itchio", "itch.io", OfflineIconCategory.GAMING, 0xFFFA5C5C, "I", PATH_GAME, setOf("itch.io"), setOf("itch.io")),
        spec("humblebundle", "Humble Bundle", OfflineIconCategory.GAMING, 0xFFCC2929, "H", PATH_GAME, setOf("humblebundle.com"), setOf("humble bundle")),
        spec("chesscom", "Chess.com", OfflineIconCategory.GAMING, 0xFF7FA650, "C", PATH_GAME, setOf("chess.com"), setOf("chess.com")),
        spec("squareenix", "Square Enix", OfflineIconCategory.GAMING, 0xFFED1C24, "S", PATH_GAME, setOf("square-enix.com", "finalfantasyxiv.com"), setOf("square enix", "ffxiv")),
        spec("bandainamco", "Bandai Namco", OfflineIconCategory.GAMING, 0xFFFF5F00, "B", PATH_GAME, setOf("bandainamcoent.com", "bandainamcoid.com"), setOf("bandai namco")),
    )

    private fun streamingSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("youtube", "YouTube", OfflineIconCategory.STREAMING, 0xFFFF0000, "Y", PATH_YOUTUBE, setOf("youtube.com", "youtu.be", "music.youtube.com"), setOf("youtube", "youtube music"), setOf("com.google.android.youtube", "com.google.android.apps.youtube.music")),
        spec("netflix", "Netflix", OfflineIconCategory.STREAMING, 0xFFE50914, "N", PATH_NETFLIX, setOf("netflix.com"), setOf("netflix", "奈飞"), setOf("com.netflix.mediaclient")),
        spec("spotify", "Spotify", OfflineIconCategory.STREAMING, 0xFF1DB954, "S", PATH_SPOTIFY, setOf("spotify.com"), setOf("spotify"), setOf("com.spotify.music")),
        spec("disneyplus", "Disney+", OfflineIconCategory.STREAMING, 0xFF113CCF, "D", PATH_PLAY, setOf("disneyplus.com"), setOf("disney+", "disney plus")),
        spec("max", "Max", OfflineIconCategory.STREAMING, 0xFF002BE7, "M", PATH_PLAY, setOf("max.com", "hbomax.com"), setOf("max", "hbo max", "hbo")),
        spec("primevideo", "Prime Video", OfflineIconCategory.STREAMING, 0xFF00A8E1, "P", PATH_PLAY, setOf("primevideo.com"), setOf("prime video", "amazon prime")),
        spec("hulu", "Hulu", OfflineIconCategory.STREAMING, 0xFF1CE783, "H", PATH_PLAY, setOf("hulu.com"), setOf("hulu")),
        spec("crunchyroll", "Crunchyroll", OfflineIconCategory.STREAMING, 0xFFF47521, "C", PATH_PLAY, setOf("crunchyroll.com"), setOf("crunchyroll")),
        spec("soundcloud", "SoundCloud", OfflineIconCategory.STREAMING, 0xFFFF5500, "S", PATH_MUSIC, setOf("soundcloud.com"), setOf("soundcloud")),
        spec("tidal", "TIDAL", OfflineIconCategory.STREAMING, 0xFF111111, "T", PATH_MUSIC, setOf("tidal.com"), setOf("tidal")),
        spec("deezer", "Deezer", OfflineIconCategory.STREAMING, 0xFFA238FF, "D", PATH_MUSIC, setOf("deezer.com"), setOf("deezer")),
        spec("bandcamp", "Bandcamp", OfflineIconCategory.STREAMING, 0xFF629AA9, "B", PATH_MUSIC, setOf("bandcamp.com"), setOf("bandcamp")),
        spec("audible", "Audible", OfflineIconCategory.STREAMING, 0xFFF8991D, "A", PATH_BOOK, setOf("audible.com"), setOf("audible")),
        spec("goodreads", "Goodreads", OfflineIconCategory.STREAMING, 0xFF553B08, "G", PATH_BOOK, setOf("goodreads.com"), setOf("goodreads")),
        spec("iqiyi", "iQIYI", OfflineIconCategory.STREAMING, 0xFF00BE06, "I", PATH_PLAY, setOf("iqiyi.com", "iq.com"), setOf("iqiyi", "爱奇艺"), setOf("com.qiyi.video")),
        spec("tencentvideo", "Tencent Video", OfflineIconCategory.STREAMING, 0xFFFF6A00, "T", PATH_PLAY, setOf("v.qq.com", "wetv.vip"), setOf("tencent video", "腾讯视频", "wetv"), setOf("com.tencent.qqlive")),
        spec("youku", "Youku", OfflineIconCategory.STREAMING, 0xFF00A0E9, "Y", PATH_PLAY, setOf("youku.com"), setOf("youku", "优酷")),
        spec("mangotv", "Mango TV", OfflineIconCategory.STREAMING, 0xFFFF5F00, "M", PATH_PLAY, setOf("mgtv.com"), setOf("mango tv", "芒果tv")),
        spec("neteasemusic", "NetEase Cloud Music", OfflineIconCategory.STREAMING, 0xFFC20C0C, "N", PATH_MUSIC, setOf("music.163.com"), setOf("netease cloud music", "网易云音乐"), setOf("com.netease.cloudmusic")),
        spec("qqmusic", "QQ Music", OfflineIconCategory.STREAMING, 0xFF31C27C, "Q", PATH_MUSIC, setOf("y.qq.com"), setOf("qq music", "qq音乐"), setOf("com.tencent.qqmusic")),
        spec("ximalaya", "Ximalaya", OfflineIconCategory.STREAMING, 0xFFF86442, "X", PATH_MUSIC, setOf("ximalaya.com"), setOf("ximalaya", "喜马拉雅")),
        spec("weread", "WeRead", OfflineIconCategory.STREAMING, 0xFF1B88EE, "W", PATH_BOOK, setOf("weread.qq.com"), setOf("weread", "微信读书")),
        spec("plex", "Plex", OfflineIconCategory.STREAMING, 0xFFE5A00D, "P", PATH_PLAY, setOf("plex.tv"), setOf("plex")),
        spec("jellyfin", "Jellyfin", OfflineIconCategory.STREAMING, 0xFF00A4DC, "J", PATH_PLAY, setOf("jellyfin.org"), setOf("jellyfin")),
        spec("emby", "Emby", OfflineIconCategory.STREAMING, 0xFF52B54B, "E", PATH_PLAY, setOf("emby.media"), setOf("emby")),
        spec("vimeo", "Vimeo", OfflineIconCategory.STREAMING, 0xFF1AB7EA, "V", PATH_VIDEO, setOf("vimeo.com"), setOf("vimeo")),
    )

    private fun productivitySpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("notion", "Notion", OfflineIconCategory.PRODUCTIVITY, 0xFF191919, "N", PATH_NOTION, setOf("notion.so", "notion.site"), setOf("notion"), setOf("notion.id")),
        spec("obsidian", "Obsidian", OfflineIconCategory.PRODUCTIVITY, 0xFF7C3AED, "O", PATH_DOC, setOf("obsidian.md"), setOf("obsidian"), setOf("md.obsidian")),
        spec("evernote", "Evernote", OfflineIconCategory.PRODUCTIVITY, 0xFF00A82D, "E", PATH_DOC, setOf("evernote.com", "yinxiang.com"), setOf("evernote", "印象笔记")),
        spec("todoist", "Todoist", OfflineIconCategory.PRODUCTIVITY, 0xFFE44332, "T", PATH_DOC, setOf("todoist.com"), setOf("todoist"), setOf("com.todoist")),
        spec("ticktick", "TickTick", OfflineIconCategory.PRODUCTIVITY, 0xFF4772FA, "T", PATH_DOC, setOf("ticktick.com", "dida365.com"), setOf("ticktick", "滴答清单")),
        spec("asana", "Asana", OfflineIconCategory.PRODUCTIVITY, 0xFFF06A6A, "A", PATH_DOC, setOf("asana.com"), setOf("asana")),
        spec("monday", "Monday.com", OfflineIconCategory.PRODUCTIVITY, 0xFFFF3D57, "M", PATH_DOC, setOf("monday.com"), setOf("monday.com", "monday")),
        spec("clickup", "ClickUp", OfflineIconCategory.PRODUCTIVITY, 0xFF7B68EE, "C", PATH_DOC, setOf("clickup.com"), setOf("clickup")),
        spec("airtable", "Airtable", OfflineIconCategory.PRODUCTIVITY, 0xFF18BFFF, "A", PATH_DATABASE, setOf("airtable.com"), setOf("airtable")),
        spec("coda", "Coda", OfflineIconCategory.PRODUCTIVITY, 0xFFF46A54, "C", PATH_DOC, setOf("coda.io"), setOf("coda")),
        spec("miro", "Miro", OfflineIconCategory.PRODUCTIVITY, 0xFFFFD02F, "M", PATH_DOC, setOf("miro.com"), setOf("miro")),
        spec("canva", "Canva", OfflineIconCategory.PRODUCTIVITY, 0xFF00C4CC, "C", PATH_SPARKLE, setOf("canva.com", "canva.cn"), setOf("canva", "可画")),
        spec("adobe", "Adobe", OfflineIconCategory.PRODUCTIVITY, 0xFFFF0000, "A", PATH_DOC, setOf("adobe.com", "behance.net"), setOf("adobe", "creative cloud", "photoshop")),
        spec("sketch", "Sketch", OfflineIconCategory.PRODUCTIVITY, 0xFFF7B500, "S", PATH_SPARKLE, setOf("sketch.com"), setOf("sketch")),
        spec("loom", "Loom", OfflineIconCategory.PRODUCTIVITY, 0xFF625DF5, "L", PATH_VIDEO, setOf("loom.com"), setOf("loom")),
        spec("calendly", "Calendly", OfflineIconCategory.PRODUCTIVITY, 0xFF006BFF, "C", PATH_DOC, setOf("calendly.com"), setOf("calendly")),
        spec("typeform", "Typeform", OfflineIconCategory.PRODUCTIVITY, 0xFF262627, "T", PATH_DOC, setOf("typeform.com"), setOf("typeform")),
        spec("docusign", "DocuSign", OfflineIconCategory.PRODUCTIVITY, 0xFF4C00FF, "D", PATH_DOC, setOf("docusign.com", "docusign.net"), setOf("docusign")),
        spec("grammarly", "Grammarly", OfflineIconCategory.PRODUCTIVITY, 0xFF15C39A, "G", PATH_DOC, setOf("grammarly.com"), setOf("grammarly")),
        spec("deepl", "DeepL", OfflineIconCategory.PRODUCTIVITY, 0xFF0F2B46, "D", PATH_GLOBE, setOf("deepl.com"), setOf("deepl")),
        spec("yuque", "Yuque", OfflineIconCategory.PRODUCTIVITY, 0xFF00B96B, "Y", PATH_DOC, setOf("yuque.com"), setOf("yuque", "语雀")),
        spec("wps", "WPS Office", OfflineIconCategory.PRODUCTIVITY, 0xFFEA3E3E, "W", PATH_DOC, setOf("wps.cn", "wps.com", "kdocs.cn"), setOf("wps", "wps office", "金山文档")),
        spec("flomo", "flomo", OfflineIconCategory.PRODUCTIVITY, 0xFF30CF79, "F", PATH_DOC, setOf("flomoapp.com"), setOf("flomo", "浮墨笔记")),
        spec("raycast", "Raycast", OfflineIconCategory.PRODUCTIVITY, 0xFFFF6363, "R", PATH_TERMINAL, setOf("raycast.com"), setOf("raycast")),
        spec("setapp", "Setapp", OfflineIconCategory.PRODUCTIVITY, 0xFFE6A27E, "S", PATH_DEVICE, setOf("setapp.com"), setOf("setapp")),
        spec("craft", "Craft", OfflineIconCategory.PRODUCTIVITY, 0xFF1E88E5, "C", PATH_DOC, setOf("craft.do"), setOf("craft")),
        spec("readwise", "Readwise", OfflineIconCategory.PRODUCTIVITY, 0xFF2B6CB0, "R", PATH_BOOK, setOf("readwise.io"), setOf("readwise")),
    )

    private fun emailSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("gmail", "Gmail", OfflineIconCategory.EMAIL, 0xFFEA4335, "G", PATH_MAIL, setOf("gmail.com", "mail.google.com"), setOf("gmail"), setOf("com.google.android.gm")),
        spec("outlook", "Outlook", OfflineIconCategory.EMAIL, 0xFF0078D4, "O", PATH_MAIL, setOf("outlook.com", "outlook.live.com", "hotmail.com"), setOf("outlook", "hotmail"), setOf("com.microsoft.office.outlook")),
        spec("yahoo", "Yahoo", OfflineIconCategory.EMAIL, 0xFF6001D2, "Y", PATH_MAIL, setOf("yahoo.com", "yahoo.co.jp", "mail.yahoo.com"), setOf("yahoo", "yahoo mail")),
        spec("proton", "Proton", OfflineIconCategory.EMAIL, 0xFF6D4AFF, "P", PATH_SHIELD, setOf("proton.me", "protonmail.com", "proton.ch"), setOf("proton", "proton mail", "protonmail", "proton vpn"), setOf("ch.protonmail.android")),
        spec("tuta", "Tuta", OfflineIconCategory.EMAIL, 0xFF840010, "T", PATH_MAIL, setOf("tuta.com", "tutanota.com"), setOf("tuta", "tutanota")),
        spec("fastmail", "Fastmail", OfflineIconCategory.EMAIL, 0xFF1F6FEB, "F", PATH_MAIL, setOf("fastmail.com", "fastmail.fm"), setOf("fastmail")),
        spec("zoho", "Zoho", OfflineIconCategory.EMAIL, 0xFFC8202B, "Z", PATH_MAIL, setOf("zoho.com", "zoho.eu", "zoho.com.cn"), setOf("zoho", "zoho mail")),
        spec("gmx", "GMX", OfflineIconCategory.EMAIL, 0xFF1C449B, "G", PATH_MAIL, setOf("gmx.com", "gmx.net", "gmx.de"), setOf("gmx")),
        spec("yandex", "Yandex", OfflineIconCategory.EMAIL, 0xFFFC3F1D, "Y", PATH_MAIL, setOf("yandex.ru", "yandex.com"), setOf("yandex")),
        spec("mailru", "Mail.ru", OfflineIconCategory.EMAIL, 0xFF005FF9, "M", PATH_MAIL, setOf("mail.ru"), setOf("mail.ru")),
        spec("qqmail", "QQ Mail", OfflineIconCategory.EMAIL, 0xFF1E88E5, "Q", PATH_MAIL, setOf("mail.qq.com", "exmail.qq.com"), setOf("qq mail", "qq邮箱", "腾讯企业邮")),
        spec("netease163", "NetEase 163 Mail", OfflineIconCategory.EMAIL, 0xFFD43C33, "N", PATH_MAIL, setOf("mail.163.com", "163.com", "126.com", "yeah.net"), setOf("163 mail", "网易邮箱", "163邮箱", "126邮箱")),
        spec("sinamail", "Sina Mail", OfflineIconCategory.EMAIL, 0xFFE6162D, "S", PATH_MAIL, setOf("mail.sina.com.cn", "sina.com.cn"), setOf("sina mail", "新浪邮箱")),
        spec("hey", "HEY", OfflineIconCategory.EMAIL, 0xFF5522FA, "H", PATH_MAIL, setOf("hey.com"), setOf("hey", "hey mail")),
    )

    private fun securitySpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("bitwarden", "Bitwarden", OfflineIconCategory.SECURITY, 0xFF175DDC, "B", PATH_BITWARDEN, setOf("bitwarden.com", "bitwarden.eu"), setOf("bitwarden", "vaultwarden"), setOf("com.x8bit.bitwarden")),
        spec("1password", "1Password", OfflineIconCategory.SECURITY, 0xFF0094F5, "1", PATH_KEY, setOf("1password.com", "1password.eu", "1password.ca"), setOf("1password"), setOf("com.agilebits.onepassword")),
        spec("dashlane", "Dashlane", OfflineIconCategory.SECURITY, 0xFF0E353D, "D", PATH_SHIELD, setOf("dashlane.com"), setOf("dashlane")),
        spec("lastpass", "LastPass", OfflineIconCategory.SECURITY, 0xFFD32D27, "L", PATH_KEY, setOf("lastpass.com"), setOf("lastpass")),
        spec("keeper", "Keeper", OfflineIconCategory.SECURITY, 0xFFFFC700, "K", PATH_KEY, setOf("keepersecurity.com"), setOf("keeper")),
        spec("nordvpn", "NordVPN", OfflineIconCategory.SECURITY, 0xFF4687FF, "N", PATH_VPN, setOf("nordvpn.com", "nordaccount.com", "nordpass.com"), setOf("nordvpn", "nordpass")),
        spec("mullvad", "Mullvad", OfflineIconCategory.SECURITY, 0xFF294D73, "M", PATH_VPN, setOf("mullvad.net"), setOf("mullvad", "mullvad vpn")),
        spec("expressvpn", "ExpressVPN", OfflineIconCategory.SECURITY, 0xFFDA3940, "E", PATH_VPN, setOf("expressvpn.com"), setOf("expressvpn")),
        spec("surfshark", "Surfshark", OfflineIconCategory.SECURITY, 0xFF1ECAD3, "S", PATH_VPN, setOf("surfshark.com"), setOf("surfshark")),
        spec("okta", "Okta", OfflineIconCategory.SECURITY, 0xFF007DC1, "O", PATH_SHIELD, setOf("okta.com"), setOf("okta")),
        spec("auth0", "Auth0", OfflineIconCategory.SECURITY, 0xFFEB5424, "A", PATH_SHIELD, setOf("auth0.com"), setOf("auth0")),
        spec("duo", "Duo Security", OfflineIconCategory.SECURITY, 0xFF6DC04B, "D", PATH_SHIELD, setOf("duo.com", "duosecurity.com"), setOf("duo", "duo security")),
        spec("yubico", "Yubico", OfflineIconCategory.SECURITY, 0xFF84BD00, "Y", PATH_KEY, setOf("yubico.com"), setOf("yubico", "yubikey")),
        spec("ente", "Ente", OfflineIconCategory.SECURITY, 0xFF1DB954, "E", PATH_SHIELD, setOf("ente.io"), setOf("ente", "ente auth")),
        spec("hibp", "Have I Been Pwned", OfflineIconCategory.SECURITY, 0xFF3A9EC4, "H", PATH_SHIELD, setOf("haveibeenpwned.com"), setOf("have i been pwned", "hibp")),
        spec("adguard", "AdGuard", OfflineIconCategory.SECURITY, 0xFF68BC71, "A", PATH_SHIELD, setOf("adguard.com", "adguard-dns.io"), setOf("adguard")),
        spec("nextdns", "NextDNS", OfflineIconCategory.SECURITY, 0xFF007BFF, "N", PATH_SHIELD, setOf("nextdns.io"), setOf("nextdns")),
    )

    private fun travelSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("airbnb", "Airbnb", OfflineIconCategory.TRAVEL, 0xFFFF5A5F, "A", PATH_HOTEL, setOf("airbnb.com", "airbnb.cn"), setOf("airbnb", "爱彼迎"), setOf("com.airbnb.android")),
        spec("booking", "Booking.com", OfflineIconCategory.TRAVEL, 0xFF003580, "B", PATH_HOTEL, setOf("booking.com"), setOf("booking", "booking.com"), setOf("com.booking")),
        spec("expedia", "Expedia", OfflineIconCategory.TRAVEL, 0xFF00355F, "E", PATH_TRAVEL, setOf("expedia.com"), setOf("expedia")),
        spec("agoda", "Agoda", OfflineIconCategory.TRAVEL, 0xFF5392F9, "A", PATH_HOTEL, setOf("agoda.com"), setOf("agoda")),
        spec("tripcom", "Trip.com / Ctrip", OfflineIconCategory.TRAVEL, 0xFF287DFA, "T", PATH_TRAVEL, setOf("trip.com", "ctrip.com"), setOf("trip.com", "ctrip", "携程"), setOf("ctrip.android.view")),
        spec("qunar", "Qunar", OfflineIconCategory.TRAVEL, 0xFF00BCD4, "Q", PATH_TRAVEL, setOf("qunar.com"), setOf("qunar", "去哪儿")),
        spec("fliggy", "Fliggy", OfflineIconCategory.TRAVEL, 0xFFFFC900, "F", PATH_TRAVEL, setOf("fliggy.com"), setOf("fliggy", "飞猪")),
        spec("rail12306", "China Railway 12306", OfflineIconCategory.TRAVEL, 0xFF1E88E5, "1", PATH_TRAVEL, setOf("12306.cn"), setOf("12306", "铁路12306"), setOf("com.MobileTicket")),
        spec("uber", "Uber", OfflineIconCategory.TRAVEL, 0xFF000000, "U", PATH_CAR, setOf("uber.com"), setOf("uber"), setOf("com.ubercab")),
        spec("lyft", "Lyft", OfflineIconCategory.TRAVEL, 0xFFFF00BF, "L", PATH_CAR, setOf("lyft.com"), setOf("lyft")),
        spec("didi", "DiDi", OfflineIconCategory.TRAVEL, 0xFFFF7900, "D", PATH_CAR, setOf("didiglobal.com", "xiaojukeji.com"), setOf("didi", "滴滴", "滴滴出行"), setOf("com.sdu.didi.psnger")),
        spec("delta", "Delta Air Lines", OfflineIconCategory.TRAVEL, 0xFF003366, "D", PATH_TRAVEL, setOf("delta.com"), setOf("delta", "delta air lines")),
        spec("united", "United Airlines", OfflineIconCategory.TRAVEL, 0xFF002244, "U", PATH_TRAVEL, setOf("united.com"), setOf("united", "united airlines")),
        spec("aa", "American Airlines", OfflineIconCategory.TRAVEL, 0xFF0078D2, "A", PATH_TRAVEL, setOf("aa.com"), setOf("american airlines")),
        spec("singaporeair", "Singapore Airlines", OfflineIconCategory.TRAVEL, 0xFFF99F1C, "S", PATH_TRAVEL, setOf("singaporeair.com"), setOf("singapore airlines", "krisflyer", "新加坡航空")),
        spec("cathaypacific", "Cathay Pacific", OfflineIconCategory.TRAVEL, 0xFF006564, "C", PATH_TRAVEL, setOf("cathaypacific.com"), setOf("cathay pacific", "国泰航空")),
        spec("ana", "ANA", OfflineIconCategory.TRAVEL, 0xFF13448F, "A", PATH_TRAVEL, setOf("ana.co.jp"), setOf("ana", "all nippon airways")),
        spec("jal", "JAL", OfflineIconCategory.TRAVEL, 0xFFCC0000, "J", PATH_TRAVEL, setOf("jal.co.jp"), setOf("jal", "japan airlines")),
        spec("airchina", "Air China", OfflineIconCategory.TRAVEL, 0xFFE60012, "A", PATH_TRAVEL, setOf("airchina.com.cn", "airchina.com"), setOf("air china", "中国国航")),
        spec("csair", "China Southern", OfflineIconCategory.TRAVEL, 0xFF008BCE, "C", PATH_TRAVEL, setOf("csair.com"), setOf("china southern", "南方航空")),
        spec("ceair", "China Eastern", OfflineIconCategory.TRAVEL, 0xFFDA251D, "C", PATH_TRAVEL, setOf("ceair.com"), setOf("china eastern", "东方航空")),
        spec("marriott", "Marriott", OfflineIconCategory.TRAVEL, 0xFFA50034, "M", PATH_HOTEL, setOf("marriott.com"), setOf("marriott", "万豪")),
        spec("hilton", "Hilton", OfflineIconCategory.TRAVEL, 0xFF104C97, "H", PATH_HOTEL, setOf("hilton.com"), setOf("hilton", "希尔顿")),
        spec("hyatt", "Hyatt", OfflineIconCategory.TRAVEL, 0xFF1C2D40, "H", PATH_HOTEL, setOf("hyatt.com"), setOf("hyatt", "凯悦")),
        spec("ihg", "IHG", OfflineIconCategory.TRAVEL, 0xFFD96932, "I", PATH_HOTEL, setOf("ihg.com"), setOf("ihg", "洲际酒店")),
        spec("klook", "Klook", OfflineIconCategory.TRAVEL, 0xFFFF5B00, "K", PATH_TRAVEL, setOf("klook.com"), setOf("klook", "客路")),
    )

    private fun telecomAndEducationSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("att", "AT&T", OfflineIconCategory.TELECOM, 0xFF00A8E0, "A", PATH_TELECOM, setOf("att.com"), setOf("at&t", "att")),
        spec("verizon", "Verizon", OfflineIconCategory.TELECOM, 0xFFCD040B, "V", PATH_TELECOM, setOf("verizon.com"), setOf("verizon")),
        spec("tmobile", "T-Mobile", OfflineIconCategory.TELECOM, 0xFFE20074, "T", PATH_TELECOM, setOf("t-mobile.com"), setOf("t-mobile", "tmobile")),
        spec("vodafone", "Vodafone", OfflineIconCategory.TELECOM, 0xFFE60000, "V", PATH_TELECOM, setOf("vodafone.com", "vodafone.co.uk"), setOf("vodafone")),
        spec("chinamobile", "China Mobile", OfflineIconCategory.TELECOM, 0xFF0085D0, "C", PATH_TELECOM, setOf("10086.cn", "chinamobileltd.com"), setOf("china mobile", "中国移动", "10086")),
        spec("chinaunicom", "China Unicom", OfflineIconCategory.TELECOM, 0xFFE60012, "C", PATH_TELECOM, setOf("10010.com", "chinaunicom.com.cn"), setOf("china unicom", "中国联通", "10010")),
        spec("chinatelecom", "China Telecom", OfflineIconCategory.TELECOM, 0xFF005BAC, "C", PATH_TELECOM, setOf("189.cn", "chinatelecom.com.cn"), setOf("china telecom", "中国电信", "10000")),
        spec("singtel", "Singtel", OfflineIconCategory.TELECOM, 0xFFED1A3D, "S", PATH_TELECOM, setOf("singtel.com"), setOf("singtel")),
        spec("starhub", "StarHub", OfflineIconCategory.TELECOM, 0xFF72BF44, "S", PATH_TELECOM, setOf("starhub.com"), setOf("starhub")),
        spec("docomo", "NTT DOCOMO", OfflineIconCategory.TELECOM, 0xFFCC0033, "D", PATH_TELECOM, setOf("docomo.ne.jp"), setOf("docomo", "ntt docomo")),
        spec("softbank", "SoftBank", OfflineIconCategory.TELECOM, 0xFF7F7F7F, "S", PATH_TELECOM, setOf("softbank.jp"), setOf("softbank")),
        spec("coursera", "Coursera", OfflineIconCategory.EDUCATION, 0xFF0056D2, "C", PATH_BOOK, setOf("coursera.org"), setOf("coursera")),
        spec("udemy", "Udemy", OfflineIconCategory.EDUCATION, 0xFFA435F0, "U", PATH_BOOK, setOf("udemy.com"), setOf("udemy")),
        spec("edx", "edX", OfflineIconCategory.EDUCATION, 0xFF02262B, "E", PATH_BOOK, setOf("edx.org"), setOf("edx")),
        spec("khanacademy", "Khan Academy", OfflineIconCategory.EDUCATION, 0xFF14BF96, "K", PATH_BOOK, setOf("khanacademy.org"), setOf("khan academy")),
        spec("duolingo", "Duolingo", OfflineIconCategory.EDUCATION, 0xFF58CC02, "D", PATH_BOOK, setOf("duolingo.com"), setOf("duolingo", "多邻国"), setOf("com.duolingo")),
        spec("leetcode", "LeetCode", OfflineIconCategory.EDUCATION, 0xFFFFA116, "L", PATH_CODE, setOf("leetcode.com", "leetcode.cn"), setOf("leetcode", "力扣")),
        spec("hackerrank", "HackerRank", OfflineIconCategory.EDUCATION, 0xFF00EA64, "H", PATH_CODE, setOf("hackerrank.com"), setOf("hackerrank")),
        spec("wikipedia", "Wikipedia", OfflineIconCategory.EDUCATION, 0xFF111111, "W", PATH_BOOK, setOf("wikipedia.org", "wikimedia.org"), setOf("wikipedia", "维基百科")),
        spec("medium", "Medium", OfflineIconCategory.EDUCATION, 0xFF111111, "M", PATH_DOC, setOf("medium.com"), setOf("medium")),
        spec("substack", "Substack", OfflineIconCategory.EDUCATION, 0xFFFF6719, "S", PATH_DOC, setOf("substack.com"), setOf("substack")),
        spec("nytimes", "New York Times", OfflineIconCategory.EDUCATION, 0xFF111111, "N", PATH_DOC, setOf("nytimes.com"), setOf("new york times", "nytimes")),
        spec("wsj", "Wall Street Journal", OfflineIconCategory.EDUCATION, 0xFF111111, "W", PATH_DOC, setOf("wsj.com"), setOf("wall street journal", "wsj")),
        spec("bloomberg", "Bloomberg", OfflineIconCategory.EDUCATION, 0xFF2800D7, "B", PATH_DOC, setOf("bloomberg.com"), setOf("bloomberg")),
        spec("economist", "The Economist", OfflineIconCategory.EDUCATION, 0xFFE3120B, "E", PATH_DOC, setOf("economist.com"), setOf("the economist", "economist")),
        spec("hackernews", "Hacker News", OfflineIconCategory.EDUCATION, 0xFFFF6600, "Y", PATH_CODE, setOf("news.ycombinator.com", "ycombinator.com"), setOf("hacker news", "ycombinator")),
    )

    private fun techAndAiSpecs(): List<OfflineVectorIconSpec> = listOf(
        spec("openai", "OpenAI / ChatGPT", OfflineIconCategory.AI_TECH, 0xFF10A37F, "O", PATH_OPENAI, setOf("openai.com", "chatgpt.com"), setOf("openai", "chatgpt"), setOf("com.openai.chatgpt")),
        spec("anthropic", "Claude / Anthropic", OfflineIconCategory.AI_TECH, 0xFFD97757, "C", PATH_SPARKLE, setOf("claude.ai", "anthropic.com"), setOf("claude", "anthropic"), setOf("com.anthropic.claude")),
        spec("deepseek", "DeepSeek", OfflineIconCategory.AI_TECH, 0xFF4D6BFE, "D", PATH_SPARKLE, setOf("deepseek.com"), setOf("deepseek", "深度求索"), setOf("com.deepseek.chat")),
        spec("perplexity", "Perplexity", OfflineIconCategory.AI_TECH, 0xFF20808D, "P", PATH_SPARKLE, setOf("perplexity.ai"), setOf("perplexity")),
        spec("huggingface", "Hugging Face", OfflineIconCategory.AI_TECH, 0xFFFFD21E, "H", PATH_SPARKLE, setOf("huggingface.co"), setOf("hugging face", "huggingface")),
        spec("midjourney", "Midjourney", OfflineIconCategory.AI_TECH, 0xFF1B1F3B, "M", PATH_SPARKLE, setOf("midjourney.com"), setOf("midjourney")),
        spec("xai", "Grok / xAI", OfflineIconCategory.AI_TECH, 0xFF111111, "G", PATH_SPARKLE, setOf("x.ai", "grok.com"), setOf("grok", "xai")),
        spec("mistral", "Mistral AI", OfflineIconCategory.AI_TECH, 0xFFFF7000, "M", PATH_SPARKLE, setOf("mistral.ai"), setOf("mistral", "mistral ai")),
        spec("kimi", "Kimi", OfflineIconCategory.AI_TECH, 0xFF1E1E24, "K", PATH_SPARKLE, setOf("kimi.moonshot.cn", "moonshot.cn"), setOf("kimi", "moonshot")),
        spec("qwen", "Qwen / Tongyi", OfflineIconCategory.AI_TECH, 0xFF615CED, "Q", PATH_SPARKLE, setOf("tongyi.aliyun.com", "qwenlm.ai"), setOf("qwen", "通义千问")),
        spec("doubao", "Doubao", OfflineIconCategory.AI_TECH, 0xFF3370FF, "D", PATH_SPARKLE, setOf("doubao.com"), setOf("doubao", "豆包")),
        spec("baidu", "Baidu", OfflineIconCategory.AI_TECH, 0xFF2932E1, "B", PATH_GLOBE, setOf("baidu.com"), setOf("baidu", "百度"), setOf("com.baidu.searchbox")),
        spec("bing", "Bing", OfflineIconCategory.AI_TECH, 0xFF008373, "B", PATH_GLOBE, setOf("bing.com"), setOf("bing", "必应")),
        spec("duckduckgo", "DuckDuckGo", OfflineIconCategory.AI_TECH, 0xFFDE5833, "D", PATH_GLOBE, setOf("duckduckgo.com"), setOf("duckduckgo")),
        spec("kagi", "Kagi", OfflineIconCategory.AI_TECH, 0xFFFFB319, "K", PATH_GLOBE, setOf("kagi.com"), setOf("kagi")),
        spec("mozilla", "Mozilla / Firefox", OfflineIconCategory.AI_TECH, 0xFFFF7139, "M", PATH_GLOBE, setOf("mozilla.org", "firefox.com"), setOf("mozilla", "firefox"), setOf("org.mozilla.firefox")),
        spec("brave", "Brave", OfflineIconCategory.AI_TECH, 0xFFFB542B, "B", PATH_SHIELD, setOf("brave.com"), setOf("brave")),
        spec("samsung", "Samsung", OfflineIconCategory.AI_TECH, 0xFF1428A0, "S", PATH_DEVICE, setOf("samsung.com", "account.samsung.com"), setOf("samsung", "三星")),
        spec("sony", "Sony", OfflineIconCategory.AI_TECH, 0xFF000000, "S", PATH_DEVICE, setOf("sony.com", "sony.jp"), setOf("sony", "索尼")),
        spec("huawei", "Huawei", OfflineIconCategory.AI_TECH, 0xFFCF0A2C, "H", PATH_DEVICE, setOf("huawei.com", "vmall.com"), setOf("huawei", "华为")),
        spec("xiaomi", "Xiaomi", OfflineIconCategory.AI_TECH, 0xFFFF6900, "X", PATH_DEVICE, setOf("mi.com", "xiaomi.com"), setOf("xiaomi", "小米", "米家"), setOf("com.xiaomi.smarthome")),
        spec("oppo", "OPPO", OfflineIconCategory.AI_TECH, 0xFF1DA362, "O", PATH_DEVICE, setOf("oppo.com", "heytap.com"), setOf("oppo", "欢太")),
        spec("vivo", "vivo", OfflineIconCategory.AI_TECH, 0xFF415FFF, "V", PATH_DEVICE, setOf("vivo.com", "vivo.com.cn"), setOf("vivo")),
        spec("oneplus", "OnePlus", OfflineIconCategory.AI_TECH, 0xFFEB0028, "O", PATH_DEVICE, setOf("oneplus.com"), setOf("oneplus", "一加")),
        spec("lenovo", "Lenovo", OfflineIconCategory.AI_TECH, 0xFFE2231A, "L", PATH_DEVICE, setOf("lenovo.com", "lenovo.com.cn"), setOf("lenovo", "联想")),
        spec("dell", "Dell", OfflineIconCategory.AI_TECH, 0xFF007DB8, "D", PATH_DEVICE, setOf("dell.com"), setOf("dell", "戴尔")),
        spec("hp", "HP", OfflineIconCategory.AI_TECH, 0xFF0096D6, "H", PATH_DEVICE, setOf("hp.com"), setOf("hp", "惠普")),
        spec("asus", "ASUS", OfflineIconCategory.AI_TECH, 0xFF00539B, "A", PATH_DEVICE, setOf("asus.com"), setOf("asus", "华硕")),
        spec("nvidia", "NVIDIA", OfflineIconCategory.AI_TECH, 0xFF76B900, "N", PATH_DEVICE, setOf("nvidia.com"), setOf("nvidia", "英伟达")),
        spec("amd", "AMD", OfflineIconCategory.AI_TECH, 0xFFED1C24, "A", PATH_DEVICE, setOf("amd.com"), setOf("amd")),
        spec("intel", "Intel", OfflineIconCategory.AI_TECH, 0xFF0071C5, "I", PATH_DEVICE, setOf("intel.com"), setOf("intel", "英特尔")),
        spec("dji", "DJI", OfflineIconCategory.AI_TECH, 0xFF111111, "D", PATH_DEVICE, setOf("dji.com"), setOf("dji", "大疆")),
        spec("garmin", "Garmin", OfflineIconCategory.AI_TECH, 0xFF007CC3, "G", PATH_DEVICE, setOf("garmin.com", "connect.garmin.com"), setOf("garmin", "佳明")),
        spec("strava", "Strava", OfflineIconCategory.GENERAL, 0xFFFC4C02, "S", PATH_GLOBE, setOf("strava.com"), setOf("strava")),
        spec("tesla", "Tesla", OfflineIconCategory.GENERAL, 0xFFCC0000, "T", PATH_CAR, setOf("tesla.com", "tesla.cn"), setOf("tesla", "特斯拉")),
        spec("byd", "BYD", OfflineIconCategory.GENERAL, 0xFFD6001C, "B", PATH_CAR, setOf("byd.com"), setOf("byd", "比亚迪")),
        spec("nio", "NIO", OfflineIconCategory.GENERAL, 0xFF00B4E5, "N", PATH_CAR, setOf("nio.com"), setOf("nio", "蔚来")),
        spec("xpeng", "XPeng", OfflineIconCategory.GENERAL, 0xFF1F2937, "X", PATH_CAR, setOf("xiaopeng.com", "xpeng.com"), setOf("xpeng", "小鹏")),
        spec("liauto", "Li Auto", OfflineIconCategory.GENERAL, 0xFF006B5B, "L", PATH_CAR, setOf("lixiang.com"), setOf("li auto", "理想汽车")),
        spec("homeassistant", "Home Assistant", OfflineIconCategory.GENERAL, 0xFF18BCF2, "H", PATH_SERVER, setOf("home-assistant.io"), setOf("home assistant")),
        spec("singpass", "Singpass", OfflineIconCategory.GENERAL, 0xFFF4333D, "S", PATH_SHIELD, setOf("singpass.gov.sg"), setOf("singpass")),
        spec("govcn", "Gov.cn", OfflineIconCategory.GENERAL, 0xFFC8102E, "G", PATH_SHIELD, setOf("gov.cn"), setOf("政务服务")),
    )

    private val domainIndex: Map<String, OfflineVectorIconSpec> = buildMap {
        for (item in catalogItems) {
            for (domain in item.domains) {
                val normalized = domain.lowercase(Locale.ROOT).trim()
                if (normalized.isNotEmpty()) {
                    putIfAbsent(normalized, item)
                }
            }
        }
    }

    private val packageIndex: Map<String, OfflineVectorIconSpec> = buildMap {
        for (item in catalogItems) {
            for (pkg in item.packageNames) {
                val normalized = pkg.lowercase(Locale.ROOT).trim()
                if (normalized.isNotEmpty()) {
                    putIfAbsent(normalized, item)
                }
            }
        }
    }

    private val aliasIndex: Map<String, OfflineVectorIconSpec> = buildMap {
        for (item in catalogItems) {
            putIfAbsent(item.id.lowercase(Locale.ROOT), item)
            putIfAbsent(item.displayName.lowercase(Locale.ROOT), item)
            for (alias in item.aliases) {
                val normalized = alias.lowercase(Locale.ROOT).trim()
                if (normalized.isNotEmpty()) {
                    putIfAbsent(normalized, item)
                }
            }
        }
    }

    private val cjkAliases: List<Pair<String, OfflineVectorIconSpec>> = buildList {
        for (item in catalogItems) {
            for (alias in item.aliases) {
                val normalized = alias.lowercase(Locale.ROOT).trim()
                if (normalized.length >= 2 && normalized.any { it.code > 127 }) {
                    add(normalized to item)
                }
            }
        }
    }.sortedByDescending { it.first.length }

    private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9+.]+")
    private val CAMEL_SPLIT_REGEX = Regex("(?<=[a-z])(?=[A-Z])")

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

    fun matchPackageName(rawPackageOrUri: String): OfflineVectorIconSpec? {
        val trimmed = rawPackageOrUri.trim()
        if (trimmed.isEmpty()) return null
        val pkg = InstalledIconCatalog.extractPackageFromUrl(trimmed) ?: trimmed
        return packageIndex[pkg.lowercase(Locale.ROOT)]
    }

    fun matchTitle(title: String?): OfflineVectorIconSpec? {
        val raw = title?.trim() ?: return null
        if (raw.isEmpty()) return null
        val lowered = raw.lowercase(Locale.ROOT)

        // 1. Exact full-title match (e.g. "GitHub", "X", "Alipay", "GitHub Enterprise")
        aliasIndex[lowered]?.let { return it }

        // 2. Domain embedded in title (e.g. "github.com - Work")
        for (part in lowered.split(' ', '|', '-', '/', '(', ')')) {
            if ('.' in part) {
                matchHost(part)?.let { return it }
            }
        }

        // 3. Token & multi-word phrase match (avoids false positives like "ing" in "Banking")
        val tokens = tokenizeTitle(raw)
        if (tokens.isNotEmpty()) {
            // Prefer longest matching n-gram (3-gram, 2-gram, then 1-gram)
            for (window in listOf(3, 2, 1)) {
                if (tokens.size < window) continue
                for (i in 0..(tokens.size - window)) {
                    val phrase = tokens.subList(i, i + window).joinToString(" ")
                    aliasIndex[phrase]?.let { return it }
                }
            }
        }

        // 4. CJK / non-ASCII brand substring match (longest alias first)
        if (lowered.any { it.code > 127 }) {
            for ((alias, spec) in cjkAliases) {
                if (alias in lowered) return spec
            }
        }

        return null
    }

    /**
     * Unified Tier 2 offline brand matcher checking URL domains, Android package names,
     * and entry title in strict deterministic order.
     */
    fun matchEntry(
        title: String? = null,
        urls: List<String> = emptyList(),
        packageName: String? = null,
    ): OfflineVectorIconSpec? {
        for (url in urls) {
            matchHost(url)?.let { return it }
        }
        if (!packageName.isNullOrBlank()) {
            matchPackageName(packageName)?.let { return it }
        }
        for (url in urls) {
            val pkg = InstalledIconCatalog.extractPackageFromUrl(url)
            if (pkg != null) {
                matchPackageName(pkg)?.let { return it }
            }
        }
        return matchTitle(title)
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
        val host = uri.host?.lowercase(Locale.ROOT)?.trim()?.trimEnd('.') ?: return null
        if (host.isEmpty() || '.' !in host) return null
        return host.removePrefix("www.")
    }

    private fun tokenizeTitle(raw: String): List<String> {
        val camelExpanded = raw.replace(CAMEL_SPLIT_REGEX, " ")
        return camelExpanded
            .lowercase(Locale.ROOT)
            .split(TOKEN_SPLIT_REGEX)
            .filter { it.isNotBlank() }
    }

    private fun spec(
        id: String,
        displayName: String,
        category: OfflineIconCategory,
        accentColorArgb: Long,
        monogram: String,
        vectorPathData: String,
        domains: Set<String>,
        aliases: Set<String> = emptySet(),
        packageNames: Set<String> = emptySet(),
    ) = OfflineVectorIconSpec(
        id = id,
        displayName = displayName,
        category = category,
        accentColorArgb = accentColorArgb,
        monogram = monogram.take(1).uppercase(Locale.ROOT),
        vectorPathData = vectorPathData,
        domains = domains,
        aliases = aliases,
        packageNames = packageNames,
    )
}
