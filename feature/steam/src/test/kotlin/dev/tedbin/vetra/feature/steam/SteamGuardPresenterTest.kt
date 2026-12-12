package dev.tedbin.vetra.feature.steam

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import dev.tedbin.vetra.core.model.SteamSessionTokens
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class SteamGuardPresenterTest {

    @Test
    fun alignsTimeComputesCodeAndApprovesConfirmationWhileZeroizingTokens() = runTest {
        val tokenCopy = "secret_access_token".encodeToByteArray()
        val refreshCopy = "secret_refresh_token".encodeToByteArray()
        val fakeHandle = createSteamFakeHandle(tokenCopy, refreshCopy)
        val transport = object : SteamNetworkTransport {
            override suspend fun postQueryTime(): Result<String> =
                Result.success("""{"response":{"server_time":"1700000012"}}""")

            override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> =
                Result.success(
                    """{"success":true,"conf":[{"id":"c1","nonce":"n1","headline":"Trade Offer","summary":["1 item"],"type_name":"Trade"}]}""",
                )

            override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> =
                Result.success(true)
        }

        val events = MutableSharedFlow<SteamGuardEvent>(extraBufferCapacity = 8)
        moleculeFlow(RecompositionMode.Immediate) {
            SteamGuardPresenter(
                handle = fakeHandle,
                events = events,
                timeAligner = SteamTimeAligner(transport, localClockSec = { 1_700_000_000L }),
                confirmationClient = SteamConfirmationClient(transport),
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

            events.tryEmit(SteamGuardEvent.AlignSteamTime)
            while (state.timeOffsetSec != 12L) {
                state = awaitItem()
            }

            events.tryEmit(SteamGuardEvent.RefreshConfirmations)
            while (state.confirmations.isEmpty()) {
                state = awaitItem()
            }
            assertEquals("c1", state.confirmations.single().id)
            assertTrue("Access token buffer must be zeroed", tokenCopy.all { it == 0.toByte() })
            assertTrue("Refresh token buffer must be zeroed", refreshCopy.all { it == 0.toByte() })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun zeroizesRefreshTokenEvenWhenAccessTokenMissing() = runTest {
        val refreshCopy = "secret_refresh_only".encodeToByteArray()
        val fakeHandle = createSteamFakeHandle(null, refreshCopy)
        val client = SteamConfirmationClient(
            object : SteamNetworkTransport {
                override suspend fun postQueryTime(): Result<String> = Result.success("{}")
                override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> = Result.success("{}")
                override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> = Result.success(true)
            },
        )
        val result = client.fetchConfirmations(fakeHandle, "s-1", "76561198000000001", "android:dev-1", 1_700_000_000L)
        assertTrue(result.isFailure)
        assertTrue("Refresh token must be zeroed on early return", refreshCopy.all { it == 0.toByte() })
    }

    private fun createSteamFakeHandle(tokenBuf: ByteArray?, refreshBuf: ByteArray?): VaultHandle =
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
                else -> error("Unexpected call: ${method.name}")
            }
        } as VaultHandle
}
