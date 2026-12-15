package pl.jldgroup.ember.net

import pl.jldgroup.ember.R
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

sealed class ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>()
    /**
     * @param audioAtFault the recording itself was refused, so keeping it for later is pointless.
     *   Anything else (a bad key, no credit, no signal) can be fixed, and the audio must survive.
     */
    data class Err(
        val message: UiText,
        val retryable: Boolean,
        val audioAtFault: Boolean = false,
    ) : ApiResult<Nothing>()
}

/**
 * Turns a network failure into something a user can act on. Release builds run through R8,
 * so exception class names are obfuscated and useless in a message — the cause has to be
 * spelled out here instead.
 */
fun describeNetworkError(e: IOException): UiText = when {
    e is UnknownHostException -> uiText(R.string.err_no_dns)
    e is SocketTimeoutException -> uiText(R.string.err_timeout)
    e is SSLException -> uiText(R.string.err_tls, e.message ?: uiText(R.string.err_unknown))
    e.message?.contains("ECONNREFUSED") == true -> uiText(R.string.err_refused)
    e.message?.contains("EPERM") == true || e.message?.contains("EACCES") == true ->
        uiText(R.string.err_blocked)
    else -> e.message?.let { UiText.Raw(it) } ?: uiText(R.string.err_connection_lost)
}

/** An exception message when there is one, so the user sees what actually broke. */
fun Throwable.describe(): UiText = message?.let { UiText.Raw(it) } ?: uiText(R.string.err_unknown)
