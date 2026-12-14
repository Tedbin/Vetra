package dev.tedbin.vetra.feature.steam

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import dev.tedbin.vetra.core.model.SteamSessionTokens
import dev.tedbin.vetra.core.model.SteamTokenPatch
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class SteamGuardPresenterTest {

    @Test
    fun alignsTimeComputesCodeAndApprovesAndRejectsConfirmationWhileZeroizingTokens() = runTest {
        val tokenCopy = "secret_access_token".encodeToByteArray()
        val refreshCopy = "secret_refresh_token".encodeToByteArray()
        val executedOps = mutableListOf<String>()
        val fakeHandle = createSteamFakeHandle(tokenCopy, refreshCopy)
        val transport = object : SteamNetworkTransport {
            override suspend fun postQueryTime(): Result<String> =
                Result.success("""{"response":{"server_time":"1700000012"}}""")

            override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> =
                Result.success(
                    """{"success":true,"conf":[
                        {"id":"c1","nonce":"n1","headline":"Trade Offer","summary":["1 item"],"type_name":"Trade"},
                        {"id":"c2","nonce":"n2","headline":"Market Listing","summary":["$1.00"],"type_name":"Market"}
                    ]}""",
                )

            override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> {
                executedOps += url
                return Result.success(true)
            }
        }

        val events = MutableSharedFlow<SteamGuardEvent>(extraBufferCapacity = 16)
        moleculeFlow(RecompositionMode.Immediate) {
            SteamGuardPresenter(
                handle = fakeHandle,
                events = events,
                timeAligner = SteamTimeAligner(transport, localClockSec = { 1_700_000_000L }),
                confirmationClient = SteamConfirmationsClient(transport),
                initialNowEpochSec = 1_700_000_000L,
                enableTicker = false,
                ioDispatcher = Dispatchers.Unconfined,
            )
        }.test {
            var state = awaitItem()
            while (state.accounts.isEmpty() || state.codeByEntryUuid.isEmpty()) {
                state = awaitItem()
            }
            assertEquals("2B4C8", state.codeByEntryUuid["s-1"]?.code)

            // Unconsented event must be rejected without touching network
            events.tryEmit(SteamGuardEvent.AlignSteamTime(userConsented = false))
            while (state.errorMessage == null) {
                state = awaitItem()
            }
            assertTrue(state.errorMessage!!.contains("api.steampowered.com"))
            assertEquals(0L, state.timeOffsetSec)

            events.tryEmit(SteamGuardEvent.AlignSteamTime(userConsented = true))
            while (state.timeOffsetSec != 12L) {
                state = awaitItem()
            }

            events.tryEmit(SteamGuardEvent.RefreshConfirmations(userConsented = true))
            while (state.confirmations.size != 2) {
                state = awaitItem()
            }
            assertTrue("Access token buffer must be zeroed", tokenCopy.all { it == 0.toByte() })
            assertTrue("Refresh token buffer must be zeroed", refreshCopy.all { it == 0.toByte() })

            val first = state.confirmations[0]
            val second = state.confirmations[1]
            events.tryEmit(SteamGuardEvent.RespondConfirmation(first, allow = true, userConsented = true))
            while (state.confirmations.size != 1) {
                state = awaitItem()
            }
            events.tryEmit(SteamGuardEvent.RespondConfirmation(second, allow = false, userConsented = true))
            while (state.confirmations.isNotEmpty()) {
                state = awaitItem()
            }
            assertTrue(executedOps.any { it.contains("op=allow") })
            assertTrue(executedOps.any { it.contains("op=cancel") })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun zeroizesRefreshTokenEvenWhenAccessTokenMissing() = runTest {
        val refreshCopy = "secret_refresh_only".encodeToByteArray()
        val fakeHandle = createSteamFakeHandle(null, refreshCopy)
        val client = SteamConfirmationsClient(
            object : SteamNetworkTransport {
                override suspend fun postQueryTime(): Result<String> = Result.success("{}")
                override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> = Result.success("{}")
                override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> = Result.success(true)
            },
        )
        val result = client.fetchConfirmations(
            handle = fakeHandle,
            entryUuid = "s-1",
            steamId = "76561198000000001",
            deviceId = "android:dev-1",
            alignedTimeSec = 1_700_000_000L,
            userConsented = true,
        )
        assertTrue(result.isFailure)
        assertTrue("Refresh token must be zeroed on early return", refreshCopy.all { it == 0.toByte() })
    }

    @Test
    fun bindModesRecoveryCodeAndOfflineCredentialValidationZeroizeSensitiveBuffers() = runTest {
        var importedJson: String? = null
        var updatedRefreshBytes: String? = null
        var persistedCount = 0
        val fakeHandle = createSteamFakeHandle(
            tokenBuf = null,
            refreshBuf = null,
            revocationCode = "R98765",
            onImport = { payload, _, _ ->
                importedJson = payload.decodeToString()
                "s-2"
            },
            onUpdateTokens = { _, rPatch ->
                if (rPatch is SteamTokenPatch.Set) {
                    updatedRefreshBytes = rPatch.valueUtf8.decodeToString()
                }
            },
        )

        val events = MutableSharedFlow<SteamGuardEvent>(extraBufferCapacity = 16)
        moleculeFlow(RecompositionMode.Immediate) {
            SteamGuardPresenter(
                handle = fakeHandle,
                events = events,
                onPersistMutation = { persistedCount += 1 },
                initialNowEpochSec = 1_700_000_000L,
                enableTicker = false,
                ioDispatcher = Dispatchers.Unconfined,
            )
        }.test {
            var state = awaitItem()
            while (state.accounts.isEmpty()) {
                state = awaitItem()
            }

            events.tryEmit(SteamGuardEvent.SelectBindMethod(SteamBindMethod.CREDENTIALS))
            while (state.activeBindMethod != SteamBindMethod.CREDENTIALS) {
                state = awaitItem()
            }

            val pwdMissingSecret = "MyP@ss!".toCharArray()
            events.tryEmit(
                SteamGuardEvent.BindWithCredentials(
                    accountName = "tedbin",
                    passwordChars = pwdMissingSecret,
                    sharedSecretChars = null,
                    refreshTokenChars = null,
                ),
            )
            while (state.errorMessage == null) {
                state = awaitItem()
            }
            assertTrue(state.errorMessage!!.contains("Shared Secret"))
            assertTrue(pwdMissingSecret.all { it == '\u0000' })

            val pwdRefreshOnly = "MyP@ss2!".toCharArray()
            val refreshOnly = "  rt_updated_42  ".toCharArray()
            events.tryEmit(
                SteamGuardEvent.BindWithCredentials(
                    accountName = "tedbin",
                    passwordChars = pwdRefreshOnly,
                    sharedSecretChars = null,
                    refreshTokenChars = refreshOnly,
                ),
            )
            while (updatedRefreshBytes == null) {
                state = awaitItem()
            }
            assertEquals("rt_updated_42", updatedRefreshBytes)
            assertTrue(pwdRefreshOnly.all { it == '\u0000' })
            assertTrue(refreshOnly.all { it == '\u0000' })

            events.tryEmit(SteamGuardEvent.RevealRecoveryCode)
            while (state.recoveryCodeMasked) {
                state = awaitItem()
            }
            assertEquals("R98765", state.revealedRecoveryCode)

            events.tryEmit(SteamGuardEvent.HideRecoveryCode)
            while (!state.recoveryCodeMasked) {
                state = awaitItem()
            }
            assertNull(state.revealedRecoveryCode)

            val secretChars = "cnOgv/KdpLoP6Nbh0GMkXkPXALQ=".toCharArray()
            val idSecretChars = "aWRlbnRpdHlfMQ==".toCharArray()
            val revChars = "R55555".toCharArray()
            events.tryEmit(
                SteamGuardEvent.BindSecretOnly(
                    accountName = "gamer2",
                    sharedSecretChars = secretChars,
                    identitySecretChars = idSecretChars,
                    steamIdRaw = "76561198000000001",
                    revocationCodeChars = revChars,
                ),
            )
            while (importedJson == null) {
                state = awaitItem()
            }
            assertNotNull(importedJson)
            assertTrue(importedJson!!.contains("\"account_name\":\"gamer2\""))
            assertTrue(importedJson!!.contains("\"revocation_code\":\"R55555\""))
            assertTrue(secretChars.all { it == '\u0000' })
            assertTrue(idSecretChars.all { it == '\u0000' })
            assertTrue(revChars.all { it == '\u0000' })
            assertFalse(persistedCount < 2)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun importMaFileOfflinePassesManifestAndPassphraseAndZeroizesAllBuffers() = runTest {
        var capturedPass: String? = null
        var capturedManifest: String? = null
        var persisted = 0
        val fakeHandle = createSteamFakeHandle(
            tokenBuf = null,
            refreshBuf = null,
            onImport = { _, pass, manifest ->
                capturedPass = pass?.decodeToString()
                capturedManifest = manifest?.decodeToString()
                "s-sda"
            },
        )
        val events = MutableSharedFlow<SteamGuardEvent>(extraBufferCapacity = 8)
        moleculeFlow(RecompositionMode.Immediate) {
            SteamGuardPresenter(
                handle = fakeHandle,
                events = events,
                onPersistMutation = { persisted += 1 },
                initialNowEpochSec = 1_700_000_000L,
                enableTicker = false,
                ioDispatcher = Dispatchers.Unconfined,
            )
        }.test {
            var state = awaitItem()
            while (state.accounts.isEmpty()) state = awaitItem()

            val payload = "encrypted_sda_b64".encodeToByteArray()
            val passChars = "  sda-secret-pass  ".toCharArray()
            val manifest = """{"encrypted":true,"entries":[]}""".encodeToByteArray()
            events.tryEmit(
                SteamGuardEvent.ImportMaFileOffline(
                    payloadBytes = payload,
                    passphraseChars = passChars,
                    manifestBytes = manifest,
                    fileName = "76561198000000001.maFile",
                    successMessage = "ok-localized",
                ),
            )
            while (capturedManifest == null) state = awaitItem()

            assertEquals("sda-secret-pass", capturedPass)
            assertTrue(capturedManifest!!.contains("entries"))
            assertEquals(1, persisted)
            assertTrue("Payload must be zeroed", payload.all { it == 0.toByte() })
            assertTrue("Passphrase chars must be zeroed", passChars.all { it == '\u0000' })
            assertTrue("Manifest must be zeroed", manifest.all { it == 0.toByte() })
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createSteamFakeHandle(
        tokenBuf: ByteArray?,
        refreshBuf: ByteArray?,
        revocationCode: String = "",
        onImport: ((ByteArray, ByteArray?, ByteArray?) -> String)? = null,
        onUpdateTokens: ((SteamTokenPatch, SteamTokenPatch) -> Unit)? = null,
    ): VaultHandle =
        Proxy.newProxyInstance(
            VaultHandle::class.java.classLoader,
            arrayOf(VaultHandle::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakeSteamVaultHandle"
                "isLocked" -> false
                "listSteamAccounts" -> listOf(
                    SteamGuardMetadata(
                        entryUuid = "s-1",
                        steamId = "76561198000000001",
                        accountName = "tedbin",
                        deviceId = "android:dev-1",
                        hasIdentitySecret = true,
                        hasRefreshToken = true,
                    ),
                )
                "computeOtpBatch" -> listOf(OtpCodeSnapshot("s-1", "2B4C8", 30, 18))
                "readSteamSessionTokens" -> SteamSessionTokens(tokenBuf, refreshBuf)
                "computeSteamConfirmationHash" -> "stubHashBase64=="
                "revealSecretUtf8" -> revocationCode.encodeToByteArray()
                "importSteamMafile" -> onImport?.invoke(args[0] as ByteArray, args[1] as ByteArray?, args[2] as ByteArray?) ?: "s-new"
                "updateSteamSessionTokens" -> {
                    onUpdateTokens?.invoke(args[1] as SteamTokenPatch, args[2] as SteamTokenPatch)
                    Unit
                }
                else -> error("Unexpected call: ${method.name}")
            }
        } as VaultHandle
}
