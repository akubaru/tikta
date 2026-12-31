// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.FloatingKeyboardUtils
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.abs
import kotlin.math.hypot

/** Position and size of the floating keyboard in pixels. [height] is the height of the keys only. */
data class FloatingBounds(val x: Float, val y: Float, val width: Float, val height: Float) {
    /** [extraHeight] is the height of everything that is not keys, i.e. toolbar and handle */
    data class Limits(
        val areaWidth: Float, val areaHeight: Float, val extraHeight: Float,
        val minWidth: Float, val maxWidth: Float, val minHeight: Float, val maxHeight: Float
    )

    /** moves a corner, the opposite corner stays where it is */
    fun resize(left: Boolean, top: Boolean, dx: Float, dy: Float, limits: Limits): FloatingBounds {
        val spaceX = if (left) x + width else limits.areaWidth - x
        val spaceY = (if (top) y + height + limits.extraHeight else limits.areaHeight - y) - limits.extraHeight
        val newWidth = (width + if (left) -dx else dx)
            .coerceIn(limits.minWidth, minOf(limits.maxWidth, spaceX).coerceAtLeast(limits.minWidth))
        val newHeight = (height + if (top) -dy else dy)
            .coerceIn(limits.minHeight, minOf(limits.maxHeight, spaceY).coerceAtLeast(limits.minHeight))
        return FloatingBounds(
            if (left) (x + width - newWidth).coerceAtLeast(0f) else x,
            if (top) (y + height - newHeight).coerceAtLeast(0f) else y,
            newWidth, newHeight
        )
    }

    /** [bottomSpace] is the space that should remain below the keyboard */
    fun move(dx: Float, dy: Float, bottomSpace: Float, limits: Limits) = copy(
        x = (x + dx).coerceIn(0f, (limits.areaWidth - width).coerceAtLeast(0f)),
        y = (y + dy).coerceIn(0f, (limits.areaHeight - height - limits.extraHeight - bottomSpace).coerceAtLeast(0f))
    )
}

/**
 *  Bar at the bottom of the floating keyboard. Dragging moves the keyboard, and docks it when released above the button
 *  at the bottom of the screen. Tapping shows handles for resizing at the corners.
 */
class FloatingHandleBar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    var keyboardActionListener: KeyboardActionListener? = null

    private val colors = Settings.getValues().mColors
    private val iconColor = colors.get(ColorType.TOOL_BAR_KEY)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = iconColor
    }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val inputView get() = rootInputView(this)

    private val hide = createButton(R.drawable.ic_keyboard_hide, R.string.space_swipe_hide_keyboard_entry) {
        KeyboardSwitcher.getInstance().hideKeyboard()
    }
    private val language = createButton(R.drawable.sym_keyboard_language_switch_lxx, R.string.spoken_description_language_switch) {
        sendCode(KeyCode.LANGUAGE_SWITCH)
    }
    private val reset = TextView(context).apply {
        id = R.id.floating_reset
        setText(R.string.resize_reset)
        setTextColor(iconColor)
        textSize = 13f
        gravity = Gravity.CENTER
        maxLines = 1
        setPadding(10.dpToPx(resources), 0, 12.dpToPx(resources), 0)
        compoundDrawablePadding = 5.dpToPx(resources)
        val icon = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_reset)?.mutate()?.apply {
            setTint(iconColor)
            val s = 16.dpToPx(resources)
            setBounds(0, 0, s, s)
        }
        setCompoundDrawables(icon, null, null, null)
        background = GradientDrawable().apply {
            cornerRadius = 16.dpToPx(resources).toFloat()
            setColor(ColorUtils.setAlphaComponent(iconColor, 32))
        }
        isVisible = false
        setOnClickListener { FloatingKeyboardUtils.resetSize(context) }
    }

    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var startBounds = FloatingBounds(0f, 0f, 0f, 0f)

    init {
        setWillNotDraw(false)
        layoutDirection = LAYOUT_DIRECTION_LTR
        contentDescription = context.getString(R.string.floating_handle)
        val size = 40.dpToPx(resources)
        val margin = 8.dpToPx(resources)
        addView(hide, LayoutParams(size, LayoutParams.MATCH_PARENT, Gravity.LEFT).apply { leftMargin = margin })
        addView(language, LayoutParams(size, LayoutParams.MATCH_PARENT, Gravity.RIGHT).apply { rightMargin = margin })
        addView(reset, LayoutParams(LayoutParams.WRAP_CONTENT, 30.dpToPx(resources), Gravity.RIGHT or Gravity.CENTER_VERTICAL)
            .apply { rightMargin = 14.dpToPx(resources) })
        isClickable = true
        setOnClickListener { inputView?.let { if (isResizing(it)) stopResizing(it) else startResizing(it) } }
    }

    private fun createButton(@DrawableRes icon: Int, description: Int, onClick: () -> Unit) = ImageView(context).apply {
        contentDescription = context.getString(description)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val padding = 9.dpToPx(resources)
        setPadding(padding, padding, padding, padding)
        setImageDrawable(ContextCompat.getDrawable(context, icon)?.mutate()?.apply { setTint(iconColor) })
        setOnClickListener { onClick() }
    }

    private fun sendCode(code: Int) {
        keyboardActionListener?.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
    }

    private fun setResizing(resizing: Boolean) {
        hide.isVisible = !resizing
        language.isVisible = !resizing
        reset.isVisible = resizing
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val dp = resources.displayMetrics.density
        linePaint.strokeWidth = 4 * dp
        linePaint.alpha = if (isPressed || dragging) 220 else 130
        val half = minOf(28 * dp, width * 0.12f)
        canvas.drawLine(width / 2f - half, height / 2f, width / 2f + half, height / 2f, linePaint)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility") // performClick is called by super
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val view = inputView ?: return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.rawX
                startY = event.rawY
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - startX
                val dy = event.rawY - startY
                if (!dragging && hypot(dx, dy) > touchSlop) {
                    dragging = true
                    // no click, and no long press
                    super.onTouchEvent(MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL })
                    stopResizing(view)
                    startBounds = FloatingKeyboardUtils.getBounds(view)
                    DockView.show(view)
                    invalidate()
                }
                if (dragging) {
                    val new = startBounds.move(dx, dy, DockView.SPACE_BELOW.dpToPx(resources).toFloat(), FloatingKeyboardUtils.getLimits(resources))
                    FloatingKeyboardUtils.moveTo(view, new)
                    DockView.find(view)?.update(new)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                invalidate()
                val dock = DockView.find(view)?.active == true && event.actionMasked == MotionEvent.ACTION_UP
                DockView.hide(view)
                if (dock) {
                    // next time it should start at the previous position, and not above the button
                    FloatingKeyboardUtils.savePosition(context, startBounds)
                    sendCode(KeyCode.TOGGLE_FLOATING_WINDOW)
                } else {
                    FloatingKeyboardUtils.savePosition(context, FloatingKeyboardUtils.getBounds(view))
                    view.requestLayout() // updates the touchable region
                }
                return true
            }
        }
        return dragging || super.onTouchEvent(event)
    }

    companion object {
        private fun rootInputView(view: View): View? {
            var v: View? = view
            while (v != null && v !is helium314.keyboard.latin.InputView) v = v.parent as? View
            return v
        }

        @JvmStatic
        fun isResizing(inputView: View) = CornerView.find(inputView) != null

        @JvmStatic
        fun startResizing(inputView: View) {
            if (isResizing(inputView)) return
            CornerView.show(inputView)
            onResizingChanged(inputView, true)
        }

        @JvmStatic
        fun stopResizing(inputView: View) {
            val view = CornerView.find(inputView) ?: return
            if (view.dragging) return // the keyboard is reloaded while changing the size
            (view.parent as? ViewGroup)?.removeView(view)
            onResizingChanged(inputView, false)
        }

        private fun onResizingChanged(inputView: View, resizing: Boolean) {
            inputView.findViewById<FloatingHandleBar>(R.id.float_handle_container)?.setResizing(resizing)
            inputView.requestLayout() // updates the touchable region
        }

        /** removes everything outside the keyboard */
        @JvmStatic
        fun close(inputView: View) {
            CornerView.find(inputView)?.dragging = false
            stopResizing(inputView)
            DockView.hide(inputView)
        }
    }
}

private fun accentColor() = Settings.getValues().mColors.get(ColorType.ACTION_KEY_BACKGROUND) or 0xFF000000.toInt()

/** Handles outside the corners of the floating keyboard. Covers the window, but ignores touches that are not on a corner. */
@SuppressLint("ViewConstructor")
private class CornerView(private val inputView: View) : View(inputView.context) {
    var dragging = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = accentColor()
    }
    private val arc = RectF()
    private var left = false
    private var top = false
    private var startX = 0f
    private var startY = 0f
    private var start = FloatingBounds(0f, 0f, 0f, 0f)
    private var current = start
    private var updateScheduled = false
    private val onLayout = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> invalidate() }

    init {
        id = R.id.floating_corner_view
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        inputView.addOnLayoutChangeListener(onLayout)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        inputView.removeOnLayoutChangeListener(onLayout)
    }

    override fun onDraw(canvas: Canvas) {
        val dp = resources.displayMetrics.density
        paint.strokeWidth = 4 * dp
        val out = 7 * dp
        val d = 44 * dp
        // stay visible if the keyboard is at the edge of the screen
        val m = 3 * dp
        val l = (inputView.left - out).coerceAtLeast(m)
        val t = (inputView.top - out).coerceAtLeast(m)
        val r = (inputView.right + out).coerceAtMost(width - m)
        val b = (inputView.bottom + out).coerceAtMost(height - m)
        fun drawArc(x: Float, y: Float, angle: Float) {
            arc.set(x, y, x + d, y + d)
            canvas.drawArc(arc, angle + 8, 74f, false, paint)
        }
        drawArc(l, t, 180f)
        drawArc(r - d, t, 270f)
        drawArc(r - d, b - d, 0f)
        drawArc(l, b - d, 90f)
    }

    private fun findCorner(x: Float, y: Float): Boolean {
        left = abs(x - inputView.left) < abs(x - inputView.right)
        top = abs(y - inputView.top) < abs(y - inputView.bottom)
        val dx = x - if (left) inputView.left else inputView.right
        val dy = y - if (top) inputView.top else inputView.bottom
        return hypot(dx, dy) < FloatingKeyboardUtils.CORNER_REACH.dpToPx(resources)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!findCorner(event.x, event.y)) return false
                dragging = true
                startX = event.rawX
                startY = event.rawY
                start = FloatingKeyboardUtils.getBounds(inputView)
                current = start
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                current = start.resize(left, top, event.rawX - startX, event.rawY - startY, FloatingKeyboardUtils.getLimits(resources))
                // loading the keyboard is slow compared to the number of events
                if (!updateScheduled) {
                    updateScheduled = true
                    postOnAnimation(::update)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) update()
                dragging = false
            }
        }
        return true
    }

    private fun update() {
        updateScheduled = false
        if (dragging && current != FloatingKeyboardUtils.getBounds(inputView))
            FloatingKeyboardUtils.setBounds(context, current)
    }

    companion object {
        fun find(inputView: View): CornerView? = (inputView.parent as? View)?.findViewById(R.id.floating_corner_view)

        fun show(inputView: View) {
            (inputView.parent as? ViewGroup)?.addView(CornerView(inputView),
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }
}

/** Shown behind the floating keyboard while moving it. Releasing the keyboard above the button switches to the normal keyboard. */
@SuppressLint("ViewConstructor")
private class DockView(context: Context) : View(context) {
    var active = false
        private set
    private val accent = accentColor()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val scrimPaint = Paint()
    private val icon = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_dock)?.mutate()?.apply {
        setTint(if (ColorUtils.calculateLuminance(accent) > 0.4) 0xFF1B1B1B.toInt() else 0xFFFFFFFF.toInt())
    }
    private val button = RectF()
    private var bounds: FloatingBounds? = null
    private var expansion = 0f
    private var animator: ValueAnimator? = null
    private val limits get() = FloatingKeyboardUtils.getLimits(resources)

    init {
        id = R.id.floating_dock_view
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun update(new: FloatingBounds) {
        bounds = new
        val limits = limits
        val space = limits.areaHeight - new.y - new.height - limits.extraHeight
        val nowActive = space < ACTIVE_SPACE.dpToPx(resources)
        if (nowActive != active) {
            active = nowActive
            if (active) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            animator?.cancel()
            animator = ValueAnimator.ofFloat(expansion, if (active) 1f else 0f).apply {
                duration = 160
                addUpdateListener {
                    expansion = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val size = 140.dpToPx(resources)
        scrimPaint.shader = LinearGradient(0f, (h - size).toFloat(), 0f, h.toFloat(), 0, 0x99000000.toInt(), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val dp = resources.displayMetrics.density
        canvas.drawRect(0f, height - 140 * dp, width.toFloat(), height.toFloat(), scrimPaint)
        val bottom = limits.areaHeight - BUTTON_MARGIN * dp
        val normalWidth = 88 * dp
        val wide = maxOf((bounds?.width ?: 0f) * 0.8f, normalWidth)
        val half = (normalWidth + (wide - normalWidth) * expansion) / 2
        button.set(width / 2f - half, bottom - BUTTON_HEIGHT * dp, width / 2f + half, bottom)
        canvas.drawRoundRect(button, button.height() / 2, button.height() / 2, paint)
        val s = (12 * dp).toInt()
        val x = button.centerX().toInt()
        val y = button.centerY().toInt()
        icon?.setBounds(x - s, y - s, x + s, y + s)
        icon?.draw(canvas)
    }

    companion object {
        // all in dp
        private const val BUTTON_HEIGHT = 44
        private const val BUTTON_MARGIN = 10
        private const val ACTIVE_SPACE = 34
        /** the button is never covered completely */
        const val SPACE_BELOW = 22

        fun find(inputView: View): DockView? = (inputView.parent as? View)?.findViewById(R.id.floating_dock_view)

        fun show(inputView: View) {
            hide(inputView)
            val view = DockView(inputView.context)
            (inputView.parent as? ViewGroup)?.addView(view, 0,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            view.alpha = 0f
            view.animate().alpha(1f).duration = 120
        }

        fun hide(inputView: View) {
            find(inputView)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        }
    }
}
