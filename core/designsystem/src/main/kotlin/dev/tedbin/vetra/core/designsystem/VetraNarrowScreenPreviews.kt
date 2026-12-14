package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Preview(
    name = "Narrow 360dp 110% - Light TopBar & Fields",
    widthDp = 360,
    fontScale = 1.1f,
    showBackground = true,
)
@Composable
private fun VetraNarrowScreenLightPreview() {
    VetraTheme(darkTheme = false, uiScale = VetraUiScale.LARGE) {
        VetraNarrowScreenPreviewContent()
    }
}

@Preview(
    name = "Narrow 360dp 110% - Dark TopBar & Fields",
    widthDp = 360,
    fontScale = 1.1f,
    showBackground = true,
)
@Composable
private fun VetraNarrowScreenDarkPreview() {
    VetraTheme(darkTheme = true, uiScale = VetraUiScale.LARGE) {
        VetraNarrowScreenPreviewContent()
    }
}

@Composable
private fun VetraNarrowScreenPreviewContent() {
    val glassState = rememberVetraGlassState()
    val passwordState = rememberTextFieldState("Vetra#2026!Secure")

    Surface(color = MaterialTheme.colorScheme.background) {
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
                actions = {
                    IconButton(onClick = {}) {
                        Icon(VetraIcons.Add, contentDescription = "Filter")
                    }
                },
                overflowMenuContent = { dismiss ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Lock Vault") },
                        onClick = dismiss,
                    )
                },
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VetraConnectedCardGroup(title = "Account") {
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
                VetraConnectedCardGroup(title = "One-Time Codes") {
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
}
