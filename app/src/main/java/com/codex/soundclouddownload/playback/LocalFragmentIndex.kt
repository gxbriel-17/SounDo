package com.gxbriel.soundo.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel

internal data class FragmentPoint(val timeUs: Long, val position: Long)

internal data class LocalFragmentIndex(val points: List<FragmentPoint>, val durationUs: Long) {
    companion object {
        /** Reads only top-level box headers and single-reference segment indexes. */
        fun read(channel: SeekableByteChannel): LocalFragmentIndex? = runCatching {
            val length = channel.size()
            fun bytesAt(position: Long, count: Int): ByteBuffer {
                require(position >= 0 && count.toLong() <= length - position)
                val buffer = ByteBuffer.allocate(count).order(ByteOrder.BIG_ENDIAN)
                channel.position(position)
                while (buffer.hasRemaining()) require(channel.read(buffer) > 0)
                buffer.flip()
                return buffer
            }
            fun ByteBuffer.uint() = int.toLong() and 0xffffffffL
            fun ByteBuffer.type(): String = ByteArray(4).also { get(it) }.toString(Charsets.US_ASCII)
            if (length < 16 || bytesAt(0, 8).run { int; type() } != "ftyp") return null
            val points = mutableListOf<FragmentPoint>()
            var position = 0L
            var endTime = 0L
            var timescale = 0L
            var referenceId: Long? = null
            val moofPositions = mutableListOf<Long>()
            var boxes = 0
            while (position < length) {
                require(++boxes <= 100_000)
                val header = bytesAt(position, 8)
                var size = header.uint()
                val type = header.type()
                var headerSize = 8
                if (size == 1L) {
                    size = bytesAt(position + 8, 8).long
                    headerSize = 16
                } else if (size == 0L) size = length - position
                require(size >= headerSize && size <= length - position)
                if (type == "moof") moofPositions += position
                if (type == "sidx") {
                    require(size >= headerSize + 24)
                    val version = bytesAt(position + headerSize, 4).int ushr 24
                    require(version == 0 || version == 1)
                    val payloadSize = if (version == 0) 36 else 44
                    require(size >= headerSize + payloadSize)
                    val data = bytesAt(position + headerSize + 4, payloadSize - 4)
                    val id = data.uint()
                    require(referenceId == null || referenceId == id)
                    referenceId = id
                    val scale = data.uint()
                    require(scale > 0 && (timescale == 0L || timescale == scale))
                    timescale = scale
                    val start = if (version == 0) data.uint() else data.long
                    val offset = if (version == 0) data.uint() else data.long
                    data.short
                    require((data.short.toInt() and 0xffff) == 1)
                    val reference = data.uint()
                    val duration = data.uint()
                    data.uint() // SAP
                    require(reference and 0x80000000L == 0L && duration > 0 && offset >= 0)
                    require(start >= 0 && (points.isEmpty() && start == 0L || start == endTime))
                    val target = position + size + offset
                    val referenceSize = reference and 0x7fffffffL
                    require(target >= position + size && target <= length && referenceSize <= length - target)
                    require(points.isEmpty() || target > points.last().position)
                    require(referenceSize >= 8 && bytesAt(target, 8).run { int; type() } == "moof")
                    require(start <= Long.MAX_VALUE / 1_000_000 && duration <= Long.MAX_VALUE - start)
                    points += FragmentPoint(start * 1_000_000 / scale, target)
                    endTime = start + duration
                }
                position += size
            }
            require(points.size >= 2 && points.map { it.position } == moofPositions && endTime <= Long.MAX_VALUE / 1_000_000)
            LocalFragmentIndex(points, endTime * 1_000_000 / timescale)
        }.getOrNull()
    }
}
