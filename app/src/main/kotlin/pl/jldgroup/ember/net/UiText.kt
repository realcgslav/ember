package pl.jldgroup.ember.net

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Text meant for the user, resolved only when it is shown. Network and audio code runs without
 * a Context (and in plain JVM tests), so it names a string resource instead of formatting one.
 */
sealed interface UiText {
    /** Arguments may themselves be [UiText]; they are resolved first. */
    data class Res(@param:StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** Text that arrives already written: an exception message, a detail from the server. */
    data class Raw(val text: String) : UiText

    fun resolve(context: Context): String = when (this) {
        is Raw -> text
        is Res -> context.getString(id, *args.map { if (it is UiText) it.resolve(context) else it }.toTypedArray())
    }
}

fun uiText(@StringRes id: Int, vararg args: Any): UiText = UiText.Res(id, args.toList())

@Composable
fun UiText.asString(): String = resolve(LocalContext.current)
