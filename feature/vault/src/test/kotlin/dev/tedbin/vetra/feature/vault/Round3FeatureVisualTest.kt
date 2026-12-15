package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.test.onAllNodesWithText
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
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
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
class Round3FeatureVisualTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun entryDetail_lightPhone() = captureEntryDetail(
        snapshotFileName = "entry_detail_light_phone.png",
        darkTheme = false,
    )

    @Test
    fun entryDetail_darkPhone() = captureEntryDetail(
        snapshotFileName = "entry_detail_dark_phone.png",
        darkTheme = true,
    )

    @Test
    fun walletCards_lightPhone() = captureWalletCards(
        snapshotFileName = "wallet_cards_light_phone.png",
        darkTheme = false,
        oledPureBlack = false,
    )

    @Test
    fun walletCards_oledBlack() = captureWalletCards(
        snapshotFileName = "wallet_cards_oled_black.png",
        darkTheme = true,
        oledPureBlack = true,
    )

    @Test
    fun secureNotes_lightPhone() = captureSecureNotes(
        snapshotFileName = "secure_notes_light_phone.png",
        darkTheme = false,
    )

    @Test
    fun vaultUnlock_darkPhone() = captureVaultUnlock(
        snapshotFileName = "vault_unlock_dark_phone.png",
        darkTheme = true,
    )

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureEntryDetail(
        snapshotFileName: String,
        darkTheme: Boolean,
    ) {
        val state = benchmarkEntryDetailState()
        renderInTheme(
            darkTheme = darkTheme,
            oledPureBlack = false,
            rootTag = "round3_entry_detail_root",
        ) {
            EntryDetailScreen(
                state = state,
                isScreenRecordingActive = false,
                onEvent = {},
                onEditClick = {},
                onCopySensitive = { _, _ -> },
                onAddAttachment = {},
                onPreviewAttachment = { _, _ -> },
                onBackClick = {},
                heroModifier = Modifier.testTag("round3_entry_detail_hero"),
            )
        }
        composeRule.waitForIdle()

        assertRootNonZeroBounds("round3_entry_detail_root", snapshotFileName)
        val heroBounds = composeRule.onNodeWithTag("round3_entry_detail_hero").getUnclippedBoundsInRoot()
        assertTrue(
            "Entry detail hero must have positive height ($snapshotFileName): $heroBounds",
            heroBounds.bottom - heroBounds.top > 0.dp,
        )

        composeRule
            .onNodeWithTag("round3_entry_detail_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/$snapshotFileName")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureWalletCards(
        snapshotFileName: String,
        darkTheme: Boolean,
        oledPureBlack: Boolean,
    ) {
        val handle = StaticFixtureVaultHandle(
            name = "WalletFixture",
            entries = benchmarkWalletCardDetails(),
        )
        renderInTheme(
            darkTheme = darkTheme,
            oledPureBlack = oledPureBlack,
            rootTag = "round3_wallet_cards_root",
        ) {
            WalletCardsScreen(
                handle = handle,
                onOpenEntry = {},
                onCreateEntry = {},
                onBackClick = {},
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule
                .onAllNodesWithText("Chase Sapphire Reserve", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.waitForIdle()

        assertRootNonZeroBounds("round3_wallet_cards_root", snapshotFileName)
        val visaBounds = composeRule
            .onNodeWithText("Chase Sapphire Reserve", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Visa card must have positive bounds ($snapshotFileName): $visaBounds",
            visaBounds.right - visaBounds.left > 0.dp && visaBounds.bottom - visaBounds.top > 0.dp,
        )

        composeRule
            .onNodeWithTag("round3_wallet_cards_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/$snapshotFileName")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureSecureNotes(
        snapshotFileName: String,
        darkTheme: Boolean,
    ) {
        val handle = StaticFixtureVaultHandle(
            name = "NotesFixture",
            entries = benchmarkSecureNoteDetails(),
        )
        renderInTheme(
            darkTheme = darkTheme,
            oledPureBlack = false,
            rootTag = "round3_secure_notes_root",
        ) {
            SecureNotesScreen(
                handle = handle,
                onOpenNote = {},
                onCreateNote = {},
                onBackClick = {},
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule
                .onAllNodesWithText("Production SSH Recovery", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.waitForIdle()

        assertRootNonZeroBounds("round3_secure_notes_root", snapshotFileName)
        val noteBounds = composeRule
            .onNodeWithText("Production SSH Recovery", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Secure note card must have positive bounds ($snapshotFileName): $noteBounds",
            noteBounds.right - noteBounds.left > 0.dp && noteBounds.bottom - noteBounds.top > 0.dp,
        )

        composeRule
            .onNodeWithTag("round3_secure_notes_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/$snapshotFileName")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureVaultUnlock(
        snapshotFileName: String,
        darkTheme: Boolean,
    ) {
        val recentVaults = benchmarkRecentVaults()
        renderInTheme(
            darkTheme = darkTheme,
            oledPureBlack = false,
            rootTag = "round3_vault_unlock_root",
        ) {
            val glassState = rememberVetraGlassState()
            VaultUnlockScreen(
                glassState = glassState,
                activeVaultName = "Personal Vault.kdbx",
                boundSafUriDisplay = "Documents/Vetra/Personal Vault.kdbx",
                selectedKeyfileName = "yubikey-backup.keyx",
                isUnlocking = false,
                errorMessage = null,
                hasBiometricSlot = true,
                isScreenRecordingActive = false,
                onUnlockWithPassword = {},
                onUnlockWithBiometric = {},
                onPickKeyfile = {},
                onClearKeyfile = {},
                onPickVaultFile = {},
                onCreateNewVault = { _, _, _ -> },
                activeVaultId = "vault-personal",
                recentVaults = recentVaults,
                isSwitchingVault = false,
                onSelectRecentVault = {},
                hardwareTier = HardwareKeystoreTier.STRONG_BOX,
            )
        }
        composeRule.waitForIdle()

        assertRootNonZeroBounds("round3_vault_unlock_root", snapshotFileName)

        composeRule
            .onNodeWithTag("round3_vault_unlock_root")
            .captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/$snapshotFileName")
    }

    private fun renderInTheme(
        darkTheme: Boolean,
        oledPureBlack: Boolean,
        rootTag: String,
        widthDp: Dp = 412.dp,
        heightDp: Dp = 915.dp,
        uiScale: VetraUiScale = VetraUiScale.STANDARD,
        fontScale: Float = 1.0f,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        content: @Composable () -> Unit,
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
                            .size(width = widthDp, height = heightDp)
                            .testTag(rootTag),
                    ) {
                        content()
                    }
                }
            }
        }
    }

    private fun assertRootNonZeroBounds(rootTag: String, label: String) {
        val rootBounds = composeRule.onNodeWithTag(rootTag).getUnclippedBoundsInRoot()
        assertTrue(
            "Root width must be > 0 ($label): $rootBounds",
            rootBounds.right - rootBounds.left > 0.dp,
        )
        assertTrue(
            "Root height must be > 0 ($label): $rootBounds",
            rootBounds.bottom - rootBounds.top > 0.dp,
        )
    }
}

private class StaticFixtureVaultHandle(
    name: String,
    entries: List<EntryDetail>,
) : FakeVaultHandle(name) {
    private val detailsByUuid: Map<String, EntryDetail> = entries.associateBy { it.summary.uuid }
    private val orderedSummaries: List<EntrySummary> = entries.map { it.summary }

    override fun listEntries(
        groupUuid: String?,
        kindFilter: EntryKind?,
        query: String?,
        includeRecycleBin: Boolean,
    ): List<EntrySummary> = orderedSummaries.filter { summary ->
        val matchesGroup = groupUuid == null || summary.groupUuid == groupUuid
        val matchesKind = kindFilter == null || summary.kind == kindFilter
        matchesGroup && matchesKind
    }

    override fun getEntryDetail(entryUuid: String): EntryDetail =
        detailsByUuid[entryUuid] ?: error("Fixture entry not found: $entryUuid")
}

private fun benchmarkEntryDetailState(): EntryDetailUiState {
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
    )

    val summary = EntrySummary(
        uuid = "e-github-detail",
        groupUuid = "g-work",
        kind = EntryKind.Login,
        title = "GitHub Enterprise",
        subtitle = "alex.rivera@acme.dev",
        urls = listOf("https://github.com"),
        tags = listOf("work", "2fa"),
        isFavorite = true,
        hasTotp = true,
        hasPasskey = true,
        hasAttachments = false,
        iconKey = null,
        updatedAtEpochSec = 1_734_200_000L,
    )

    val detail = EntryDetail(
        summary = summary,
        username = "alex.rivera@acme.dev",
        notes = "Primary SSO & commit-signing account for Acme engineering repositories. Hardware key registered as backup.",
        customFields = listOf(
            CustomFieldMeta(
                key = "Organization",
                plainValue = "acme-corp",
                isProtected = false,
            ),
            CustomFieldMeta(
                key = "Recovery Token",
                plainValue = null,
                isProtected = true,
            ),
        ),
        attachments = emptyList(),
        historyTimestampsEpochSec = listOf(1_720_000_000L, 1_710_000_000L),
        createdAtEpochSec = 1_700_000_000L,
    )

    return EntryDetailUiState(
        detail = detail,
        groups = groups,
        isLoading = false,
        isInRecycleBin = false,
        isReadOnlyLegacyKdbx3 = false,
        revealedPassword = "Gh9!vK2#xQ8@mP4\$rT",
        passwordStrengthTier = 4,
        otpSnapshot = OtpCodeSnapshot(
            entryUuid = "e-github-detail",
            code = "482910",
            remainingSec = 18,
            periodSec = 30,
        ),
        nextOtpSnapshot = OtpCodeSnapshot(
            entryUuid = "e-github-detail",
            code = "739104",
            remainingSec = 48,
            periodSec = 30,
        ),
    )
}

private fun benchmarkWalletCardDetails(): List<EntryDetail> = listOf(
    EntryDetail(
        summary = EntrySummary(
            uuid = "card-visa",
            groupUuid = "g-finance",
            kind = EntryKind.BankCard,
            title = "Chase Sapphire Reserve",
            subtitle = "4532 8910 2234 9812",
            urls = emptyList(),
            tags = listOf("finance", "travel"),
            isFavorite = true,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_200_000L,
        ),
        username = "",
        notes = "",
        customFields = listOf(
            CustomFieldMeta("CardBank", "Chase Sapphire Reserve", isProtected = false),
            CustomFieldMeta("CardBrand", "Visa", isProtected = false),
            CustomFieldMeta("CardBin", "453289", isProtected = false),
            CustomFieldMeta("CardLast4", "9812", isProtected = false),
            CustomFieldMeta("CardHolder", "ALEX RIVERA", isProtected = false),
            CustomFieldMeta("CardExpiry", "08/2030", isProtected = false),
        ),
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    ),
    EntryDetail(
        summary = EntrySummary(
            uuid = "card-mastercard",
            groupUuid = "g-finance",
            kind = EntryKind.BankCard,
            title = "Citi Strata Premier",
            subtitle = "5412 7501 8842 4419",
            urls = emptyList(),
            tags = listOf("finance"),
            isFavorite = true,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_180_000L,
        ),
        username = "",
        notes = "",
        customFields = listOf(
            CustomFieldMeta("CardBank", "Citi Strata Premier", isProtected = false),
            CustomFieldMeta("CardBrand", "Mastercard", isProtected = false),
            CustomFieldMeta("CardBin", "541275", isProtected = false),
            CustomFieldMeta("CardLast4", "4419", isProtected = false),
            CustomFieldMeta("CardHolder", "ALEX RIVERA", isProtected = false),
            CustomFieldMeta("CardExpiry", "11/2031", isProtected = false),
        ),
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    ),
    EntryDetail(
        summary = EntrySummary(
            uuid = "card-amex",
            groupUuid = "g-finance",
            kind = EntryKind.BankCard,
            title = "Amex Platinum",
            subtitle = "3782 822463 10005",
            urls = emptyList(),
            tags = listOf("finance", "travel"),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_150_000L,
        ),
        username = "",
        notes = "",
        customFields = listOf(
            CustomFieldMeta("CardBank", "Amex Platinum", isProtected = false),
            CustomFieldMeta("CardBrand", "American Express", isProtected = false),
            CustomFieldMeta("CardBin", "378282", isProtected = false),
            CustomFieldMeta("CardLast4", "0005", isProtected = false),
            CustomFieldMeta("CardHolder", "ALEX RIVERA", isProtected = false),
            CustomFieldMeta("CardExpiry", "04/2032", isProtected = false),
        ),
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    ),
)

private fun benchmarkSecureNoteDetails(): List<EntryDetail> = listOf(
    EntryDetail(
        summary = EntrySummary(
            uuid = "note-ssh",
            groupUuid = "g-work",
            kind = EntryKind.SecureNote,
            title = "Production SSH Recovery",
            subtitle = "",
            urls = emptyList(),
            tags = listOf("ops", "ssh"),
            isFavorite = true,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_200_000L,
        ),
        username = "",
        notes = "## Bastion Checklist\n- [x] Verify ed25519 resident key\n- [x] Rotate root break-glass cert\n- [ ] Audit jump-host allowlist\nPrimary jump host: bastion.acme.internal",
        customFields = emptyList(),
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    ),
    EntryDetail(
        summary = EntrySummary(
            uuid = "note-wifi",
            groupUuid = "g-personal",
            kind = EntryKind.SecureNote,
            title = "Home Lab Network Map",
            subtitle = "",
            urls = emptyList(),
            tags = listOf("homelab", "network"),
            isFavorite = true,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_180_000L,
        ),
        username = "",
        notes = "VLAN 10: Management switch & Proxmox cluster\nVLAN 20: Trusted workstation & NAS\nVLAN 30: Isolated IoT sensors",
        customFields = emptyList(),
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    ),
    EntryDetail(
        summary = EntrySummary(
            uuid = "note-travel",
            groupUuid = "g-personal",
            kind = EntryKind.SecureNote,
            title = "Emergency Travel Docs",
            subtitle = "",
            urls = emptyList(),
            tags = listOf("travel"),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_160_000L,
        ),
        username = "",
        notes = "- [x] Embassy hotline saved offline\n- [x] Travel insurance policy PDF attached\n- [ ] Confirm roaming eSIM backup",
        customFields = emptyList(),
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    ),
    EntryDetail(
        summary = EntrySummary(
            uuid = "note-kdbx",
            groupUuid = "g-work",
            kind = EntryKind.SecureNote,
            title = "Vault Backup Runbook",
            subtitle = "",
            urls = emptyList(),
            tags = listOf("backup", "security"),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_734_140_000L,
        ),
        username = "",
        notes = "Monthly offline KDBX4 verification:\n1. Export encrypted archive to cold USB\n2. Verify SHA-256 manifest\n3. Test keyfile unlock on spare device",
        customFields = emptyList(),
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    ),
)

private fun benchmarkRecentVaults(): List<RecentVaultItem> = listOf(
    RecentVaultItem(
        vaultId = "vault-personal",
        displayName = "Personal Vault.kdbx",
        sourceSummary = "Documents/Vetra/Personal Vault.kdbx",
        isSafBacked = true,
        lastOpenedEpochMs = 1_734_200_000_000L,
    ),
    RecentVaultItem(
        vaultId = "vault-work",
        displayName = "Work Credentials.kdbx",
        sourceSummary = "Nextcloud/Vaults/Work Credentials.kdbx",
        isSafBacked = true,
        lastOpenedEpochMs = 1_734_100_000_000L,
    ),
)
