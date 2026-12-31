// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings
import helium314.keyboard.latin.settings.findIndexOfDefaultSetting
import helium314.keyboard.latin.utils.FoldableUtils
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.prefs
import kotlin.math.abs

/**
 *  Size of the keyboard in pixels, and how it changes when dragging one of the handles.
 *  [height] includes [bottomPadding], but not the toolbar. [width] is only used in one-handed mode.
 */
data class KeyboardSize(val height: Float, val bottomPadding: Float, val width: Float, val onLeft: Boolean = true) {
    /** [defaultHeight] is the height at 100%, [paddingFraction] the bottom padding at 100% relative to the height */
    data class Limits(val defaultHeight: Float, val paddingFraction: Float, val fullWidth: Float, val availableHeight: Float) {
        val minHeight get() = defaultHeight * MIN_HEIGHT_SCALE
        val maxHeight get() = (defaultHeight * MAX_HEIGHT_SCALE).coerceAtMost(availableHeight).coerceAtLeast(minHeight)
    }

    fun dragTop(dy: Float, limits: Limits) = copy(height = height - dy).coerce(limits)

    /** keeps the top where it is, so the keys get smaller when moving up */
    fun dragBottom(dy: Float, limits: Limits): KeyboardSize {
        val maxPadding = (height - limits.minHeight).coerceIn(0f, limits.paddingFraction * MAX_PADDING_SCALE * height)
        return copy(bottomPadding = (bottomPadding - dy).coerceIn(0f, maxPadding))
    }

    /** moves the keys up or down without changing their size */
    fun move(dy: Float, limits: Limits): KeyboardSize {
        val keys = height - bottomPadding
        // padding <= fraction * max * height, with height = keys + padding
        val f = limits.paddingFraction * MAX_PADDING_SCALE
        val maxPadding = minOf(keys * f / (1 - f), limits.maxHeight - keys).coerceAtLeast(0f)
        val padding = (bottomPadding - dy).coerceIn(0f, maxPadding)
        return copy(height = keys + padding, bottomPadding = padding)
    }

    /** [outwards] is positive when making the keyboard wider */
    fun dragSide(outwards: Float, limits: Limits) =
        copy(width = (width + outwards).coerceIn(limits.fullWidth * MIN_WIDTH, limits.fullWidth * MAX_WIDTH))

    private fun coerce(limits: Limits): KeyboardSize {
        val h = height.coerceIn(limits.minHeight, limits.maxHeight)
        return copy(height = h, bottomPadding = bottomPadding.coerceIn(0f, limits.paddingFraction * MAX_PADDING_SCALE * h))
    }

    fun heightScale(limits: Limits) = height / limits.defaultHeight

    fun paddingScale(limits: Limits) =
        if (limits.paddingFraction <= 0) 0f else (bottomPadding / (limits.paddingFraction * height)).coerceIn(0f, MAX_PADDING_SCALE)

    /** the setting is relative to [baseWidth], see SettingsValues.mOneHandedModeScale */
    fun oneHandedScale(limits: Limits, baseWidth: Float) = (1 - width / limits.fullWidth) / (1 - baseWidth)

    companion object {
        const val MIN_HEIGHT_SCALE = 0.5f
        const val MAX_HEIGHT_SCALE = 1.5f // same as in appearance settings
        const val MAX_PADDING_SCALE = 5f // same as in appearance settings
        const val MIN_WIDTH = 0.65f
        const val MAX_WIDTH = 0.88f // the one-handed mode buttons need some space
    }
}

/** Covers the input view, and allows changing the keyboard size by dragging a frame. Changes are applied when releasing the frame. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class KeyboardResizeView(context: Context, private val wrapper: View, private val strip: View) : FrameLayout(context) {
    private enum class Drag { TOP, BOTTOM, LEFT, RIGHT, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE, GAP_LEFT, GAP_RIGHT }

    private val colors = Settings.getValues().mColors
    private val accent = colors.get(ColorType.ACTION_KEY_BACKGROUND) or 0xFF000000.toInt()
    private val onAccent = if (ColorUtils.calculateLuminance(accent) > 0.4) 0xFF1B1B1B.toInt() else 0xFFFFFFFF.toInt()
    private val scrimPaint = Paint().apply { color = ColorUtils.setAlphaComponent(colors.get(ColorType.MAIN_BACKGROUND), 185) }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = accent
    }
    private val frame = RectF()

    private val reset = createButton(R.string.resize_reset, R.drawable.ic_keyboard_reset) { reset() }
    private val done = createButton(R.string.resize_done, R.drawable.ic_setup_check) { KeyboardSwitcher.getInstance().stopResizing() }
    private val moveButton = ImageView(context).apply {
        contentDescription = context.getString(R.string.resize_move)
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ic_keyboard_move)?.mutate()?.apply { setTint(accent) })
        val backgroundColor = this@KeyboardResizeView.colors.get(ColorType.MAIN_BACKGROUND) or 0xFF000000.toInt()
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(backgroundColor)
        }
        setOnTouchListener { _, event -> onDrag(event, Drag.MOVE) }
    }

    private var size = KeyboardSize(1f, 0f, 1f)
    private var limits = KeyboardSize.Limits(1f, 0f, 1f, 1f)
    private var gap: SplitGap? = null
    private var spacerAt100 = 1f
    private var drag: Drag? = null
    private var lastX = 0f
    private var lastY = 0f
    private val oneHanded get() = Settings.getValues().mOneHandedModeEnabled
    private val landscape get() = Settings.getValues().mDisplayOrientation == Configuration.ORIENTATION_LANDSCAPE

    init {
        id = R.id.keyboard_resize_view
        setWillNotDraw(false)
        layoutDirection = LAYOUT_DIRECTION_LTR
        isClickable = true // don't let touches through
        val buttonHeight = 40.dpToPx(resources)
        addView(reset, LayoutParams(LayoutParams.WRAP_CONTENT, buttonHeight))
        addView(moveButton, LayoutParams(buttonHeight, buttonHeight))
        addView(done, LayoutParams(LayoutParams.WRAP_CONTENT, buttonHeight))
    }

    private fun createButton(text: Int, @DrawableRes icon: Int, onClick: () -> Unit) = TextView(context).apply {
        setText(text)
        setTextColor(onAccent)
        textSize = 14f
        gravity = Gravity.CENTER
        maxLines = 1
        setPadding(16.dpToPx(resources), 0, 20.dpToPx(resources), 0)
        compoundDrawablePadding = 8.dpToPx(resources)
        val drawable = ContextCompat.getDrawable(context, icon)?.mutate()?.apply {
            setTint(onAccent)
            val s = 18.dpToPx(resources)
            setBounds(0, 0, s, s)
        }
        setCompoundDrawables(drawable, null, null, null)
        background = GradientDrawable().apply { cornerRadius = 20.dpToPx(resources).toFloat(); setColor(accent) }
        setOnClickListener { onClick() }
    }

    private fun readSize() {
        val sv = Settings.getValues()
        val stripHeight = if (strip.isShown) strip.height else 0
        limits = KeyboardSize.Limits(
            defaultHeight = ResourceUtils.getDefaultKeyboardHeight(resources, sv.mShowsNumberRow).toFloat(),
            paddingFraction = resources.getFraction(R.fraction.config_keyboard_bottom_padding_holo, 1, 1),
            fullWidth = ResourceUtils.getDefaultKeyboardWidth(context).toFloat(),
            availableHeight = (height * 0.75f - stripHeight).coerceAtLeast(1f)
        )
        val h = limits.defaultHeight * sv.mKeyboardHeightScale
        size = KeyboardSize(h, h * limits.paddingFraction * sv.mBottomPaddingScale,
            limits.fullWidth * sv.mOneHandedModeScale, sv.mOneHandedModeGravity == Gravity.LEFT)
        val spacer = sv.mSplitKeyboardSpacerRelativeWidth
        spacerAt100 = spacer / Settings.readSplitSpacerScale(context.prefs(), landscape, FoldableUtils.isFolded)
        gap = KeyboardSwitcher.getInstance().keyboard?.let { SplitGap.find(it, spacer) }
    }

    private val keyboardWidth get() = if (oneHanded) size.width else width.toFloat()
    private val keyboardLeft get() = if (oneHanded && !size.onLeft) width - size.width else 0f
    private fun gapLeft(gap: SplitGap) = keyboardLeft + gap.left * keyboardWidth
    private fun gapRight(gap: SplitGap) = keyboardLeft + gap.right * keyboardWidth

    /** space for the navigation bar is part of the keyboard view, but not of the keyboard */
    private val navigationBarHeight get() = KeyboardSwitcher.getInstance().visibleKeyboardView.paddingBottom

    private fun bottomOfKeyboard(): Float {
        val own = IntArray(2)
        val other = IntArray(2)
        getLocationInWindow(own)
        wrapper.getLocationInWindow(other)
        return (other[1] - own[1] + wrapper.height - navigationBarHeight).toFloat()
    }

    private fun updateFrame() {
        val inset = 2.dpToPx(resources).toFloat()
        val bottom = bottomOfKeyboard()
        val stripHeight = if (strip.isShown) strip.height else 0
        val left = if (oneHanded && !size.onLeft) width - size.width else 0f
        val right = if (oneHanded && size.onLeft) size.width else width.toFloat()
        frame.set(left + inset, bottom - size.height - stripHeight + inset, right - inset, bottom - size.bottomPadding - inset)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (drag == null) readSize()
        updateFrame()
        positionButtons()
    }

    private fun positionButtons() {
        fun View.center(x: Float, y: Float) {
            val l = (x - measuredWidth / 2f).toInt()
            val t = (y - measuredHeight / 2f).toInt()
            layout(l, t, l + measuredWidth, t + measuredHeight)
        }
        val y = frame.centerY()
        gap?.let {
            // one button for each part of the keyboard
            moveButton.center((gapLeft(it) + gapRight(it)) / 2, y)
            reset.center((frame.left + gapLeft(it)) / 2, y)
            done.center((gapRight(it) + frame.right) / 2, y)
            return
        }
        val x = frame.centerX()
        moveButton.center(x, y)
        val gap = 12.dpToPx(resources)
        val row = moveButton.measuredWidth + 2 * maxOf(reset.measuredWidth, done.measuredWidth) + 4 * gap
        // buttons are above each other if possible in one-handed mode, because there is little space for the side handles
        val needed = 3 * moveButton.measuredHeight + 6 * gap
        if (row > frame.width() - 4 * gap && frame.height() > needed) {
            val distance = moveButton.measuredHeight + gap
            reset.center(x, y - distance)
            done.center(x, y + distance)
        } else {
            reset.center(x - moveButton.measuredWidth / 2f - gap - reset.measuredWidth / 2f, y)
            done.center(x + moveButton.measuredWidth / 2f + gap + done.measuredWidth / 2f, y)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val stripHeight = if (strip.isShown) strip.height else 0
        val bottom = bottomOfKeyboard()
        canvas.drawRect(0f, minOf(frame.top, bottom + navigationBarHeight - wrapper.height - stripHeight), width.toFloat(), bottom, scrimPaint)
        val dp = resources.displayMetrics.density
        framePaint.strokeWidth = 2 * dp
        canvas.drawRoundRect(frame, 20 * dp, 20 * dp, framePaint)

        framePaint.strokeWidth = 4 * dp
        val m = 12 * dp
        val half = 16 * dp
        val center = gap?.let { (gapLeft(it) + gapRight(it)) / 2 } ?: frame.centerX()
        canvas.drawLine(center - half, frame.top + m, center + half, frame.top + m, framePaint)
        canvas.drawLine(center - half, frame.bottom - m, center + half, frame.bottom - m, framePaint)
        gap?.let {
            // the handles are next to the gap, because the move button is inside
            val l = gapLeft(it)
            val r = gapRight(it)
            framePaint.strokeWidth = 2 * dp
            canvas.drawLine(l, frame.top, l, frame.bottom, framePaint)
            canvas.drawLine(r, frame.top, r, frame.bottom, framePaint)
            framePaint.strokeWidth = 4 * dp
            val space = moveButton.width / 2 + 6 * dp
            val handleLeft = minOf(l - m, center - space)
            val handleRight = maxOf(r + m, center + space)
            canvas.drawLine(handleLeft, frame.centerY() - half, handleLeft, frame.centerY() + half, framePaint)
            canvas.drawLine(handleRight, frame.centerY() - half, handleRight, frame.centerY() + half, framePaint)
        }
        if (!oneHanded) return
        canvas.drawLine(frame.left + m, frame.centerY() - half, frame.left + m, frame.centerY() + half, framePaint)
        canvas.drawLine(frame.right - m, frame.centerY() - half, frame.right - m, frame.centerY() + half, framePaint)
        val d = 24 * dp // diameter of the corner arcs
        val i = 10 * dp
        canvas.drawArc(frame.left + i, frame.top + i, frame.left + i + d, frame.top + i + d, 190f, 70f, false, framePaint)
        canvas.drawArc(frame.right - i - d, frame.top + i, frame.right - i, frame.top + i + d, 280f, 70f, false, framePaint)
        canvas.drawArc(frame.right - i - d, frame.bottom - i - d, frame.right - i, frame.bottom - i, 10f, 70f, false, framePaint)
        canvas.drawArc(frame.left + i, frame.bottom - i - d, frame.left + i + d, frame.bottom - i, 100f, 70f, false, framePaint)
    }

    private fun findDrag(x: Float, y: Float): Drag? {
        val reach = 36.dpToPx(resources)
        // for small keyboards the closer side is used
        val top = abs(y - frame.top) < reach && y < frame.centerY()
        val bottom = abs(y - frame.bottom) < reach && y >= frame.centerY()
        val left = oneHanded && abs(x - frame.left) < reach
        val right = oneHanded && abs(x - frame.right) < reach
        val gapSide = gap?.let {
            // no overlap, also if the gap is small
            if (abs(x - gapLeft(it)) < reach && x < (gapLeft(it) + gapRight(it)) / 2) Drag.GAP_LEFT
            else if (abs(x - gapRight(it)) < reach && x >= (gapLeft(it) + gapRight(it)) / 2) Drag.GAP_RIGHT
            else null
        }
        // top and bottom handles are in the center too, so they need to win there
        val verticalReach = 24.dpToPx(resources)
        val nearEdge = abs(y - frame.top) < verticalReach || abs(y - frame.bottom) < verticalReach
        if (gapSide != null && !nearEdge) return gapSide
        return when {
            top && left -> Drag.TOP_LEFT
            top && right -> Drag.TOP_RIGHT
            bottom && left -> Drag.BOTTOM_LEFT
            bottom && right -> Drag.BOTTOM_RIGHT
            top -> Drag.TOP
            bottom -> Drag.BOTTOM
            left -> Drag.LEFT
            right -> Drag.RIGHT
            else -> null
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val target = if (event.actionMasked == MotionEvent.ACTION_DOWN) findDrag(event.x, event.y) else drag
        if (target != null) onDrag(event, target)
        return true
    }

    private fun onDrag(event: MotionEvent, target: Drag): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                readSize()
                drag = target
            }
            MotionEvent.ACTION_MOVE -> {
                if (drag == null) return true
                change(target, event.rawX, event.rawX - lastX, event.rawY - lastY)
                updateFrame()
                positionButtons()
                invalidate()
            }
            MotionEvent.ACTION_UP -> if (drag != null) {
                drag = null
                apply(size)
            }
            MotionEvent.ACTION_CANCEL -> {
                drag = null
                requestLayout()
                invalidate()
            }
            else -> return true
        }
        lastX = event.rawX
        lastY = event.rawY
        return true
    }

    private fun change(target: Drag, x: Float, dx: Float, dy: Float) {
        when (target) {
            Drag.TOP, Drag.TOP_LEFT, Drag.TOP_RIGHT -> size = size.dragTop(dy, limits)
            Drag.BOTTOM, Drag.BOTTOM_LEFT, Drag.BOTTOM_RIGHT -> size = size.dragBottom(dy, limits)
            Drag.MOVE -> {
                size = size.move(dy, limits)
                // the keyboard is always at one side, so it changes the side when moved far enough
                if (oneHanded && x < width * 0.33f) size = size.copy(onLeft = true)
                else if (oneHanded && x > width * 0.67f) size = size.copy(onLeft = false)
            }
            else -> {}
        }
        when (target) {
            Drag.LEFT, Drag.TOP_LEFT, Drag.BOTTOM_LEFT -> size = size.dragSide(-dx, limits)
            Drag.RIGHT, Drag.TOP_RIGHT, Drag.BOTTOM_RIGHT -> size = size.dragSide(dx, limits)
            Drag.GAP_LEFT -> gap = gap?.drag(true, -dx / keyboardWidth, spacerAt100)
            Drag.GAP_RIGHT -> gap = gap?.drag(false, dx / keyboardWidth, spacerAt100)
            else -> {}
        }
    }

    private fun sizeKey(prefix: String) =
        createPrefKeyForBooleanSettings(prefix, findIndexOfDefaultSetting(landscape, FoldableUtils.isFolded), 2)

    private fun oneHandedKey(prefix: String) = createPrefKeyForBooleanSettings(prefix,
        findIndexOfDefaultSetting(landscape, Settings.getValues().mIsSplitKeyboardEnabled, FoldableUtils.isFolded), 3)

    private fun apply(size: KeyboardSize) {
        context.prefs().edit {
            putFloat(sizeKey(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX), size.heightScale(limits))
            putFloat(sizeKey(Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX), size.paddingScale(limits))
            gap?.let { putFloat(sizeKey(Settings.PREF_SPLIT_SPACER_SCALE_PREFIX), it.spacer / spacerAt100) }
            if (oneHanded) {
                val baseWidth = resources.getFraction(R.fraction.config_one_handed_mode_width, 1, 1)
                putFloat(oneHandedKey(Settings.PREF_ONE_HANDED_SCALE_PREFIX), size.oneHandedScale(limits, baseWidth))
                putInt(oneHandedKey(Settings.PREF_ONE_HANDED_GRAVITY_PREFIX), if (size.onLeft) Gravity.LEFT else Gravity.RIGHT)
            }
        }
        onSizeChanged()
    }

    private fun reset() {
        val index = findIndexOfDefaultSetting(landscape, FoldableUtils.isFolded)
        context.prefs().edit {
            putFloat(sizeKey(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX), Defaults.PREF_KEYBOARD_HEIGHT_SCALE[index])
            putFloat(sizeKey(Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX), Defaults.PREF_BOTTOM_PADDING_SCALE[index])
            if (gap != null)
                putFloat(sizeKey(Settings.PREF_SPLIT_SPACER_SCALE_PREFIX), Defaults.PREF_SPLIT_SPACER_SCALE[index])
            if (oneHanded)
                putFloat(oneHandedKey(Settings.PREF_ONE_HANDED_SCALE_PREFIX), Defaults.PREF_ONE_HANDED_SCALE)
        }
        onSizeChanged()
    }

    private fun onSizeChanged() {
        KeyboardSwitcher.getInstance().onKeyboardSizeChanged()
        requestLayout()
        invalidate()
    }

    companion object {
        fun show(inputView: ViewGroup, wrapper: View, strip: View) {
            hide(inputView)
            inputView.addView(KeyboardResizeView(inputView.context, wrapper, strip),
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        fun hide(inputView: ViewGroup) {
            inputView.findViewById<View>(R.id.keyboard_resize_view)?.let { inputView.removeView(it) }
        }
    }
}
