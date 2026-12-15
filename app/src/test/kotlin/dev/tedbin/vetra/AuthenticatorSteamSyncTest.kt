package dev.tedbin.vetra

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthenticatorSteamSyncTest {

    private fun sampleEntry(
        uuid: String,
        kind: EntryKind,
        title: String,
        hasTotp: Boolean = true,
        subtitle: String = "",
    ) = EntrySummary(
        uuid = uuid,
        groupUuid = "group-1",
        kind = kind,
        title = title,
        subtitle = subtitle,
        urls = emptyList(),
        tags = emptyList(),
        isFavorite = false,
        hasTotp = hasTotp,
        hasPasskey = false,
        hasAttachments = false,
        iconKey = null,
        updatedAtEpochSec = 1_700_000_000L,
    )

    private fun sampleSteamMeta(
        uuid: String,
        accountName: String,
        steamId: String = "76561198000000000",
    ) = SteamGuardMetadata(
        entryUuid = uuid,
        steamId = steamId,
        accountName = accountName,
        deviceId = "android:test-device",
        hasIdentitySecret = true,
        hasRefreshToken = false,
    )

    @Test
    fun p08AndP09SteamCountsAndMembershipMatchAcrossAllEntryKinds() {
        val vaultEntries = listOf(
            sampleEntry("steam-kind", EntryKind.SteamGuard, "Steam Native", hasTotp = true),
            sampleEntry("login-with-steam", EntryKind.Login, "Steam Login Entry", hasTotp = true),
            sampleEntry("totp-with-steam-no-flag", EntryKind.TotpOnly, "Imported Steam Secret", hasTotp = false),
            sampleEntry("github-totp", EntryKind.Login, "GitHub", hasTotp = true),
            sampleEntry("plain-login-no-totp", EntryKind.Login, "Plain Login", hasTotp = false),
        )
        val p09SteamAccounts = listOf(
            sampleSteamMeta("steam-kind", "native_user"),
            sampleSteamMeta("login-with-steam", "login_user"),
            sampleSteamMeta("totp-with-steam-no-flag", "imported_user"),
            sampleSteamMeta("steam-only-fallback", "fallback_user", steamId = "76561198000000099"),
        )

        val unified = unifyAuthenticatorEntries(vaultEntries, p09SteamAccounts)
        val (totpCount, steamCount) = countAuthenticatorSegments(unified.entries, unified.steamEntryUuids)

        // 100% parity with P09 listSteamAccounts()
        assertEquals(p09SteamAccounts.size, steamCount)
        assertEquals(1, totpCount)
        assertEquals(5, unified.entries.size)

        val p08SteamFiltered = filterAuthenticatorEntries(unified.entries, unified.steamEntryUuids, "STEAM", "")
        assertEquals(
            p09SteamAccounts.map { it.entryUuid }.toSet(),
            p08SteamFiltered.map { it.uuid }.toSet(),
        )

        val p08TotpFiltered = filterAuthenticatorEntries(unified.entries, unified.steamEntryUuids, "TOTP", "")
        assertEquals(listOf("github-totp"), p08TotpFiltered.map { it.uuid })

        assertTrue(isSteamAuthenticatorEntry(vaultEntries[1], unified.steamEntryUuids))
        assertFalse(isSteamAuthenticatorEntry(vaultEntries[3], unified.steamEntryUuids))
    }

    @Test
    fun formatAuthenticatorDisplayCodePreservesFiveCharUppercaseSteamAndGroupsTotp() {
        assertEquals("N7 Q2K", formatAuthenticatorDisplayCode("n7q2k", isSteam = true))
        assertEquals("123 456", formatAuthenticatorDisplayCode("123456", isSteam = false))
        assertEquals("1234 5678", formatAuthenticatorDisplayCode("12345678", isSteam = false))
        assertEquals("", formatAuthenticatorDisplayCode("   ", isSteam = true))
    }
}
