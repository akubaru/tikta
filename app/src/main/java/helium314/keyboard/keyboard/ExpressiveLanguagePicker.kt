// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.min

/** List of languages and keyboards in Expressive style, has the colors and shapes of the keyboard */
class ExpressiveLanguagePicker(
    private val context: Context, // needs the keyboard theme
    private val sections: List<Section>,
    private val onSelected: (index: Int) -> Unit, // index counts the items of all sections
) {
    class Section(val title: String, val items: List<Item>)
    class Item(val title: String, val isSelected: Boolean)

    private val resources = context.resources
    private val background: Int
    private val cardColor: Int
    private val accent: Int
    private val textColor: Int
    private val panelRadius: Float

    init {
        val colors = Settings.getValues().mColors
        background = colors.get(ColorType.MAIN_BACKGROUND) or OPAQUE
        textColor = ExpressivePopup.contrastingColor(background)
        val keyColor = colors.get(ColorType.KEY_BACKGROUND) or OPAQUE
        // there may be no visible difference, e.g. without key borders
        cardColor = if (ColorUtils.calculateContrast(keyColor, background) >= 1.05 && ColorUtils.calculateContrast(textColor, keyColor) >= 4.5) keyColor
            else ColorUtils.blendARGB(background, textColor, 0.08f)
        accent = colors.get(ColorType.ACTION_KEY_BACKGROUND) or OPAQUE
        val attributes = context.obtainStyledAttributes(intArrayOf(R.attr.expressivePopupRadius))
        panelRadius = attributes.getDimension(0, 0f)
        attributes.recycle()
    }

    fun createDialog(): Dialog {
        val dialog = Dialog(context, android.R.style.Theme_Material_Dialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel = createPanel(dialog)
        // the margin belongs to the window, but tapping it should close the dialog
        val container = FrameLayout(context)
        val margin = 24.dpToPx(resources)
        val width = min(resources.displayMetrics.widthPixels - 2 * margin, 360.dpToPx(resources))
        container.addView(panel, FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.CENTER).apply { setMargins(margin, margin, margin, margin) })
        container.setOnClickListener { dialog.cancel() }
        container.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        dialog.setContentView(container)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(WRAP_CONTENT, WRAP_CONTENT)
            setWindowAnimations(R.style.DialogExitAnimation)
            setTitle(context.getString(R.string.select_input_method)) // for screen readers
        }
        dialog.setOnShowListener { animateIn(panel) }
        return dialog
    }

    private fun animateIn(panel: View) {
        if (!ExpressivePopup.animationsEnabled()) return
        panel.scaleX = 0.85f
        panel.scaleY = 0.85f
        panel.alpha = 0f
        panel.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(300).setInterpolator(OvershootInterpolator(1.4f)).start()
    }

    private fun createPanel(dialog: Dialog): View {
        val panel = LinearLayout(context)
        panel.id = R.id.language_picker
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true // don't close when tapping between the items
        panel.background = GradientDrawable().apply {
            setColor(background)
            cornerRadius = panelRadius
        }
        panel.elevation = 6.dpToPx(resources).toFloat()
        val padding = 16.dpToPx(resources)
        panel.setPadding(padding, 20.dpToPx(resources), padding, 0)
        val title = createText(context.getString(R.string.select_input_method), 20f, textColor)
        title.setPadding(8.dpToPx(resources), 0, 8.dpToPx(resources), 8.dpToPx(resources))
        ViewCompat.setAccessibilityHeading(title, true)
        panel.addView(title, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val list = LinearLayout(context)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(0, 0, 0, padding)
        var index = 0
        var selectedView: View? = null
        sections.forEach { section ->
            val header = createText(section.title, 14f, ColorUtils.blendARGB(textColor, background, 0.2f))
            header.setPadding(8.dpToPx(resources), 12.dpToPx(resources), 8.dpToPx(resources), 6.dpToPx(resources))
            ViewCompat.setAccessibilityHeading(header, true)
            list.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            section.items.forEachIndexed { i, item ->
                val itemIndex = index++
                val view = createItem(item, i == 0, i == section.items.lastIndex)
                view.setOnClickListener {
                    dialog.dismiss()
                    onSelected(itemIndex)
                }
                if (item.isSelected) selectedView = view
                list.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (i > 0) topMargin = 2.dpToPx(resources) })
            }
        }
        val scrollView = ScrollView(context)
        scrollView.isVerticalFadingEdgeEnabled = true
        scrollView.addView(list)
        panel.addView(scrollView, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        selectedView?.let { scrollView.post { scrollView.scrollTo(0, it.top - (scrollView.height - it.height) / 2) } }
        return panel
    }

    private fun createItem(item: Item, isFirst: Boolean, isLast: Boolean): View {
        val color = if (item.isSelected) accent else cardColor
        val contentColor = ExpressivePopup.contrastingColor(color)
        val outer = min(panelRadius, 20.dpToPx(resources).toFloat())
        val inner = min(panelRadius, 4.dpToPx(resources).toFloat())
        val top = if (isFirst || item.isSelected) outer else inner
        val bottom = if (isLast || item.isSelected) outer else inner
        val card = GradientDrawable().apply {
            setColor(color)
            cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        }
        val view = LinearLayout(context)
        view.gravity = Gravity.CENTER_VERTICAL
        view.minimumHeight = 56.dpToPx(resources)
        view.setPadding(20.dpToPx(resources), 8.dpToPx(resources), 16.dpToPx(resources), 8.dpToPx(resources))
        view.background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(contentColor, 40)), card, null)
        view.addView(createText(item.title, 16f, contentColor), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (item.isSelected) {
            val check = ImageView(context)
            check.setImageResource(R.drawable.ic_setup_check)
            check.setColorFilter(contentColor)
            val size = 24.dpToPx(resources)
            view.addView(check, LinearLayout.LayoutParams(size, size).apply { marginStart = 12.dpToPx(resources) })
        }
        view.contentDescription = item.title
        view.isSelected = item.isSelected
        view.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = RadioButton::class.java.name
                info.isCheckable = true
                @Suppress("deprecation") // replacement needs API 36
                info.isChecked = item.isSelected
            }
        }
        return view
    }

    private fun createText(text: String, size: Float, color: Int) = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        typeface = KeyboardTypeface.customTypeface() ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()
    }
}
