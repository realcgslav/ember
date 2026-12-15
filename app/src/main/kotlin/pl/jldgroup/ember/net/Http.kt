package pl.jldgroup.ember.net

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * One connection pool, one thread pool and one TLS session cache for the whole process. The
 * variants differ only in timeouts, so a connection opened by one is reused by the others.
 */
object Http {
    private val base = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        // keep TLS sessions hot between edits — a cold handshake costs more than the
        // completion itself on a short rewrite
        .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .build()

    val text: OkHttpClient = base.newBuilder()
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    val upload: OkHttpClient = base.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .build()

    /** HTTP/1.1 only, as WebSockets require; a matching protocol list is what lets the pool share. */
    val realtime: OkHttpClient = base.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .protocols(listOf(Protocol.HTTP_1_1))
        .build()

    private val lastPrewarm = ConcurrentHashMap<String, Long>()

    /**
     * Opens the connection ahead of time, so the first real request pays for the work and not
     * for DNS, TCP and TLS. Focus changes arrive in bursts, hence the throttle.
     */
    fun prewarm(tag: String, client: OkHttpClient, request: () -> Request) {
        val now = System.nanoTime()
        val previous = lastPrewarm[tag]
        if (previous != null && now - previous < PREWARM_INTERVAL_NS) return
        lastPrewarm[tag] = now
        try {
            client.newCall(request()).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {}
                override fun onResponse(call: Call, response: Response) = response.close()
            })
        } catch (_: Exception) { /* best effort only */ }
    }

    private const val PREWARM_INTERVAL_NS = 45_000_000_000L
}

class HttpReply(val code: Int, val body: String) {
    val isSuccessful: Boolean get() = code in 200..299
}

/** Runs the call without blocking a thread; cancelling the coroutine aborts the request. */
suspend fun Call.awaitReply(): HttpReply = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val reply = try {
                response.use { HttpReply(it.code, it.body.string()) }
            } catch (e: Exception) {
                cont.resumeWithException(e)
                return
            }
            cont.resume(reply)
        }
    })
}
