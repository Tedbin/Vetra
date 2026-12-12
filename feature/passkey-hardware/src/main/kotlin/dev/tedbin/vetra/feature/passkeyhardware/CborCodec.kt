package dev.tedbin.vetra.feature.passkeyhardware

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Minimal canonical CBOR encoder/decoder for CTAP2 / FIDO2 payloads (RFC 8949 / CTAP2 §6).
 * Dependency-free and pure JVM testable.
 */
sealed interface CborValue {
    data class Unsigned(val value: Long) : CborValue
    data class Negative(val value: Long) : CborValue
    data class Bytes(val value: ByteArray) : CborValue {
        override fun equals(other: Any?): Boolean =
            this === other || (other is Bytes && value.contentEquals(other.value))
        override fun hashCode(): Int = value.contentHashCode()
    }
    data class Text(val value: String) : CborValue
    data class Array(val items: List<CborValue>) : CborValue
    data class Map(val entries: List<Pair<CborValue, CborValue>>) : CborValue
    data class Bool(val value: Boolean) : CborValue
    data object Null : CborValue
}

object CborCodec {
    fun encode(value: CborValue): ByteArray {
        val out = ByteArrayOutputStream()
        writeValue(out, value)
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): CborValue {
        val buf = ByteBuffer.wrap(bytes)
        val result = readValue(buf)
        require(!buf.hasRemaining()) { "Trailing bytes after CBOR root value" }
        return result
    }

    private fun writeValue(out: ByteArrayOutputStream, value: CborValue) {
        when (value) {
            is CborValue.Unsigned -> {
                require(value.value >= 0L) { "Unsigned CBOR value must be >= 0" }
                writeHeader(out, 0, value.value)
            }
            is CborValue.Negative -> {
                require(value.value < 0L) { "Negative CBOR value must be < 0" }
                writeHeader(out, 1, -1L - value.value)
            }
            is CborValue.Bytes -> {
                writeHeader(out, 2, value.value.size.toLong())
                out.write(value.value)
            }
            is CborValue.Text -> {
                val utf8 = value.value.encodeToByteArray()
                writeHeader(out, 3, utf8.size.toLong())
                out.write(utf8)
            }
            is CborValue.Array -> {
                writeHeader(out, 4, value.items.size.toLong())
                value.items.forEach { writeValue(out, it) }
            }
            is CborValue.Map -> {
                // Canonical CTAP2 map ordering: encoded key bytes sorted by length, then lexicographically
                val encodedPairs = value.entries.map { (k, v) -> encode(k) to v }
                    .sortedWith { (a, _), (b, _) -> compareCanonicalBytes(a, b) }
                writeHeader(out, 5, encodedPairs.size.toLong())
                encodedPairs.forEach { (kBytes, v) ->
                    out.write(kBytes)
                    writeValue(out, v)
                }
            }
            is CborValue.Bool -> out.write(if (value.value) 0xF5 else 0xF4)
            CborValue.Null -> out.write(0xF6)
        }
    }

    private fun writeHeader(out: ByteArrayOutputStream, majorType: Int, arg: Long) {
        val mt = majorType shl 5
        when {
            arg < 24L -> out.write(mt or arg.toInt())
            arg <= 0xFFL -> {
                out.write(mt or 24)
                out.write(arg.toInt())
            }
            arg <= 0xFFFFL -> {
                out.write(mt or 25)
                out.write((arg shr 8).toInt() and 0xFF)
                out.write(arg.toInt() and 0xFF)
            }
            arg <= 0xFFFF_FFFFL -> {
                out.write(mt or 26)
                out.write((arg shr 24).toInt() and 0xFF)
                out.write((arg shr 16).toInt() and 0xFF)
                out.write((arg shr 8).toInt() and 0xFF)
                out.write(arg.toInt() and 0xFF)
            }
            else -> {
                out.write(mt or 27)
                for (shift in 56 downTo 0 step 8) {
                    out.write((arg shr shift).toInt() and 0xFF)
                }
            }
        }
    }

    private fun readValue(buf: ByteBuffer): CborValue {
        require(buf.hasRemaining()) { "Unexpected EOF in CBOR stream" }
        val initial = buf.get().toInt() and 0xFF
        val major = initial ushr 5
        val ai = initial and 0x1F
        return when (major) {
            0 -> CborValue.Unsigned(readArg(buf, ai))
            1 -> CborValue.Negative(-1L - readArg(buf, ai))
            2 -> {
                val len = readArg(buf, ai).toInt()
                require(len in 0..buf.remaining()) { "Invalid CBOR byte string length $len" }
                val arr = ByteArray(len)
                buf.get(arr)
                CborValue.Bytes(arr)
            }
            3 -> {
                val len = readArg(buf, ai).toInt()
                require(len in 0..buf.remaining()) { "Invalid CBOR text string length $len" }
                val arr = ByteArray(len)
                buf.get(arr)
                CborValue.Text(arr.decodeToString())
            }
            4 -> {
                val count = readArg(buf, ai).toInt()
                require(count in 0..1024) { "Unreasonable CBOR array length $count" }
                CborValue.Array(List(count) { readValue(buf) })
            }
            5 -> {
                val count = readArg(buf, ai).toInt()
                require(count in 0..1024) { "Unreasonable CBOR map length $count" }
                CborValue.Map(List(count) { readValue(buf) to readValue(buf) })
            }
            7 -> when (ai) {
                20 -> CborValue.Bool(false)
                21 -> CborValue.Bool(true)
                22 -> CborValue.Null
                else -> error("Unsupported CBOR simple value $ai")
            }
            else -> error("Unsupported CBOR major type $major")
        }
    }

    private fun readArg(buf: ByteBuffer, ai: Int): Long = when {
        ai < 24 -> ai.toLong()
        ai == 24 -> (buf.get().toInt() and 0xFF).toLong()
        ai == 25 -> (buf.short.toInt() and 0xFFFF).toLong()
        ai == 26 -> (buf.int.toLong() and 0xFFFF_FFFFL)
        ai == 27 -> buf.long
        else -> error("Unsupported CBOR additional info $ai")
    }

    private fun compareCanonicalBytes(a: ByteArray, b: ByteArray): Int {
        if (a.size != b.size) return a.size - b.size
        for (i in a.indices) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return 0
    }
}
