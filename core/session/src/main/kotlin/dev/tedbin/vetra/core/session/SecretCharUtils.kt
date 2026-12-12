package dev.tedbin.vetra.core.session

import java.nio.CharBuffer
import java.util.Arrays

/**
 * Zeroization-friendly secret character/byte conversion utilities that avoid creating
 * immutable JVM [String] copies on the heap.
 */
fun CharSequence.toZeroizableCharArray(): CharArray =
    CharArray(length) { index -> this[index] }

fun CharArray.toZeroizableUtf8Bytes(): ByteArray {
    if (isEmpty()) return ByteArray(0)
    val charBuf = CharBuffer.wrap(this)
    val byteBuf = Charsets.UTF_8.newEncoder().encode(charBuf)
    return try {
        val out = ByteArray(byteBuf.remaining())
        byteBuf.get(out)
        out
    } finally {
        if (byteBuf.hasArray()) {
            Arrays.fill(byteBuf.array(), 0.toByte())
        }
    }
}

fun CharSequence.contentEqualsConstantTime(other: CharSequence): Boolean {
    var diff = this.length xor other.length
    val maxLen = maxOf(this.length, other.length)
    for (i in 0 until maxLen) {
        val a = if (i < this.length) this[i].code else 0
        val b = if (i < other.length) other[i].code else 0
        diff = diff or (a xor b)
    }
    return diff == 0
}
