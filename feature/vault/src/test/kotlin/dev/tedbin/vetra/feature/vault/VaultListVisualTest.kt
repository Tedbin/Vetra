package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.roborazziSystemPropertyOutputDirectory
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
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
class VaultListVisualTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun vaultList_lightPhone() = captureVaultList(
        id = "light_phone",
        widthDp = 412.dp,
        heightDp = 915.dp,
        darkTheme = false,
    )

    @Test
    fun vaultList_darkPhone() = captureVaultList(
        id = "dark_phone",
        widthDp = 412.dp,
        heightDp = 915.dp,
        darkTheme = true,
    )

    @Test
    fun vaultList_oledBlack() = captureVaultList(
        id = "oled_black",
        widthDp = 412.dp,
        heightDp = 915.dp,
        darkTheme = true,
        oledPureBlack = true,
    )

    @Test
    fun vaultList_narrow360dpLargeFont() = captureVaultList(
        id = "narrow_360dp_110",
        widthDp = 360.dp,
        heightDp = 800.dp,
        darkTheme = false,
        uiScale = VetraUiScale.LARGE,
        fontScale = 1.1f,
    )

    @Test
    fun vaultList_rtlLight() = captureVaultList(
        id = "rtl_light",
        widthDp = 412.dp,
        heightDp = 915.dp,
        darkTheme = false,
        layoutDirection = LayoutDirection.Rtl,
    )

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureVaultList(
        id: String,
        widthDp: Dp,
        heightDp: Dp,
        darkTheme: Boolean,
        oledPureBlack: Boolean = false,
        uiScale: VetraUiScale = VetraUiScale.STANDARD,
        fontScale: Float = 1.0f,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        val state = benchmarkVaultListState()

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
                            .size(width = widthDp, height = heightDp)
                            .testTag("vault_list_visual_root"),
                    ) {
                        VaultListScreen(
                            state = state,
                            onEvent = {},
                            onEntryClick = {},
                            onCreateEntryClick = {},
                            onUpgradeKdbx3Click = {},
                            onLockClick = {},
                            onOpenSettingsClick = {},
                            entryCardModifier = { uuid -> Modifier.testTag("vault_entry_card_$uuid") },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val rootBounds = composeRule.onNodeWithTag("vault_list_visual_root").getUnclippedBoundsInRoot()
        assertTrue(
            "Root width must be > 0 ($id): $rootBounds",
            rootBounds.right - rootBounds.left > 0.dp,
        )
        assertTrue(
            "Root height must be > 0 ($id): $rootBounds",
            rootBounds.bottom - rootBounds.top > 0.dp,
        )

        val alipayBounds = composeRule.onNodeWithText("Alipay", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val googleBounds = composeRule.onNodeWithText("Google Workspace", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(
            "Alipay entry must have positive bounds ($id): $alipayBounds",
            alipayBounds.right - alipayBounds.left > 0.dp && alipayBounds.bottom - alipayBounds.top > 0.dp,
        )
        assertTrue(
            "Google Workspace entry must have positive bounds ($id): $googleBounds",
            googleBounds.right - googleBounds.left > 0.dp && googleBounds.bottom - googleBounds.top > 0.dp,
        )
        assertTrue(
            "Alipay entry must stay within root horizontal bounds ($id): entry=$alipayBounds, root=$rootBounds",
            alipayBounds.left >= rootBounds.left && alipayBounds.right <= rootBounds.right,
        )
        assertTrue(
            "Google Workspace entry must stay within root horizontal bounds ($id): entry=$googleBounds, root=$rootBounds",
            googleBounds.left >= rootBounds.left && googleBounds.right <= rootBounds.right,
        )
        assertTrue(
            "Alipay entry must not overlap Google Workspace entry ($id): alipay=$alipayBounds, google=$googleBounds",
            alipayBounds.bottom <= googleBounds.top,
        )

        composeRule
            .onNodeWithTag("vault_list_visual_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/vault_list_${id}.png")
    }
}

private fun benchmarkVaultListState(): VaultListUiState {
    val groups = listOf(
        GroupSummary(
            uuid = "g-work",
            parentUuid = null,
            name = "Work",
            iconKey = "folder_work",
            isRecycleBin = false,
            entryCount = 4,
        ),
        GroupSummary(
            uuid = "g-personal",
            parentUuid = null,
            name = "Personal",
            iconKey = "folder_personal",
            isRecycleBin = false,
            entryCount = 3,
        ),
        GroupSummary(
            uuid = "g-finance",
            parentUuid = null,
            name = "Finance",
            iconKey = "folder_finance",
            isRecycleBin = false,
            entryCount = 2,
        ),
        GroupSummary(
            uuid = "g-bin",
            parentUuid = null,
            name = "Recycle Bin",
            iconKey = "trash",
            isRecycleBin = true,
            entryCount = 0,
        ),
    )

    val entries = listOf(
        EntrySummary(
            uuid = "e-alipay",
            groupUuid = "g-finance",
            kind = EntryKind.Login,
            title = "Alipay",
            subtitle = "chen.wei@example.com",
            urls = listOf("https://alipay.com"),
            tags = listOf("finance", "2fa"),
            isFavorite = true,
            hasTotp = true,
            hasPasskey = false,
            hasAttachments = true,
            iconKey = null,
            updatedAtEpochSec = 1_734_200_000L,
        ),
        EntrySummary(
            uuid = "e-google",
            groupUuid = "g-work",
            kind = EntryKind.Login,
            title = "Google Workspace",
            subtitle = "alex.rivera@acme.dev",
            urls = listOf("https://google.com"),
            tags = listOf("work", "passkey"),
            isFavorite = true,
            hasTotp = true,
            hasPasskey = true,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_190_000L,
        ),
        EntrySummary(
            uuid = "e-github-ent",
            groupUuid = "g-work",
            kind = EntryKind.Login,
            title = "GitHub Enterprise",
            subtitle = "alex.rivera@acme.dev",
            urls = listOf("https://github.com"),
            tags = listOf("work", "2fa"),
            isFavorite = true,
            hasTotp = true,
            hasPasskey = true,
            hasAttachments = true,
            iconKey = null,
            updatedAtEpochSec = 1_734_180_000L,
        ),
        EntrySummary(
            uuid = "e-github-personal",
            groupUuid = "g-personal",
            kind = EntryKind.Login,
            title = "GitHub Personal",
            subtitle = "alexr-oss",
            urls = listOf("https://github.com"),
            tags = listOf("dev", "2fa"),
            isFavorite = false,
            hasTotp = true,
            hasPasskey = true,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_170_000L,
        ),
        EntrySummary(
            uuid = "e-steam",
            groupUuid = "g-personal",
            kind = EntryKind.Login,
            title = "Steam Guard",
            subtitle = "alex_steam_id",
            urls = listOf("https://steampowered.com"),
            tags = listOf("gaming", "2fa"),
            isFavorite = true,
            hasTotp = true,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_160_000L,
        ),
        EntrySummary(
            uuid = "e-apple",
            groupUuid = "g-personal",
            kind = EntryKind.Login,
            title = "Apple ID",
            subtitle = "alex@icloud.com",
            urls = listOf("https://apple.com"),
            tags = listOf("passkey"),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = true,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_150_000L,
        ),
        EntrySummary(
            uuid = "e-cloudflare",
            groupUuid = "g-work",
            kind = EntryKind.Login,
            title = "Cloudflare",
            subtitle = "ops@acme.dev",
            urls = listOf("https://cloudflare.com"),
            tags = listOf("work", "2fa"),
            isFavorite = false,
            hasTotp = true,
            hasPasskey = true,
            hasAttachments = true,
            iconKey = null,
            updatedAtEpochSec = 1_734_140_000L,
        ),
        EntrySummary(
            uuid = "e-microsoft",
            groupUuid = "g-work",
            kind = EntryKind.Login,
            title = "Microsoft 365",
            subtitle = "alex.rivera@acme.dev",
            urls = listOf("https://microsoft.com"),
            tags = listOf("work"),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = true,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_130_000L,
        ),
        EntrySummary(
            uuid = "e-visa",
            groupUuid = "g-finance",
            kind = EntryKind.BankCard,
            title = "Visa Signature",
            subtitle = "4532 8910 2234 9812",
            urls = emptyList(),
            tags = listOf("finance"),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = true,
            iconKey = null,
            updatedAtEpochSec = 1_734_120_000L,
        ),
    )

    val otps = mapOf(
        "e-alipay" to OtpCodeSnapshot(
            entryUuid = "e-alipay",
            code = "482910",
            remainingSec = 19,
            periodSec = 30,
        ),
        "e-google" to OtpCodeSnapshot(
            entryUuid = "e-google",
            code = "731045",
            remainingSec = 22,
            periodSec = 30,
        ),
        "e-github-ent" to OtpCodeSnapshot(
            entryUuid = "e-github-ent",
            code = "904218",
            remainingSec = 14,
            periodSec = 30,
        ),
        "e-steam" to OtpCodeSnapshot(
            entryUuid = "e-steam",
            code = "H7K9Q",
            remainingSec = 11,
            periodSec = 30,
        ),
    )

    return VaultListUiState(
        groups = groups,
        entries = entries,
        availableTags = listOf("work", "2fa", "passkey", "finance", "gaming"),
        otpByEntryUuid = otps,
    )
}
