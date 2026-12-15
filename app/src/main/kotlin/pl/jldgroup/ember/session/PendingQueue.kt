package pl.jldgroup.ember.session

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import pl.jldgroup.ember.audio.Wav
import pl.jldgroup.ember.net.ApiResult
import pl.jldgroup.ember.net.ElevenLabsBatch
import java.io.File

/** One parked recording: either still waiting for network, or already transcribed. */
data class PendingItem(
    val id: String,
    val createdAt: Long,
    /** true once the audio has been transcribed and only the text is left */
    val ready: Boolean,
    /** recording length in seconds, 0 for items that are already text */
    val seconds: Int,
    /** transcript preview for ready items, empty for waiting ones */
    val preview: String,
)

/**
 * Disk-backed safety net. When transcription can't complete (no signal, API down),
 * the WAV lands here with its metadata and survives process death. Recovery re-uploads
 * each WAV; the resulting text is stored as .txt until the user inserts it.
 */
class PendingQueue(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "pending"))

    init {
        dir.mkdirs()
    }

    private val mutex = Mutex()

    fun add(wav: File, languageCode: String) {
        var ts = System.currentTimeMillis()
        // several orphans can be adopted within one millisecond
        while (File(dir, "rec_$ts.wav").exists()) ts++
        val dest = File(dir, "rec_$ts.wav")
        if (!wav.renameTo(dest)) wav.copyTo(dest, overwrite = true).also { wav.delete() }
        File(dir, "rec_$ts.json").writeText(
            JSONObject().put("language", languageCode).put("created", ts).toString()
        )
    }

    /** Parks text that could not be inserted where it was dictated. */
    fun addText(text: String) {
        File(dir, "rec_${System.currentTimeMillis()}.txt").writeText(text)
    }

    /**
     * Takes over recordings a dead process left behind, so a crash costs nothing. Only files
     * named with a timestamp older than [before] qualify; newer ones are still being written.
     */
    fun adoptOrphans(recordings: File, languageCode: String, before: Long) {
        val orphans = recordings.listFiles { f ->
            f.extension == "wav" && createdAt(f.nameWithoutExtension) < before
        } ?: return
        for (wav in orphans.sortedBy { it.name }) {
            if (Wav.dataBytes(wav) < Wav.BYTES_PER_SECOND / 2) {
                wav.delete() // under half a second holds no words
                continue
            }
            runCatching {
                Wav.finalizeHeader(wav)
                add(wav, languageCode)
            }
        }
    }

    /** Items still waiting: unrecovered WAVs + recovered-but-not-inserted texts. */
    fun count(): Int = wavFiles().size + txtFiles().size

    fun readyCount(): Int = txtFiles().size

    /** Everything in the queue, newest last, for the settings screen. */
    fun list(): List<PendingItem> {
        val items = mutableListOf<PendingItem>()
        for (wav in wavFiles()) {
            items += PendingItem(
                id = wav.nameWithoutExtension,
                createdAt = createdAt(wav.nameWithoutExtension),
                ready = false,
                seconds = Wav.seconds(wav),
                preview = "",
            )
        }
        for (txt in txtFiles()) {
            val text = runCatching { txt.readText() }.getOrDefault("")
            items += PendingItem(
                id = txt.nameWithoutExtension,
                createdAt = createdAt(txt.nameWithoutExtension),
                ready = true,
                seconds = 0,
                preview = text.replace('\n', ' ').take(90),
            )
        }
        return items.sortedBy { it.createdAt }
    }

    fun delete(id: String) {
        listOf("wav", "json", "txt").forEach { File(dir, "$id.$it").delete() }
    }

    fun clearAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    /** Try to transcribe every stored WAV. Safe to call repeatedly. */
    suspend fun recover(batch: ElevenLabsBatch) = withContext(Dispatchers.IO) {
        mutex.withLock {
            for (wav in wavFiles()) {
                val meta = File(dir, wav.nameWithoutExtension + ".json")
                val lang = runCatching { JSONObject(meta.readText()).optString("language") }
                    .getOrDefault("")
                when (val r = batch.transcribe(wav, lang)) {
                    is ApiResult.Ok -> {
                        // silence transcribes to nothing, and there is nothing to insert then
                        if (r.value.isNotBlank()) {
                            File(dir, wav.nameWithoutExtension + ".txt").writeText(r.value)
                        }
                        wav.delete(); meta.delete()
                    }
                    is ApiResult.Err -> {
                        if (r.audioAtFault) { wav.delete(); meta.delete() }
                        // a dead network or a rejected key fails every recording the same way
                        else return@withLock
                    }
                }
            }
        }
    }

    /** Pop all recovered texts (oldest first) for insertion into the current field. */
    fun consumeTexts(): List<String> {
        val files = txtFiles().sortedBy { it.name }
        val texts = files.mapNotNull { runCatching { it.readText() }.getOrNull() }
        files.forEach { it.delete() }
        return texts
    }

    private fun createdAt(id: String): Long = id.removePrefix("rec_").toLongOrNull() ?: 0L

    private fun wavFiles() = dir.listFiles { f -> f.extension == "wav" }?.toList() ?: emptyList()
    private fun txtFiles() = dir.listFiles { f -> f.extension == "txt" }?.toList() ?: emptyList()
}
