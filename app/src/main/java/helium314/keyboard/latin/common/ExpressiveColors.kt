// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.common

import android.R.color.*
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.TypedArray
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import helium314.keyboard.keyboard.KeyboardTheme.Companion.STYLE_EXPRESSIVE
import helium314.keyboard.latin.common.ColorType.*

/**
 * Colors for the Expressive style that follow the system palette, which Android creates from the wallpaper.
 * Uses [DefaultColors], except for the action key icon, pressed keys, popups and the suggestion strip.
 */
@RequiresApi(Build.VERSION_CODES.S)
class ExpressiveColors private constructor(
    private val palette: Palette,
    private val base: DefaultColors,
    hasBackgroundImage: Boolean,
    contrastFunctionalKeys: Boolean
) : Colors by base {

    constructor(context: Context, hasKeyBorders: Boolean, backgroundImage: Drawable? = null, contrastFunctionalKeys: Boolean = false)
            : this(Palette.read(context), hasKeyBorders, backgroundImage, contrastFunctionalKeys && hasKeyBorders)

    private constructor(palette: Palette, hasKeyBorders: Boolean, backgroundImage: Drawable?, contrastFunctionalKeys: Boolean) : this(
        palette,
        DefaultColors(
            themeStyle = STYLE_EXPRESSIVE,
            hasKeyBorders = hasKeyBorders,
            accent = palette.accent,
            background = palette.background,
            keyBackground = palette.key,
            functionalKey = palette.functionalKey,
            spaceBar = palette.key,
            keyText = palette.text,
            keyHintText = palette.hint,
            spaceBarText = palette.hint,
            keyboardBackground = backgroundImage
        ),
        backgroundImage != null,
        contrastFunctionalKeys
    )

    override val functionalKeyForeground = if (contrastFunctionalKeys) palette.contrastForeground else null
    private val functionalKeyBackground = if (contrastFunctionalKeys) palette.contrastKey else palette.functionalKey

    private val stateLists = mapOf(
        KEY_BACKGROUND to pressedStateList(palette.pressedKey, if (base.hasKeyBorders) palette.key else Color.TRANSPARENT),
        FUNCTIONAL_KEY_BACKGROUND to
                pressedStateList(
                    if (contrastFunctionalKeys) palette.pressedContrastKey else palette.pressedKey,
                    if (base.hasKeyBorders) functionalKeyBackground else Color.TRANSPARENT
                ),
        SPACE_BAR_BACKGROUND to pressedStateList(palette.pressedKey, palette.key),
        POPUP_KEYS_BACKGROUND to pressedStateList(palette.pressedPopupKey, palette.functionalKey),
        KEY_PREVIEW_BACKGROUND to pressedStateList(palette.functionalKey, palette.functionalKey),
        STRIP_BACKGROUND to
                pressedStateList(palette.functionalKey, if (hasBackgroundImage) Color.TRANSPARENT else palette.background),
    )

    override fun haveColorsChanged(context: Context) = palette != Palette.read(context)

    override fun get(color: ColorType) = when (color) {
        ACTION_KEY_ICON -> palette.onAccent
        POPUP_KEYS_BACKGROUND, KEY_PREVIEW_BACKGROUND -> palette.functionalKey
        FUNCTIONAL_KEY_TEXT -> functionalKeyForeground ?: base.get(color)
        FUNCTIONAL_KEY_BACKGROUND -> functionalKeyBackground
        else -> base.get(color)
    }

    override fun setColor(drawable: Drawable, color: ColorType) {
        val stateList = stateLists[color]
        if (color == ACTION_KEY_ICON) {
            drawable.setColorFilter(palette.onAccent, PorterDuff.Mode.SRC_IN)
        } else if (stateList != null) {
            DrawableCompat.setTintMode(drawable, PorterDuff.Mode.MULTIPLY)
            DrawableCompat.setTintList(drawable, stateList)
        } else {
            base.setColor(drawable, color)
        }
    }

    override fun setColor(view: ImageView, color: ColorType) {
        if (color == ACTION_KEY_ICON) view.setColorFilter(palette.onAccent, PorterDuff.Mode.SRC_IN)
        else base.setColor(view, color)
    }

    override fun setBackground(view: View, color: ColorType) {
        if (color !in stateLists) return base.setBackground(view, color)
        if (view.background == null)
            view.setBackgroundColor(Color.WHITE) // the tint needs something to work on
        setColor(view.background, color)
    }

    // the default implementation has to use setColor of this class instead of the one in base
    override fun selectAndColorDrawable(attr: TypedArray, color: ColorType): Drawable =
        base.selectAndColorDrawable(attr, color).also { setColor(it, color) }

    private data class Palette(
        val accent: Int,
        val onAccent: Int,
        val background: Int,
        val key: Int,
        val functionalKey: Int,
        val pressedKey: Int,
        val pressedPopupKey: Int,
        val text: Int,
        val hint: Int,
        val contrastKey: Int,
        val pressedContrastKey: Int,
        val contrastForeground: Int
    ) {
        companion object {
            fun read(context: Context): Palette {
                fun color(id: Int) = ContextCompat.getColor(context, id)
                val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                return if (night == Configuration.UI_MODE_NIGHT_YES) Palette(
                    accent = color(system_accent1_200),
                    onAccent = color(system_accent1_800),
                    background = color(system_neutral2_900),
                    key = color(system_neutral2_800),
                    functionalKey = color(system_accent2_700),
                    pressedKey = color(system_accent2_600),
                    pressedPopupKey = color(system_accent2_500),
                    text = color(system_neutral1_50),
                    hint = color(system_neutral2_300),
                    // darker than the action key, large bright areas would be unpleasant in the dark
                    contrastKey = color(system_accent1_700),
                    pressedContrastKey = color(system_accent1_600),
                    contrastForeground = color(system_accent1_50)
                ) else Palette(
                    accent = color(system_accent1_600),
                    onAccent = color(system_accent1_0),
                    // in between the available tones, so both white keys and functional keys stand out
                    background = ColorUtils.blendARGB(color(system_neutral2_50), color(system_neutral2_100), 0.5f),
                    key = color(system_neutral1_0),
                    functionalKey = ColorUtils.blendARGB(color(system_accent2_100), color(system_accent2_200), 0.4f),
                    pressedKey = ColorUtils.blendARGB(color(system_accent2_200), color(system_accent2_300), 0.3f),
                    pressedPopupKey = color(system_accent2_300),
                    text = color(system_neutral1_900),
                    hint = color(system_neutral2_600),
                    contrastKey = color(system_accent1_600),
                    pressedContrastKey = color(system_accent1_700),
                    contrastForeground = color(system_accent1_0)
                )
            }
        }
    }

    private companion object {
        fun pressedStateList(pressed: Int, normal: Int) =
            ColorStateList(arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()), intArrayOf(pressed, normal))
    }
}
