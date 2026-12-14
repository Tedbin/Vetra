package dev.tedbin.vetra.feature.steam

import dev.tedbin.vetra.core.model.SteamSessionTokens
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class SteamConfirmationsClientTest {

    @Test
    fun hmacSha1ConfirmationSignatureMatchesStandardSteamVectorAcrossTags() {
        val rawSecret = "cnOgv/KdpLoP6Nbh0GMkXkPXALQ="
        val escapedSecret = "cnOgv\\/KdpLoP6Nbh0GMkXkPXALQ="
        val timestamp = 1_700_000_123L

        fun referenceSteamHmac(b64Key: String, tag: String, ts: Long): String {
            val key = Base64.getDecoder().decode(b64Key)
            val tagBytes = tag.toByteArray(StandardCharsets.UTF_8)
            val msg = ByteBuffer.allocate(8 + tagBytes.size)
                .putLong(ts)
                .put(tagBytes)
                .array()
            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(key, "HmacSHA1"))
            return Base64.getEncoder().encodeToString(mac.doFinal(msg))
        }

        for (tag in listOf("conf", "allow", "cancel")) {
            val expected = referenceSteamHmac(rawSecret, tag, timestamp)
            val actualRaw = SteamConfirmationSigner.computeConfirmationHash(
                identitySecretBase64 = rawSecret.toCharArray(),
                tag = tag,
                timestampSec = timestamp,
            )
            val actualEscaped = SteamConfirmationSigner.computeConfirmationHash(
                identitySecretBase64 = escapedSecret.toCharArray(),
                tag = tag,
                timestampSec = timestamp,
            )
            assertEquals("Tag '$tag' mismatch", expected, actualRaw)
            assertEquals("JSON-escaped slash mismatch for tag '$tag'", expected, actualEscaped)
        }
    }

    @Test
    fun rejectsAllNetworkOperationsWhenNotExplicitlyConsentedWithZeroTransportCalls() = runTest {
        var transportCalls = 0
        var vaultTokenReads = 0
        val countingTransport = object : SteamNetworkTransport {
            override suspend fun postQueryTime(): Result<String> {
                transportCalls++
                return Result.success("""{"response":{"server_time":"1700000000"}}""")
            }

            override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> {
                transportCalls++
                return Result.success("""{"success":true,"conf":[]}""")
            }

            override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> {
                transportCalls++
                return Result.success(true)
            }
        }
        val handle = fakeVaultHandle(
            onReadTokens = {
                vaultTokenReads++
                SteamSessionTokens("tok".encodeToByteArray(), null)
            },
        )

        val aligner = SteamTimeAligner(countingTransport, localClockSec = { 1_700_000_000L })
        val timeRes = aligner.fetchOffsetSeconds(userConsented = false)
        assertTrue(timeRes.isFailure)
        assertTrue(timeRes.exceptionOrNull() is SteamNetworkConsentException)
        assertTrue(timeRes.exceptionOrNull()!!.message!!.contains("api.steampowered.com"))

        val client = SteamConfirmationsClient(countingTransport)
        val listRes = client.fetchConfirmations(
            handle = handle,
            entryUuid = "u-1",
            steamId = "76561198000000001",
            deviceId = "android:dev-1",
            alignedTimeSec = 1_700_000_000L,
            userConsented = false,
        )
        assertTrue(listRes.isFailure)
        assertTrue(listRes.exceptionOrNull() is SteamNetworkConsentException)
        assertTrue(listRes.exceptionOrNull()!!.message!!.contains("steamcommunity.com"))

        val opRes = client.respondToConfirmation(
            handle = handle,
            entryUuid = "u-1",
            steamId = "76561198000000001",
            deviceId = "android:dev-1",
            confirmation = SteamConfirmationItem("c1", "n1", "Trade", "1 item", "Trade"),
            allow = true,
            alignedTimeSec = 1_700_000_000L,
            userConsented = false,
        )
        assertTrue(opRes.isFailure)
        assertTrue(opRes.exceptionOrNull() is SteamNetworkConsentException)

        assertEquals("Zero network calls allowed without consent", 0, transportCalls)
        assertEquals("Zero secret reads allowed without consent", 0, vaultTokenReads)
    }

    @Test
    fun mockHttpLoopComputesOffsetListsConfirmationsAndApprovesRejectsWithZeroization() = runTest {
        val capturedUrls = mutableListOf<String>()
        val capturedCookies = mutableListOf<String>()
        val accessBuf1 = "tok_access_alpha".encodeToByteArray()
        val refreshBuf1 = "tok_refresh_alpha".encodeToByteArray()
        val accessBuf2 = "tok_access_beta".encodeToByteArray()
        val accessBuf3 = "tok_access_gamma".encodeToByteArray()
        val tokenQueue = ArrayDeque(
            listOf(
                SteamSessionTokens(accessBuf1, refreshBuf1),
                SteamSessionTokens(accessBuf2, null),
                SteamSessionTokens(accessBuf3, null),
            ),
        )

        val transport = object : SteamNetworkTransport {
            override suspend fun postQueryTime(): Result<String> =
                Result.success("""{"response":{"server_time":"1700000045"}}""")

            override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> {
                capturedUrls += url
                capturedCookies += cookieHeader
                return Result.success(
                    """{"success":true,"conf":[
                        {"id":"101","nonce":"nonceA","headline":"Trade with Bob","summary":["AK-47"],"type_name":"Trade"},
                        {"id":"102","nonce":"nonceB","headline":"Market Sale","summary":["$4.20"],"type_name":"Market"}
                    ]}""",
                )
            }

            override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> {
                capturedUrls += url
                capturedCookies += cookieHeader
                return Result.success(true)
            }
        }

        val handle = fakeVaultHandle(
            onReadTokens = { tokenQueue.removeFirst() },
            onComputeHash = { tag, ts ->
                SteamConfirmationSigner.computeConfirmationHash(
                    "cnOgv/KdpLoP6Nbh0GMkXkPXALQ=".toCharArray(),
                    tag,
                    ts,
                )
            },
        )

        val aligner = SteamTimeAligner(
            transport = transport,
            localClockSec = { 1_700_000_000L },
            monotonicSec = { 100L },
        )
        val offset = aligner.fetchOffsetSeconds(userConsented = true).getOrThrow()
        assertEquals(45L, offset)
        val aligned = aligner.alignedNowEpochSec(offset)
        assertEquals(1_700_000_045L, aligned)

        val client = SteamConfirmationsClient(transport)
        val items = client.fetchConfirmations(
            handle = handle,
            entryUuid = "u-1",
            steamId = "76561198000000001",
            deviceId = "android:dev-1",
            alignedTimeSec = aligned,
            userConsented = true,
        ).getOrThrow()
        assertEquals(2, items.size)
        assertEquals("101", items[0].id)
        assertEquals("102", items[1].id)
        assertTrue(capturedUrls[0].startsWith("https://steamcommunity.com/mobileconf/getlist?"))
        assertTrue(capturedUrls[0].contains("tag=conf"))

        val approved = client.respondToConfirmation(
            handle = handle,
            entryUuid = "u-1",
            steamId = "76561198000000001",
            deviceId = "android:dev-1",
            confirmation = items[0],
            allow = true,
            alignedTimeSec = aligned,
            userConsented = true,
        ).getOrThrow()
        assertTrue(approved)
        assertTrue(capturedUrls[1].contains("/mobileconf/ajaxop?op=allow"))
        assertTrue(capturedUrls[1].contains("tag=allow"))
        assertTrue(capturedUrls[1].contains("cid=101"))

        val rejected = client.respondToConfirmation(
            handle = handle,
            entryUuid = "u-1",
            steamId = "76561198000000001",
            deviceId = "android:dev-1",
            confirmation = items[1],
            allow = false,
            alignedTimeSec = aligned,
            userConsented = true,
        ).getOrThrow()
        assertTrue(rejected)
        assertTrue(capturedUrls[2].contains("/mobileconf/ajaxop?op=cancel"))
        assertTrue(capturedUrls[2].contains("tag=cancel"))
        assertTrue(capturedUrls[2].contains("cid=102"))

        assertTrue(accessBuf1.all { it == 0.toByte() })
        assertTrue(refreshBuf1.all { it == 0.toByte() })
        assertTrue(accessBuf2.all { it == 0.toByte() })
        assertTrue(accessBuf3.all { it == 0.toByte() })
    }

    @Test
    fun exceptionSanitizationPreventsAnySecretHashOrCookieLeakage() = runTest {
        val secretAccessToken = "ULTRA_SECRET_ACCESS_TOKEN_987654"
        val secretIdentity = "cnOgv/KdpLoP6Nbh0GMkXkPXALQ="
        val secretShared = "SHARED_SECRET_XYZ_123456"
        val secretHash = "HMAC_HASH_SENSITIVE_VALUE=="
        val accessBuf = secretAccessToken.encodeToByteArray()

        val leakyTransport = object : SteamNetworkTransport {
            override suspend fun postQueryTime(): Result<String> =
                Result.failure(RuntimeException("failed with identity_secret=$secretIdentity shared_secret=$secretShared"))

            override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> =
                Result.failure(
                    RuntimeException(
                        "HTTP 403 for $url with Cookie: $cookieHeader and identity_secret=$secretIdentity",
                    ),
                )

            override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> =
                Result.failure(RuntimeException("timeout at $url cookie=$cookieHeader"))
        }

        val handle = fakeVaultHandle(
            onReadTokens = { SteamSessionTokens(accessBuf, null) },
            onComputeHash = { _, _ -> secretHash },
        )

        val alignErr = SteamTimeAligner(leakyTransport)
            .fetchOffsetSeconds(userConsented = true)
            .exceptionOrNull()
            ?.message
            .orEmpty()
        assertFalse(alignErr.contains(secretIdentity))
        assertFalse(alignErr.contains(secretShared))

        val confErr = SteamConfirmationsClient(leakyTransport)
            .fetchConfirmations(
                handle = handle,
                entryUuid = "u-1",
                steamId = "76561198000000001",
                deviceId = "android:dev-1",
                alignedTimeSec = 1_700_000_000L,
                userConsented = true,
            )
            .exceptionOrNull()
            ?.message
            .orEmpty()
        assertFalse("Access token leaked: $confErr", confErr.contains(secretAccessToken))
        assertFalse("Confirmation hash leaked: $confErr", confErr.contains(secretHash))
        assertFalse("Identity secret leaked: $confErr", confErr.contains(secretIdentity))
        assertFalse("Raw cookie leaked: $confErr", confErr.contains("76561198000000001%7C%7C$secretAccessToken"))
        assertTrue("Access token buffer must be zeroed even on failure", accessBuf.all { it == 0.toByte() })
    }

    private fun fakeVaultHandle(
        onReadTokens: () -> SteamSessionTokens,
        onComputeHash: (tag: String, ts: Long) -> String = { _, _ -> "stubHash==" },
    ): VaultHandle =
        Proxy.newProxyInstance(
            VaultHandle::class.java.classLoader,
            arrayOf(VaultHandle::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakeConfirmationsVaultHandle"
                "readSteamSessionTokens" -> onReadTokens()
                "computeSteamConfirmationHash" -> onComputeHash(args[1] as String, args[2] as Long)
                else -> error("Unexpected call: ${method.name}")
            }
        } as VaultHandle
}
