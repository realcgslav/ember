package pl.jldgroup.ember.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Whether any physical network is up. A VPN stays "connected" with nothing underneath, and
 * requests through it then hang instead of failing, so VPNs do not count.
 */
class Connectivity(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val networks = HashSet<Network>()
    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = update { networks.add(network) }
        override fun onLost(network: Network) = update { networks.remove(network) }
    }

    private fun update(change: () -> Unit) = synchronized(networks) {
        change()
        _online.value = networks.isNotEmpty()
    }

    fun start() {
        // asked once up front, as no callback ever comes while there is no network at all
        _online.value = manager.activeNetwork != null
        manager.registerNetworkCallback(
            NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build(),
            callback
        )
    }

    fun stop() {
        runCatching { manager.unregisterNetworkCallback(callback) }
    }

    /** Runs [block], giving up with null as soon as the network is gone for good. */
    suspend fun <T : Any> whileOnline(block: suspend () -> T): T? = coroutineScope {
        val work = async { block() }
        val guard = launch {
            while (true) {
                online.first { !it }
                // switching between Wi-Fi and mobile data leaves a short gap
                delay(GAP_MS)
                if (!online.value) {
                    work.cancel()
                    break
                }
            }
        }
        try {
            work.await()
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // the caller itself was cancelled
            null
        } finally {
            guard.cancel()
        }
    }

    private companion object {
        const val GAP_MS = 1_500L
    }
}
