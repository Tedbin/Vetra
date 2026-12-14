package dev.tedbin.vetra.feature.autofill

import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.PasskeyAssertionResult
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.model.PasskeyRegistrationResult
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import dev.tedbin.vetra.core.model.SteamSessionTokens
import dev.tedbin.vetra.core.model.SteamTokenPatch
import dev.tedbin.vetra.core.vaultapi.VaultCancelToken
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillPhase3DTest {

    // RFC 4226 Appendix D test secret: ASCII "12345678901234567890" -> Base32 "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
    private val rfc4226SecretBase32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    @Test
    fun hotpMatchesRfc4226OfficialTestVectors() {
        assertEquals("755224", AutofillOtpHelper.computeHotpCode(rfc4226SecretBase32, counter = 0L))
        assertEquals("287082", AutofillOtpHelper.computeHotpCode(rfc4226SecretBase32, counter = 1L))
        assertEquals("359152", AutofillOtpHelper.computeHotpCode(rfc4226SecretBase32, counter = 2L))
        assertEquals("969429", AutofillOtpHelper.computeHotpCode(rfc4226SecretBase32, counter = 3L))
    }

    @Test
    fun hotpUriParserAndClassifierRecognizeHotp() {
        val uri = "otpauth://hotp/Example:alice@example.com?secret=$rfc4226SecretBase32&issuer=Example&counter=2&digits=6"
        val parsed = AutofillOtpHelper.parseHotpUri(uri)
        assertNotNull(parsed)
        assertEquals(2L, parsed!!.counter)
        assertEquals(6, parsed.digits)
        assertEquals("359152", AutofillOtpHelper.computeHotpCode(parsed))

        assertEquals(
            AutofillFieldKind.OTP,
            AutofillFieldClassifier.classifyHintsAndMetadata(
                autofillHints = null,
                hintText = "HOTP 验证码",
                idEntry = "hotp_input",
                inputType = 0,
                htmlName = null,
                htmlType = null,
            ),
        )
    }

    @Test
    fun postAutofillTotpPromptSessionFormatsCopiesAndClampsAutoDismiss() {
        var copiedCode: String? = null
        var dismissed = false
        val session = TotpPromptSession(
            onCopyCode = { copiedCode = it },
            onDismissed = { dismissed = true },
        )
        val shown = session.show(
            entryTitle = "GitHub",
            otp = AutofillOtpResult(code = "755224", isHotp = false),
            autoDismissMs = 1_000L, // below min -> clamped to 5_000L
        )
        assertEquals("755 224", shown.formattedCode)
        assertEquals(TotpPromptSession.MIN_AUTO_DISMISS_MS, shown.autoDismissMs)
        assertTrue(shown.isVisible)

        assertTrue(session.copyAndDismiss())
        assertEquals("755224", copiedCode)
        assertTrue(dismissed)
        assertFalse(session.state!!.isVisible)
        assertFalse(session.copyAndDismiss())
    }

    @Test
    fun secureImeControllerBlocksEverythingWhenLocked() {
        val lockedHandle = FakeImeVaultHandle(locked = true)
        val controller = SecureImeController(handleProvider = { lockedHandle })

        val state = controller.resolveState("com.example.bank")
        assertEquals(SecureImeUiState.Locked, state)
        assertFalse(controller.commitUsername { true })
        assertFalse(controller.commitPassword { true })
        assertFalse(controller.commitOtp { true })
    }

    @Test
    fun secureImeControllerCommitsUsernamePasswordAndHotpAndZeroizesPasswordBytes() {
        val entry = EntrySummary(
            uuid = "entry-1",
            groupUuid = "g-1",
            kind = EntryKind.Login,
            title = "Bank App",
            subtitle = "alice@bank.example",
            urls = listOf("androidapp://com.example.bank"),
            tags = emptyList(),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 100L,
        )
        val handle = FakeImeVaultHandle(
            locked = false,
            entries = listOf(entry),
            username = "alice@bank.example",
            password = "S3cur3!Password",
            hotpUri = "otpauth://hotp/Bank:alice?secret=$rfc4226SecretBase32&counter=0",
        )
        val controller = SecureImeController(handleProvider = { handle })

        val state = controller.resolveState("com.example.bank", ownPackageName = "dev.tedbin.vetra")
        assertTrue(state is SecureImeUiState.UnlockedMatched)
        assertEquals("Bank App", (state as SecureImeUiState.UnlockedMatched).currentEntry.title)

        val committed = mutableListOf<String>()
        assertTrue(controller.commitUsername { committed.add(it.toString()); true })
        assertTrue(controller.commitPassword { committed.add(it.toString()); true })
        assertTrue(controller.commitOtp { committed.add(it.toString()); true })

        assertEquals(listOf("alice@bank.example", "S3cur3!Password", "755224"), committed)
        // Verify revealed password buffer was zeroized immediately in finally block
        assertTrue(handle.lastRevealedPasswordBuffer!!.all { it == 0.toByte() })

        controller.clearSessionState()
        assertFalse(controller.commitPassword { true })
    }

    private class FakeImeVaultHandle(
        private val locked: Boolean,
        private val entries: List<EntrySummary> = emptyList(),
        private val username: String = "",
        private val password: String = "",
        private val hotpUri: String = "",
    ) : VaultHandle {
        var lastRevealedPasswordBuffer: ByteArray? = null

        override fun isLocked(): Boolean = locked
        override fun isReadOnlyLegacyKdbx3(): Boolean = false
        override fun lock() = Unit
        override fun dirtyRevision(): Long = 0L
        override fun exportRawCompositeKeyForKeystore(): ByteArray = ByteArray(0)
        override fun upgradeLegacyKdbx3ToKdbx4Path(outputCiphertextPath: String, kdfPreset: KdfPreset, cancelToken: VaultCancelToken) = Unit
        override fun commitKdbx4UpgradeInMemory() = Unit
        override fun encodeRekeyedKdbxToPath(outputCiphertextPath: String, newPasswordUtf8: ByteArray, newKeyfileBytes: ByteArray?, kdfPreset: KdfPreset, cancelToken: VaultCancelToken) = Unit
        override fun commitRekeyInMemory() = Unit
        override fun rollbackRekeyInMemory() = Unit
        override fun listGroups(): List<GroupSummary> = emptyList()
        override fun createGroup(parentUuid: String?, name: String, iconKey: String?): String = ""
        override fun deleteGroup(groupUuid: String) = Unit
        override fun listEntries(groupUuid: String?, kindFilter: EntryKind?, query: String?, includeRecycleBin: Boolean): List<EntrySummary> = entries
        override fun matchAutofill(packageName: String?, webDomain: String?): List<EntrySummary> = entries
        override fun getEntryDetail(entryUuid: String): EntryDetail = EntryDetail(
            summary = entries.first(),
            username = username,
            notes = "",
            customFields = listOf(CustomFieldMeta("otp", hotpUri, isProtected = false)),
            attachments = emptyList(),
            historyTimestampsEpochSec = emptyList(),
            createdAtEpochSec = 0L,
        )
        override fun createEntry(draft: EntryDraft): String = ""
        override fun updateEntry(entryUuid: String, draft: EntryDraft) = Unit
        override fun moveEntry(entryUuid: String, targetGroupUuid: String) = Unit
        override fun deleteEntry(entryUuid: String, permanent: Boolean) = Unit
        override fun restoreEntry(entryUuid: String) = Unit
        override fun emptyRecycleBin() = Unit
        override fun readAttachmentToFd(entryUuid: String, name: String, targetRawFd: Int) = Unit
        override fun putAttachmentFromFd(entryUuid: String, name: String, sourceRawFd: Int) = Unit
        override fun deleteAttachment(entryUuid: String, name: String) = Unit
        override fun restoreHistoryVersion(entryUuid: String, timestampEpochSec: Long) = Unit
        override fun revealSecretUtf8(entryUuid: String, fieldKey: SecretFieldKey, customFieldName: String?): ByteArray =
            when (fieldKey) {
                SecretFieldKey.Password -> password.toByteArray(Charsets.UTF_8).also { lastRevealedPasswordBuffer = it }
                SecretFieldKey.TotpUri -> ByteArray(0)
                SecretFieldKey.CustomProtected -> hotpUri.toByteArray(Charsets.UTF_8)
                else -> ByteArray(0)
            }
        override fun computeOtpBatch(entryUuids: List<String>, nowEpochSec: Long, steamTimeOffsetSec: Long): List<OtpCodeSnapshot> = emptyList()
        override fun findPasskeys(rpId: String, allowCredentialIdsB64Url: List<String>): List<PasskeyMatch> = emptyList()
        override fun createPasskeyEntry(rpId: String, userName: String, userDisplayName: String, userHandle: ByteArray, clientDataHash: ByteArray, userVerified: Boolean, bindToEntryUuid: String?): PasskeyRegistrationResult = error("unused")
        override fun signPasskeyAssertion(entryUuid: String, clientDataHash: ByteArray, userVerified: Boolean): PasskeyAssertionResult = error("unused")
        override fun deletePasskey(entryUuid: String) = Unit
        override fun syncPasskeyAcceptedIds(rpId: String, userHandle: ByteArray, acceptedCredentialIdsB64Url: List<String>): Int = 0
        override fun listSteamAccounts(): List<SteamGuardMetadata> = emptyList()
        override fun importSteamMafile(payloadUtf8: ByteArray, passphraseUtf8: ByteArray?, sdaManifestJsonUtf8: ByteArray?, remark: String?): String = ""
        override fun exportSteamMafile(entryUuid: String): ByteArray = ByteArray(0)
        override fun computeSteamConfirmationHash(entryUuid: String, tag: String, alignedSteamTimeSec: Long): String = ""
        override fun signSteamLoginApproval(entryUuid: String, challengePayload: ByteArray): ByteArray = ByteArray(0)
        override fun readSteamSessionTokens(entryUuid: String): SteamSessionTokens = error("unused")
        override fun updateSteamSessionTokens(entryUuid: String, accessToken: SteamTokenPatch, refreshToken: SteamTokenPatch) = Unit
        override fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken) = Unit
        override fun verifyEncodedKdbxFile(candidateCiphertextPath: String, cancelToken: VaultCancelToken) = Unit
        override fun mergeKdbxFromPath(remoteCiphertextPath: String, cancelToken: VaultCancelToken): dev.tedbin.vetra.core.model.MergeReport = error("unused")
        override fun close() = Unit
    }
}
