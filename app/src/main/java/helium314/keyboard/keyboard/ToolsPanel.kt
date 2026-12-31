// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isInvisible
import androidx.core.view.setPadding
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getEnabledToolbarKeys

/** Keys for the tools panel, without the keys that already are in the toolbar */
fun getToolsPanelKeys(prefs: SharedPreferences): List<ToolbarKey> {
    val inToolbar = getEnabledToolbarKeys(prefs)
    return readToolsPanelPref(prefs).filterNot { it in inToolbar }
}

private fun readToolsPanelPref(prefs: SharedPreferences): List<ToolbarKey> {
    val stored = LinkedHashMap<ToolbarKey, Boolean>()
    prefs.getString(Settings.PREF_TOOLS_PANEL_KEYS, Defaults.PREF_TOOLS_PANEL_KEYS)!!.split(Separators.ENTRY).forEach { entry ->
        val key = ToolbarKey.entries.firstOrNull { it.name == entry.substringBefore(Separators.KV) } ?: return@forEach
        stored[key] = entry.substringAfter(Separators.KV) == "true"
    }
    // keys that are not stored may be in the toolbar, or added in an update
    return stored.filterValues { it }.keys.toList() + defaultPanelKeys.filterNot { it in stored }
}

/** Setting for the tools panel. Contains only [panel] and [hidden], so other keys are back in their default place when removed from the toolbar */
fun toolsPanelPref(panel: List<ToolbarKey>, hidden: List<ToolbarKey>) =
    (panel.map { it.name + Separators.KV + true } + hidden.map { it.name + Separators.KV + false }).joinToString(Separators.ENTRY)

internal val defaultPanelKeys = listOf(
    ToolbarKey.SETTINGS, ToolbarKey.ONE_HANDED, ToolbarKey.RESIZE, ToolbarKey.FLOATING, ToolbarKey.DPAD, ToolbarKey.NUMPAD,
    ToolbarKey.CLIPBOARD, ToolbarKey.EMOJI, ToolbarKey.SELECT_ALL, ToolbarKey.COPY, ToolbarKey.PASTE, ToolbarKey.CUT,
    ToolbarKey.UNDO, ToolbarKey.REDO, ToolbarKey.AUTOCORRECT, ToolbarKey.INCOGNITO, ToolbarKey.SPLIT, ToolbarKey.VOICE
)

/** Colors and shapes used by [ToolsPanel] and [ToolbarEditor] */
class ToolTileStyle(private val context: Context) {
    private val resources = context.resources
    private val colors = Settings.getValues().mColors
    val textColor = colors.get(ColorType.KEY_TEXT) or 0xFF000000.toInt()
    val tileColor = ColorUtils.setAlphaComponent(textColor, 25)
    val accentColor = colors.get(ColorType.ACTION_KEY_BACKGROUND)
    val accentTextColor = if (ColorUtils.calculateLuminance(accentColor or 0xFF000000.toInt()) > 0.4) 0xFF1B1B1B.toInt() else 0xFFFFFFFF.toInt()
    private val isDark = ColorUtils.calculateLuminance(textColor) > 0.5
    val frameColor = if (isDark) 0 else tileColor
    /** opaque, for things on top of [frameColor] */
    val raisedColor = if (isDark) ColorUtils.compositeColors(ColorUtils.setAlphaComponent(textColor, 35), colors.get(ColorType.MAIN_BACKGROUND) or 0xFF000000.toInt())
        else colors.get(ColorType.KEY_BACKGROUND) or 0xFF000000.toInt()
    /** keys can have the same color as the background */
    val panelTileColor = if (raisedColor == colors.get(ColorType.MAIN_BACKGROUND) or 0xFF000000.toInt()) tileColor else raisedColor

    fun pill(color: Int) = GradientDrawable().apply {
        cornerRadius = 100.dpToPx(resources).toFloat()
        setColor(color)
    }

    fun withRipple(drawable: Drawable) =
        RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(textColor, 50)), drawable, pill(0xFFFFFFFF.toInt()))

    fun icon(@DrawableRes id: Int, color: Int) = ContextCompat.getDrawable(context, id)?.mutate()?.apply { setTint(color) }

    fun createButton(key: ToolbarKey) = createToolbarKey(context, key)

    /** returns the button used for icon, name and the click, and the tile */
    fun createTile(key: ToolbarKey, color: Int, showState: Boolean = false): Pair<ImageButton, View> {
        val button = createButton(key)
        val isOn = showState && button.isActivated && key in toggleKeys
        val foreground = if (isOn) accentTextColor else textColor
        val tile = LinearLayout(context).apply {
            tag = key
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = button.contentDescription
            background = withRipple(pill(if (isOn) accentColor else color))
            setPadding(14.dpToPx(resources), 0, 6.dpToPx(resources), 0)
            val icon = ImageView(context)
            icon.setImageDrawable(button.drawable?.mutate()?.apply { setTint(foreground) })
            icon.scaleType = ImageView.ScaleType.FIT_CENTER
            addView(icon, LinearLayout.LayoutParams(22.dpToPx(resources), 22.dpToPx(resources)))
            val label = TextView(context)
            label.text = button.contentDescription
            label.setTextColor(foreground)
            label.textSize = 14f
            label.maxLines = 1
            label.ellipsize = TextUtils.TruncateAt.END
            label.setPadding(9.dpToPx(resources), 0, 0, 0)
            addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        return button to tile
    }

    private val toggleKeys get() = setOf(ToolbarKey.ONE_HANDED, ToolbarKey.SPLIT, ToolbarKey.INCOGNITO, ToolbarKey.AUTOCORRECT)
}

/** Shown instead of the keys, contains the tools that are not in the toolbar */
@SuppressLint("ViewConstructor")
class ToolsPanel(
    context: Context,
    private val keys: List<ToolbarKey>,
    height: Int,
    width: Int,
    navigationBarHeight: Int,
    private val onClickTool: (ImageButton) -> Unit,
    onClickEdit: () -> Unit
) : LinearLayout(context) {
    private val style = ToolTileStyle(context)
    private val columns = (width / 170.dpToPx(resources)).coerceIn(2, 4)
    private val footerHeight = 40.dpToPx(resources)
    private val rows = ((height - navigationBarHeight - footerHeight) / 50.dpToPx(resources)).coerceIn(1, 3)
    private val pages = keys.chunked(rows * columns)

    init {
        id = R.id.tools_panel
        orientation = VERTICAL
        isClickable = true // don't let touches through to the keyboard
        Settings.getValues().mColors.setBackground(this, ColorType.MAIN_BACKGROUND)
        val side = 12.dpToPx(resources)
        setPadding(side, 4.dpToPx(resources), side, navigationBarHeight)

        val pager = ViewPager2(context)
        pager.id = View.generateViewId()
        pager.adapter = PageAdapter()
        addView(pager, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val footer = FrameLayout(context)
        val dots = List(pages.size) { createDot() }
        val dotRow = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            isInvisible = pages.size < 2
            dots.forEach { addView(it) }
        }
        footer.addView(dotRow, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val edit = ImageView(context).apply {
            contentDescription = context.getString(R.string.edit_toolbar)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(5.dpToPx(resources))
            setImageDrawable(style.icon(R.drawable.ic_tools_edit, style.textColor))
            background = style.withRipple(style.pill(0).apply { setStroke(1.dpToPx(resources), style.textColor) })
            setOnClickListener { onClickEdit() }
        }
        footer.addView(edit, FrameLayout.LayoutParams(60.dpToPx(resources), 28.dpToPx(resources), Gravity.END or Gravity.CENTER_VERTICAL))
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, footerHeight))

        fun selectDot(position: Int) = dots.forEachIndexed { i, dot -> dot.alpha = if (i == position) 1f else 0.35f }
        selectDot(0)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = selectDot(position)
        })
    }

    private fun createDot() = View(context).apply {
        background = style.pill(style.textColor)
        val size = 6.dpToPx(resources)
        layoutParams = LayoutParams(size, size).apply { setMargins(size / 2, 0, size / 2, 0) }
    }

    private fun createTile(key: ToolbarKey): View {
        val (button, tile) = style.createTile(key, style.panelTileColor, true)
        tile.setOnClickListener { onClickTool(button) }
        return tile
    }

    private fun createPage(pageKeys: List<ToolbarKey>) = LinearLayout(context).apply {
        orientation = VERTICAL
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        repeat(rows) { r ->
            val row = LinearLayout(context)
            repeat(columns) { c ->
                val key = pageKeys.getOrNull(r * columns + c)
                val view = if (key == null) View(context) else createTile(key)
                val margin = 4.dpToPx(resources)
                row.addView(view, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { setMargins(margin, margin, margin, margin) })
            }
            addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private inner class PageAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = pages.size
        override fun getItemViewType(position: Int) = position // each page is created once
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(createPage(pages[viewType])) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {}
    }

    companion object {
        /** places the panel over [wrapper], which contains the keys */
        fun show(inputView: ViewGroup, wrapper: View, keys: List<ToolbarKey>, onClickTool: (ImageButton) -> Unit, onClickEdit: () -> Unit) {
            hide(inputView)
            val panel = ToolsPanel(inputView.context, keys, wrapper.height, wrapper.width,
                KeyboardSwitcher.getInstance().visibleKeyboardView.paddingBottom, onClickTool, onClickEdit)
            addOver(inputView, wrapper, panel, 0)
        }

        /** adds [view] at the position of [wrapper], but [extraHeight] higher */
        fun addOver(inputView: ViewGroup, wrapper: View, view: View, extraHeight: Int) {
            val inputLocation = IntArray(2)
            val wrapperLocation = IntArray(2)
            inputView.getLocationInWindow(inputLocation)
            wrapper.getLocationInWindow(wrapperLocation)
            val layoutParams = FrameLayout.LayoutParams(wrapper.width, wrapper.height + extraHeight, Gravity.BOTTOM or Gravity.LEFT)
            layoutParams.leftMargin = wrapperLocation[0] - inputLocation[0]
            layoutParams.bottomMargin = inputLocation[1] + inputView.height - wrapperLocation[1] - wrapper.height
            inputView.addView(view, layoutParams)
        }

        fun isShowing(inputView: ViewGroup) = inputView.findViewById<View>(R.id.tools_panel) != null

        fun hide(inputView: ViewGroup) {
            inputView.findViewById<View>(R.id.tools_panel)?.let { inputView.removeView(it) }
        }
    }
}
