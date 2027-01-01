// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.ExpressivePopup
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.Spring
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.min

/**
 *  Look and animations of the words in the suggestion strip in Expressive style.
 *  The word that will be used by auto-correction is on a colored capsule, and changed words fade in.
 *  Words can always be tapped immediately, the animations only change how they look.
 */
class ExpressiveSuggestions(private val strip: ViewGroup, private val wordViews: List<TextView>) {
    private val resources = strip.resources
    private val previousWords = arrayOfNulls<String>(wordViews.size)
    private var lastChange = 0L
    private val capsule = Capsule()

    init {
        strip.background = capsule
        // the width of the text is not known before
        for (view in wordViews) view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> capsule.onLayout(view) }
    }

    /** to be called after the words are in the [strip] */
    fun onWordsChanged(suggestedWords: SuggestedWords) {
        val autoCorrected = if (!suggestedWords.mWillAutoCorrect || suggestedWords.isPunctuationSuggestions) null
            else wordViews.firstOrNull {
                it.parent === strip && it.tag == SuggestedWords.INDEX_OF_AUTO_CORRECTION && !it.text.isNullOrEmpty()
            }
        autoCorrected?.setTextColor(capsule.textColor)
        capsule.show(autoCorrected)
        animateWords()
    }

    /** to be called when something else is shown in the [strip] */
    fun onWordsRemoved() {
        capsule.show(null)
        previousWords.fill(null)
    }

    private fun animateWords() {
        val now = SystemClock.uptimeMillis()
        // when typing fast the words would never be fully visible
        val animate = KeyPressAnimation.isEnabled() && strip.isShown && now - lastChange > FAST_TYPING
        var changed = false
        wordViews.forEachIndexed { i, view ->
            val word = if (view.parent === strip) view.text?.toString().orEmpty() else ""
            if (word == previousWords[i].orEmpty()) return@forEachIndexed // a running animation can continue
            previousWords[i] = word
            changed = true
            view.animate().cancel()
            if (animate && word.isNotEmpty()) {
                view.alpha = 0.2f
                view.translationY = 5.dpToPx(resources).toFloat()
                view.animate().alpha(1f).translationY(0f).setDuration(DURATION).setInterpolator(INTERPOLATOR).start()
            } else {
                view.alpha = 1f
                view.translationY = 0f
            }
        }
        if (changed) lastChange = now
    }

    private inner class Capsule : Drawable() {
        private val color: Int
        val textColor: Int
        private val radius: Float
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val center = Spring(0f, STIFFNESS, 1f)
        private val width = Spring(0f, STIFFNESS, DAMPING)
        private val visibility = Spring(0f, STIFFNESS, DAMPING)
        private var word: TextView? = null
        private var lastFrame = 0L
        private var running = false
        private val frame = Runnable { onFrame() }

        init {
            val colors = Settings.getValues().mColors
            // softer than the action key, because it's often shown while typing
            color = ColorUtils.blendARGB(colors.get(ColorType.STRIP_BACKGROUND) or OPAQUE, colors.get(ColorType.ACTION_KEY_BACKGROUND) or OPAQUE, TONE)
            textColor = ExpressivePopup.contrastingColor(color)
            paint.color = color
            val attributes = strip.context.obtainStyledAttributes(intArrayOf(R.attr.expressiveAccentedKeyRadius))
            radius = attributes.getDimension(0, 0f)
            attributes.recycle()
        }

        fun show(view: TextView?) {
            if (view == null && word == null) return
            word = view
            // if not visible yet, the capsule appears when the position is known, see onLayout
            if (view == null) visibility.target = 0f
            start()
        }

        fun onLayout(view: TextView) {
            if (view !== word) return
            val textWidth = view.layout?.let { if (it.lineCount == 0) 0f else it.getLineWidth(0) } ?: return
            center.target = view.left + view.width / 2f
            width.target = min(textWidth + 2 * PADDING.dpToPx(resources), view.width.toFloat())
            if (visibility.value <= 0.02f) { // don't come from the previous word
                center.snapTo(center.target)
                width.snapTo(width.target)
            } else if (width.value < textWidth) { // never smaller than the word
                val target = width.target
                width.snapTo(min(textWidth, target))
                width.target = target
            }
            visibility.target = 1f
            start()
        }

        private fun start() {
            if (running) return
            running = true
            lastFrame = SystemClock.uptimeMillis()
            strip.postOnAnimation(frame)
        }

        private fun onFrame() {
            val now = SystemClock.uptimeMillis()
            val dt = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
            lastFrame = now
            if (!KeyPressAnimation.isEnabled()) listOf(center, width, visibility).forEach { it.snapTo(it.target) }
            running = center.step(dt, 0.5f)
            running = width.step(dt, 0.5f) or running
            running = visibility.step(dt, 0.005f) or running
            invalidateSelf()
            if (running) strip.postOnAnimation(frame)
        }

        override fun draw(canvas: Canvas) {
            val scale = visibility.value
            if (scale <= 0.02f) return
            val w = (width.value * (0.6f + 0.4f * scale)).coerceAtLeast(0f) / 2
            // there is a hint for more suggestions at the bottom
            val h = min(HEIGHT.dpToPx(resources), bounds.height() - 12.dpToPx(resources)) * (0.6f + 0.4f * scale) / 2
            rect.set(center.value - w, bounds.exactCenterY() - h, center.value + w, bounds.exactCenterY() + h)
            paint.alpha = (255 * scale).toInt().coerceIn(0, 255)
            val r = minOf(radius, w, h)
            canvas.drawRoundRect(rect, r, r, paint)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()
        private const val TONE = 0.35f
        private const val PADDING = 12
        private const val HEIGHT = 28
        private const val STIFFNESS = 800f
        private const val DAMPING = 0.7f
        private const val DURATION = 140L
        private const val FAST_TYPING = 200L
        private val INTERPOLATOR = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

        /** returns null if the [strip] should have the look of the theme */
        fun create(strip: ViewGroup, wordViews: List<TextView>) =
            if (ExpressivePopup.isExpressive()) ExpressiveSuggestions(strip, wordViews) else null
    }
}
