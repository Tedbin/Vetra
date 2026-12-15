package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.roborazziSystemPropertyOutputDirectory
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class SettingsVisualTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settings_lightPhone() = captureSettingsScreen(
        filename = "settings_light_phone.png",
        darkTheme = false,
        oledPureBlack = false,
    )

    @Test
    fun settings_darkPhone() = captureSettingsScreen(
        filename = "settings_dark_phone.png",
        darkTheme = true,
        oledPureBlack = false,
    )

    @Test
    fun settings_oledBlack() = captureSettingsScreen(
        filename = "settings_oled_black.png",
        darkTheme = true,
        oledPureBlack = true,
    )

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun appearanceSettings_lightPhone() {
        composeRule.setContent {
            VetraTheme(
                darkTheme = false,
                oledPureBlack = false,
                colorPalette = VetraColorPalette.VETRA_TEAL,
                reduceMotion = true,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .size(width = 412.dp, height = 915.dp)
                        .testTag("appearance_settings_visual_root"),
                ) {
                    AppearanceSettingsScreen(
                        themeMode = VetraThemeMode.LIGHT,
                        amoledBlack = false,
                        colorPalette = VetraColorPalette.VETRA_TEAL,
                        glassEffectEnabled = true,
                        languageTag = "",
                        faviconFetchEnabled = false,
                        onThemeModeChanged = {},
                        onAmoledBlackChanged = {},
                        onColorPaletteChanged = {},
                        onGlassEffectChanged = {},
                        onLanguageTagChanged = {},
                        onFaviconFetchChanged = {},
                        onBackClick = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val rootBounds = composeRule
            .onNodeWithTag("appearance_settings_visual_root")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "AppearanceSettings root width must be > 0: $rootBounds",
            rootBounds.right - rootBounds.left > 0.dp,
        )
        assertTrue(
            "AppearanceSettings root height must be > 0: $rootBounds",
            rootBounds.bottom - rootBounds.top > 0.dp,
        )

        composeRule
            .onNodeWithTag("appearance_settings_visual_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/appearance_settings_light_phone.png")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureSettingsScreen(
        filename: String,
        darkTheme: Boolean,
        oledPureBlack: Boolean,
    ) {
        val state = benchmarkSettingsState(
            darkTheme = darkTheme,
            oledPureBlack = oledPureBlack,
        )

        composeRule.setContent {
            VetraTheme(
                darkTheme = darkTheme,
                oledPureBlack = oledPureBlack,
                colorPalette = VetraColorPalette.VETRA_TEAL,
                reduceMotion = true,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .size(width = 412.dp, height = 915.dp)
                        .testTag("settings_visual_root"),
                ) {
                    SettingsScreen(
                        state = state,
                        onEnrollBiometric = {},
                        onDisableBiometric = {},
                        onRekeyMasterPassword = { _, _ -> },
                        onClipboardDelayChanged = {},
                        onAutoLockTimeoutChanged = {},
                        onOpenAutofillSettings = {},
                        onOpenCredentialProviderSettings = {},
                        onOpenSteamGuard = {},
                        onOpenDedup = {},
                        onOpenWalRecovery = {},
                        onExportStandardKdbx = {},
                        onSwitchVaultFile = {},
                        onClearDiagnosticLog = {},
                        onOpenAppearanceScreen = {},
                        onOpenDockCustomization = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val rootBounds = composeRule
            .onNodeWithTag("settings_visual_root")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Settings root width must be > 0 ($filename): $rootBounds",
            rootBounds.right - rootBounds.left > 0.dp,
        )
        assertTrue(
            "Settings root height must be > 0 ($filename): $rootBounds",
            rootBounds.bottom - rootBounds.top > 0.dp,
        )

        composeRule
            .onNodeWithTag("settings_visual_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/$filename")
    }
}

private fun benchmarkSettingsState(
    darkTheme: Boolean,
    oledPureBlack: Boolean,
): SettingsUiState = SettingsUiState(
    hardwareKeystoreTier = HardwareKeystoreTier.STRONG_BOX,
    biometricHardwareAvailable = true,
    biometricSystemEnrolled = true,
    hasBiometricEnrolled = true,
    screenCaptureProtectionEnabled = true,
    clipboardClearDelaySec = 30,
    autoLockBackgroundTimeoutSec = 60,
    activeVaultId = "vault-primary",
    activeVaultName = "Personal Vault.kdbx",
    boundSafUriDisplay = "content://com.android.externalstorage.documents/document/primary%3ADocuments%2FPersonal%20Vault.kdbx",
    themeMode = if (darkTheme) VetraThemeMode.DARK else VetraThemeMode.LIGHT,
    amoledBlack = oledPureBlack,
    colorPalette = VetraColorPalette.VETRA_TEAL,
    glassEffectEnabled = true,
    solidHighContrastMode = false,
    autofillSubdomainMatch = true,
    autofillAutoCopyTotp = true,
)
