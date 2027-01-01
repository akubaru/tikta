// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx

/**
 *  Short message on top of the [keyboard] in Expressive style.
 *  Has the inverse color of the keyboard, like messages in Material 3. Keys below it can still be used.
 */
class ExpressiveToast(private val view: TextView, private val keyboard: View) {
    private val resources = view.resources
    private val hide = Runnable { hide() }

    init {
        val colors = Settings.getValues().mColors
        val background = ColorUtils.blendARGB(colors.get(ColorType.KEY_TEXT) or OPAQUE, colors.get(ColorType.MAIN_BACKGROUND) or OPAQUE, 0.15f)
        val attributes = view.context.obtainStyledAttributes(intArrayOf(R.attr.expressivePopupRadius))
        view.background = GradientDrawable().apply {
            setColor(background)
            cornerRadius = attributes.getDimension(0, 0f)
        }
        attributes.recycle()
        view.setTextColor(ExpressivePopup.contrastingColor(background))
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        view.typeface = KeyboardTypeface.customTypeface() ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)
        view.gravity = Gravity.CENTER
        view.setCompoundDrawablesRelative(null, null, null, null)
        val horizontal = 20.dpToPx(resources)
        val vertical = 12.dpToPx(resources)
        view.setPadding(horizontal, vertical, horizontal, vertical)
        view.elevation = 12.dpToPx(resources).toFloat() // above the floating keyboard
        view.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> moveToKeyboard() }
    }

    /** Replaces the current message if there is one */
    fun show(text: String, duration: Int) {
        val wasVisible = view.isVisible
        view.removeCallbacks(hide)
        view.animate().cancel()
        view.maxWidth = (keyboard.width - 32.dpToPx(resources)).coerceAtLeast(0).takeIf { it > 0 } ?: Int.MAX_VALUE
        view.text = text
        view.isVisible = true
        view.bringToFront()
        moveToKeyboard()
        if (ExpressivePopup.animationsEnabled()) {
            val scale = if (wasVisible) 0.92f else 0.6f
            view.scaleX = scale
            view.scaleY = scale
            if (!wasVisible) view.alpha = 0f
            view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(ENTER_DURATION).setInterpolator(ENTER).start()
        } else {
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = 1f
        }
        view.postDelayed(hide, duration.toLong())
    }

    private fun hide() {
        if (!ExpressivePopup.animationsEnabled() || !view.isShown) {
            view.isVisible = false
            return
        }
        // the end action is not called if the animation is canceled by a new message
        view.animate().scaleX(0.8f).scaleY(0.8f).alpha(0f).setDuration(EXIT_DURATION).setInterpolator(EXIT)
            .withEndAction { view.isVisible = false }.start()
    }

    /** the view is in the center of its parent, but the keyboard might not be */
    private fun moveToKeyboard() {
        if (view.width == 0) return
        view.translationX = keyboard.x + keyboard.width / 2f - (view.left + view.width / 2f)
        view.translationY = keyboard.y + keyboard.height / 2f - (view.top + view.height / 2f)
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()
        private const val ENTER_DURATION = 300L
        private const val EXIT_DURATION = 150L
        private val ENTER = OvershootInterpolator(1.6f)
        private val EXIT = PathInterpolator(0.3f, 0f, 1f, 1f)

        /** returns null if the [view] should have the look of other styles */
        @JvmStatic
        fun create(view: TextView, keyboard: View) = if (ExpressivePopup.isExpressive()) ExpressiveToast(view, keyboard) else null
    }
}
