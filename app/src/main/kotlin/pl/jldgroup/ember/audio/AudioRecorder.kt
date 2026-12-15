package pl.jldgroup.ember.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import pl.jldgroup.ember.R
import pl.jldgroup.ember.net.UiText
import pl.jldgroup.ember.net.describe
import pl.jldgroup.ember.net.uiText
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Records 16 kHz mono 16-bit PCM. Every block is IMMEDIATELY appended to a WAV file on disk
 * (crash/network safety: audio never lives only in memory). [onChunk] receives ~100 ms pieces
 * for realtime streaming and [onAmplitude] a 0..1 RMS level for the UI every 20 ms.
 *
 * Everything, including opening the microphone, happens on the recorder's own thread, so
 * [start] returns at once. All callbacks arrive on that thread.
 */
class AudioRecorder(
    private val outFile: File,
    private val onChunk: (ByteArray) -> Unit,
    private val onAmplitude: (Float) -> Unit,
    /** The microphone could not be opened or died; whatever was captured is still on disk. */
    private val onError: (UiText) -> Unit,
) {
    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private var thread: Thread? = null

    val isPaused: Boolean get() = paused.get()

    fun start() {
        if (running.getAndSet(true)) return
        thread = Thread({ capture() }, "recorder").also { it.start() }
    }

    fun pause() = paused.set(true)
    fun resume() = paused.set(false)

    /**
     * Stops recording and returns the finished file, or null if nothing was captured. Blocks
     * until the last block is on disk, a few tens of milliseconds at most.
     */
    fun stop(): File? {
        running.set(false)
        try { thread?.join(2000) } catch (_: InterruptedException) {}
        thread = null
        if (Wav.dataBytes(outFile) > 0) return outFile
        outFile.delete()
        return null
    }

    @SuppressLint("MissingPermission")
    private fun capture() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        var record: AudioRecord? = null
        var file: RandomAccessFile? = null
        var problem: UiText? = null
        try {
            val minBuf = AudioRecord.getMinBufferSize(
                Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                // a second of slack, so a busy disk can never make the system drop samples
                maxOf(minBuf * 2, Wav.BYTES_PER_SECOND)
            )
            record = rec
            problem = when {
                rec.state != AudioRecord.STATE_INITIALIZED -> uiText(R.string.err_mic_unavailable)
                else -> {
                    file = RandomAccessFile(outFile, "rw").apply { write(Wav.header(0)) }
                    rec.startRecording()
                    if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) uiText(R.string.err_mic_busy)
                    else pump(rec, file)
                }
            }
        } catch (e: Exception) {
            problem = e.describe()
        } finally {
            try { record?.stop() } catch (_: Exception) {}
            record?.release()
            try { file?.close() } catch (_: Exception) {}
            try { if (outFile.exists()) Wav.finalizeHeader(outFile) } catch (_: Exception) {}
            onAmplitude(0f)
        }
        if (problem != null && running.getAndSet(false)) onError(problem)
    }

    /** Returns a description of the fault that ended the recording, or null after a normal stop. */
    private fun pump(rec: AudioRecord, file: RandomAccessFile): UiText? {
        val block = ByteArray(BLOCK_BYTES)
        val chunk = ByteArray(CHUNK_BYTES)
        var filled = 0
        fun emit() {
            if (filled > 0) onChunk(chunk.copyOf(filled))
            filled = 0
        }
        while (running.get()) {
            val n = rec.read(block, 0, block.size)
            // a negative result (dead object, revoked access) is permanent
            if (n < 0) { emit(); return uiText(R.string.err_mic_stopped, n) }
            if (n == 0) continue
            if (paused.get()) {
                emit()
                onAmplitude(0f)
                continue
            }
            try {
                file.write(block, 0, n)
            } catch (_: Exception) { /* disk full — keep streaming anyway */ }
            onAmplitude(rms(block, n))
            if (filled + n > chunk.size) emit()
            block.copyInto(chunk, filled, 0, n)
            filled += n
            if (filled == chunk.size) emit()
        }
        emit()
        return null
    }

    private fun rms(buf: ByteArray, n: Int): Float {
        var sum = 0.0
        var i = 0
        while (i + 1 < n) {
            val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
            sum += s.toDouble() * s
            i += 2
        }
        val samples = n / 2
        if (samples == 0) return 0f
        val r = sqrt(sum / samples) / 32768.0
        // perceptual-ish curve so quiet speech still moves the blob
        return (sqrt(r) * 1.6).coerceIn(0.0, 1.0).toFloat()
    }

    private companion object {
        const val BLOCK_BYTES = Wav.BYTES_PER_SECOND / 50   // 20 ms
        const val CHUNK_BYTES = Wav.BYTES_PER_SECOND / 10   // 100 ms
    }
}
