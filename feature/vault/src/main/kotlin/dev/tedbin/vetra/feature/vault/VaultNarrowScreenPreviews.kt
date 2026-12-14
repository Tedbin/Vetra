package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

@Preview(
    name = "Vault Narrow 360dp 110% - Light EntryDetail",
    widthDp = 360,
    fontScale = 1.1f,
    showBackground = true,
)
@Composable
private fun VaultNarrowEntryDetailLightPreview() {
    VetraTheme(darkTheme = false, uiScale = VetraUiScale.LARGE) {
        VaultNarrowEntryDetailPreviewBody()
    }
}

@Preview(
    name = "Vault Narrow 360dp 110% - Dark EntryDetail",
    widthDp = 360,
    fontScale = 1.1f,
    showBackground = true,
)
@Composable
private fun VaultNarrowEntryDetailDarkPreview() {
    VetraTheme(darkTheme = true, uiScale = VetraUiScale.LARGE) {
        VaultNarrowEntryDetailPreviewBody()
    }
}

@Composable
private fun VaultNarrowEntryDetailPreviewBody() {
    val sampleSummary = EntrySummary(
        uuid = "preview-1",
        groupUuid = "g-work",
        kind = EntryKind.Login,
        title = "",
        subtitle = "christopher.smith@example.io",
        urls = listOf("https://example.io"),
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
        entryUuid = "preview-1",
        code = "12345678",
        remainingSec = 18,
        periodSec = 30,
    )

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EntryDetailLightweightHeroCard(
                detail = sampleDetail,
                groupName = "Work",
                isBusy = false,
                isReadOnly = false,
                isInRecycleBin = false,
                onRestoreClick = {},
            )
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
