package dev.tedbin.vetra

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.tedbin.vetra.core.designsystem.VetraGlassContrastPolicy
import dev.tedbin.vetra.core.designsystem.VetraGlassSurfaceRole
import dev.tedbin.vetra.core.designsystem.VetraVisualPolicy
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.feature.steam.SteamConfirmationsClient
import dev.tedbin.vetra.feature.steam.SteamNetworkConsentException
import dev.tedbin.vetra.feature.steam.SteamNetworkTransport
import dev.tedbin.vetra.feature.steam.SteamTimeAligner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * Automated UI accessibility, WCAG contrast, narrow-screen truncation,
 * bottom dock bounds, RTL force-LTR, and default zero-network QA suite.
 */
class UiAccessibilityAndTruncationQaTest {

    @Test
    fun darkGlassAndSolidHighContrastScrimMeetWcagContrastThresholds() {
        // Dark glass tint & scrim must remain sufficiently opaque over bright underlying content
        assertTrue(
            "Dark glass tint alpha must be >= 0.80f",
            VetraGlassContrastPolicy.DARK_GLASS_TINT_ALPHA >= 0.80f,
        )
        assertTrue(
            "Dark sheet scrim alpha must be >= 0.75f",
            VetraGlassContrastPolicy.DARK_SHEET_SCRIM_ALPHA >= 0.75f,
        )
        assertTrue(
            "Solid high-contrast scrim alpha must be >= 0.80f",
            VetraGlassContrastPolicy.SOLID_HIGH_CONTRAST_SCRIM_ALPHA >= 0.80f,
        )
        assertEquals(
            1.0f,
            VetraGlassContrastPolicy.glassTintAlpha(isDark = true, isSolidHighContrast = true),
            0.0001f,
        )
        assertEquals(
            1.0f,
            VetraGlassContrastPolicy.glassTintAlpha(isDark = false, isSolidHighContrast = true),
            0.0001f,
        )

        // Worst-case bright white backdrop behind dark glass surface (#121318 at DARK_GLASS_TINT_ALPHA)
        val darkGlassSurface = Color(0xFF121318)
            .copy(alpha = VetraGlassContrastPolicy.DARK_GLASS_TINT_ALPHA)
            .compositeOver(Color.White)
        val onDarkSurfacePrimary = Color(0xFFF2F2F7)
        val onDarkSurfaceSecondary = Color(0xFFC4C6D0)
        val textRatio = wcagContrastRatio(onDarkSurfacePrimary, darkGlassSurface)
        val iconRatio = wcagContrastRatio(onDarkSurfaceSecondary, darkGlassSurface)

        assertTrue(
            "Primary text contrast over dark glass must meet WCAG AA (>= 4.5:1), got $textRatio",
            textRatio >= 4.5,
        )
        assertTrue(
            "Secondary icon/text contrast over dark glass must meet WCAG AA non-text (>= 3.0:1), got $iconRatio",
            iconRatio >= 3.0,
        )

        // Solid high-contrast mode & BODY_CONTENT must always disable blur
        val highContrastPolicy = VetraVisualPolicy(
            isCrossWindowBlurEnabled = true,
            isUserGlassEnabled = true,
            isSolidHighContrastMode = true,
        )
        assertTrue(highContrastPolicy.isSolidSurfaceForced)
        assertFalse(highContrastPolicy.isGlassAllowed)
        assertFalse(highContrastPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.LOCK_AMBIENT))
        assertFalse(highContrastPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.FLOATING_CHROME))

        val normalPolicy = VetraVisualPolicy(
            isCrossWindowBlurEnabled = true,
            isUserGlassEnabled = true,
        )
        assertTrue(normalPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.LOCK_AMBIENT))
        assertFalse(
            "Scrollable body lists/forms must never use live blur",
            normalPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.BODY_CONTENT),
        )
    }

    @Test
    fun bottomDockEnforcesTwoToSixBoundsAndShortNonTruncatingLabels() {
        assertFalse(VetraSecurityPreferences.isValidDockTabCount(1))
        assertTrue(VetraSecurityPreferences.isValidDockTabCount(2))
        assertTrue(VetraSecurityPreferences.isValidDockTabCount(3))
        assertTrue(VetraSecurityPreferences.isValidDockTabCount(4))
        assertTrue(VetraSecurityPreferences.isValidDockTabCount(5))
        assertTrue(VetraSecurityPreferences.isValidDockTabCount(6))
        assertFalse(VetraSecurityPreferences.isValidDockTabCount(7))

        val tooFew = resolveDockDestinations(listOf("VAULT"))
        assertEquals(2, tooFew.size)
        val tooMany = resolveDockDestinations(VetraSecurityPreferences.SUPPORTED_DOCK_TAB_IDS)
        assertEquals(6, tooMany.size)
        assertEquals(tooMany.map { it.id }.distinct().size, tooMany.size)

        // Verify all Chinese dock tab labels across strings*.xml are 2..3 CJK chars (or <=5 ASCII like Steam)
        val zhStrings = readRepoStringsDir("app/src/main/res/values-zh-rCN")
        val navTabRegex = Regex("""<string name="nav_tab_[^"]+">([^<]+)</string>""")
        val zhLabels = navTabRegex.findAll(zhStrings).map { it.groupValues[1].trim() }.toList()
        assertTrue("Expected >= 8 Chinese nav_tab_* resources, got ${zhLabels.size}", zhLabels.size >= 8)
        for (label in zhLabels) {
            val isAscii = label.all { it.code < 128 }
            val maxLen = if (isAscii) 5 else 3
            assertTrue(
                "Chinese dock label '$label' must be 2..$maxLen chars to prevent narrow-screen truncation",
                label.length in 2..maxLen,
            )
        }

        // Verify all English dock tab labels across strings*.xml are compact single-line words
        val enStrings = readRepoStringsDir("app/src/main/res/values")
        val enLabels = navTabRegex.findAll(enStrings).map { it.groupValues[1].trim() }.toList()
        assertTrue("Expected >= 8 English nav_tab_* resources, got ${enLabels.size}", enLabels.size >= 8)
        for (label in enLabels) {
            assertTrue(
                "English dock label '$label' must be <= 13 chars and single-line",
                label.length <= 13 && !label.contains('\n'),
            )
        }
    }

    @Test
    fun authenticatorAndSteamButtonsEnforceSingleLineNonWrappingRules() {
        val steamScreen = readRepoFile(
            "feature/steam/src/main/kotlin/dev/tedbin/vetra/feature/steam/SteamGuardScreen.kt",
        )
        val steamDialogs = readRepoFile(
            "feature/steam/src/main/kotlin/dev/tedbin/vetra/feature/steam/SteamGuardDialogs.kt",
        )
        assertTrue(
            "SteamGuardScreen must enforce maxLines = 1 and softWrap = false on action buttons",
            steamScreen.contains("maxLines = 1") && steamScreen.contains("softWrap = false"),
        )
        assertTrue(
            "SteamGuardDialogs must enforce single-line non-wrapping on 4-way bind selector",
            steamDialogs.contains("maxLines = 1") && steamDialogs.contains("softWrap = false"),
        )

        // Verify Steam 4-way bind labels in Chinese are compact (<= 6 chars)
        val zhSteamStrings = readRepoFile("feature/steam/src/main/res/values-zh-rCN/strings_m4_steam.xml")
        val bindModeRegex = Regex("""<string name="steam_bind_mode_[^"]+">([^<]+)</string>""")
        val bindLabels = bindModeRegex.findAll(zhSteamStrings).map { it.groupValues[1].trim() }.toList()
        assertEquals("Expected 4 Steam bind modes", 4, bindLabels.size)
        for (label in bindLabels) {
            assertTrue(
                "Steam bind mode label '$label' must be <= 6 chars to avoid 2-line wrap",
                label.length <= 6,
            )
        }
    }

    @Test
    fun rtlForceLtrGuardProtectsSensitiveCodesAndPasswordFields() {
        val themeEngine = readRepoFile(
            "core/designsystem/src/main/kotlin/dev/tedbin/vetra/core/designsystem/VetraThemeEngine.kt",
        )
        assertTrue(
            "VetraForceLtr must override LocalLayoutDirection to LayoutDirection.Ltr",
            themeEngine.contains("fun VetraForceLtr") &&
                themeEngine.contains("LocalLayoutDirection provides LayoutDirection.Ltr"),
        )

        val authCard = readRepoFile(
            "app/src/main/kotlin/dev/tedbin/vetra/AuthenticatorTotpCard.kt",
        )
        val secureField = readRepoFile(
            "core/designsystem/src/main/kotlin/dev/tedbin/vetra/core/designsystem/VetraSecureField.kt",
        )
        assertTrue(
            "AuthenticatorTotpCard must wrap OTP codes in VetraForceLtr",
            authCard.contains("VetraForceLtr"),
        )
        assertTrue(
            "VetraSecureField must wrap password/secret inputs in VetraForceLtr",
            secureField.contains("VetraForceLtr"),
        )
    }

    @Test
    fun defaultZeroNetworkPolicyBlocksUnconsentedSteamRequests() = runBlocking {
        var transportInvocations = 0
        val spyTransport = object : SteamNetworkTransport {
            override suspend fun postQueryTime(): Result<String> {
                transportInvocations++
                return Result.success("{}")
            }

            override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> {
                transportInvocations++
                return Result.success("{}")
            }

            override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> {
                transportInvocations++
                return Result.success(true)
            }
        }

        val alignResult = SteamTimeAligner(spyTransport).fetchOffsetSeconds()
        assertTrue(alignResult.isFailure)
        assertTrue(alignResult.exceptionOrNull() is SteamNetworkConsentException)
        assertEquals(0, transportInvocations)

        // Verify SteamGuardScreen requires SteamNetworkConsentDialog before emitting consented events
        val steamScreen = readRepoFile(
            "feature/steam/src/main/kotlin/dev/tedbin/vetra/feature/steam/SteamGuardScreen.kt",
        )
        assertTrue(steamScreen.contains("SteamNetworkConsentDialog"))
        assertTrue(steamScreen.contains("userConsented = true"))

        // Verify SteamConfirmationsClient default parameter is false (strict opt-in)
        val confirmationsClient = readRepoFile(
            "feature/steam/src/main/kotlin/dev/tedbin/vetra/feature/steam/SteamConfirmationsClient.kt",
        )
        assertTrue(confirmationsClient.contains("userConsented: Boolean = false"))
    }

    private fun wcagContrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(c: Color): Double {
        fun linearize(channel: Float): Double {
            val v = channel.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(c.red) + 0.7152 * linearize(c.green) + 0.0722 * linearize(c.blue)
    }

    private fun readRepoStringsDir(relativeDir: String): String {
        val direct = File(relativeDir)
        val fromModule = File("..", relativeDir)
        val dir = when {
            direct.isDirectory -> direct
            fromModule.isDirectory -> fromModule
            else -> error("Could not locate repo dir '$relativeDir' from ${File(".").absolutePath}")
        }
        return dir.listFiles { f -> f.isFile && f.name.startsWith("strings") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            ?.joinToString("\\n") { it.readText(Charsets.UTF_8) }
            .orEmpty()
    }

    private fun readRepoFile(relativePath: String): String {
        val direct = File(relativePath)
        val fromModule = File("..", relativePath)
        val resolved = when {
            direct.exists() -> direct
            fromModule.exists() -> fromModule
            else -> error("Could not locate repo file '$relativePath' from ${File(".").absolutePath}")
        }
        return resolved.readText(Charsets.UTF_8)
    }
}
