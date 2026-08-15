package com.daisen.voicekeyboard.audio

import java.io.RandomAccessFile

internal object WavFileHeader {
    const val SIZE_BYTES = 44

    fun write(
        output: RandomAccessFile,
        pcmByteCount: Long,
        sampleRateHz: Int,
        channelCount: Int = 1,
        bitsPerSample: Int = 16,
    ) {
        require(pcmByteCount in 0..UInt.MAX_VALUE.toLong())
        val byteRate = sampleRateHz * channelCount * bitsPerSample / 8
        output.seek(0L)
        output.writeAscii("RIFF")
        output.writeLittleEndianInt((pcmByteCount + SIZE_BYTES - 8).toInt())
        output.writeAscii("WAVE")
        output.writeAscii("fmt ")
        output.writeLittleEndianInt(16)
        output.writeLittleEndianShort(1)
        output.writeLittleEndianShort(channelCount)
        output.writeLittleEndianInt(sampleRateHz)
        output.writeLittleEndianInt(byteRate)
        output.writeLittleEndianShort(channelCount * bitsPerSample / 8)
        output.writeLittleEndianShort(bitsPerSample)
        output.writeAscii("data")
        output.writeLittleEndianInt(pcmByteCount.toInt())
    }

    private fun RandomAccessFile.writeAscii(value: String) = write(value.toByteArray(Charsets.US_ASCII))

    private fun RandomAccessFile.writeLittleEndianInt(value: Int) {
        write(value and 0xff)
        write(value ushr 8 and 0xff)
        write(value ushr 16 and 0xff)
        write(value ushr 24 and 0xff)
    }

    private fun RandomAccessFile.writeLittleEndianShort(value: Int) {
        write(value and 0xff)
        write(value ushr 8 and 0xff)
    }
}
