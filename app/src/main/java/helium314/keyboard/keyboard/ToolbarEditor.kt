// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.GestureDataGatheringSettings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.defaultToolbarPref
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.prefs

/** All keys that can be moved to and from the toolbar, tools of the panel first */
fun getEditableToolbarKeys(canUseBackgroundGathering: Boolean): List<ToolbarKey> =
    (panelKeys + ToolbarKey.entries).distinct().filter {
        it != ToolbarKey.CLOSE_HISTORY && (it != ToolbarKey.BACKGROUND_GATHERING || canUseBackgroundGathering)
    }

/**
 *  Returns the toolbar setting [current], changed so that exactly [enabled] are enabled in this order.
 *  Keys that are not [editable] keep their state.
 */
fun toolbarPrefWithKeys(current: String, enabled: List<ToolbarKey>, editable: List<ToolbarKey>): String {
    val editableNames = editable.mapTo(HashSet()) { it.name }
    val enabledNames = enabled.map { it.name }
    val others = current.split(Separators.ENTRY).mapNotNull {
        val name = it.substringBefore(Separators.KV)
        when (name) {
            in enabledNames -> null
            in editableNames -> name + Separators.KV + false
            else -> it
        }
    }
    return (enabledNames.map { it + Separators.KV + true } + others).joinToString(Separators.ENTRY)
}

/** Shown instead of toolbar and keys, for choosing and sorting the toolbar keys by dragging them. Changes are stored immediately. */
@SuppressLint("ViewConstructor")
class ToolbarEditor(
    context: Context,
    private val stripHeight: Int,
    editorWidth: Int,
    navigationBarHeight: Int,
    private val onDone: () -> Unit
) : FrameLayout(context) {
    private val style = ToolTileStyle(context)
    private val editable = getEditableToolbarKeys(GestureDataGatheringSettings.hasBackgroundGatheringPref(context.prefs()))
    val toolbarKeys = getEnabledToolbarKeys(context.prefs()).filter { it in editable }.distinct().toMutableList()

    // keys that are not in the toolbar are either in the tools panel, or not shown at all
    private val panelTools = if (hasToolsPanel()) panelKeys.filter { it != ToolbarKey.VOICE || Settings.getValues().mShowsVoiceInputKey } else emptyList()
    private val panelHeading = createHeading(R.string.edit_toolbar_in_panel)
    private val hiddenHeading = createHeading(R.string.edit_toolbar_hidden)
    private val chips = editable.associateWith { createChip(it) }
    private val tiles = editable.associateWith { style.createTile(it).second }
    private val bar = FrameLayout(context)
    private val barScroll = HorizontalScrollView(context)
    private val grid = FrameLayout(context)
    private val hint = TextView(context)
    private val frameWidth = 1.dpToPx(resources)
    private val side = 12.dpToPx(resources)
    private val hintHeight = 34.dpToPx(resources)
    private val doneSize = 32.dpToPx(resources)
    private val barWidth = editorWidth - doneSize - 3 * side / 2 - side / 2 - 2 * frameWidth
    private val barLeft = doneSize + side + frameWidth
    private val gridWidth = editorWidth - 2 * side
    private val columns = (editorWidth / 170.dpToPx(resources)).coerceIn(2, 4)
    private val tileWidth = gridWidth / columns
    private val tileHeight = 48.dpToPx(resources)
    private val headingHeight = 28.dpToPx(resources)

    // drag state
    private var dragged: ToolbarKey? = null
    private var ghostChip: View? = null
    private var ghostTile: View? = null
    private var touchX = 0f
    private var touchY = 0f

    init {
        id = R.id.toolbar_editor
        isClickable = true // don't let touches through to the keyboard
        layoutDirection = LAYOUT_DIRECTION_LTR // everything is positioned manually
        Settings.getValues().mColors.setBackground(this, ColorType.MAIN_BACKGROUND)

        val done = ImageView(context).apply {
            id = R.id.toolbar_editor_done
            contentDescription = context.getString(R.string.resize_done)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(7.dpToPx(resources))
            setImageDrawable(style.icon(R.drawable.ic_setup_check, style.accentTextColor))
            background = style.withRipple(style.pill(style.accentColor))
            setOnClickListener { onDone() }
        }
        addView(done, LayoutParams(doneSize, doneSize).apply { leftMargin = side / 2; topMargin = (stripHeight - doneSize) / 2 })

        barScroll.isHorizontalScrollBarEnabled = false
        chips.values.forEach { bar.addView(it) }
        barScroll.addView(bar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        // the frame needs its own view, because foreground and background of a scroll view move with the content
        val barFrame = FrameLayout(context)
        val radius = 20.dpToPx(resources).toFloat()
        barFrame.background = style.pill(style.frameColor).apply { cornerRadius = radius }
        barFrame.foreground = style.pill(0).apply { cornerRadius = radius; setStroke(frameWidth, style.textColor) }
        barFrame.clipToOutline = true
        barFrame.setPadding(frameWidth)
        barFrame.addView(barScroll)
        addView(barFrame, LayoutParams(barWidth + 2 * frameWidth, stripHeight - 4.dpToPx(resources)).apply {
            leftMargin = barLeft - frameWidth
            topMargin = 2.dpToPx(resources)
        })

        hint.setText(R.string.edit_toolbar_hint)
        hint.setTextColor(style.textColor)
        hint.textSize = 12f
        hint.gravity = Gravity.CENTER
        hint.maxLines = 2
        val resetWidth = 44.dpToPx(resources)
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, hintHeight).apply { topMargin = stripHeight; leftMargin = resetWidth; rightMargin = resetWidth })
        val reset = ImageView(context).apply {
            id = R.id.toolbar_editor_reset
            contentDescription = context.getString(R.string.resize_reset)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(8.dpToPx(resources))
            setImageDrawable(style.icon(R.drawable.ic_keyboard_reset, style.textColor))
            background = style.withRipple(style.pill(0))
            setOnClickListener { reset() }
        }
        addView(reset, LayoutParams(resetWidth, hintHeight, Gravity.RIGHT or Gravity.TOP).apply { topMargin = stripHeight })

        val gridScroll = ScrollView(context)
        gridScroll.id = R.id.toolbar_editor_tools
        gridScroll.isVerticalFadingEdgeEnabled = true // shows that there is more
        gridScroll.setFadingEdgeLength(24.dpToPx(resources))
        for (heading in listOf(panelHeading, hiddenHeading))
            grid.addView(heading, LayoutParams(gridWidth, headingHeight))
        tiles.values.forEach { tile ->
            val margin = 4.dpToPx(resources)
            grid.addView(tile, LayoutParams(tileWidth - 2 * margin, tileHeight - 2 * margin).apply { setMargins(margin, margin, margin, margin) })
        }
        gridScroll.addView(grid, LayoutParams(gridWidth, LayoutParams.WRAP_CONTENT))
        addView(gridScroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(side, stripHeight + hintHeight, side, navigationBarHeight + 4.dpToPx(resources))
        })

        editable.forEach { key ->
            for (view in listOf(chips[key]!!, tiles[key]!!)) {
                view.setOnClickListener { toggle(key) }
                view.setOnLongClickListener { startDrag(key); true }
            }
        }
        arrange(false)
    }

    private fun createChip(key: ToolbarKey): ImageView = ImageView(context).apply {
        val button = style.createButton(key)
        tag = key
        contentDescription = button.contentDescription
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(button.drawable?.mutate()?.apply { setTint(style.textColor) })
        val inset = 2.dpToPx(resources)
        background = LayerDrawable(arrayOf(style.pill(style.raisedColor))).apply { setLayerInset(0, inset, inset, inset, inset) }
    }

    /** moves the views to the position given by [toolbarKeys], the [dragged] key leaves a gap */
    private fun arrange(animate: Boolean) {
        val chipWidth = getChipWidth()
        bar.minimumWidth = maxOf(barWidth, chipWidth * toolbarKeys.size) // scroll view ignores width in layoutParams
        val (inPanel, hidden) = editable.filterNot { it in toolbarKeys }.partition { it in panelTools }
        val hiddenTop = getSectionHeight(inPanel.size)
        grid.minimumHeight = hiddenTop + getSectionHeight(hidden.size)
        place(panelHeading, inPanel.isNotEmpty(), 1f, 0, 0, animate)
        place(hiddenHeading, hidden.isNotEmpty(), 1f, 0, hiddenTop, animate)
        editable.forEach { key ->
            val index = toolbarKeys.indexOf(key)
            val chip = chips[key]!!
            if (chip.layoutParams.width != chipWidth)
                chip.layoutParams = chip.layoutParams.apply { width = chipWidth }
            place(chip, index >= 0, if (key == dragged) 0f else 1f, index * chipWidth, 0, animate)
            val isInPanel = key in panelTools
            val gridIndex = (if (isInPanel) inPanel else hidden).indexOf(key)
            val top = (if (isInPanel) 0 else hiddenTop) + headingHeight
            val alpha = if (key == dragged) 0f else if (isInPanel) 1f else HIDDEN_ALPHA
            place(tiles[key]!!, gridIndex >= 0, alpha, gridIndex % columns * tileWidth, top + gridIndex / columns * tileHeight, animate)
        }
    }

    private fun place(view: View, used: Boolean, alpha: Float, x: Int, y: Int, animate: Boolean) {
        val wasVisible = view.isVisible
        view.animate().cancel()
        view.isVisible = used
        if (!used) return
        view.alpha = alpha
        if (animate && wasVisible) {
            view.animate().translationX(x.toFloat()).translationY(y.toFloat()).setDuration(ANIMATION_MILLIS)
        } else {
            view.translationX = x.toFloat()
            view.translationY = y.toFloat()
        }
    }

    private fun getSectionHeight(size: Int) = if (size == 0) 0 else headingHeight + tileHeight * ((size + columns - 1) / columns)

    private fun createHeading(textId: Int) = TextView(context).apply {
        setText(textId)
        setTextColor(style.textColor)
        textSize = 12f
        gravity = Gravity.BOTTOM or Gravity.LEFT
        setPadding(12.dpToPx(resources), 0, 0, 4.dpToPx(resources))
    }

    private fun getChipWidth() = maxOf(MIN_CHIP_WIDTH_DP.dpToPx(resources), barWidth / toolbarKeys.size.coerceAtLeast(1))

    private fun toggle(key: ToolbarKey) {
        if (!toolbarKeys.remove(key)) {
            toolbarKeys.add(key)
            post { barScroll.fullScroll(FOCUS_RIGHT) }
        }
        store()
        arrange(true)
    }

    private fun reset() {
        context.prefs().edit { remove(Settings.PREF_TOOLBAR_KEYS) }
        toolbarKeys.clear()
        toolbarKeys.addAll(getEnabledToolbarKeys(context.prefs()).filter { it in editable })
        arrange(true)
    }

    private fun store() {
        val prefs = context.prefs()
        val current = prefs.getString(Settings.PREF_TOOLBAR_KEYS, defaultToolbarPref)!!
        prefs.edit { putString(Settings.PREF_TOOLBAR_KEYS, toolbarPrefWithKeys(current, toolbarKeys, editable)) }
    }

    private fun startDrag(key: ToolbarKey) {
        // the touched view and the scroll views must not react to this touch any more
        val cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, touchX, touchY, 0)
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        dragged = key
        ghostChip = createChip(key).also {
            it.background = style.pill(style.raisedColor)
            addView(it, LayoutParams(48.dpToPx(resources), 36.dpToPx(resources)))
        }
        ghostTile = style.createTile(key, style.raisedColor).second.also {
            addView(it, LayoutParams(tileWidth, tileHeight - 6.dpToPx(resources)))
        }
        listOf(ghostChip!!, ghostTile!!).forEach { it.elevation = 6.dpToPx(resources).toFloat() }
        arrange(true)
        drag()
    }

    private fun drag() {
        val key = dragged ?: return
        val inBar = touchY < stripHeight + hintHeight / 2
        val old = toolbarKeys.toList()
        if (inBar) {
            val x = touchX - barLeft + barScroll.scrollX
            // count includes the dragged key
            if (key !in toolbarKeys) toolbarKeys.add(key)
            val index = (x / getChipWidth()).toInt().coerceIn(0, toolbarKeys.size - 1)
            toolbarKeys.remove(key)
            toolbarKeys.add(index, key)
        } else {
            toolbarKeys.remove(key)
        }
        if (old != toolbarKeys) arrange(true)
        for ((ghost, visible) in listOf(ghostChip to inBar, ghostTile to !inBar)) {
            if (ghost == null) continue
            ghost.isVisible = visible
            ghost.translationX = touchX - ghost.layoutParams.width / 2
            ghost.translationY = touchY - ghost.layoutParams.height * 0.7f // not completely below the finger
        }
        removeCallbacks(autoScroll)
        if (inBar && getAutoScroll() != 0) postDelayed(autoScroll, 16)
    }

    // the toolbar can be wider than the screen
    private fun getAutoScroll(): Int {
        val edge = 24.dpToPx(resources)
        val step = 4.dpToPx(resources)
        return when {
            touchX < barLeft + edge && barScroll.canScrollHorizontally(-1) -> -step
            touchX > barLeft + barWidth - edge && barScroll.canScrollHorizontally(1) -> step
            else -> 0
        }
    }

    private val autoScroll = Runnable {
        barScroll.scrollBy(getAutoScroll(), 0)
        drag()
    }

    private fun stopDrag() {
        removeCallbacks(autoScroll)
        dragged = null
        ghostChip?.let { removeView(it) }
        ghostTile?.let { removeView(it) }
        ghostChip = null
        ghostTile = null
        store()
        arrange(true)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        touchX = event.x
        touchY = event.y
        if (dragged == null) return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> drag()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> stopDrag()
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(autoScroll)
    }

    companion object {
        /** the button for the tools panel is only shown in this case, see SuggestionStripView */
        private fun hasToolsPanel() = Settings.getValues().let {
            it.mToolbarMode == ToolbarMode.EXPANDABLE && (it.mAutoHideToolbar || !it.mSuggestionsEnabled)
        }

        private const val ANIMATION_MILLIS = 150L
        private const val HIDDEN_ALPHA = 0.5f
        private const val MIN_CHIP_WIDTH_DP = 38

        /** places the editor over [strip] and [wrapper], which contains the keys */
        fun show(inputView: ViewGroup, strip: View, wrapper: View, onDone: () -> Unit) {
            hide(inputView)
            val editor = ToolbarEditor(inputView.context, strip.height, wrapper.width,
                KeyboardSwitcher.getInstance().visibleKeyboardView.paddingBottom, onDone)
            ToolsPanel.addOver(inputView, wrapper, editor, strip.height)
        }

        fun isShowing(inputView: ViewGroup) = inputView.findViewById<View>(R.id.toolbar_editor) != null

        fun hide(inputView: ViewGroup) {
            inputView.findViewById<View>(R.id.toolbar_editor)?.let { inputView.removeView(it) }
        }
    }
}
