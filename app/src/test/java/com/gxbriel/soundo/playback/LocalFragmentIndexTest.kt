package com.gxbriel.soundo.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class LocalFragmentIndexTest {
    private fun fixture(secondStart: Long = 1000): ByteArray {
        val buffer = ByteBuffer.allocate(16 + 2 * (44 + 8))
        fun box(size: Int, type: String) { buffer.putInt(size); buffer.put(type.toByteArray()) }
        box(16, "ftyp"); buffer.putLong(0)
        for (start in listOf(0L, secondStart)) {
            box(44, "sidx")
            buffer.putInt(0); buffer.putInt(1); buffer.putInt(1000)
            buffer.putInt(start.toInt()); buffer.putInt(0)
            buffer.putShort(0); buffer.putShort(1)
            buffer.putInt(8); buffer.putInt(1000); buffer.putInt(0)
            box(8, "moof")
        }
        return buffer.array()
    }

    private fun read(bytes: ByteArray): LocalFragmentIndex? {
        val file = File.createTempFile("fragment-index", ".m4a")
        return try {
            file.writeBytes(bytes)
            file.inputStream().channel.use { LocalFragmentIndex.read(it) }
        } finally { file.delete() }
    }

    @Test fun indexesConsecutiveFragments() {
        val index = requireNotNull(read(fixture()))
        assertEquals(2_000_000L, index.durationUs)
        assertEquals(listOf(FragmentPoint(0, 60), FragmentPoint(1_000_000, 112)), index.points)
    }

    @Test fun rejectsDiscontinuityAndTruncation() {
        assertNull(read(fixture(1200)))
        assertNull(read(fixture().copyOf(100)))
    }
}
