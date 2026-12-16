package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.roborazziSystemPropertyOutputDirectory
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class VetraDesignSystemVisualTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun designSystem_lightPhone() = captureScenario(VetraVisualMatrix.coreScenarios[0])

    @Test
    fun designSystem_darkPhone() = captureScenario(VetraVisualMatrix.coreScenarios[1])

    @Test
    fun designSystem_oledBlack() = captureScenario(VetraVisualMatrix.coreScenarios[2])

    @Test
    fun designSystem_narrow360dpLargeFont() = captureScenario(VetraVisualMatrix.coreScenarios[3])

    @Test
    fun designSystem_rtlLight() = captureScenario(VetraVisualMatrix.coreScenarios[4])

    private fun captureScenario(scenario: VetraVisualScenario) {
        composeRule.setContent {
            VetraVisualTestHost(scenario = scenario) {
                DesignSystemBenchmarkSurface()
            }
        }
        composeRule.waitForIdle()

        val topBar = composeRule.onNodeWithTag("ds_topbar")
        val progressBar = composeRule.onNodeWithTag("ds_unified_progress")
        val accountGroup = composeRule.onNodeWithTag("ds_account_group")
        val otpGroup = composeRule.onNodeWithTag("ds_otp_group")

        topBar.assertNonZeroBounds("topBar(${scenario.id})")
        progressBar.assertNonZeroBounds("progressBar(${scenario.id})")
        accountGroup.assertNonZeroBounds("accountGroup(${scenario.id})")
        otpGroup.assertNonZeroBounds("otpGroup(${scenario.id})")
        assertNoOverlap(topBar, progressBar, "topBar vs progressBar (${scenario.id})")
        assertNoOverlap(progressBar, accountGroup, "progressBar vs accountGroup (${scenario.id})")
        assertNoOverlap(accountGroup, otpGroup, "accountGroup vs otpGroup (${scenario.id})")

        composeRule
            .onNodeWithTag("visual_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/designsystem_${scenario.id}.png")
    }
}

@Composable
private fun DesignSystemBenchmarkSurface() {
    val glassState = rememberVetraGlassState()
    val passwordState = rememberTextFieldState("Vetra#2026!Secure")

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VetraSearchableGlassTopBar(
            glassState = glassState,
            title = "Vault",
            badgeCount = 128,
            searchQuery = "",
            isSearchExpanded = false,
            onSearchExpandedChange = {},
            onSearchQueryChange = {},
            searchPlaceholder = "Search vault",
            searchContentDescription = "Search",
            clearSearchContentDescription = "Clear",
            consumeStatusBarInsets = false,
            modifier = Modifier.testTag("ds_topbar"),
            actions = {
                IconButton(onClick = {}) {
                    Icon(VetraIcons.Add, contentDescription = "Add")
                }
            },
            overflowMenuContent = { dismiss ->
                DropdownMenuItem(
                    text = { Text("Lock Vault") },
                    onClick = dismiss,
                )
            },
        )
        MonicaUnifiedTotpProgressBar(
            progress = 0.35f,
            remainingSec = 23,
            isWarning = false,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .testTag("ds_unified_progress"),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VetraConnectedCardGroup(
                title = "Account",
                modifier = Modifier.testTag("ds_account_group"),
            ) {
                VetraConnectedCard(index = 0, count = 2) {
                    VetraGroupedFieldRow(
                        label = "Email",
                        value = "christopher.smith@example.io",
                        onRowClick = {},
                        trailingContent = {
                            IconButton(onClick = {}) {
                                Icon(VetraIcons.Copy, contentDescription = "Copy")
                            }
                        },
                    )
                }
                VetraConnectedCard(index = 1, count = 2) {
                    VetraSecurePasswordField(
                        state = passwordState,
                        label = "Password",
                        revealLabel = "Show password",
                        hideLabel = "Hide password",
                    )
                }
            }
            VetraConnectedCardGroup(
                title = "One-Time Codes",
                modifier = Modifier.testTag("ds_otp_group"),
            ) {
                VetraConnectedCard(index = 0, count = 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        VetraForceLtr {
                            Text(
                                text = "${formatOtpCode("12345678")}  ·  ${formatOtpCode("R7X9K")}",
                                style = VetraSecretTypography.otpInline,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        VetraOtpLinearProgress(
                            remainingSeconds = 18,
                            periodSeconds = 30,
                            height = 3.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
