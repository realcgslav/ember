package pl.jldgroup.ember.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The one WAV flavour the app uses: 16 kHz, mono, 16-bit PCM. */
object Wav {
    const val SAMPLE_RATE = 16_000
    const val BYTES_PER_SECOND = SAMPLE_RATE * 2
    const val HEADER_BYTES = 44

    fun header(dataBytes: Int): ByteArray =
        ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataBytes); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1) // PCM, mono
            putInt(SAMPLE_RATE); putInt(BYTES_PER_SECOND)
            putShort(2); putShort(16)
            put("data".toByteArray()); putInt(dataBytes)
        }.array()

    fun dataBytes(file: File): Long = (file.length() - HEADER_BYTES).coerceAtLeast(0)

    fun seconds(file: File): Int = (dataBytes(file) / BYTES_PER_SECOND).toInt()

    /**
     * Writes the real sizes into the header. A recording cut short by process death still has
     * the zeroes it was opened with, and a decoder would read it as empty.
     */
    fun finalizeHeader(file: File) {
        RandomAccessFile(file, "rw").use {
            it.seek(0)
            it.write(header(dataBytes(file).toInt()))
        }
    }
}
