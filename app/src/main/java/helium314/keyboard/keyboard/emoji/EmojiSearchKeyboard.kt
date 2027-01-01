// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.content.Context
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.internal.KeyboardBuilder
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.keyboard_parser.EMOJI_HINT_LABEL
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.keyboard.internal.keyboard_parser.getCode
import helium314.keyboard.keyboard.internal.keyboard_parser.getEmojiKeyDimensions
import helium314.keyboard.keyboard.internal.keyboard_parser.getEmojiPopupSpec
import helium314.keyboard.keyboard.internal.keyboard_parser.loadEmojiDefaultVersionsAndPopupSpecs
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.prefs

/** Shows emojis found when searching, in the given number of [rows] or in a single row that is as wide as necessary if it's null */
internal class EmojiSearchKeyboard(context: Context, rows: Int?) {
    val width = currentWidth(context)
    val view = EmojiPageKeyboardView(context, null)
    private val keyboard: DynamicGridKeyboard
    private val params: KeyboardParams
    private val keyWidth: Float
    private val keyHeight: Float

    init {
        val template = KeyboardLayoutSet.Builder(context, null, null).setSubtype(RichInputMethodSubtype.emojiSubtype)
            .setKeyboardGeometry(width, EmojiLayoutParams(context.resources).emojiKeyboardHeight).build()
            .getKeyboard(KeyboardElement.EMOJI_RECENTS)
        keyboard = if (rows == null) DynamicGridKeyboard.ofSingleRow(context.prefs(), template, width)
            else DynamicGridKeyboard.ofRowCount(context.prefs(), template, rows, false, width)
        val builder = KeyboardBuilder(context, KeyboardParams())
        builder.load(keyboard.mId)
        params = builder.mParams
        val (w, h) = getEmojiKeyDimensions(params, context)
        keyWidth = w
        keyHeight = h
        view.setKeyboard(keyboard)
        view.setPadding(0, 10, 0, 10)
        loadEmojiDefaultVersionsAndPopupSpecs(context)
    }

    val firstKey: Key? get() = keyboard.sortedKeys.firstOrNull()

    /** returns whether there are different emojis than before */
    fun setEmojis(emojis: List<String>): Boolean {
        val oldEmojis = keyboard.sortedKeys.map { getEmoji(it) }
        keyboard.removeAllKeys()
        emojis.forEach { emoji ->
            val popupSpec = getEmojiPopupSpec(emoji)
            val keyParams = Key.KeyParams(emoji, emoji.getCode(), if (popupSpec != null) EMOJI_HINT_LABEL else null, popupSpec,
                Key.LABEL_FLAGS_FONT_NORMAL, params)
            keyParams.mAbsoluteWidth = keyWidth
            keyParams.mAbsoluteHeight = keyHeight
            keyboard.addKeyLast(keyParams.createKey())
        }
        view.invalidateAllKeys()
        return keyboard.sortedKeys.map { getEmoji(it) } != oldEmojis
    }

    companion object {
        fun currentWidth(context: Context) = ResourceUtils.getKeyboardWidth(context, Settings.getValues())

        fun getEmoji(key: Key): String? =
            if (key.code == KeyCode.MULTIPLE_CODE_POINTS) key.outputText else Character.toString(key.code)
    }
}
