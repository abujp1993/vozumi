package com.daisen.voicekeyboard.audio

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WavFileHeaderTest {
    @Test
    fun `writes valid mono 16 bit 16khz header`() {
        val file = kotlin.io.path.createTempFile("voice-keyboard", ".wav").toFile()
        try {
            RandomAccessFile(file, "rw").use { WavFileHeader.write(it, 32_000, 16_000) }
            val header = file.readBytes()
            assertEquals(44, header.size)
            assertArrayEquals("RIFF".toByteArray(), header.copyOfRange(0, 4))
            assertArrayEquals("WAVE".toByteArray(), header.copyOfRange(8, 12))
            assertArrayEquals("data".toByteArray(), header.copyOfRange(36, 40))
            val littleEndian = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(32_036, littleEndian.getInt(4))
            assertEquals(1, littleEndian.getShort(22).toInt())
            assertEquals(16_000, littleEndian.getInt(24))
            assertEquals(32_000, littleEndian.getInt(28))
            assertEquals(16, littleEndian.getShort(34).toInt())
            assertEquals(32_000, littleEndian.getInt(40))
        } finally {
            file.delete()
        }
    }
}
