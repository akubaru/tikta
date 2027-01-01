// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.os.Build
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.Theme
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
import helium314.keyboard.settings.preferences.KeyCorners
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.PreferenceCategory
import helium314.keyboard.settings.preferences.SettingsGroup
import helium314.keyboard.settings.preferences.SettingsItem
import helium314.keyboard.settings.preferences.ThemePreview
import helium314.keyboard.settings.preferences.TryKeyboardField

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

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_theme),
        settings = emptyList(),
        header = { TryKeyboardField() }
    ) {
        ScrollingContent {
            val selectedColors = remember(changes, selected, isNight) { KeyboardTheme.getPreviewColors(selected, colorContext, isNight) }
            val image = remember(changes, isNight) { Settings.readUserBackgroundImage(ctx, isNight) }
            Crossfade(selectedColors, Modifier.align(Alignment.CenterHorizontally)) {
                ThemePreview(it, corners, Modifier
                    .padding(horizontal = 16.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .aspectRatio(1.6f)
                    .clip(RoundedCornerShape(28.dp)), true, image)
            }
            Spacer(Modifier.height(16.dp))
            if (separateNight) {
                DayNightButtons(nightSelected) { nightSelected = it }
                Spacer(Modifier.height(12.dp))
            }

            val userThemes = KeyboardTheme.getUserThemeNames(prefs)
            val defaultThemes = KeyboardTheme.getAvailableDefaultColors(prefs, isNight)
            if (selected !in defaultThemes) userThemes.add(selected) // there may be no settings for a user theme
            val themes = (defaultThemes + userThemes).sortedByDescending { it == KeyboardTheme.THEME_DYNAMIC }
            PreviewGrid(stringResource(R.string.theme_colors), 104, themes, selected, {
                prefs.edit { putString(colorKey, it) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }, { it.getStringResourceOrName("theme_name_", ctx) }) { theme ->
                val colors = remember(changes, theme, isNight) { KeyboardTheme.getPreviewColors(theme, colorContext, isNight) }
                ThemePreview(colors, corners, Modifier.fillMaxWidth().aspectRatio(1.45f))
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

            if (style == KeyboardTheme.STYLE_EXPRESSIVE)
                PreviewGrid(stringResource(R.string.key_shape), 80, KEY_SHAPES.keys.toList(), shape, {
                    prefs.edit { putString(Settings.PREF_KEY_SHAPE, it) }
                    KeyboardSwitcher.getInstance().setThemeNeedsReload()
                }, { ctx.getString(KEY_SHAPES[it]!!) }) {
                    KeyShapePreview(KeyCorners.of(style, it))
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
    R.string.theme_style,
    Settings.PREF_THEME_STYLE,
    Settings.PREF_THEME_KEY_BORDERS,
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && style == KeyboardTheme.STYLE_EXPRESSIVE)
        Settings.PREF_CONTRAST_FUNCTIONAL_KEYS else null,
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        Settings.PREF_THEME_DAY_NIGHT else null,
    Settings.PREF_NAVBAR_COLOR,
    R.string.theme_icons,
    Settings.PREF_ICON_STYLE,
    Settings.PREF_ACCENT_SHIFTED_ICON,
    Settings.PREF_CUSTOM_ICON_NAMES,
    R.string.theme_background,
    SettingsWithoutKey.BACKGROUND_IMAGE,
    SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
)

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
private fun DayNightButtons(night: Boolean, onSelect: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        listOf(R.string.theme_when_light, R.string.theme_when_dark).forEachIndexed { i, text ->
            SegmentedButton(
                selected = night == (i == 1),
                onClick = { onSelect(i == 1) },
                shape = SegmentedButtonDefaults.itemShape(i, 2),
                colors = SegmentedButtonDefaults.colors(inactiveContainerColor = MaterialTheme.colorScheme.surfaceBright)
            ) { Text(stringResource(text)) }
        }
    }
}

/** Pictures with a name, in columns that are at least [minWidth] dp wide if there is enough space for three of them. */
@Composable
private fun PreviewGrid(
    title: String,
    minWidth: Int,
    items: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    getName: (String) -> String,
    picture: @Composable (String) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
        PreferenceCategory(title)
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
private fun KeyShapePreview(corners: KeyCorners) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().aspectRatio(1.3f).background(colors.surfaceContainerHigh).padding(10.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val gap = size.width * 0.07f
            val height = (size.height - gap) / 2
            fun key(x: Float, y: Float, width: Float, corner: Float, color: Color) = drawRoundRect(
                color, Offset(x, y), Size(width, height), CornerRadius(minOf(corner * height, width / 2, height / 2))
            )
            val width = (size.width - 2 * gap) / 3
            for (i in 0..2) key(i * (width + gap), 0f, width, corners.normal, colors.surfaceBright)
            key(0f, height + gap, 2 * width + gap, corners.functional, colors.secondaryContainer)
            key(2 * (width + gap), height + gap, width, corners.accented, colors.primary)
        }
    }
}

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
