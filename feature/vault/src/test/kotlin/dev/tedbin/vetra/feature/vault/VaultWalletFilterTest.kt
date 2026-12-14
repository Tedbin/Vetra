package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Test

class VaultWalletFilterTest {

    private fun entry(uuid: String, kind: EntryKind, hasPasskey: Boolean = kind == EntryKind.Passkey) = EntrySummary(
        uuid = uuid,
        groupUuid = "root",
        title = uuid,
        subtitle = "",
        urls = emptyList(),
        tags = emptyList(),
        kind = kind,
        hasTotp = false,
        hasPasskey = hasPasskey,
        hasAttachments = false,
        iconKey = "key",
        isFavorite = false,
        updatedAtEpochSec = 1_700_000_000L,
    )

    @Test
    fun walletFilterSupportsAllWalletBankCardAndIdentitySubFilters() {
        val entries = listOf(
            entry("login", EntryKind.Login),
            entry("card", EntryKind.BankCard),
            entry("id", EntryKind.IdentityDoc),
            entry("note", EntryKind.SecureNote),
        )

        assertEquals(
            listOf("login", "card", "id", "note"),
            filterVaultEntriesForWallet(entries, walletFilterActive = false, VaultWalletSubFilter.ALL_WALLET).map { it.uuid },
        )
        assertEquals(
            listOf("card", "id"),
            filterVaultEntriesForWallet(entries, walletFilterActive = true, VaultWalletSubFilter.ALL_WALLET).map { it.uuid },
        )
        assertEquals(
            listOf("card"),
            filterVaultEntriesForWallet(entries, walletFilterActive = true, VaultWalletSubFilter.BANK_CARD).map { it.uuid },
        )
        assertEquals(
            listOf("id"),
            filterVaultEntriesForWallet(entries, walletFilterActive = true, VaultWalletSubFilter.IDENTITY_DOC).map { it.uuid },
        )
    }

    @Test
    fun passkeyKindFilterIncludesPasswordBearingLoginWithPasskey() {
        val entries = listOf(
            entry("pure-passkey", EntryKind.Passkey, hasPasskey = true),
            entry("login-with-passkey", EntryKind.Login, hasPasskey = true),
            entry("login-only", EntryKind.Login, hasPasskey = false),
            entry("note", EntryKind.SecureNote, hasPasskey = false),
        )

        assertEquals(
            listOf("pure-passkey", "login-with-passkey"),
            entries.filter { matchesVaultKindFilter(it, EntryKind.Passkey) }.map { it.uuid },
        )
        assertEquals(
            listOf("login-with-passkey", "login-only"),
            entries.filter { matchesVaultKindFilter(it, EntryKind.Login) }.map { it.uuid },
        )
        assertEquals(
            listOf("pure-passkey", "login-with-passkey", "login-only", "note"),
            entries.filter { matchesVaultKindFilter(it, null) }.map { it.uuid },
        )
    }
}
