package dev.tedbin.vetra.feature.passkeyhardware

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ctap2ProtocolTest {

    @Test
    fun cborRoundTripsCanonicalMapOrder() {
        val original = CborValue.Map(
            listOf(
                CborValue.Unsigned(5) to CborValue.Map(listOf(CborValue.Text("uv") to CborValue.Bool(true))),
                CborValue.Unsigned(1) to CborValue.Text("github.com"),
                CborValue.Unsigned(2) to CborValue.Bytes(ByteArray(32) { it.toByte() }),
            ),
        )
        val encoded = CborCodec.encode(original)
        val decoded = CborCodec.decode(encoded) as CborValue.Map
        // Canonical order must sort keys 1, 2, 5
        assertEquals(CborValue.Unsigned(1), decoded.entries[0].first)
        assertEquals(CborValue.Unsigned(2), decoded.entries[1].first)
        assertEquals(CborValue.Unsigned(5), decoded.entries[2].first)
    }

    @Test
    fun buildsChainedApdusAndCtapHidPacketsCleanly() {
        val hash = ByteArray(32) { 0x42 }
        val cmd = Ctap2Protocol.buildGetAssertionCommand("example.com", hash)
        assertEquals(Ctap2Protocol.CMD_GET_ASSERTION, cmd[0])

        val largePayload = ByteArray(500) { (it and 0xFF).toByte() }
        val apdus = Ctap2Protocol.wrapCtap2IntoChainedApdus(largePayload, maxChunkSize = 240)
        assertEquals(3, apdus.size)
        assertEquals(0x90.toByte(), apdus[0][0]) // chaining
        assertEquals(0x90.toByte(), apdus[1][0]) // chaining
        assertEquals(0x80.toByte(), apdus[2][0]) // final

        val hidPackets = Ctap2Protocol.encodeCtapHidPackets(0x11223344, Ctap2Protocol.CTAPHID_CBOR, largePayload)
        assertTrue(hidPackets.size >= 9)
        assertTrue(hidPackets.all { it.size == Ctap2Protocol.CTAPHID_PACKET_SIZE })
        assertEquals(0.toByte(), hidPackets[1][4]) // seq 0
        assertEquals(1.toByte(), hidPackets[2][4]) // seq 1
    }

    @Test
    fun parsesCtap2StatusAndPayload() {
        val cbor = CborCodec.encode(CborValue.Map(listOf(CborValue.Unsigned(1) to CborValue.Text("FIDO_2_1"))))
        val resp = Ctap2Protocol.parseCtap2Response(byteArrayOf(0x00) + cbor)
        assertEquals(Ctap2Status.OK, resp.status)
        val map = resp.payload as CborValue.Map
        assertEquals(CborValue.Text("FIDO_2_1"), map.entries.single().second)

        val errResp = Ctap2Protocol.parseCtap2Response(byteArrayOf(0x31))
        assertEquals(Ctap2Status.PIN_INVALID, errResp.status)
        assertArrayEquals(
            byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, 0x08) + Ctap2Protocol.FIDO2_AID + byteArrayOf(0x00),
            Ctap2Protocol.buildSelectFido2Apdu(),
        )
    }
}
