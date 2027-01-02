package app.simplifymy.gallery.core.share

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

private const val SOI = 0xD8
private const val EOI = 0xD9
private const val SOS = 0xDA
private const val COM = 0xFE
private val STANDALONE = setOf(0x01) + (0xD0..0xD7)

private val JFIF = "JFIF\u0000".toByteArray(Charsets.US_ASCII)
private val ICC = "ICC_PROFILE\u0000".toByteArray(Charsets.US_ASCII)
private val ADOBE = "Adobe".toByteArray(Charsets.US_ASCII)
private val XMP = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)

fun cleanJpeg(input: InputStream, output: OutputStream, xmp: String? = null) {
    val source = DataInputStream(input)
    require(source.readUnsignedByte() == 0xFF && source.readUnsignedByte() == SOI) { "Not a JPEG." }
    output.marker(SOI)
    xmp?.let { output.segment(0xE1, XMP + it.toByteArray()) }
    var marker = source.nextMarker()
    while (marker != EOI) {
        if (marker in STANDALONE) {
            output.marker(marker)
            marker = source.nextMarker()
            continue
        }
        val body = ByteArray(source.readUnsignedShort() - 2).also(source::readFully)
        if (isNeeded(marker, body)) output.segment(marker, body)
        marker = if (marker == SOS) source.copyScan(output) else source.nextMarker()
    }
    output.marker(EOI)
}

private fun isNeeded(marker: Int, body: ByteArray) = when (marker) {
    0xE0 -> body.startsWith(JFIF)
    0xE2 -> body.startsWith(ICC)
    0xEE -> body.startsWith(ADOBE)
    in 0xE1..0xEF, COM -> false
    else -> true
}

private fun DataInputStream.nextMarker(): Int {
    while (readUnsignedByte() != 0xFF) Unit
    var code = readUnsignedByte()
    while (code == 0xFF) code = readUnsignedByte()
    return code
}

private fun InputStream.copyScan(output: OutputStream): Int {
    while (true) {
        val byte = read()
        if (byte < 0) return EOI
        if (byte != 0xFF) {
            output.write(byte)
            continue
        }
        var code = read()
        while (code == 0xFF) code = read()
        when {
            code < 0 -> return EOI
            code == 0 || code in STANDALONE -> output.marker(code)
            else -> return code
        }
    }
}

private fun OutputStream.marker(code: Int) {
    write(0xFF)
    write(code)
}

private fun OutputStream.segment(code: Int, body: ByteArray) {
    marker(code)
    write((body.size + 2) shr 8)
    write(body.size + 2)
    write(body)
}

private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private val PNG_KEPT = setOf(
    "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "cICP", "mDCV", "cLLI",
    "sBIT", "pHYs", "bKGD", "acTL", "fcTL", "fdAT",
)

fun cleanPng(input: InputStream, output: OutputStream) {
    val source = DataInputStream(input)
    require(ByteArray(8).also(source::readFully).contentEquals(PNG_SIGNATURE)) { "Not a PNG." }
    output.write(PNG_SIGNATURE)
    do {
        val length = source.readInt()
        val name = ByteArray(4).also(source::readFully)
        val type = name.toString(Charsets.US_ASCII)
        if (type in PNG_KEPT) {
            output.write(byteArrayOf((length ushr 24).toByte(), (length ushr 16).toByte(), (length ushr 8).toByte(), length.toByte()))
            output.write(name)
            source.copyExactly(length + 4L, output)
        } else {
            source.copyExactly(length + 4L, null)
        }
    } while (type != "IEND")
}

private val WEBP_KEPT = setOf("VP8 ", "VP8L", "VP8X", "ALPH", "ANIM", "ANMF", "ICCP")
private const val WEBP_EXIF_AND_XMP = 0x0C

fun cleanWebp(input: InputStream, target: File) {
    val source = DataInputStream(input)
    val header = ByteArray(12).also(source::readFully)
    require(header.startsWith("RIFF".toByteArray()) && header.copyOfRange(8, 12).contentEquals("WEBP".toByteArray())) { "Not a WebP." }
    var left = header.littleEndian(4) - 4
    RandomAccessFile(target, "rw").use { file ->
        file.setLength(0)
        file.write(header)
        val output = object : OutputStream() {
            override fun write(byte: Int) = file.write(byte)
            override fun write(bytes: ByteArray, offset: Int, length: Int) = file.write(bytes, offset, length)
        }
        while (left >= 8) {
            val chunk = ByteArray(8).also(source::readFully)
            val length = chunk.littleEndian(4)
            val padded = length + (length and 1)
            val type = chunk.copyOf(4).toString(Charsets.US_ASCII)
            if (type in WEBP_KEPT) {
                output.write(chunk)
                val start = file.filePointer
                source.copyExactly(padded, output)
                if (type == "VP8X") {
                    val end = file.filePointer
                    file.seek(start)
                    val flags = file.read()
                    file.seek(start)
                    file.write(flags and WEBP_EXIF_AND_XMP.inv())
                    file.seek(end)
                }
            } else {
                source.copyExactly(padded, null)
            }
            left -= 8 + padded
        }
        val size = file.length() - 8
        file.seek(4)
        repeat(4) { file.write((size shr (8 * it)).toInt()) }
    }
}

private fun InputStream.copyExactly(length: Long, output: OutputStream?) {
    require(length >= 0) { "Broken chunk." }
    val buffer = ByteArray(1 shl 16)
    var left = length
    while (left > 0) {
        val read = read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
        if (read < 0) throw EOFException()
        output?.write(buffer, 0, read)
        left -= read
    }
}

private fun ByteArray.littleEndian(at: Int): Long = (0..3).fold(0L) { sum, i -> sum or ((this[at + i].toLong() and 0xFF) shl (8 * i)) }

internal fun ByteArray.startsWith(prefix: ByteArray): Boolean =
    size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
