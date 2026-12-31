// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import androidx.core.content.ContextCompat
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings

class KeyboardWrapperView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle), View.OnClickListener {

    var keyboardActionListener: KeyboardActionListener? = null

    private lateinit var stopOneHandedModeBtn: ImageButton
    private lateinit var switchOneHandedModeBtn: ImageButton
    private lateinit var resizeOneHandedModeBtn: ImageButton
    private val oneHandedButtons: List<View> get() = listOf(stopOneHandedModeBtn, switchOneHandedModeBtn, resizeOneHandedModeBtn)

    var oneHandedModeEnabled = false
        set(enabled) {
            field = enabled
            updateViewsVisibility()
            requestLayout()
        }

    var oneHandedGravity = Gravity.NO_GRAVITY
        set(value) {
            field = value
            updateSwitchButtonSide()
            requestLayout()
        }


    @SuppressLint("ClickableViewAccessibility")
    override fun onFinishInflate() {
        super.onFinishInflate()
        val keyboardIconsSet = KeyboardIconsSet.instance
        keyboardIconsSet.loadIcons(context)
        stopOneHandedModeBtn = findViewById(R.id.btn_stop_one_handed_mode)
        stopOneHandedModeBtn.setImageDrawable(keyboardIconsSet.getNewDrawable(KeyboardIconsSet.NAME_STOP_ONEHANDED_KEY, context))
        stopOneHandedModeBtn.visibility = GONE
        switchOneHandedModeBtn = findViewById(R.id.btn_switch_one_handed_mode)
        switchOneHandedModeBtn.setImageDrawable(keyboardIconsSet.getNewDrawable(KeyboardIconsSet.NAME_SWITCH_ONEHANDED_KEY, context))
        switchOneHandedModeBtn.visibility = GONE
        resizeOneHandedModeBtn = findViewById(R.id.btn_resize_one_handed_mode)
        resizeOneHandedModeBtn.setImageDrawable(keyboardIconsSet.getNewDrawable(KeyboardIconsSet.NAME_RESIZE_ONEHANDED_KEY, context))
        resizeOneHandedModeBtn.visibility = GONE

        stopOneHandedModeBtn.setOnClickListener(this)
        switchOneHandedModeBtn.setOnClickListener(this)

        resizeOneHandedModeBtn.setOnClickListener(this)

        val colors = Settings.getValues().mColors
        setupOneHandedButton(stopOneHandedModeBtn)
        setupOneHandedButton(switchOneHandedModeBtn)
        setupOneHandedButton(resizeOneHandedModeBtn)
    }

    private fun setupOneHandedButton(button: ImageButton) {
        val colors = Settings.getValues().mColors
        val background = ContextCompat.getDrawable(context, R.drawable.toolbar_expand_key_background)!!.mutate()
        colors.setColor(background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)
        button.background = background
        colors.setColor(button, ColorType.TOOL_BAR_EXPAND_KEY)
    }

    @SuppressLint("RtlHardcoded")
    fun switchOneHandedModeSide() {
        oneHandedGravity = if (oneHandedGravity == Gravity.LEFT) Gravity.RIGHT else Gravity.LEFT
        fadeInButtons()
    }

    /** the keyboard is moving at the same time, and should not be below the buttons */
    private fun fadeInButtons() {
        if (!isShown) return
        oneHandedButtons.forEach {
            it.alpha = 0f
            it.animate().alpha(1f).setStartDelay(120).duration = 160
        }
    }

    private fun updateViewsVisibility() {
        oneHandedButtons.forEach {
            it.animate().cancel()
            it.alpha = 1f
        }
        if (oneHandedModeEnabled && stopOneHandedModeBtn.visibility != VISIBLE)
            fadeInButtons()
        stopOneHandedModeBtn.visibility = if (oneHandedModeEnabled) VISIBLE else GONE
        switchOneHandedModeBtn.visibility = if (oneHandedModeEnabled) VISIBLE else GONE
        resizeOneHandedModeBtn.visibility = if (oneHandedModeEnabled) VISIBLE else GONE
    }

    @SuppressLint("RtlHardcoded")
    private fun updateSwitchButtonSide() {
        switchOneHandedModeBtn.scaleX = if (oneHandedGravity == Gravity.LEFT) -1f else 1f
    }

    override fun onClick(view: View) {
        if (view === stopOneHandedModeBtn) {
            keyboardActionListener?.onCodeInput(KeyCode.TOGGLE_ONE_HANDED_MODE,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE,
                false /* isKeyRepeat */)
        } else if (view === switchOneHandedModeBtn) {
            keyboardActionListener?.onCodeInput(KeyCode.SWITCH_ONE_HANDED_MODE,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE,
                false /* isKeyRepeat */)
        } else if (view === resizeOneHandedModeBtn) {
            KeyboardSwitcher.getInstance().startResizing()
        }
    }

    @SuppressLint("RtlHardcoded")
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (!oneHandedModeEnabled) {
            super.onLayout(changed, left, top, right, bottom)
            return
        }

        val isLeftGravity = oneHandedGravity == Gravity.LEFT
        val width = right - left
        val keyboardView = KeyboardSwitcher.getInstance().visibleKeyboardView
        val spareWidth = width - keyboardView.measuredWidth

        val keyboardLeft = if (isLeftGravity) 0 else spareWidth
        keyboardView.layout(
                keyboardLeft,
                0,
                keyboardLeft + keyboardView.measuredWidth,
                keyboardView.measuredHeight
        )

        val buttonsLeft = if (isLeftGravity) keyboardView.measuredWidth else 0
        val keysHeight = keyboardView.measuredHeight - keyboardView.paddingBottom // without space for the navigation bar
        // buttons are round, and get smaller if the keyboard is small
        val buttonSize = minOf(stopOneHandedModeBtn.measuredWidth, spareWidth, keysHeight / 4)
        val buttonX = buttonsLeft + (spareWidth - buttonSize) / 2
        fun View.setLayout(yPosition: Int) {
            layout(buttonX, yPosition - buttonSize / 2, buttonX + buttonSize, yPosition - buttonSize / 2 + buttonSize)
        }
        stopOneHandedModeBtn.setLayout((keysHeight * 0.2f).toInt())
        switchOneHandedModeBtn.setLayout((keysHeight * 0.5f).toInt())
        resizeOneHandedModeBtn.setLayout((keysHeight * 0.8f).toInt())
    }
}
