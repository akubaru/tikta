// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.max
import kotlin.math.min

/**
 *  Changes shape, color and size of pressed keys smoothly in Expressive style.
 *  This is only about drawing, input never waits for it.
 */
class KeyPressAnimation(private val view: KeyboardView, shrinkDp: Int) {
    private class Press(val key: Key) {
        val spring = Spring(0f, STIFFNESS, DAMPING)
    }

    // The keyboard often changes while a key is pressed, e.g. after the first letter of a sentence.
    // So keys are identified by position.
    private val presses = HashMap<Long, Press>()
    private val shrink = shrinkDp.dpToPx(view.resources).toFloat()
    private var lastFrame = 0L
    private var running = false
    private val frame = Runnable { onFrame() }

    private fun position(key: Key) = (key.x.toLong() shl 32) or (key.y.toLong() and 0xFFFFFFFFL)

    fun onPressed(key: Key) {
        if (!view.isAttachedToWindow || !isEnabled()) return
        val press = presses.getOrPut(position(key)) { Press(key) }
        // the reaction should be visible immediately
        press.spring.value = max(press.spring.value, INITIAL_PROGRESS)
        press.spring.target = 1f
        start()
    }

    fun onReleased(key: Key) {
        val press = presses[position(key)] ?: return
        // very short touches should be visible too
        press.spring.value = max(press.spring.value, MIN_PROGRESS)
        press.spring.target = 0f
        start()
    }

    fun onKeyboardChanged(keyboard: Keyboard) {
        if (presses.isEmpty()) return
        val keys = keyboard.sortedKeys.associateBy { position(it) }
        for ((position, press) in presses.toList()) {
            val key = keys[position]
            if (key == null || key.drawWidth != press.key.drawWidth) {
                presses.remove(position)
                continue
            }
            presses[position] = Press(key).apply {
                spring.value = press.spring.value
                spring.target = press.spring.target
            }
        }
    }

    fun clear() {
        view.removeCallbacks(frame)
        running = false
        presses.clear()
    }

    /** 0 if the key is released, 1 if pressed, may be slightly outside this range. Null if the normal state should be used. */
    private fun progress(key: Key): Float? {
        if (presses.isEmpty() || key.isLocked) return null
        return presses[position(key)]?.spring?.value
    }

    fun getScale(key: Key): Float {
        val progress = progress(key) ?: return 1f
        return 1f - shrink * progress / max(key.drawWidth, key.height).coerceAtLeast(1)
    }

    /** Draws the [background] between released and pressed state using [draw]. Returns false if nothing was drawn. */
    fun drawBackground(key: Key, background: Drawable, draw: Runnable): Boolean {
        val progress = progress(key) ?: return false
        val maxRadius = min(key.drawWidth, key.height) / 2f
        val released = getRadius(key, background, false, maxRadius)
        val pressed = getRadius(key, background, true, maxRadius)
        val radius = if (released == null || pressed == null) null
            else (released + (pressed - released) * progress).coerceIn(0f, maxRadius)
        drawState(key, background, false, radius, draw)
        val alpha = (255 * progress).toInt().coerceIn(0, 255)
        background.alpha = alpha
        drawState(key, background, true, radius, draw)
        background.alpha = 255
        return true
    }

    private fun getRadius(key: Key, background: Drawable, pressed: Boolean, maxRadius: Float): Float? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null
        key.setBackgroundState(background, pressed)
        return (background.current as? GradientDrawable)?.cornerRadius?.coerceAtMost(maxRadius)
    }

    private fun drawState(key: Key, background: Drawable, pressed: Boolean, radius: Float?, draw: Runnable) {
        key.setBackgroundState(background, pressed)
        val shape = background.current as? GradientDrawable
        if (radius == null || shape == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            draw.run()
            return
        }
        val original = shape.cornerRadius
        shape.cornerRadius = radius
        draw.run()
        shape.cornerRadius = original // the drawable is used for other keys too
    }

    private fun start() {
        if (running) return
        running = true
        lastFrame = SystemClock.uptimeMillis()
        view.postOnAnimation(frame)
    }

    private fun onFrame() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now
        var active = false
        val iterator = presses.values.iterator()
        while (iterator.hasNext()) {
            val press = iterator.next()
            if (press.spring.value == press.spring.target && press.spring.target == 1f) continue // still held
            val moving = press.spring.step(dt, 0.01f)
            active = moving || active
            if (!moving && press.spring.target == 0f) iterator.remove()
            view.invalidateKey(press.key)
        }
        running = active && view.isAttachedToWindow
        if (running) view.postOnAnimation(frame)
    }

    companion object {
        // values of the setting
        const val EXPRESSIVE = "expressive"
        const val SIMPLE = "simple" // no animation, keys and letter preview change immediately

        @JvmStatic
        fun isEnabled() = Settings.getValues().mExpressiveTypingAnimation && ExpressivePopup.isExpressive()
                && ExpressivePopup.animationsEnabled()

        private const val STIFFNESS = 1400f
        private const val DAMPING = 0.6f
        private const val INITIAL_PROGRESS = 0.4f
        private const val MIN_PROGRESS = 0.7f

        /** returns null if the keys should have the look of the theme */
        @JvmStatic
        fun create(view: KeyboardView, shrinkDp: Int): KeyPressAnimation? =
            if (ExpressivePopup.isExpressive()) KeyPressAnimation(view, shrinkDp) else null
    }
}
