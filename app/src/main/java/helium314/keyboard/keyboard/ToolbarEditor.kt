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
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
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
fun getEditableToolbarKeys(canUseBackgroundGathering: Boolean, canUseVoice: Boolean = true): List<ToolbarKey> =
    (defaultPanelKeys + ToolbarKey.entries).distinct().filter {
        when (it) {
            ToolbarKey.CLOSE_HISTORY -> false
            ToolbarKey.BACKGROUND_GATHERING -> canUseBackgroundGathering
            ToolbarKey.VOICE -> canUseVoice
            else -> true
        }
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

/**
 *  Shown instead of toolbar and keys, for choosing and sorting the keys in toolbar and tools panel by dragging them.
 *  Changes are stored immediately.
 */
@SuppressLint("ViewConstructor")
class ToolbarEditor(
    context: Context,
    private val stripHeight: Int,
    editorWidth: Int,
    navigationBarHeight: Int,
    private val onDone: () -> Unit
) : FrameLayout(context) {
    private val style = ToolTileStyle(context)
    private val editable = getEditableToolbarKeys(
        GestureDataGatheringSettings.hasBackgroundGatheringPref(context.prefs()), Settings.getValues().mShowsVoiceInputKey
    )
    private val hasToolsPanel = hasToolsPanel()

    // each key is in one of these lists
    private val toolbarKeys = mutableListOf<ToolbarKey>()
    private val panelKeys = mutableListOf<ToolbarKey>()
    private val hiddenKeys = mutableListOf<ToolbarKey>()
    private val lists = listOf(toolbarKeys, panelKeys, hiddenKeys)

    private val chips = editable.associateWith { createChip(it) }
    private val tiles = editable.associateWith { style.createTile(it, style.raisedColor).second }
    private val bar = FrameLayout(context)
    private val barScroll = HorizontalScrollView(context)
    private val grid = FrameLayout(context)
    private val gridScroll = ScrollView(context)
    private val panelTray = createTray(style.textColor)
    private val hiddenTray = createTray(ColorUtils.setAlphaComponent(style.textColor, 80))
    private val hiddenHeading = TextView(context)

    private val frameWidth = 1.dpToPx(resources)
    private val side = 12.dpToPx(resources)
    private val hintHeight = 36.dpToPx(resources)
    private val doneSize = 32.dpToPx(resources)
    private val barWidth = editorWidth - doneSize - 3 * side / 2 - side / 2 - 2 * frameWidth
    private val barLeft = doneSize + side + frameWidth
    private val gridTop = stripHeight + hintHeight
    private val gridWidth = editorWidth - 2 * side
    private val trayPadding = 4.dpToPx(resources)
    private val columns = (editorWidth / 170.dpToPx(resources)).coerceIn(2, 4)
    private val tileWidth = (gridWidth - 2 * trayPadding) / columns
    private val tileHeight = 48.dpToPx(resources)
    private val tileMargin = 4.dpToPx(resources)
    private val headingHeight = 36.dpToPx(resources)

    // drag state
    private var dragged: ToolbarKey? = null
    private var settling: ToolbarKey? = null // released, but the ghost is still moving to its place
    private var ghostChip: View? = null
    private var ghostTile: View? = null
    private var touchX = 0f
    private var touchY = 0f
    private var grabX = 0f // touch position in the ghost tile
    private var grabY = 0f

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

        val hint = TextView(context)
        hint.setText(R.string.edit_toolbar_hint)
        hint.setTextColor(style.textColor)
        hint.textSize = 13f
        hint.gravity = Gravity.CENTER
        hint.maxLines = 2
        val resetWidth = 44.dpToPx(resources)
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, hintHeight).apply { topMargin = stripHeight; leftMargin = resetWidth; rightMargin = resetWidth })
        val reset = ImageView(context).apply {
            id = R.id.toolbar_editor_reset
            contentDescription = context.getString(R.string.resize_reset)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(9.dpToPx(resources))
            setImageDrawable(style.icon(R.drawable.ic_keyboard_reset, style.textColor))
            background = style.withRipple(style.pill(0))
            setOnClickListener { reset() }
        }
        addView(reset, LayoutParams(resetWidth, hintHeight, Gravity.RIGHT or Gravity.TOP).apply { topMargin = stripHeight })

        hiddenHeading.setText(R.string.edit_toolbar_hidden)
        hiddenHeading.setTextColor(style.textColor)
        hiddenHeading.textSize = 13f
        hiddenHeading.gravity = Gravity.CENTER
        // the trays belong to the content, so they scroll together with the tools
        grid.addView(panelTray, LayoutParams(gridWidth, 0))
        grid.addView(hiddenTray, LayoutParams(gridWidth, 0))
        grid.addView(hiddenHeading, LayoutParams(gridWidth, headingHeight))
        tiles.values.forEach { tile ->
            grid.addView(tile, LayoutParams(tileWidth - 2 * tileMargin, tileHeight - 2 * tileMargin).apply { setMargins(tileMargin, tileMargin, tileMargin, tileMargin) })
        }
        gridScroll.id = R.id.toolbar_editor_tools
        gridScroll.isVerticalScrollBarEnabled = false
        gridScroll.overScrollMode = OVER_SCROLL_NEVER
        gridScroll.addView(grid, LayoutParams(gridWidth, LayoutParams.WRAP_CONTENT))
        addView(gridScroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(side, gridTop, side, navigationBarHeight)
        })

        val accessibilityManager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        editable.forEach { key ->
            for (view in listOf(chips[key]!!, tiles[key]!!)) {
                // dragging is not possible with a screen reader
                view.setOnClickListener { if (accessibilityManager?.isTouchExplorationEnabled == true) toggle(key) }
                view.setOnLongClickListener { startDrag(key, view); true }
            }
        }
        load()
        arrange(false)
    }

    private fun load() {
        val prefs = context.prefs()
        lists.forEach { it.clear() }
        toolbarKeys.addAll(getEnabledToolbarKeys(prefs).filter { it in editable }.distinct())
        if (hasToolsPanel) panelKeys.addAll(getToolsPanelKeys(prefs).filter { it in editable })
        hiddenKeys.addAll(editable.filterNot { it in toolbarKeys || it in panelKeys })
    }

    private fun store() {
        val prefs = context.prefs()
        val toolbar = prefs.getString(Settings.PREF_TOOLBAR_KEYS, defaultToolbarPref)!!
        prefs.edit {
            putString(Settings.PREF_TOOLBAR_KEYS, toolbarPrefWithKeys(toolbar, toolbarKeys, editable))
            if (hasToolsPanel)
                putString(Settings.PREF_TOOLS_PANEL_KEYS, toolsPanelPref(panelKeys, hiddenKeys))
        }
    }

    private fun reset() {
        context.prefs().edit {
            remove(Settings.PREF_TOOLBAR_KEYS)
            remove(Settings.PREF_TOOLS_PANEL_KEYS)
        }
        load()
        arrange(true)
    }

    private fun toggle(key: ToolbarKey) {
        if (toolbarKeys.remove(key)) {
            (if (hasToolsPanel) panelKeys else hiddenKeys).add(key)
        } else {
            lists.forEach { it.remove(key) }
            toolbarKeys.add(key)
        }
        store()
        arrange(true)
    }

    private fun createTray(strokeColor: Int) = View(context).apply {
        background = style.pill(style.frameColor).apply {
            cornerRadius = 24.dpToPx(resources).toFloat()
            setStroke(1.dpToPx(resources), strokeColor)
        }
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

    // there always is space for dropping a key
    private fun getTrayHeight(size: Int) = 2 * trayPadding + tileHeight * ((size + columns - 1) / columns).coerceAtLeast(1)

    private val hiddenTop get() = if (hasToolsPanel) getTrayHeight(panelKeys.size) + headingHeight else headingHeight

    private fun getChipWidth() = maxOf(MIN_CHIP_WIDTH_DP.dpToPx(resources), barWidth / toolbarKeys.size.coerceAtLeast(1))

    private fun getTileX(index: Int) = trayPadding + index % columns * tileWidth

    private fun getTileY(list: List<ToolbarKey>, index: Int) =
        (if (list === hiddenKeys) hiddenTop else 0) + trayPadding + index / columns * tileHeight

    /** moves the views to the position given by the lists, the [dragged] key leaves a gap */
    private fun arrange(animate: Boolean) {
        val chipWidth = getChipWidth()
        bar.minimumWidth = maxOf(barWidth, chipWidth * toolbarKeys.size) // scroll view ignores width in layoutParams
        panelTray.isVisible = hasToolsPanel
        setHeight(panelTray, getTrayHeight(panelKeys.size))
        setHeight(hiddenTray, getTrayHeight(hiddenKeys.size))
        grid.minimumHeight = hiddenTop + getTrayHeight(hiddenKeys.size) + trayPadding
        place(hiddenTray, true, 1f, 0, hiddenTop, animate)
        place(hiddenHeading, true, 1f, 0, hiddenTop - headingHeight, animate)
        editable.forEach { key ->
            val isGap = key == dragged || key == settling
            val index = toolbarKeys.indexOf(key)
            val chip = chips[key]!!
            if (chip.layoutParams.width != chipWidth)
                chip.layoutParams = chip.layoutParams.apply { width = chipWidth }
            place(chip, index >= 0, if (isGap) 0f else 1f, index * chipWidth, 0, animate)
            val list = if (key in panelKeys) panelKeys else hiddenKeys
            val gridIndex = list.indexOf(key)
            val alpha = if (isGap) 0f else if (list === panelKeys) 1f else HIDDEN_ALPHA
            place(tiles[key]!!, gridIndex >= 0, alpha, getTileX(gridIndex), getTileY(list, gridIndex), animate)
        }
    }

    private fun setHeight(view: View, height: Int) {
        if (view.layoutParams.height != height)
            view.layoutParams = view.layoutParams.apply { this.height = height }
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

    private fun startDrag(key: ToolbarKey, view: View) {
        finishSettling()
        // the touched view and the scroll views must not react to this touch any more
        val cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, touchX, touchY, 0)
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        dragged = key
        val tileW = tileWidth - 2 * tileMargin
        val tileH = tileHeight - 2 * tileMargin
        if (view === tiles[key]) { // the tile stays below the finger where it was touched
            grabX = (touchX - side - tileMargin - view.translationX).coerceIn(0f, tileW.toFloat())
            grabY = (touchY - gridTop - tileMargin - view.translationY + gridScroll.scrollY).coerceIn(0f, tileH.toFloat())
        } else {
            grabX = 27.dpToPx(resources).toFloat() // finger on the icon
            grabY = tileH / 2f
        }
        ghostChip = createChip(key).also {
            it.background = style.pill(style.raisedColor)
            it.isVisible = false
            addView(it, LayoutParams(48.dpToPx(resources), 38.dpToPx(resources)))
        }
        ghostTile = style.createTile(key, style.raisedColor).second.also {
            it.isVisible = false
            it.pivotX = grabX
            it.pivotY = grabY
            addView(it, LayoutParams(tileW, tileH))
        }
        listOf(ghostChip!!, ghostTile!!).forEach { it.elevation = 6.dpToPx(resources).toFloat() }
        arrange(true)
        drag()
    }

    /** returns the list and the position in this list for the current touch position */
    private fun getTarget(key: ToolbarKey): Pair<MutableList<ToolbarKey>, Int> {
        if (touchY < stripHeight + hintHeight / 2) {
            val size = if (key in toolbarKeys) toolbarKeys.size else toolbarKeys.size + 1
            val chipWidth = maxOf(MIN_CHIP_WIDTH_DP.dpToPx(resources), barWidth / size)
            return toolbarKeys to ((touchX - barLeft + barScroll.scrollX) / chipWidth).toInt().coerceIn(0, size - 1)
        }
        val y = touchY.coerceAtLeast(gridTop.toFloat()) - gridTop + gridScroll.scrollY
        val list = if (hasToolsPanel && y < hiddenTop - headingHeight / 2) panelKeys else hiddenKeys
        val row = ((y - getTileY(list, 0)) / tileHeight).toInt().coerceAtLeast(0)
        val column = ((touchX - side - trayPadding) / tileWidth).toInt().coerceIn(0, columns - 1)
        val lastIndex = if (key in list) list.size - 1 else list.size
        return list to (row * columns + column).coerceAtMost(lastIndex)
    }

    private fun drag() {
        val key = dragged ?: return
        val (list, index) = getTarget(key)
        if (list.getOrNull(index) != key) {
            lists.forEach { it.remove(key) }
            list.add(index, key)
            arrange(true)
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        val inBar = list === toolbarKeys
        val chip = ghostChip ?: return
        val tile = ghostTile ?: return
        if (chip.isVisible != inBar || tile.isVisible == inBar) {
            // looks like the ghost changes its size
            val isStart = !chip.isVisible && !tile.isVisible
            chip.isVisible = inBar
            tile.isVisible = !inBar
            val ghost = if (inBar) chip else tile
            ghost.scaleX = if (isStart) 1f else if (inBar) 1.6f else 0.4f
            ghost.animate().scaleX(1f).setDuration(ANIMATION_MILLIS)
        }
        chip.translationX = touchX - chip.layoutParams.width / 2
        chip.translationY = (touchY - chip.layoutParams.height / 2).coerceAtLeast(0f)
        tile.translationX = touchX - grabX
        tile.translationY = (touchY - grabY).coerceAtLeast(0f)
        removeCallbacks(autoScroll)
        if (getAutoScroll() != 0) postDelayed(autoScroll, 16)
    }

    /** scroll distance when dragging to the edge of toolbar or tools, negative for left / up */
    private fun getAutoScroll(): Int {
        val edge = 24.dpToPx(resources)
        val step = 4.dpToPx(resources)
        if (dragged in toolbarKeys) return when {
            touchX < barLeft + edge && barScroll.canScrollHorizontally(-1) -> -step
            touchX > barLeft + barWidth - edge && barScroll.canScrollHorizontally(1) -> step
            else -> 0
        }
        return when {
            touchY < gridTop + edge && gridScroll.canScrollVertically(-1) -> -step
            touchY > gridScroll.bottom - edge && gridScroll.canScrollVertically(1) -> step
            else -> 0
        }
    }

    private val autoScroll = Runnable {
        val scroll = getAutoScroll()
        if (dragged in toolbarKeys) barScroll.scrollBy(scroll, 0)
        else gridScroll.scrollBy(0, scroll)
        drag()
    }

    private fun stopDrag() {
        val key = dragged ?: return
        removeCallbacks(autoScroll)
        dragged = null
        settling = key
        store()
        arrange(true)
        // move the ghost to its place, and then replace it with the actual view
        val index = toolbarKeys.indexOf(key)
        val ghost: View
        val x: Int
        val y: Int
        if (index >= 0) {
            ghost = ghostChip!!
            x = barLeft - barScroll.scrollX + index * getChipWidth() + (getChipWidth() - ghost.layoutParams.width) / 2
            y = (stripHeight - ghost.layoutParams.height) / 2
        } else {
            ghost = ghostTile!!
            val list = if (key in panelKeys) panelKeys else hiddenKeys
            x = side + tileMargin + getTileX(list.indexOf(key))
            y = gridTop + tileMargin + getTileY(list, list.indexOf(key)) - gridScroll.scrollY
        }
        ghost.animate().scaleX(1f).translationX(x.toFloat()).translationY(y.toFloat()).setDuration(ANIMATION_MILLIS)
            .withEndAction { if (settling == key) finishSettling() }
    }

    private fun finishSettling() {
        val key = settling ?: return
        settling = null
        ghostChip?.let { removeView(it) }
        ghostTile?.let { removeView(it) }
        ghostChip = null
        ghostTile = null
        chips[key]?.alpha = 1f
        tiles[key]?.alpha = if (key in hiddenKeys) HIDDEN_ALPHA else 1f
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
        if (dragged != null) store()
    }

    companion object {
        private const val ANIMATION_MILLIS = 180L
        private const val HIDDEN_ALPHA = 0.5f
        private const val MIN_CHIP_WIDTH_DP = 38

        /** the button for the tools panel is only shown in this case, see SuggestionStripView */
        private fun hasToolsPanel() = Settings.getValues().let {
            it.mToolbarMode == ToolbarMode.EXPANDABLE && (it.mAutoHideToolbar || !it.mSuggestionsEnabled)
        }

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
