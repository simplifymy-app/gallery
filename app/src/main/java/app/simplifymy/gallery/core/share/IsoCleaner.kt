package app.simplifymy.gallery.core.share

import java.nio.ByteBuffer
import java.nio.channels.FileChannel

class Patch(val position: Long, val length: Long, val head: ByteArray = ByteArray(0), val fill: Byte = 0)

private class Box(val type: String, val start: Long, val body: Long, val end: Long)

private class Unreadable : IllegalStateException("Unsupported layout.")

private val FREE = "free".toByteArray(Charsets.US_ASCII)
private val TOP_KEPT = setOf("ftyp", "styp", "mdat", "free", "skip", "wide", "moof", "mfra", "sidx", "ssix", "prft", "pnot", "PICT")
private val MOVIE_KEPT = setOf("mvhd", "iods", "mvex", "pssh", "free", "skip", "wide", "trak")
private val TRACK_KEPT = setOf("tkhd", "edts", "tref", "trgr", "mdia", "load", "tapt", "clip", "matt", "txas", "free", "skip", "wide")
private val PLAYED_HANDLERS = setOf("vide", "soun", "sbtl", "text", "subt", "clcp", "tmcd", "auxv", "pict")
private val SPHERICAL = byteArrayOf(
    0xFF.toByte(), 0xCC.toByte(), 0x82.toByte(), 0x63, 0xF8.toByte(), 0x55, 0x4A, 0x93.toByte(),
    0x88.toByte(), 0x14, 0x58, 0x7A, 0x02, 0x52, 0x1F, 0xDD.toByte(),
)
private const val MAX_TABLE_BYTES = 64L shl 20

fun isoPatches(channel: FileChannel, taken: String? = null): List<Patch>? = runCatching {
    val patches = mutableListOf<Patch>()
    val end = channel.size()
    var position = 0L
    while (position < end) {
        val box = channel.boxAt(position, end)
        if (box == null) {
            if (position == 0L) throw Unreadable()
            patches += Patch(position, end - position)
            break
        }
        when {
            box.type == "moov" -> patches += channel.cleanMovie(box)
            box.type == "meta" && channel.metaHandler(box) == "pict" -> patches += channel.cleanItems(box, taken)
            box.type !in TOP_KEPT -> patches += blank(box)
        }
        position = box.end
    }
    patches.filter { it.length > 0 }
}.getOrNull()

private fun blank(box: Box) = listOf(Patch(box.start + 4, 4, FREE), Patch(box.body, box.end - box.body))

private fun FileChannel.cleanMovie(movie: Box): List<Patch> {
    val children = boxes(movie.body, movie.end)
    return children.flatMap { child ->
        when (child.type) {
            "trak" -> cleanTrack(child, fragmented = children.any { it.type == "mvex" })
            in MOVIE_KEPT -> emptyList()
            else -> blank(child)
        }
    }
}

private fun FileChannel.cleanTrack(track: Box, fragmented: Boolean): List<Patch> {
    val children = boxes(track.body, track.end)
    val media = children.firstOrNull { it.type == "mdia" }?.let { boxes(it.body, it.end) } ?: throw Unreadable()
    val handler = media.firstOrNull { it.type == "hdlr" }?.let { read(it.body + 8, 4).text(4) } ?: throw Unreadable()
    if (handler !in PLAYED_HANDLERS) {
        if (fragmented) throw Unreadable()
        return samplesOf(media) + blank(track)
    }
    return children.filterNot { it.type in TRACK_KEPT || isSpherical(it) }.flatMap(::blank)
}

private fun FileChannel.isSpherical(box: Box) =
    box.type == "uuid" && box.end - box.body >= 16 && read(box.body, 16).array().contentEquals(SPHERICAL)

private fun FileChannel.samplesOf(media: List<Box>): List<Patch> {
    val table = media.firstOrNull { it.type == "minf" }
        ?.let { boxes(it.body, it.end) }?.firstOrNull { it.type == "stbl" }
        ?.let { boxes(it.body, it.end) } ?: throw Unreadable()
    fun entries(type: String) = table.firstOrNull { it.type == type }?.let { read(it.body, it.end - it.body).apply { int } }

    val sizes = entries("stsz") ?: throw Unreadable()
    val fixed = sizes.int
    val count = sizes.int
    val runs = entries("stsc") ?: throw Unreadable()
    val firsts = List(runs.int) { Pair(runs.int, runs.int).also { runs.int } }
    val short = entries("stco")
    val offsets = short ?: entries("co64") ?: throw Unreadable()
    var sample = 0
    return List(offsets.int) { index ->
        val offset = if (short != null) offsets.int.toLong() and 0xFFFFFFFFL else offsets.long
        val perChunk = firsts.lastOrNull { it.first <= index + 1 }?.second ?: throw Unreadable()
        var length = 0L
        repeat(minOf(perChunk, count - sample)) {
            length += if (fixed != 0) fixed else sizes.int
            sample++
        }
        if (offset < 0 || length < 0 || offset + length > size()) throw Unreadable()
        Patch(offset, length)
    }
}

private fun FileChannel.metaHandler(meta: Box): String? =
    boxes(meta.body + 4, meta.end).firstOrNull { it.type == "hdlr" }?.let { read(it.body + 8, 4).text(4) }

private fun FileChannel.cleanItems(meta: Box, taken: String?): List<Patch> {
    val children = boxes(meta.body + 4, meta.end)
    val info = children.firstOrNull { it.type == "iinf" } ?: throw Unreadable()
    val countBytes = if (read(info.body, 1).get().toInt() == 0) 2 else 4
    val hidden = boxes(info.body + 4 + countBytes, info.end).mapNotNull { entry ->
        val data = read(entry.body, entry.end - entry.body)
        val version = data.get().toInt()
        if (entry.type != "infe" || version < 2) throw Unreadable()
        data.position(4)
        val id = if (version == 2) data.unsigned(2) else data.unsigned(4)
        data.unsigned(2)
        when (data.text(4)) {
            "Exif" -> id to true
            "mime", "uri " -> id to false
            else -> null
        }
    }.toMap()
    val unknown = children.filter { it.type == "uuid" || it.type == "udta" }.flatMap(::blank)
    if (hidden.isEmpty()) return unknown

    val location = children.firstOrNull { it.type == "iloc" } ?: throw Unreadable()
    val data = read(location.body, location.end - location.body)
    val version = data.get().toInt()
    data.position(4)
    val sizes = data.unsigned(2).toInt()
    val offsetSize = sizes shr 12 and 0xF
    val lengthSize = sizes shr 8 and 0xF
    val baseSize = sizes shr 4 and 0xF
    val indexSize = if (version > 0) sizes and 0xF else 0
    val patches = mutableListOf<Patch>()
    val found = mutableSetOf<Long>()
    repeat(data.unsigned(if (version < 2) 2 else 4).toInt()) {
        val id = data.unsigned(if (version < 2) 2 else 4)
        val method = if (version > 0) data.unsigned(2).toInt() and 0xF else 0
        val reference = data.unsigned(2)
        val base = data.unsigned(baseSize)
        val isExif = hidden[id]
        repeat(data.unsigned(2).toInt()) { extent ->
            data.unsigned(indexSize)
            val offset = base + data.unsigned(offsetSize)
            val length = data.unsigned(lengthSize)
            if (isExif != null) {
                val origin = when (method) {
                    0 -> 0L
                    1 -> children.firstOrNull { it.type == "idat" }?.body ?: throw Unreadable()
                    else -> throw Unreadable()
                }
                if (reference != 0L || length == 0L || origin + offset + length > size()) throw Unreadable()
                val head = if (isExif && extent == 0) exifWithDate(taken).takeIf { it.size <= length } else null
                patches += Patch(origin + offset, length, head ?: ByteArray(0), if (isExif) 0 else ' '.code.toByte())
                found += id
            }
        }
    }
    if (found != hidden.keys) throw Unreadable()
    return patches + unknown
}

internal fun exifWithDate(taken: String?): ByteArray {
    val stamp = taken?.takeIf { it.length == 19 }
    val buffer = ByteBuffer.allocate(if (stamp == null) 24 else 74)
    buffer.putInt(6).put("Exif\u0000\u0000".toByteArray()).put("MM".toByteArray()).putShort(42).putInt(8)
    if (stamp == null) return buffer.array()
    buffer.putShort(1).putShort(0x8769.toShort()).putShort(4).putInt(1).putInt(26).putInt(0)
    buffer.putShort(1).putShort(0x9003.toShort()).putShort(2).putInt(20).putInt(44).putInt(0)
    buffer.put(stamp.toByteArray(Charsets.US_ASCII))
    return buffer.array()
}

private fun FileChannel.boxes(from: Long, to: Long): List<Box> {
    val found = mutableListOf<Box>()
    var position = from
    while (position + 8 <= to) {
        val box = boxAt(position, to)
        if (box == null) {
            if (read(position, 4).int == 0) return found
            throw Unreadable()
        }
        found += box
        position = box.end
    }
    return found
}

private fun FileChannel.boxAt(position: Long, limit: Long): Box? {
    if (position + 8 > limit) return null
    val header = read(position, 8)
    val size = header.int.toLong() and 0xFFFFFFFFL
    val type = header.text(4)
    if (type.any { it.code !in 0x20..0xFF }) return null
    val end = when (size) {
        0L -> if (limit == size()) limit else return null
        1L -> if (position + 16 <= limit) position + read(position + 8, 8).long else return null
        else -> position + size
    }
    val body = position + if (size == 1L) 16 else 8
    return if (end in body..limit) Box(type, position, body, end) else null
}

private fun FileChannel.read(position: Long, length: Long): ByteBuffer {
    if (length !in 0..MAX_TABLE_BYTES) throw Unreadable()
    val buffer = ByteBuffer.allocate(length.toInt())
    while (buffer.hasRemaining()) if (read(buffer, position + buffer.position()) < 0) throw Unreadable()
    buffer.flip()
    return buffer
}

private fun ByteBuffer.text(length: Int) = ByteArray(length).also { get(it) }.toString(Charsets.ISO_8859_1)

private fun ByteBuffer.unsigned(bytes: Int): Long {
    var value = 0L
    repeat(bytes) { value = (value shl 8) or (get().toLong() and 0xFF) }
    return value
}
