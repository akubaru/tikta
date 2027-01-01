// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import helium314.keyboard.latin.common.Constants.Separators

/** Tools in the popups of comma and enter key. They are stored as names of [ToolbarKey], or [LANGUAGE_SWITCH]. */
object PopupTools {
    /** more wouldn't fit into one row, as enter may also need keys for previous and next */
    const val MAX_TOOLS = 6
    const val LANGUAGE_SWITCH = "LANGUAGE_SWITCH"

    val defaultComma = listOf("CLIPBOARD", "EMOJI", LANGUAGE_SWITCH, "ONE_HANDED", "FLOATING", "SETTINGS").toPref()
    val defaultEnter = listOf("EMOJI", "CLIPBOARD").toPref()

    /** all tools that can be selected, close history only makes sense in the clipboard toolbar */
    val available: List<String> = ToolbarKey.entries
        .filterNot { it == ToolbarKey.CLOSE_HISTORY || it == ToolbarKey.BACKGROUND_GATHERING }
        .map { it.name } + LANGUAGE_SWITCH

    /** names that are unknown, maybe from a newer version, are ignored */
    fun parse(pref: String): List<String> =
        pref.split(Separators.ENTRY).filter { it in available }.distinct().take(MAX_TOOLS)

    fun List<String>.toPref() = joinToString(Separators.ENTRY)

    fun getIconName(tool: String) = if (tool == LANGUAGE_SWITCH) "language_switch_key" else tool.lowercase()

    /** these give access to user data or settings */
    fun isAllowedWhenLocked(tool: String) = when (tool) {
        "CLIPBOARD", "CLEAR_CLIPBOARD", "PASTE", "SETTINGS", "FLOATING" -> false
        else -> true
    }

    /** popup key for the [tool], as understood by the layout parser */
    fun getPopupKey(tool: String, forActionKey: Boolean): String = when (tool) {
        "CLIPBOARD" -> if (forActionKey) "!icon/clipboard_action_key|!code/key_clipboard" else "!icon/clipboard_normal_key|!code/key_clipboard"
        "EMOJI" -> if (forActionKey) "!icon/emoji_action_key|!code/key_emoji" else "!icon/emoji_normal_key|!code/key_emoji"
        LANGUAGE_SWITCH -> "!icon/language_switch_key|!code/key_language_switch"
        "ONE_HANDED" -> "!icon/start_onehanded_mode_key|!code/key_toggle_onehanded"
        "SETTINGS" -> "!icon/settings_key|!code/key_settings"
        else -> tool.lowercase()
    }
}
