package dev.tedbin.vetra.feature.steam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamIdFormatterTest {

    @Test
    fun convertsSteamId64SteamId3SteamId2AndFriendCodeBidirectionally() {
        val expectedId64 = "76561198000000001"
        val expectedAccountId = 39734273L // 76561198000000001 - 76561197960265728
        val expectedId3 = "[U:1:$expectedAccountId]"
        val expectedId2 = "STEAM_0:1:${expectedAccountId / 2L}"

        val from64 = SteamIdFormatter.formatFromAny(expectedId64)
        assertNotNull(from64)
        assertEquals(expectedId64, from64!!.steamId64)
        assertEquals(expectedId3, from64.steamId3)
        assertEquals(expectedId2, from64.steamId2)
        assertEquals(expectedAccountId.toString(), from64.friendCode)

        assertEquals(from64, SteamIdFormatter.formatFromAny(expectedId3))
        assertEquals(from64, SteamIdFormatter.formatFromAny(expectedId2))
        assertEquals(from64, SteamIdFormatter.formatFromAny(expectedAccountId.toString()))
    }

    @Test
    fun rejectsMalformedOrOutOfRangeSteamIds() {
        assertNull(SteamIdFormatter.formatFromAny(""))
        assertNull(SteamIdFormatter.formatFromAny("not-a-steam-id"))
        assertNull(SteamIdFormatter.formatFromAny("0"))
        assertNull(SteamIdFormatter.formatFromAny("-5"))
        assertNull(SteamIdFormatter.formatFromAny("[U:1:0]"))
        assertNull(SteamIdFormatter.formatFromAny("STEAM_0:2:123"))
    }

    @Test
    fun buildsMonicaCompatibleMaFileJsonFromCharArraysAndEscapesSpecialChars() {
        val shared = "  cnOgv/KdpLoP6Nbh0GMkXkPXALQ=  ".toCharArray()
        val identity = "aWRlbnRpdHlf\"\\_\n中文".toCharArray()
        val revocation = "R12345".toCharArray()
        val refresh = "rt_token_123".toCharArray()

        val bytes = SteamIdFormatter.buildMaFileJsonBytes(
            accountName = "tedbin",
            sharedSecretChars = shared,
            identitySecretChars = identity,
            steamIdRaw = "[U:1:39734273]",
            revocationCodeChars = revocation,
            deviceId = "android:test-dev",
            refreshTokenChars = refresh,
        )
        val json = bytes.decodeToString()
        assertTrue(json.contains("\"shared_secret\":\"cnOgv/KdpLoP6Nbh0GMkXkPXALQ=\""))
        assertTrue(json.contains("\"identity_secret\":\"aWRlbnRpdHlf\\\"\\\\_\\n中文\""))
        assertTrue(json.contains("\"revocation_code\":\"R12345\""))
        assertTrue(json.contains("\"steamid\":\"76561198000000001\""))
        assertTrue(json.contains("\"RefreshToken\":\"rt_token_123\""))

        bytes.fill(0)
        assertTrue(bytes.all { it == 0.toByte() })
    }

    @Test
    fun trimmedZeroizableUtf8BytesAndHasNonBlankHandleWhitespaceAndUnicode() {
        assertFalse(SteamIdFormatter.hasNonBlank(null))
        assertFalse(SteamIdFormatter.hasNonBlank("   \t\n".toCharArray()))
        assertTrue(SteamIdFormatter.hasNonBlank("  abc ".toCharArray()))

        assertNull(SteamIdFormatter.toTrimmedZeroizableUtf8Bytes("   ".toCharArray()))
        val utf8 = SteamIdFormatter.toTrimmedZeroizableUtf8Bytes("  tok_中文  ".toCharArray())
        assertNotNull(utf8)
        assertEquals("tok_中文", utf8!!.decodeToString())
        utf8.fill(0)
        assertTrue(utf8.all { it == 0.toByte() })
    }

    @Test
    fun detectsPlaintextEncryptedSdaAndMonicaMaFilePayloadsOffline() {
        val plain = """{"shared_secret":"cnOgv/KdpLoP6Nbh0GMkXkPXALQ=","account_name":"gaben"}""".encodeToByteArray()
        assertEquals(false to false, detectEncryptedMaFilePayload(plain))

        val monicaEnc = """{"encrypted":true,"salt":"AAAA","iv":"BBBB","ciphertext":"CCCC"}""".encodeToByteArray()
        assertEquals(true to false, detectEncryptedMaFilePayload(monicaEnc))

        val sdaEnc = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 0x5A }).encodeToByteArray()
        assertEquals(true to true, detectEncryptedMaFilePayload(sdaEnc))
    }
}
