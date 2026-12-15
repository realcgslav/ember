package pl.jldgroup.ember.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.jldgroup.ember.audio.Wav
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PendingQueueTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun recording(dir: File, name: String, dataBytes: Int) =
        File(dir, name).apply { writeBytes(Wav.header(0) + ByteArray(dataBytes)) }

    @Test
    fun `recordings left by a dead process are adopted and their header repaired`() {
        val recordings = tmp.newFolder("recordings")
        recording(recordings, "rec_100.wav", Wav.BYTES_PER_SECOND * 3)
        recording(recordings, "rec_101.wav", Wav.BYTES_PER_SECOND * 2)
        val queue = PendingQueue(File(tmp.root, "pending"))

        queue.adoptOrphans(recordings, "pol", before = 200)

        assertEquals(listOf(3, 2), queue.list().map { it.seconds })
        assertEquals(0, recordings.listFiles()!!.size)
        val wav = File(tmp.root, "pending").listFiles { f -> f.extension == "wav" }!!.minBy { it.name }
        val size = ByteBuffer.wrap(wav.readBytes(), 40, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(Wav.BYTES_PER_SECOND * 3, size)
    }

    @Test
    fun `a recording in progress is left alone and scraps are thrown away`() {
        val recordings = tmp.newFolder("recordings")
        val current = recording(recordings, "rec_500.wav", Wav.BYTES_PER_SECOND * 3)
        val scrap = recording(recordings, "rec_100.wav", 100)
        val queue = PendingQueue(File(tmp.root, "pending"))

        queue.adoptOrphans(recordings, "", before = 200)

        assertTrue(current.exists())
        assertFalse(scrap.exists())
        assertEquals(0, queue.count())
    }
}
