package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.roborazziSystemPropertyOutputDirectory
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class VaultEntryDetailVisualTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun entryDetail_lightPhone() = captureVaultDetail(
        id = "light_phone",
        widthDp = 412.dp,
        darkTheme = false,
    )

    @Test
    fun entryDetail_darkPhone() = captureVaultDetail(
        id = "dark_phone",
        widthDp = 412.dp,
        darkTheme = true,
    )

    @Test
    fun entryDetail_oledBlack() = captureVaultDetail(
        id = "oled_black",
        widthDp = 412.dp,
        darkTheme = true,
        oledPureBlack = true,
    )

    @Test
    fun entryDetail_narrow360dpLargeFont() = captureVaultDetail(
        id = "narrow_360dp_110",
        widthDp = 360.dp,
        darkTheme = false,
        uiScale = VetraUiScale.LARGE,
        fontScale = 1.1f,
    )

    @Test
    fun entryDetail_rtlLight() = captureVaultDetail(
        id = "rtl_light",
        widthDp = 412.dp,
        darkTheme = false,
        layoutDirection = LayoutDirection.Rtl,
    )

    private fun captureVaultDetail(
        id: String,
        widthDp: Dp,
        darkTheme: Boolean,
        oledPureBlack: Boolean = false,
        uiScale: VetraUiScale = VetraUiScale.STANDARD,
        fontScale: Float = 1.0f,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale),
                LocalLayoutDirection provides layoutDirection,
            ) {
                VetraTheme(
                    darkTheme = darkTheme,
                    oledPureBlack = oledPureBlack,
                    colorPalette = VetraColorPalette.VETRA_TEAL,
                    uiScale = uiScale,
                    reduceMotion = true,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .width(widthDp)
                            .testTag("vault_visual_root"),
                    ) {
                        VaultEntryDetailBenchmarkBody()
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val heroBounds = composeRule.onNodeWithTag("vault_hero_card").getUnclippedBoundsInRoot()
        val totpBounds = composeRule.onNodeWithTag("vault_totp_card").getUnclippedBoundsInRoot()
        assertTrue("Hero card height must be > 0 ($id)", heroBounds.bottom - heroBounds.top > 0.dp)
        assertTrue("TOTP card height must be > 0 ($id)", totpBounds.bottom - totpBounds.top > 0.dp)
        assertTrue(
            "Hero card must not overlap TOTP card ($id): hero=$heroBounds, totp=$totpBounds",
            heroBounds.bottom <= totpBounds.top,
        )

        composeRule
            .onNodeWithTag("vault_visual_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/vault_entry_detail_${id}.png")
    }
}

@Composable
private fun VaultEntryDetailBenchmarkBody() {
    val sampleSummary = EntrySummary(
        uuid = "visual-1",
        groupUuid = "g-work",
        kind = EntryKind.Login,
        title = "GitHub Enterprise",
        subtitle = "christopher.smith@example.io",
        urls = listOf("https://github.com"),
        tags = listOf("work", "2fa"),
        isFavorite = true,
        hasTotp = true,
        hasPasskey = true,
        hasAttachments = false,
        iconKey = null,
        updatedAtEpochSec = 1_700_000_000L,
    )
    val sampleDetail = EntryDetail(
        summary = sampleSummary,
        username = "christopher.smith@example.io",
        notes = "",
        customFields = emptyList(),
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    )
    val sampleOtp = OtpCodeSnapshot(
        entryUuid = "visual-1",
        code = "12345678",
        remainingSec = 18,
        periodSec = 30,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.testTag("vault_hero_card")) {
            EntryDetailLightweightHeroCard(
                detail = sampleDetail,
                groupName = "Work",
                isBusy = false,
                isReadOnly = false,
                isInRecycleBin = false,
                onRestoreClick = {},
            )
        }
        Box(modifier = Modifier.testTag("vault_totp_card")) {
            EntryDetailTotpCard(
                otp = sampleOtp,
                nextOtp = null,
                isScreenRecordingActive = false,
                onShowTotpQr = {},
                onCopyTotp = {},
            )
        }
    }
}
