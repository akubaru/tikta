// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlin.math.max
import kotlin.math.min

/** Corner radius of keys, relative to their height. */
class KeyCorners(val normal: Float, val functional: Float, val accented: Float, val spaceBar: Float = functional) {
    companion object {
        /** roughly the same as in the keyboard, see themes-expressive.xml */
        fun of(style: String, shape: String) = when {
            style == KeyboardTheme.STYLE_ROUNDED -> KeyCorners(0.22f, 0.5f, 0.5f, 0.15f)
            style != KeyboardTheme.STYLE_EXPRESSIVE -> KeyCorners(0.08f, 0.08f, 0.08f)
            shape == KeyboardTheme.KEY_SHAPE_SOFT -> KeyCorners(0.18f, 0.18f, 0.18f)
            shape == KeyboardTheme.KEY_SHAPE_SQUARE -> KeyCorners(0.05f, 0.05f, 0.05f)
            shape == KeyboardTheme.KEY_SHAPE_MIXED -> KeyCorners(0.13f, 0.13f, 0.5f)
            else -> KeyCorners(0.32f, 0.5f, 0.5f)
        }
    }
}

/** Color as it appears in the keyboard. The keys in holo style are translucent or gray, so they change the color. */
fun previewColor(colors: Colors, type: ColorType): Color {
    val color = Color(colors.get(type))
    if (colors.themeStyle != KeyboardTheme.STYLE_HOLO) return color
    return when (type) {
        ColorType.KEY_BACKGROUND, ColorType.SPACE_BAR_BACKGROUND -> color.copy(alpha = color.alpha * 0.35f)
        ColorType.FUNCTIONAL_KEY_BACKGROUND, ColorType.ACTION_KEY_BACKGROUND -> lerp(color, Color.Black, 0.5f).copy(alpha = color.alpha)
        ColorType.ACTION_KEY_ICON -> Color(colors.get(ColorType.KEY_TEXT))
        else -> color
    }
}

fun previewBackground(colors: Colors): Brush {
    val color = previewColor(colors, ColorType.MAIN_BACKGROUND)
    val isHolo = colors.themeStyle == KeyboardTheme.STYLE_HOLO
    return Brush.verticalGradient(listOf(color, if (isHolo) lerp(color, Color.Black, 0.25f) else color))
}

/** A simple picture of a keyboard with the given [colors]. Labels should only be used if it's large enough. */
@Composable
fun ThemePreview(
    colors: Colors,
    corners: KeyCorners,
    modifier: Modifier = Modifier,
    showLabels: Boolean = false,
    backgroundImage: Drawable? = null,
    icons: PreviewIcons = PreviewIcons(LocalContext.current),
) {
    val measurer = rememberTextMeasurer()
    val tools = painterResource(R.drawable.ic_settings_toolbar)
    fun color(type: ColorType) = previewColor(colors, type)
    Canvas(modifier) {
        drawRect(previewBackground(colors))
        if (backgroundImage != null) drawBackgroundImage(backgroundImage)

        val padding = size.width * if (showLabels) 0.018f else 0.05f
        val strip = size.height * if (showLabels) 0.15f else 0.17f
        val rowHeight = (size.height - strip - padding) / 4
        val unit = (size.width - 2 * padding) / 10
        val gapX = unit * 0.13f
        val gapY = rowHeight * 0.15f
        val keyHeight = rowHeight - gapY

        fun label(text: String, color: Color, center: Offset, scale: Float) {
            val layout = measurer.measure(text, TextStyle(color = color, fontSize = (keyHeight * scale).toSp()))
            drawText(layout, topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f))
        }

        /** [x] and [width] are in key widths */
        fun key(row: Int, x: Float, width: Float, type: ColorType?, corner: Float, text: String? = null, icon: Drawable? = null,
                foreground: ColorType = ColorType.KEY_TEXT) {
            val topLeft = Offset(padding + x * unit + gapX / 2, strip + row * rowHeight + gapY / 2)
            val keySize = Size(width * unit - gapX, keyHeight)
            if (type != null)
                drawRoundRect(color(type), topLeft, keySize, CornerRadius(min(corner * keyHeight, keySize.minDimension / 2)))
            val center = topLeft + Offset(keySize.width / 2, keySize.height / 2)
            if (!showLabels && type == null) // the key would be invisible
                drawCircle(color(foreground).copy(alpha = 0.6f), keyHeight * 0.13f, center)
            if (showLabels && text != null) label(text, color(foreground), center, if (text.length > 1) 0.3f else 0.42f)
            if (icon != null && (showLabels || type == ColorType.ACTION_KEY_BACKGROUND))
                icon(icon, color(foreground), center, keyHeight * 0.46f)
        }

        // toolbar or suggestions
        if (showLabels) {
            val y = strip / 2 + gapY / 4
            icon(tools, color(ColorType.TOOL_BAR_KEY), Offset(padding + unit / 2, y), keyHeight * 0.42f)
            listOf("halo", "Tikta", "hello").forEachIndexed { i, word ->
                label(word, color(if (i == 1) ColorType.SUGGESTION_AUTO_CORRECT else ColorType.SUGGESTED_WORD),
                    Offset(size.width * (0.26f + 0.27f * i), y), 0.32f)
            }
        } else {
            val height = strip * 0.16f
            for (i in 0..2)
                drawRoundRect(color(ColorType.KEY_TEXT).copy(alpha = if (i == 1) 0.75f else 0.4f),
                    Offset(size.width * (0.14f + 0.27f * i), strip * 0.5f), Size(size.width * 0.18f, height), CornerRadius(height / 2))
        }

        val keyType = if (colors.hasKeyBorders) ColorType.KEY_BACKGROUND else null
        val functionalType = if (colors.hasKeyBorders) ColorType.FUNCTIONAL_KEY_BACKGROUND else null
        fun letter(c: Char) = (if (icons.isShifted) c.uppercaseChar() else c).toString()
        "qwertyuiop".forEachIndexed { i, c -> key(0, i.toFloat(), 1f, keyType, corners.normal, letter(c)) }
        "asdfghjkl".forEachIndexed { i, c -> key(1, i + 0.5f, 1f, keyType, corners.normal, letter(c)) }
        key(2, 0f, 1.5f, functionalType, corners.functional, icon = icons.shift,
            // the accent color, no matter whether the keyboard already knows about the changed setting
            foreground = if (icons.isShifted) ColorType.ACTION_KEY_BACKGROUND else ColorType.FUNCTIONAL_KEY_TEXT)
        "zxcvbnm".forEachIndexed { i, c -> key(2, i + 1.5f, 1f, keyType, corners.normal, letter(c)) }
        key(2, 8.5f, 1.5f, functionalType, corners.functional, icon = icons.delete, foreground = ColorType.FUNCTIONAL_KEY_TEXT)
        key(3, 0f, 1.5f, functionalType, corners.functional, "?123", foreground = ColorType.FUNCTIONAL_KEY_TEXT)
        key(3, 1.5f, 1f, functionalType, corners.functional, ",", foreground = ColorType.FUNCTIONAL_KEY_TEXT)
        key(3, 2.5f, 5f, ColorType.SPACE_BAR_BACKGROUND, corners.spaceBar)
        key(3, 7.5f, 1f, functionalType, corners.functional, ".", foreground = ColorType.FUNCTIONAL_KEY_TEXT)
        key(3, 8.5f, 1.5f, ColorType.ACTION_KEY_BACKGROUND, corners.accented, icon = icons.enter, foreground = ColorType.ACTION_KEY_ICON)
    }
}

/** Icons as selected by the user. Letters are shown in upper case if the shift icon has a different color then. */
class PreviewIcons(context: Context) {
    val isShifted = context.prefs().getBoolean(Settings.PREF_ACCENT_SHIFTED_ICON, Defaults.PREF_ACCENT_SHIFTED_ICON)
    val shift: Drawable?
    val delete: Drawable?
    val enter: Drawable?

    init {
        val icons = KeyboardIconsSet.instance
        icons.loadIcons(context)
        shift = icons.getNewDrawable(if (isShifted) KeyboardIconsSet.NAME_SHIFT_KEY_SHIFTED else KeyboardIconsSet.NAME_SHIFT_KEY, context)
        delete = icons.getNewDrawable(KeyboardIconsSet.NAME_DELETE_KEY, context)
        enter = icons.getNewDrawable(KeyboardIconsSet.NAME_ENTER_KEY, context)
    }
}

private fun DrawScope.icon(drawable: Drawable, color: Color, center: Offset, iconSize: Float) = drawIntoCanvas {
    val left = (center.x - iconSize / 2).toInt()
    val top = (center.y - iconSize / 2).toInt()
    drawable.setBounds(left, top, left + iconSize.toInt(), top + iconSize.toInt())
    drawable.setTint(color.toArgb())
    drawable.draw(it.nativeCanvas)
}

private fun DrawScope.icon(painter: Painter, color: Color, center: Offset, iconSize: Float) =
    translate(center.x - iconSize / 2, center.y - iconSize / 2) {
        with(painter) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(color)) }
    }

/** fills the whole area and cuts off what doesn't fit, like in the keyboard */
private fun DrawScope.drawBackgroundImage(image: Drawable) = drawIntoCanvas { canvas ->
    val width = image.intrinsicWidth
    val height = image.intrinsicHeight
    if (width <= 0 || height <= 0) return@drawIntoCanvas
    val scale = max(size.width / width, size.height / height)
    val left = (size.width - width * scale) / 2
    val top = (size.height - height * scale) / 2
    val copy = image.constantState?.newDrawable() ?: return@drawIntoCanvas // the original is used by the keyboard
    copy.setBounds(left.toInt(), top.toInt(), (left + width * scale).toInt(), (top + height * scale).toInt())
    canvas.save()
    canvas.clipRect(0f, 0f, size.width, size.height)
    copy.draw(canvas.nativeCanvas)
    canvas.restore()
}
