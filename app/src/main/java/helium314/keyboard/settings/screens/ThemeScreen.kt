// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.dialogs.ColorThemePickerDialog
import helium314.keyboard.settings.groupSettings
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.isWideScreen
import helium314.keyboard.settings.preferences.KeyCorners
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.PreferenceCategory
import helium314.keyboard.settings.preferences.PreviewIcons
import helium314.keyboard.settings.preferences.SettingsGroup
import helium314.keyboard.settings.preferences.SettingsItem
import helium314.keyboard.settings.preferences.ThemePreview
import helium314.keyboard.settings.preferences.TryKeyboardField
import helium314.keyboard.settings.preferences.previewBackground
import helium314.keyboard.settings.preferences.previewColor
import java.util.Locale

/** Everything about the look of the keyboard. Colors and key shape are selected by tapping on pictures. */
@Composable
fun ThemeScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    // reading the value is necessary for updating after preference changes
    val changes = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value ?: 0

    val style = prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE)!!
    val shape = prefs.getString(Settings.PREF_KEY_SHAPE, Defaults.PREF_KEY_SHAPE)!!
    val separateNight = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            && prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
    val systemNight = ResourceUtils.isNight(ctx.resources)
    var nightSelected by rememberSaveable { mutableStateOf(systemNight) }
    val isNight = separateNight && nightSelected
    val colorKey = if (isNight) Settings.PREF_THEME_COLORS_NIGHT else Settings.PREF_THEME_COLORS
    val colorDefault = if (isNight) Defaults.PREF_THEME_COLORS_NIGHT else Defaults.PREF_THEME_COLORS
    val selected = prefs.getString(colorKey, colorDefault)!!
    val corners = KeyCorners.of(style, shape)
    // without separate colors for night, dynamic colors still follow the system
    val colorContext = remember(isNight, separateNight) { if (separateNight) Settings.getDayNightContext(ctx, isNight) else ctx }

    val selectedColors = remember(changes, selected, isNight) { KeyboardTheme.getPreviewColors(selected, colorContext, isNight) }
    val image = remember(changes, isNight) { Settings.readUserBackgroundImage(ctx, isNight) }
    val icons = remember(changes) { PreviewIcons(ctx) }
    val preview = @Composable { modifier: Modifier ->
        Crossfade(selectedColors, modifier.testTag("preview")) {
            ThemePreview(it, corners, Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(16.dp)), true, image, icons)
        }
    }
    val themeName = @Composable {
        Text(selected.getStringResourceOrName("theme_name_", ctx), style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_theme),
        settings = emptyList()
    ) {
        PinnedPreview(
            // the actual keyboard shows the same, and there isn't enough space for both
            keyboardShowsSame = nightSelected == systemNight || !separateNight,
            preview = preview,
            name = themeName,
            modeButtons = if (separateNight) { { vertical -> DayNightButtons(nightSelected, vertical) { nightSelected = it } } } else null
        ) {
            TryKeyboardField()
            val userThemes = KeyboardTheme.getUserThemeNames(prefs)
            val defaultThemes = KeyboardTheme.getAvailableDefaultColors(prefs, isNight)
            if (selected !in defaultThemes) userThemes.add(selected) // there may be no settings for a user theme
            val themes = (defaultThemes + userThemes).sortedByDescending { it == KeyboardTheme.THEME_DYNAMIC }
            PreviewGrid(stringResource(R.string.theme_colors), 104, themes, selected, {
                prefs.edit { putString(colorKey, it) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }, { it.getStringResourceOrName("theme_name_", ctx) }) { theme ->
                val colors = remember(changes, theme, isNight) { KeyboardTheme.getPreviewColors(theme, colorContext, isNight) }
                ThemePreview(colors, corners, Modifier.fillMaxWidth().aspectRatio(1.45f), icons = icons)
            }
            SettingsGroup {
                if (selected in userThemes)
                    SettingsItem(true) {
                        Preference(stringResource(R.string.theme_edit, selected), {
                            SettingsDestination.navigateTo((if (isNight) SettingsDestination.ColorsNight else SettingsDestination.Colors) + selected)
                        }) { NextScreenIcon() }
                    }
                SettingsItem(selected !in userThemes) {
                    var showDialog by rememberSaveable { mutableStateOf(false) }
                    Preference(stringResource(R.string.theme_manage), { showDialog = true }, description = stringResource(R.string.theme_manage_summary))
                    if (showDialog)
                        ColorThemePickerDialog({ showDialog = false }, SettingsActivity.settingsContainer[colorKey]!!, isNight, colorDefault, true)
                }
            }

            // the shape is only used for expressive style, so style and shape are a single choice for the user
            val isExpressive = style == KeyboardTheme.STYLE_EXPRESSIVE
            val styleColors = remember(changes, selected, isNight) {
                KeyboardTheme.STYLES.associateWith { KeyboardTheme.getPreviewColors(selected, colorContext, isNight, it) }
            }
            PreviewGrid(stringResource(R.string.key_style), 80, KEY_SHAPES.keys.toList(), if (isExpressive) shape else null, {
                prefs.edit { putString(Settings.PREF_KEY_SHAPE, it) }
                KeyboardTheme.setThemeStyle(prefs, KeyboardTheme.STYLE_EXPRESSIVE)
            }, { ctx.getString(KEY_SHAPES[it]!!) }, KeyboardTheme.STYLE_EXPRESSIVE.getStringResourceOrName("style_name_", ctx)) {
                KeyShapePreview(KeyCorners.of(KeyboardTheme.STYLE_EXPRESSIVE, it), styleColors[KeyboardTheme.STYLE_EXPRESSIVE]!!)
            }
            PreviewGrid(null, 80, KeyboardTheme.STYLES.filter { it != KeyboardTheme.STYLE_EXPRESSIVE }, style, {
                KeyboardTheme.setThemeStyle(prefs, it)
            }, { it.getStringResourceOrName("style_name_", ctx) }, stringResource(R.string.key_style_classic)) {
                KeyShapePreview(KeyCorners.of(it, shape), styleColors[it]!!)
            }

            val iconStyle = prefs.getString(Settings.PREF_ICON_STYLE, Defaults.PREF_ICON_STYLE(prefs))!!
            PreviewGrid(stringResource(R.string.icon_style), 80, KeyboardTheme.ICON_STYLES.toList(), iconStyle, {
                prefs.edit { putString(Settings.PREF_ICON_STYLE, it) }
                KeyboardIconsSet.needsReload = true
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }, { it.getStringResourceOrName("style_name_", ctx) }) {
                IconStylePreview(it)
            }

            groupSettings(themeSettings(style)).forEach { (title, items) ->
                SettingsGroup(title?.let { stringResource(it) }) {
                    items.filterNotNull().forEachIndexed { i, item ->
                        SettingsItem(i == 0) { SettingsActivity.settingsContainer[item]?.Preference() }
                    }
                }
            }
        }
    }
}

private val KEY_SHAPES = linkedMapOf(
    KeyboardTheme.KEY_SHAPE_ROUND to R.string.key_shape_round,
    KeyboardTheme.KEY_SHAPE_SOFT to R.string.key_shape_soft,
    KeyboardTheme.KEY_SHAPE_SQUARE to R.string.key_shape_square,
    KeyboardTheme.KEY_SHAPE_MIXED to R.string.key_shape_mixed,
)

/** the settings below the pictures */
internal fun themeSettings(style: String): List<Any?> = listOf(
    R.string.theme_more,
    Settings.PREF_THEME_KEY_BORDERS,
    if (style == KeyboardTheme.STYLE_EXPRESSIVE) Settings.PREF_TYPING_ANIMATION else null,
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && style == KeyboardTheme.STYLE_EXPRESSIVE)
        Settings.PREF_CONTRAST_FUNCTIONAL_KEYS else null,
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        Settings.PREF_THEME_DAY_NIGHT else null,
    Settings.PREF_NAVBAR_COLOR,
    R.string.theme_icons,
    Settings.PREF_ACCENT_SHIFTED_ICON,
    Settings.PREF_CUSTOM_ICON_NAMES,
    R.string.theme_background,
    SettingsWithoutKey.BACKGROUND_IMAGE,
    SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
)

/** Shows the [preview] in a place where it stays visible while scrolling through the [content]. */
@Composable
private fun PinnedPreview(
    keyboardShowsSame: Boolean,
    preview: @Composable (Modifier) -> Unit,
    name: @Composable () -> Unit,
    modeButtons: @Composable ((vertical: Boolean) -> Unit)?,
    content: @Composable ColumnScope.() -> Unit
) {
    if (isWideScreen()) {
        // not enough height for showing it above
        Row {
            Column(Modifier.weight(0.38f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                preview(Modifier)
                if (modeButtons != null) modeButtons(false)
                else name()
            }
            Box(Modifier.weight(0.62f)) { ScrollingContent(content) }
        }
        return
    }
    // isImeVisible is not reliable when opening the screen
    val isKeyboardShown = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column {
        AnimatedContent(isKeyboardShown && keyboardShowsSame) { hidePreview ->
            if (hidePreview) {
                if (modeButtons != null)
                    Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) { modeButtons(false) }
            } else Row(
                Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).height(PREVIEW_HEIGHT),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                preview(Modifier.width(PREVIEW_HEIGHT * 1.6f))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    name()
                    modeButtons?.invoke(true)
                }
            }
        }
        ScrollingContent(content)
    }
}

private val PREVIEW_HEIGHT = 132.dp

@Composable
private fun ScrollingContent(content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
        containerColor = Color.Transparent
    ) { innerPadding ->
        Column(Modifier.verticalScroll(rememberScrollState()).then(Modifier.padding(innerPadding)), content = content)
    }
}

@Composable
private fun DayNightButtons(night: Boolean, vertical: Boolean, onSelect: (Boolean) -> Unit) {
    val button = @Composable { isNight: Boolean, modifier: Modifier ->
        val selected = night == isNight
        val colors = MaterialTheme.colorScheme
        val background by animateColorAsState(if (selected) colors.primary else colors.surfaceBright)
        val corner by animateDpAsState(if (selected) 20.dp else 8.dp)
        Box(
            modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton) { onSelect(isNight) },
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(if (isNight) R.string.theme_when_dark else R.string.theme_when_light),
                Modifier.fillMaxWidth().background(background, RoundedCornerShape(corner)).padding(horizontal = 8.dp, vertical = 10.dp),
                color = if (selected) colors.onPrimary else colors.onSurface,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (vertical)
        Column(Modifier.selectableGroup()) {
            button(false, Modifier)
            button(true, Modifier)
        }
    else
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            button(false, Modifier.weight(1f))
            button(true, Modifier.weight(1f))
        }
}

/** Pictures with a name, in columns that are at least [minWidth] dp wide if there is enough space for three of them. */
@Composable
private fun PreviewGrid(
    title: String?,
    minWidth: Int,
    items: List<String>,
    selected: String?,
    onSelect: (String) -> Unit,
    getName: (String) -> String,
    subtitle: String? = null,
    picture: @Composable (String) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
        if (title != null)
            PreferenceCategory(title)
        if (subtitle != null)
            Text(subtitle, Modifier.padding(start = 12.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
        BoxWithConstraints {
            val columns = (maxWidth.value / (minWidth + 8)).toInt().coerceIn(3, 8)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { item ->
                            PreviewCard(getName(item), item == selected, { onSelect(item) }, Modifier.weight(1f)) { picture(item) }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCard(name: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier, picture: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val bounce = spring<Float>(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, bounce)
    val badge by animateFloatAsState(if (selected) 1f else 0f, bounce)
    val corner by animateDpAsState(if (selected) 24.dp else 16.dp)
    val shape = RoundedCornerShape(corner)
    Column(
        modifier.scale(scale).clip(RoundedCornerShape(16.dp))
            .selectable(selected, interactions, null, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            Surface(
                shape = shape,
                border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
                content = picture
            )
            if (selected) Box(Modifier.matchParentSize().border(3.dp, colors.primary, shape))
            if (badge > 0.01f)
                Box(Modifier.align(Alignment.TopEnd).padding(6.dp).scale(badge).size(24.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_setup_check), null, Modifier.size(16.dp), colors.onPrimary)
                }
        }
        Text(
            name,
            Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
            color = if (selected) colors.primary else colors.onSurface,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** two letter keys above space bar and enter */
@Composable
private fun KeyShapePreview(corners: KeyCorners, colors: Colors) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.3f).background(previewBackground(colors)).padding(10.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val gap = size.width * 0.07f
            val height = (size.height - gap) / 2
            fun key(x: Float, y: Float, width: Float, corner: Float, color: Color) = drawRoundRect(
                color, Offset(x, y), Size(width, height), CornerRadius(minOf(corner * height, width / 2, height / 2))
            )
            val width = (size.width - 2 * gap) / 3
            for (i in 0..2) key(i * (width + gap), 0f, width, corners.normal, previewColor(colors, ColorType.KEY_BACKGROUND))
            key(0f, height + gap, 2 * width + gap, corners.functional, previewColor(colors, ColorType.FUNCTIONAL_KEY_BACKGROUND))
            key(2 * (width + gap), height + gap, width, corners.accented, previewColor(colors, ColorType.ACTION_KEY_BACKGROUND))
        }
    }
}

@Composable
private fun IconStylePreview(iconStyle: String) {
    val colors = MaterialTheme.colorScheme
    val icons = remember(iconStyle) { KeyboardIconsSet.getIconIds(iconStyle) }
    Column(
        Modifier.fillMaxWidth().aspectRatio(1.3f).background(colors.surfaceContainerHigh).padding(8.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        PREVIEW_ICONS.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { name ->
                    val icon = icons[name]
                    if (icon == null) Spacer(Modifier.size(22.dp))
                    else Icon(painterResource(icon), null, Modifier.size(22.dp), colors.onSurface)
                }
            }
        }
    }
}

// there is no second icon because the check mark is shown in this corner
private val PREVIEW_ICONS = listOf(KeyboardIconsSet.NAME_DELETE_KEY, null,
    ToolbarKey.EMOJI.name.lowercase(Locale.US), ToolbarKey.CLIPBOARD.name.lowercase(Locale.US))

@Preview
@Composable
private fun PreviewScreen() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            ThemeScreen { }
        }
    }
}
