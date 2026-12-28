package app.replayer.player

import app.replayer.player.data.isCutShort
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

class DamageTest {
    private fun cutShort(vararg parts: ByteArray): Boolean {
        val file = File.createTempFile("video", null)
        try {
            file.writeBytes(parts.fold(ByteArray(0), ByteArray::plus))
            return RandomAccessFile(file, "r").use { isCutShort(it.channel) }
        } finally {
            file.delete()
        }
    }

    /** An MP4 box that says it is [size] bytes long but holds [body] bytes after its header. */
    private fun box(type: String, body: Int, size: Int = body + 8) =
        ByteBuffer.allocate(8 + body).putInt(size).put(type.toByteArray()).array()

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private val ebmlHeader = bytes(0x1A, 0x45, 0xDF, 0xA3, 0x84, 1, 2, 3, 4)
    private val segment = bytes(0x18, 0x53, 0x80, 0x67)

    @Test fun wholeMp4() {
        assertFalse(cutShort(box("ftyp", 16), box("moov", 40), box("mdat", 100)))
        assertFalse(cutShort(box("ftyp", 16), box("mdat", 100), box("moov", 40)))
    }

    @Test fun mp4MissingItsEnd() {
        assertTrue(cutShort(box("ftyp", 16), box("moov", 40), box("mdat", 60, size = 108)))
        assertTrue(cutShort(box("ftyp", 16), box("mdat", 60, size = 108)))
        assertTrue(cutShort(box("ftyp", 16), box("mdat", 100), box("moov", 10, size = 48)))
    }

    @Test fun mp4WithoutAnIndex() {
        assertTrue(cutShort(box("ftyp", 16), box("mdat", 100)))
        // Space reserved by a download app, not filled yet.
        assertTrue(cutShort(box("ftyp", 16), box("mdat", 100), ByteArray(200)))
    }

    @Test fun mp4LargeAndOpenEndedBoxes() {
        fun large(body: Int, size: Long) =
            ByteBuffer.allocate(16 + body).putInt(1).put("mdat".toByteArray()).putLong(size).array()
        assertFalse(cutShort(box("ftyp", 16), box("moov", 40), large(50, 66)))
        assertTrue(cutShort(box("ftyp", 16), box("moov", 40), large(50, 6_000_000_000)))
        assertFalse(cutShort(box("ftyp", 16), box("moov", 40), box("mdat", 100, size = 0)))
    }

    @Test fun strayBytesAfterAWholeMp4() {
        assertFalse(cutShort(box("ftyp", 16), box("moov", 40), box("mdat", 100), ByteArray(30)))
        assertFalse(cutShort(box("ftyp", 16), box("moov", 40), box("mdat", 100), box("junk", 4, size = 9999)))
        assertFalse(cutShort(box("ftyp", 16), box("moov", 40), box("mdat", 100), ByteArray(3)))
    }

    @Test fun matroska() {
        assertFalse(cutShort(ebmlHeader, segment, bytes(0x40, 50), ByteArray(50)))
        assertTrue(cutShort(ebmlHeader, segment, bytes(0x40, 50), ByteArray(49)))
        // Recorders that stream to disk leave the length unknown.
        assertFalse(cutShort(ebmlHeader, segment, bytes(0x01, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF), ByteArray(9)))
        assertTrue(cutShort(ebmlHeader))
    }

    @Test fun emptyAndUnknownFiles() {
        assertTrue(cutShort())
        assertFalse(cutShort("RIFF....AVI LIST".toByteArray()))
        assertFalse(cutShort(ByteArray(64)))
    }
}
