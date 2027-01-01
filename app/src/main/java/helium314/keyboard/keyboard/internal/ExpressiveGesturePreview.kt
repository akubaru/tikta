// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal

import android.content.res.TypedArray
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import helium314.keyboard.keyboard.ExpressivePopup
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.Spring
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.CoordinateUtils
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.min

/**
 *  Word shown while gliding, in Expressive style.
 *  It has the accent color like the selected key in popups, follows the finger and adjusts its width smoothly.
 */
class ExpressiveGesturePreview(private val view: View, attributes: TypedArray) : GestureFloatingTextDrawingPreview(attributes) {
    private val resources = view.resources
    private val accent = Settings.getValues().mColors.get(ColorType.ACTION_KEY_BACKGROUND) or 0xFF000000.toInt()
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ExpressivePopup.contrastingColor(accent)
        textAlign = Paint.Align.CENTER
        textSize = attributes.getDimension(R.styleable.MainKeyboardView_gestureFloatingPreviewTextSize, 24.dpToPx(resources).toFloat())
        typeface = KeyboardTypeface.customTypeface() ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val followsFinger = Settings.getValues().mGestureFloatingPreviewDynamicEnabled
    private val offset = attributes.getDimension(R.styleable.MainKeyboardView_gestureFloatingPreviewTextOffset, 0f)
    private val height = 48.dpToPx(resources).toFloat()
    private val padding = 22.dpToPx(resources).toFloat()
    private val margin = 8.dpToPx(resources).toFloat()
    private val maxRadius: Float
    private var keyboardWidth = 0

    private var word = ""
    private val pointer = CoordinateUtils.newInstance()
    private val centerX = Spring(0f, FOLLOW, 0.85f)
    private val bottom = Spring(0f, FOLLOW, 0.85f)
    private val width = Spring(0f, CHANGE, 0.65f)
    /** 0 if nothing is shown */
    private val size = Spring(0f, CHANGE, 0.65f)
    /** the text grows a little when the word changes */
    private val textSize = Spring(1f, CHANGE, 0.6f)

    private var lastFrame = 0L
    private var running = false
    private val frame = Runnable { onFrame() }
    private val rect = RectF()

    init {
        // same as for popups, so it also fits to square keys
        val radius = view.context.obtainStyledAttributes(intArrayOf(R.attr.expressivePopupRadius))
        maxRadius = radius.getDimension(0, height)
        radius.recycle()
    }

    override fun setKeyboardViewGeometry(originCoords: IntArray, width: Int, height: Int) {
        super.setKeyboardViewGeometry(originCoords, width, height)
        keyboardWidth = width
    }

    override fun setSuggestedWords(suggestedWords: SuggestedWords) {
        val newWord = if (suggestedWords.isEmpty) "" else suggestedWords.getWord(0) ?: ""
        if (newWord.isEmpty()) {
            size.target = 0f // the word is still visible while shrinking
            update()
            return
        }
        if (!isPreviewEnabled) return
        val wasShown = size.target == 1f
        if (wasShown && word != newWord) textSize.value = 0.85f
        word = newWord
        size.target = 1f
        updateTargets()
        if (!wasShown) {
            // start at the finger, and not where the last word was
            for (spring in listOf(centerX, bottom, width)) spring.snapTo(spring.target)
            size.value = size.value.coerceAtLeast(0.6f)
            textSize.snapTo(1f)
        }
        update()
    }

    override fun setPreviewPosition(tracker: PointerTracker) {
        if (!isPreviewEnabled) return
        tracker.getLastCoordinates(pointer)
        if (size.target == 0f) return
        updateTargets()
        update()
    }

    private fun updateTargets() {
        val available = keyboardWidth - 2 * margin
        val newWidth = (textPaint.measureText(word) + 2 * padding).coerceAtMost(available).coerceAtLeast(height)
        width.target = newWidth
        centerX.target = if (!followsFinger || newWidth >= available) keyboardWidth / 2f
            else CoordinateUtils.x(pointer).toFloat().coerceIn(margin + newWidth / 2, keyboardWidth - margin - newWidth / 2)
        bottom.target = (if (followsFinger) CoordinateUtils.y(pointer) else 0) - offset
    }

    private fun springs() = listOf(centerX, bottom, width, size, textSize)

    private fun update() {
        if (!KeyPressAnimation.isEnabled() || !view.isAttachedToWindow) {
            stop()
            springs().forEach { it.snapTo(it.target) }
            invalidateDrawingView()
            return
        }
        invalidateDrawingView()
        if (running) return
        running = true
        lastFrame = SystemClock.uptimeMillis()
        view.postOnAnimation(frame)
    }

    private fun stop() {
        view.removeCallbacks(frame)
        running = false
    }

    private fun onFrame() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now
        var active = centerX.step(dt, 0.5f)
        active = bottom.step(dt, 0.5f) or active
        active = width.step(dt, 0.5f) or active
        active = size.step(dt, 0.005f) or active
        active = textSize.step(dt, 0.005f) or active
        if (size.target == 0f && size.value < 0.5f) { // too small to be useful, and already transparent
            size.snapTo(0f)
            active = false
        }
        invalidateDrawingView()
        running = active && view.isAttachedToWindow
        if (running) view.postOnAnimation(frame)
    }

    /** where the word is shown now, empty if it isn't */
    fun getBounds(): RectF {
        if (size.value <= 0f) {
            rect.setEmpty()
            return rect
        }
        // position and width change at different speed, but it should not leave the keyboard meanwhile
        val half = min(width.value, keyboardWidth.toFloat()) / 2
        val x = centerX.value.coerceIn(half, keyboardWidth - half)
        rect.set(x - half, bottom.value - height, x + half, bottom.value)
        return rect
    }

    override fun drawPreview(canvas: Canvas) {
        val bounds = getBounds()
        if (bounds.isEmpty || word.isEmpty()) return
        val alpha = if (size.target == 1f) 1f else ((size.value - 0.5f) * 2).coerceIn(0f, 1f)
        backgroundPaint.alpha = (255 * alpha).toInt()
        textPaint.alpha = (255 * alpha).toInt()
        canvas.save()
        canvas.scale(size.value, size.value, bounds.centerX(), bounds.bottom) // grows out of the finger
        val radius = min(maxRadius, height / 2)
        canvas.drawRoundRect(bounds, radius, radius, backgroundPaint)
        // very long words are made smaller, and also others while the width still grows
        val fit = ((width.value - padding) / textPaint.measureText(word)).coerceIn(0f, 1f)
        canvas.scale(fit * textSize.value, fit * textSize.value, bounds.centerX(), bounds.centerY())
        canvas.drawText(word, bounds.centerX(), bounds.centerY() - (textPaint.ascent() + textPaint.descent()) / 2, textPaint)
        canvas.restore()
    }

    override fun onDeallocateMemory() {
        stop()
        size.snapTo(0f)
    }

    companion object {
        private const val FOLLOW = 1800f
        private const val CHANGE = 800f
    }
}
