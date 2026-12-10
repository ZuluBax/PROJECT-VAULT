package app.projectvault.android.vault

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Big-endian writer for the vault formats. */
internal class ByteWriter {
    private val out = ByteArrayOutputStream()
    fun u8(v: Int) = apply { require(v in 0..0xff); out.write(v) }
    fun u16(v: Int) = apply { require(v in 0..0xffff); out.write(v ushr 8); out.write(v and 0xff) }
    fun u32(v: Int) = apply { require(v >= 0); for (s in intArrayOf(24, 16, 8, 0)) out.write((v ushr s) and 0xff) }
    fun u64(v: Long) = apply { for (sh in 56 downTo 0 step 8) out.write(((v ushr sh) and 0xff).toInt()) }
    fun bytes(b: ByteArray) = apply { out.write(b) }
    fun shortBytes(b: ByteArray) = apply { u8(b.size); bytes(b) }
    fun string(s: String) = apply { val b = s.toByteArray(Charsets.UTF_8); u16(b.size); bytes(b) }
    fun toByteArray(): ByteArray = out.toByteArray()
}

/** Bounds-checked reader: any overrun becomes [VaultCorruptedException], never an index error. */
internal class ByteReader(private val data: ByteArray, private var pos: Int = 0, private val end: Int = data.size) {
    val remaining: Int get() = end - pos

    private fun need(n: Int) { if (n < 0 || n > remaining) throw VaultCorruptedException("truncated") }
    fun u8(): Int { need(1); return data[pos++].toInt() and 0xff }
    fun u16(): Int = (u8() shl 8) or u8()
    fun u32(): Int {
        val v = (u8().toLong() shl 24) or (u8().toLong() shl 16) or (u8().toLong() shl 8) or u8().toLong()
        if (v > Int.MAX_VALUE) throw VaultCorruptedException("value out of range")
        return v.toInt()
    }
    fun u64(): Long { var v = 0L; repeat(8) { v = (v shl 8) or u8().toLong() }; return v }
    /** How many bytes have been read so far (used to slice off a header for AAD). */
    val position: Int get() = pos
    fun bytes(n: Int): ByteArray { need(n); return data.copyOfRange(pos, pos + n).also { pos += n } }
    fun shortBytes(): ByteArray = bytes(u8())
    fun string(): String {
        val raw = bytes(u16())
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(raw)).toString()
        } catch (_: CharacterCodingException) {
            throw VaultCorruptedException("bad text")
        }
    }
    /** A sub-reader over the next [n] bytes (for length-prefixed records). */
    fun sub(n: Int): ByteReader { need(n); return ByteReader(data, pos, pos + n).also { pos += n } }
    fun expectEnd() { if (remaining != 0) throw VaultCorruptedException("unexpected trailing data") }
}
