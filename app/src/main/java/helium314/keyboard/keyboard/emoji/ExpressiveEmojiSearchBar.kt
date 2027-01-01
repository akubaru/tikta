// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.withSave
import helium314.keyboard.keyboard.ExpressivePopup
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.Spring
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.min

/**
 *  Compact search field at the start of the emoji category [strip]. The categories are next to it and can be scrolled.
 *  The field grows over the categories when it's tapped, and shrinks when returning from the search.
 *  This is only drawn, so there is no layout pass while moving.
 */
@SuppressLint("ViewConstructor")
internal class ExpressiveEmojiSearchBar private constructor(
    private val strip: LinearLayout,
    private val onSearch: Runnable,
) : View(strip.context) {
    private val colors = Settings.getValues().mColors
    private val textColor = colors.get(ColorType.EMOJI_SEARCH_TEXT) or OPAQUE
    private val text = context.getString(R.string.search_field_placeholder)
    private val icon = ContextCompat.getDrawable(context, R.drawable.ic_expressive_search)!!.mutate().apply {
        colorFilter = PorterDuffColorFilter(textColor, PorterDuff.Mode.SRC_IN)
    }
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.get(ColorType.EMOJI_SEARCH_BACKGROUND) or OPAQUE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textSize = 14 * resources.displayMetrics.density * resources.configuration.fontScale.coerceAtMost(1.3f)
        KeyboardTypeface.customTypeface()?.let { typeface = it }
    }
    private val rect = RectF()
    private val margin = dp(6)
    private val padding = dp(10)
    private val iconSize = dp(18)
    private val gap = dp(6)
    private val fieldHeight = dp(34)
    private val fieldWidth = min(2 * padding + iconSize + gap + textPaint.measureText(text), dp(132))
    private val maxRadius: Float

    /** the categories */
    val tabs = LinearLayout(context)
    private val scrollView = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isFillViewport = true
        isHorizontalFadingEdgeEnabled = true
        setFadingEdgeLength(dp(20).toInt())
        addView(tabs, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    // necessary for clipping the scrolled categories, because the strip does not clip its children
    private val tabsContainer = FrameLayout(context).apply { addView(scrollView) }

    /** 0: compact, 1: covers the entire strip */
    private val expansion = Spring(0f, 420f, 0.85f)
    /** 0: not visible yet, 1: normal */
    private val entry = Spring(1f, 380f, 0.75f)
    private val press = Spring(0f, 900f, 0.7f)
    private var searching = false
    private var running = false
    private var lastFrame = 0L
    private val frame = Runnable { onFrame() }
    private val collapse = Runnable { show(true) }

    /** shown inside of the field after growing, when the search is part of the keyboard */
    private var content: View? = null

    init {
        // same as for popups, so it also fits to square keys
        val radius = context.obtainStyledAttributes(intArrayOf(R.attr.expressivePopupRadius))
        maxRadius = radius.getDimension(0, fieldHeight)
        radius.recycle()
        contentDescription = context.getString(R.string.emoji_search_title)
        setOnClickListener { startSearch() }
        strip.layoutDirection = LAYOUT_DIRECTION_LTR
        strip.clipChildren = false // the field grows out of its bounds
        strip.addView(this, LinearLayout.LayoutParams((fieldWidth + 2 * margin).toInt(), ViewGroup.LayoutParams.MATCH_PARENT))
        strip.addView(tabsContainer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    }

    private fun dp(dp: Int) = dp.dpToPx(resources).toFloat()

    private fun startSearch() {
        if (searching) return
        searching = true
        expansion.target = 1f
        start()
        onSearch.run()
        // usually the emojis are closed for searching, and then opened again
        if (content == null) postDelayed(collapse, 2000)
    }

    /** keeps the field large and shows [content] in it, until the emojis are shown again or [close] is called */
    fun open(content: View) {
        removeCallbacks(collapse)
        this.content = content
        searching = true
        expansion.target = 1f
        start()
    }

    fun close() {
        removeCallbacks(collapse)
        searching = false
        expansion.snapTo(0f)
        entry.snapTo(1f)
        update()
    }

    /** to be called when showing emojis, [opened] should be false if they were already visible */
    fun show(opened: Boolean) {
        removeCallbacks(collapse)
        if (searching) {
            searching = false
            if (content == null) expansion.snapTo(1f) // otherwise it was always visible
            entry.snapTo(1f)
        } else if (opened) {
            expansion.snapTo(0f)
            entry.snapTo(0f)
        } else return
        expansion.target = 0f
        entry.target = 1f
        start()
    }

    override fun dispatchSetPressed(pressed: Boolean) {
        super.dispatchSetPressed(pressed)
        press.target = if (pressed) 1f else 0f
        start()
    }

    private fun springs() = listOf(expansion, entry, press)

    private fun start() {
        if (!ExpressivePopup.animationsEnabled()) {
            springs().forEach { it.snapTo(it.target) }
        } else if (!running) {
            running = true
            lastFrame = SystemClock.uptimeMillis()
            postOnAnimation(frame)
        }
        update()
    }

    private fun onFrame() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now
        var active = false
        for (spring in springs()) active = spring.step(dt, 0.002f) or active
        update()
        running = active && isAttachedToWindow
        if (running) postOnAnimation(frame)
        else springs().forEach { it.snapTo(it.target) }
    }

    private fun update() {
        val expanded = expansion.value.coerceIn(0f, 1f)
        tabsContainer.translationX = expanded * dp(48) + (1 - entry.value) * dp(40)
        tabsContainer.alpha = (1 - expanded * 4).coerceIn(0f, 1f) * entry.value.coerceIn(0f, 1f)
        content?.let {
            it.alpha = getContentAlpha()
            it.visibility = if (searching || it.alpha > 0) VISIBLE else GONE
            // everything must stay inside of the field while it moves
            it.clipBounds = Rect(0, 0, (margin + getFieldWidth()).toInt(), strip.height)
            if (it.visibility == GONE) content = null
        }
        invalidate()
    }

    private fun getContentAlpha() = ((expansion.value - 0.5f) / 0.4f).coerceIn(0f, 1f)

    /** current width of the field */
    fun getFieldWidth(): Float {
        val full = (strip.width - 2 * margin).coerceAtLeast(fieldWidth)
        return fieldWidth + (full - fieldWidth) * expansion.value.coerceIn(0f, 1f)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(frame)
        removeCallbacks(collapse)
        running = false
        searching = false
        expansion.snapTo(0f)
        entry.snapTo(1f)
        press.snapTo(0f)
        update()
    }

    override fun onDraw(canvas: Canvas) {
        val centerY = height / 2f
        val scale = (0.7f + 0.3f * entry.value) * (1 - 0.06f * press.value)
        canvas.withSave {
            scale(scale, scale, margin + fieldWidth / 2, centerY)
            val fieldHeight = min(fieldHeight, height.toFloat())
            rect.set(margin, centerY - fieldHeight / 2, margin + getFieldWidth(), centerY + fieldHeight / 2)
            val radius = min(maxRadius, fieldHeight / 2)
            drawRoundRect(rect, radius, radius, backgroundPaint)
            clipRect(rect)
            val alpha = if (content == null) 255 else (255 * (1 - getContentAlpha() * 2).coerceAtLeast(0f)).toInt()
            icon.alpha = alpha
            textPaint.alpha = alpha
            val iconLeft = rect.left + padding
            icon.setBounds(iconLeft.toInt(), (centerY - iconSize / 2).toInt(), (iconLeft + iconSize).toInt(), (centerY + iconSize / 2).toInt())
            icon.draw(this)
            drawText(text, iconLeft + iconSize + gap, centerY - (textPaint.ascent() + textPaint.descent()) / 2, textPaint)
        }
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()

        /** whether the emoji category strip contains the search field, then there should be no other button for it */
        @JvmStatic
        fun isUsed() = ExpressivePopup.isExpressive() && Settings.getValues().isSecondaryStripVisible

        /** returns null if the [strip] should have the look of the theme */
        @JvmStatic
        fun create(strip: LinearLayout, onSearch: Runnable): ExpressiveEmojiSearchBar? =
            if (isUsed()) ExpressiveEmojiSearchBar(strip, onSearch) else null

        /** width of a category, they get wider if there is enough space for all */
        @JvmStatic
        fun getTabWidth(context: Context) = 44.dpToPx(context.resources)
    }
}
