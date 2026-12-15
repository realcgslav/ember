package pl.jldgroup.ember.settings

import androidx.annotation.StringRes
import pl.jldgroup.ember.R

/** Buttons that can appear on the keyboard toolbar, in fixed left-to-right order. */
enum class ToolbarItem(val id: String, @param:StringRes val label: Int) {
    MAGIC("magic", R.string.tool_magic),
    TRANSLATE("translate", R.string.tool_translate),
    AUTO_TRANSLATE("auto_translate", R.string.auto_translate),
    COMMAND("command", R.string.command_mode),
    BACKSPACE("backspace", R.string.tool_backspace),
    CLEAR("clear", R.string.tool_clear),
    SETTINGS("settings", R.string.tool_settings);

    companion object {
        fun fromId(id: String): ToolbarItem? = entries.firstOrNull { it.id == id }
        val allIds: Set<String> get() = entries.map { it.id }.toSet()
    }
}

enum class ToolbarAlignment(val id: String, @param:StringRes val label: Int) {
    START("start", R.string.align_start),
    CENTER("center", R.string.align_center),
    END("end", R.string.align_end),
    JUSTIFY("justify", R.string.align_justify);

    companion object {
        fun fromId(id: String): ToolbarAlignment =
            entries.firstOrNull { it.id == id } ?: JUSTIFY
    }
}

enum class ThemeMode(val id: String, @param:StringRes val label: Int) {
    SYSTEM("system", R.string.theme_system),
    LIGHT("light", R.string.theme_light),
    DARK("dark", R.string.theme_dark);

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}
