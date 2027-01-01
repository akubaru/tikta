// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import helium314.keyboard.keyboard.ExpressivePopup
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.Spring
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.prefs
import kotlin.math.abs
import kotlin.math.min

/**
 *  Shows the selected emoji category with a highlight in accent color, which flows to the new category when it changes.
 *  The highlight is part of the background of [strip], so it's below the icons.
 */
internal class ExpressiveEmojiTabs private constructor(private val strip: LinearLayout) {
    private val colors = Settings.getValues().mColors
    private val accent = colors.get(ColorType.EMOJI_CATEGORY_SELECTED) or OPAQUE
    private val selectedColor = ExpressivePopup.contrastingColor(accent)
    private val normalColor = colors.get(ColorType.EMOJI_CATEGORY) or OPAQUE
    private val maxHeight = 34.dpToPx(strip.resources).toFloat()
    private val maxWidth = 52.dpToPx(strip.resources).toFloat()
    private val margin = 1.dpToPx(strip.resources).toFloat()
    private val maxRadius: Float

    private var selected: View? = null
    // the side in moving direction is faster, so the highlight stretches while moving
    private val left = Spring(0f, SLOW, DAMPING)
    private val right = Spring(0f, SLOW, DAMPING)
    private val leftFast = Spring(0f, FAST, DAMPING)
    private val rightFast = Spring(0f, FAST, DAMPING)
    private var movesRight = true

    private var lastFrame = 0L
    private var running = false
    private val frame = Runnable { onFrame() }

    init {
        // same as for popups, so it also fits to square keys
        val radius = strip.context.obtainStyledAttributes(intArrayOf(R.attr.expressivePopupRadius))
        maxRadius = radius.getDimension(0, maxHeight)
        radius.recycle()
        strip.background = HighlightDrawable(strip.background)
        strip.addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ -> if (r - l != oldR - oldL) update(false) }
        strip.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = update(false)
        })
    }

    fun select(tab: View?) {
        if (tab == null || tab === selected) return
        val animate = selected != null
        selected = tab
        update(animate)
    }

    private fun springs() = listOf(left, right, leftFast, rightFast)

    private fun update(animate: Boolean) {
        val tab = selected ?: return
        if (tab.width == 0) return // will be called again after layout
        val width = min(maxWidth, tab.width - 2 * margin)
        val center = (tab.left + tab.right) / 2f
        if (center != (left.target + right.target) / 2) movesRight = center > (left.target + right.target) / 2
        for (spring in listOf(left, leftFast)) spring.target = center - width / 2
        for (spring in listOf(right, rightFast)) spring.target = center + width / 2
        if (!animate || !strip.isShown || !ExpressivePopup.animationsEnabled()) {
            strip.removeCallbacks(frame)
            running = false
            springs().forEach { it.snapTo(it.target) }
        } else if (!running) {
            running = true
            lastFrame = SystemClock.uptimeMillis()
            strip.postOnAnimation(frame)
        }
        show()
        scrollTo(tab, animate)
    }

    /** the neighbors should be visible too, so the selected category is moved to the center */
    private fun scrollTo(tab: View, animate: Boolean) {
        val scrollView = strip.parent as? HorizontalScrollView ?: return
        val x = ((tab.left + tab.right - scrollView.width) / 2).coerceIn(0, (strip.width - scrollView.width).coerceAtLeast(0))
        if (animate && strip.isShown && ExpressivePopup.animationsEnabled()) scrollView.smoothScrollTo(x, 0)
        else scrollView.scrollTo(x, 0)
    }

    private fun onFrame() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now
        var active = false
        for (spring in springs()) active = spring.step(dt, 0.5f) or active
        show()
        running = active && strip.isAttachedToWindow
        if (running) strip.postOnAnimation(frame)
    }

    /** horizontal range of the highlight */
    fun getRange(): Pair<Float, Float> {
        val start = (if (movesRight) left else leftFast).value
        val end = (if (movesRight) rightFast else right).value
        return start.coerceAtLeast(0f) to end.coerceAtMost(strip.width.toFloat())
    }

    private fun show() {
        // icons need the contrasting color only while they are on the highlight
        val (start, end) = getRange()
        val center = (start + end) / 2
        for (icon in strip.children) {
            if (icon !is ImageView || icon.width == 0) continue
            val distance = (abs((icon.left + icon.right) / 2f - center) - (end - start) / 2) / (icon.width / 2f)
            val color = ColorUtils.blendARGB(normalColor, selectedColor, (-distance * 2).coerceIn(0f, 1f))
            icon.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        }
        strip.invalidate()
    }

    private inner class HighlightDrawable(private val original: Drawable?) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        private val rect = RectF()

        override fun draw(canvas: Canvas) {
            original?.draw(canvas)
            val (start, end) = getRange()
            if (end <= start) return
            val height = min(maxHeight, bounds.height() - 2 * margin)
            rect.set(start, bounds.exactCenterY() - height / 2, end, bounds.exactCenterY() + height / 2)
            val radius = min(maxRadius, height / 2)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }

        override fun onBoundsChange(bounds: Rect) {
            original?.bounds = bounds
        }

        override fun getPadding(padding: Rect) = original?.getPadding(padding) ?: super.getPadding(padding)
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()
        private const val SLOW = 350f
        private const val FAST = 900f
        private const val DAMPING = 0.75f

        /** returns null if the [strip] should have the look of the theme */
        @JvmStatic
        fun create(strip: LinearLayout): ExpressiveEmojiTabs? =
            if (ExpressivePopup.isExpressive()) ExpressiveEmojiTabs(strip) else null

        /** returns 0 if the icon of the theme should be used */
        @JvmStatic
        @DrawableRes
        fun getIcon(context: Context, category: EmojiCategory.Category): Int {
            val prefs = context.prefs()
            if (prefs.getString(Settings.PREF_ICON_STYLE, Defaults.PREF_ICON_STYLE(prefs)) != KeyboardTheme.STYLE_EXPRESSIVE)
                return 0
            return when (category) {
                EmojiCategory.Category.RECENTS -> R.drawable.ic_expressive_history
                EmojiCategory.Category.SMILEYS -> R.drawable.ic_expressive_mood
                EmojiCategory.Category.PEOPLE -> R.drawable.ic_expressive_emoji_people
                EmojiCategory.Category.NATURE -> R.drawable.ic_expressive_pets
                EmojiCategory.Category.FOOD -> R.drawable.ic_expressive_fastfood
                EmojiCategory.Category.TRAVEL_PLACES -> R.drawable.ic_expressive_directions_car
                EmojiCategory.Category.ACTIVITIES -> R.drawable.ic_expressive_sports_soccer
                EmojiCategory.Category.OBJECTS -> R.drawable.ic_expressive_lightbulb
                EmojiCategory.Category.SYMBOLS -> R.drawable.ic_expressive_emoji_symbols
                EmojiCategory.Category.FLAGS -> R.drawable.ic_expressive_flag
                EmojiCategory.Category.EMOTICONS -> 0
            }
        }
    }
}
