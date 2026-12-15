package pl.jldgroup.ember.net

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ElevenLabsRealtimeTest {

    private val server = MockWebServer()
    private val received = LinkedBlockingQueue<JSONObject>()
    private val events = LinkedBlockingQueue<String>()
    @Volatile private var serverSocket: WebSocket? = null
    private val opened = LinkedBlockingQueue<Unit>()

    @Before fun start() {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                serverSocket = webSocket
                opened.add(Unit)
            }
            override fun onMessage(webSocket: WebSocket, text: String) { received.add(JSONObject(text)) }
        }))
        server.start()
    }

    @After fun stop() {
        serverSocket?.close(1000, null)
        server.shutdown()
    }

    private val listener = object : ElevenLabsRealtime.Listener {
        override fun onPartial(text: String) { events.add("partial:$text") }
        override fun onCommitted(text: String) { events.add("committed:$text") }
        override fun onNothingToCommit() { events.add("nothing") }
        override fun onFailure(reason: UiText) {
            events.add("failure:" + ((reason as? UiText.Raw)?.text ?: reason.toString()))
        }
        override fun onClosedCleanly() { events.add("closed") }
    }

    private fun client(key: String = "k") =
        ElevenLabsRealtime(key, "pol", listener, baseUrl = server.url("/").toString().replace("http", "ws").trimEnd('/'))

    private fun nextFirstByte(): Int = received.poll(3, TimeUnit.SECONDS)!!
        .let { Base64.getDecoder().decode(it.getString("audio_base_64"))[0].toInt() }

    @Test
    fun `audio spoken before the session exists is delivered first and in order`() {
        val rt = client()
        assertTrue(rt.sendAudio(byteArrayOf(1, 0)))   // not even connecting yet
        rt.connect()
        opened.poll(3, TimeUnit.SECONDS)
        assertTrue(rt.sendAudio(byteArrayOf(2, 0)))   // connected, but no session
        assertNull(received.poll(300, TimeUnit.MILLISECONDS))
        serverSocket!!.send("""{"message_type":"session_started"}""")
        assertEquals(1, nextFirstByte())
        assertEquals(2, nextFirstByte())
        rt.sendAudio(byteArrayOf(3, 0))
        assertEquals(3, nextFirstByte())
        rt.cancel()
    }

    @Test
    fun `a flush that comes before the session still arrives last`() {
        val rt = client()
        rt.connect()
        rt.sendAudio(byteArrayOf(1, 0))
        rt.flush()
        opened.poll(3, TimeUnit.SECONDS)
        serverSocket!!.send("""{"message_type":"session_started"}""")
        assertFalse(received.poll(3, TimeUnit.SECONDS)!!.getBoolean("commit"))
        assertTrue(received.poll(3, TimeUnit.SECONDS)!!.getBoolean("commit"))
        rt.cancel()
    }

    @Test
    fun `server messages reach the listener, blank commits included`() {
        val rt = client()
        rt.connect()
        opened.poll(3, TimeUnit.SECONDS)
        with(serverSocket!!) {
            send("""{"message_type":"partial_transcript","text":"dzień"}""")
            send("""{"message_type":"committed_transcript","text":"Dzień dobry."}""")
            send("""{"message_type":"committed_transcript","text":""}""")
            send("""{"message_type":"insufficient_audio_activity"}""")
            send("""{"message_type":"quota_exceeded","error":"brak"}""")
        }
        val expected = listOf("partial:dzień", "committed:Dzień dobry.", "committed:", "nothing", "failure:quota_exceeded: brak")
        assertEquals(expected, expected.map { events.poll(3, TimeUnit.SECONDS) })
        assertFalse(rt.sendAudio(byteArrayOf(1, 0)))
        rt.cancel()
    }

    @Test
    fun `a dropped socket is reported once`() {
        val rt = client()
        rt.connect()
        opened.poll(3, TimeUnit.SECONDS)
        serverSocket!!.close(1011, "boom")
        assertTrue(events.poll(3, TimeUnit.SECONDS)!!.startsWith("failure"))
        assertNull(events.poll(300, TimeUnit.MILLISECONDS))
        rt.cancel()
    }

    @Test
    fun `a malformed key never shows up in the message`() {
        client("tajnyżółw").connect()
        assertFalse(events.poll(3, TimeUnit.SECONDS)!!.contains("tajny"))
    }
}
