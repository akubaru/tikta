// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.MoreSuggestionsView
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** Value that moves to its [target] like something on a spring. Low [damping] makes it bounce. */
class Spring(var value: Float, private val stiffness: Float, private val damping: Float) {
    var target = value
    private var velocity = 0f

    fun snapTo(newValue: Float) {
        value = newValue
        target = newValue
        velocity = 0f
    }

    /** returns whether it's still moving, a difference of [precision] is not visible */
    fun step(seconds: Float, precision: Float): Boolean {
        var remaining = seconds
        while (remaining > 0) { // small steps, or it's not stable
            val dt = min(remaining, 0.004f)
            velocity += (stiffness * (target - value) - 2 * damping * kotlin.math.sqrt(stiffness) * velocity) * dt
            value += velocity * dt
            remaining -= dt
        }
        if (abs(target - value) < precision && abs(velocity) < precision * 20) snapTo(target)
        return value != target
    }
}

/**
 *  Look and animations of [PopupKeysKeyboardView] in Expressive style.
 *  The panel grows out of the held key, and a highlight in accent color flows to the key below the finger.
 */
class ExpressivePopup(private val view: PopupKeysKeyboardView) {
    private val resources = view.resources
    private val colors = Settings.getValues().mColors
    private val textColor = colors.get(ColorType.POPUP_KEY_TEXT) or OPAQUE
    private val accent = colors.get(ColorType.ACTION_KEY_BACKGROUND) or OPAQUE
    private val onAccent = contrastingColor(accent)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val highlightRadius: Float

    // the sides move at different speed, so the highlight stretches while moving
    private val left = Spring(0f, SLOW, DAMPING)
    private val right = Spring(0f, SLOW, DAMPING)
    private val top = Spring(0f, FAST, 0.9f)
    private val bottom = Spring(0f, FAST, 0.9f)
    private val leftFast = Spring(0f, FAST, DAMPING)
    private val rightFast = Spring(0f, FAST, DAMPING)
    /** size of the highlight, 0 if nothing is selected */
    private val selection = Spring(0f, FAST, DAMPING)
    private val panel = Spring(1f, FAST, 0.7f)

    private var movingRight = true
    private var originX = 0f
    private var shownAt = 0L
    private var lastFrame = 0L
    private var running = false
    private val rect = RectF()
    private val frame = Runnable { onFrame() }

    init {
        val attributes = view.context.obtainStyledAttributes(intArrayOf(R.attr.expressivePopupRadius, R.attr.expressiveAccentedKeyRadius))
        val radius = attributes.getDimension(0, 0f)
        highlightRadius = attributes.getDimension(1, 0f)
        attributes.recycle()
        view.background = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0xFFFFFFFF.toInt()) // KeyboardView sets the actual color
        }
        view.elevation = 6.dpToPx(resources).toFloat()
        val padding = PADDING.dpToPx(resources)
        view.setPadding(padding, padding, padding, padding)
    }

    /** [x] is the center of the held key relative to the panel */
    fun onShow(x: Float) {
        val container = view.containerView as ViewGroup
        // shadow and bouncing need some space
        container.clipChildren = false
        (container.parent as? ViewGroup)?.clipChildren = false
        originX = x
        selection.snapTo(0f)
        shownAt = SystemClock.uptimeMillis()
        view.pivotX = x.coerceIn(0f, view.measuredWidth.toFloat())
        view.pivotY = view.measuredHeight.toFloat()
        val animate = animationsEnabled() && (view is MoreSuggestionsView || view.keyboard!!.sortedKeys.size > 1) // a single key replaces the key preview
        panel.snapTo(if (animate) 0.5f else 1f)
        panel.target = 1f
        if (!animate) shownAt -= 10_000
        applyPanel()
        start()
    }

    /** [key] is null if nothing is selected */
    fun select(key: Key?) {
        if (key == null) {
            selection.target = 0f
            start()
            return
        }
        highlightBounds(key, rect)
        val wasVisible = selection.target > 0f
        movingRight = rect.centerX() > (left.value + right.value) / 2
        for ((spring, position) in listOf(left to rect.left, leftFast to rect.left, right to rect.right, rightFast to rect.right,
            top to rect.top, bottom to rect.bottom))
            if (wasVisible) spring.target = position else spring.snapTo(position)
        selection.target = 1f
        if (!animationsEnabled())
            for (spring in listOf(left, leftFast, right, rightFast, top, bottom, selection)) spring.snapTo(spring.target)
        start()
    }

    private fun highlightBounds(key: Key, out: RectF) {
        val x = key.drawX + view.paddingLeft.toFloat()
        val y = key.y + view.paddingTop.toFloat()
        out.set(x, y, x + key.drawWidth, y + key.height)
        val inset = 2.dpToPx(resources).toFloat()
        out.inset(inset, inset)
        // as round as possible, but wide enough for longer text
        if (out.height() > out.width()) out.inset(0f, (out.height() - out.width()) / 2)
    }

    /** where the highlight is now, only valid until the next call */
    fun currentHighlight(): RectF {
        rect.set(if (movingRight) left.value else leftFast.value, top.value, if (movingRight) rightFast.value else right.value, bottom.value)
        if (rect.right < rect.left) rect.right = rect.left
        rect.inset(rect.width() * (1 - selection.value) / 2, rect.height() * (1 - selection.value) / 2)
        return rect
    }

    fun drawHighlight(canvas: Canvas) {
        if (selection.value <= 0.02f) return
        val r = currentHighlight()
        val radius = minOf(highlightRadius, r.width() / 2, r.height() / 2)
        canvas.drawRoundRect(r, radius, radius, highlightPaint)
    }

    /** how much the highlight covers the [key], from 0 to 1 */
    private fun coverage(key: Key): Float {
        if (selection.value <= 0.02f) return 0f
        val r = currentHighlight()
        val dx = key.drawX + view.paddingLeft + key.drawWidth / 2f
        val dy = key.y + view.paddingTop + key.height / 2f
        val distance = hypot((dx - dx.coerceIn(r.left, r.right)), dy - dy.coerceIn(r.top, r.bottom))
        val inside = min(min(dx - r.left, r.right - dx), min(dy - r.top, r.bottom - dy))
        return if (distance > 0f) 0f else (inside / (key.drawWidth / 4f)).coerceIn(0f, 1f)
    }

    fun foreground(key: Key) = ColorUtils.blendARGB(textColor, onAccent, coverage(key))

    /** Size of icon or text. They appear one after the other, starting at the held key. */
    fun contentScale(key: Key): Float {
        val distance = abs(key.drawX + key.drawWidth / 2f + view.paddingLeft - originX) / key.drawWidth.coerceAtLeast(1)
        val t = (SystemClock.uptimeMillis() - shownAt - distance.coerceAtMost(6f) * KEY_DELAY) / KEY_DURATION
        val appear = if (t >= 1f) 1f else CONTENT_INTERPOLATOR.getInterpolation(t.coerceAtLeast(0f))
        return appear * (1 + 0.12f * coverage(key))
    }

    private fun applyPanel() {
        view.scaleX = panel.value
        view.scaleY = panel.value
        view.alpha = ((panel.value - 0.5f) * 4).coerceIn(0f, 1f)
    }

    private fun start() {
        view.invalidateAllKeys()
        if (running) return
        running = true
        lastFrame = SystemClock.uptimeMillis()
        view.postOnAnimation(frame)
    }

    private fun onFrame() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now
        var active = now - shownAt < KEY_DURATION + 6 * KEY_DELAY
        for (spring in listOf(left, leftFast, right, rightFast, top, bottom)) active = spring.step(dt, 0.5f) or active
        active = selection.step(dt, 0.005f) or active
        active = panel.step(dt, 0.003f) or active
        applyPanel()
        view.invalidateAllKeys()
        running = active && view.isAttachedToWindow
        if (running) view.postOnAnimation(frame)
    }

    /** The panel is removed immediately, only a picture of it is animated. So the next popup is never delayed. */
    fun animateRemoval() {
        view.removeCallbacks(frame)
        running = false
        val container = view.containerView
        val parent = container.parent as? ViewGroup ?: return
        if (!animationsEnabled() || !parent.isShown || view.width == 0 || view.height == 0 || view.alpha < 0.5f) return
        val bitmap = createBitmap(view.width, view.height)
        view.draw(Canvas(bitmap))
        val picture = BitmapDrawable(resources, bitmap)
        val x = container.x + view.x
        val y = container.y + view.y
        val pivotX = view.pivotX
        val overlay = parent.overlay
        overlay.add(picture)
        fun update(progress: Float) {
            val scale = 1 - 0.25f * progress
            val l = x + pivotX * (1 - scale)
            val t = y + bitmap.height * (1 - scale)
            picture.setBounds(l.toInt(), t.toInt(), (l + bitmap.width * scale).toInt(), (t + bitmap.height * scale).toInt())
            picture.alpha = (255 * (1 - progress)).toInt()
        }
        update(0f)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = EXIT_DURATION
            interpolator = EXIT_INTERPOLATOR
            addUpdateListener { update(it.animatedValue as Float); parent.invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) = overlay.remove(picture)
            })
            start()
        }
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()
        private const val PADDING = 4
        // like the fast and default spatial springs in Material 3 Expressive
        private const val FAST = 800f
        private const val SLOW = 380f
        private const val DAMPING = 0.65f
        private const val KEY_DELAY = 22f
        private const val KEY_DURATION = 220f
        private const val EXIT_DURATION = 130L
        private val CONTENT_INTERPOLATOR = OvershootInterpolator(2f)
        private val EXIT_INTERPOLATOR = PathInterpolator(0.3f, 0f, 1f, 1f)

        @JvmStatic
        fun animationsEnabled() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

        fun contrastingColor(background: Int): Int {
            // one of white and black is always enough
            return listOf(0xFFFFFFFF.toInt(), 0xFF1B1B1B.toInt()).firstOrNull { ColorUtils.calculateContrast(it, background) >= 4.5 }
                ?: OPAQUE
        }

        /** returns null if the [view] should have the look of the theme */
        @JvmStatic
        fun create(view: PopupKeysKeyboardView): ExpressivePopup? =
            if (isExpressive()) ExpressivePopup(view) else null

        @JvmStatic
        fun isExpressive() = Settings.getValues().mColors.themeStyle == KeyboardTheme.STYLE_EXPRESSIVE

        /** Icons need more space than letters, because the highlight should be round. The panel should still fit into one row. */
        @JvmStatic
        fun getIconKeyWidth(keyWidth: Int, rowHeight: Int, keyCount: Int, keyboardWidth: Int) =
            min(rowHeight, (keyboardWidth * 0.95f / keyCount.coerceAtLeast(1)).toInt()).coerceAtLeast(keyWidth)
    }
}
