// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.latin.gesture.GlideTyping
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.BackupRestorePreference
import helium314.keyboard.settings.preferences.AppLanguagePreference
import helium314.keyboard.settings.preferences.IconAccent
import helium314.keyboard.settings.preferences.LocalIconAccent
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SettingsGroup
import helium314.keyboard.settings.preferences.SettingsItem
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.screens.gesturedata.END_DATE_EPOCH_MILLIS
import helium314.keyboard.settings.screens.gesturedata.TWO_WEEKS_IN_MILLIS

@Composable
fun MainSettingsScreen(
    onClickAbout: () -> Unit,
    onClickTextCorrection: () -> Unit,
    onClickPreferences: () -> Unit,
    onClickToolbar: () -> Unit,
    onClickGestureTyping: () -> Unit,
    onClickDataGathering: () -> Unit,
    onClickAdvanced: () -> Unit,
    onClickTheme: () -> Unit,
    onClickAppearance: () -> Unit,
    onClickLanguage: () -> Unit,
    onClickLayouts: () -> Unit,
    onClickDictionaries: () -> Unit,
    onClickBack: () -> Unit,
) {
    val enabledSubtypes = SubtypeSettings.getEnabledSubtypes(true)
    @Composable
    fun Screen(title: Int, icon: Int, description: String? = null, onClick: () -> Unit) =
        Preference(stringResource(title), onClick, description = description, icon = icon) { NextScreenIcon() }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.ime_settings),
        settings = emptyList(),
        showSearchBar = true
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
            containerColor = Color.Transparent
        ) { innerPadding ->
            Column(
                Modifier.verticalScroll(rememberScrollState()).then(Modifier.padding(innerPadding))
            ) {
                MenuGroup(R.string.settings_group_typing, IconAccent.PRIMARY, listOfNotNull(
                    { Screen(R.string.language_and_layouts_title, R.drawable.ic_settings_languages,
                        enabledSubtypes.joinToString(", ") { it.displayName() }, onClickLanguage) },
                    { Screen(R.string.settings_screen_preferences, R.drawable.ic_settings_preferences, onClick = onClickPreferences) },
                    if (!GlideTyping.isPossible) null else {
                        { Screen(R.string.settings_screen_gesture, R.drawable.ic_settings_gesture, onClick = onClickGestureTyping) }
                    },
                    // we don't even show the menu if data gathering phase ended more than 2 weeks ago
                    if (!JniUtils.sHaveGestureLib || System.currentTimeMillis() >= END_DATE_EPOCH_MILLIS + TWO_WEEKS_IN_MILLIS) null else {
                        { Screen(R.string.gesture_data_screen, R.drawable.ic_settings_gesture, onClick = onClickDataGathering) }
                    },
                    { Screen(R.string.settings_screen_correction, R.drawable.ic_settings_correction, onClick = onClickTextCorrection) },
                    { Screen(R.string.dictionary_settings_category, R.drawable.ic_dictionary, onClick = onClickDictionaries) },
                ))
                MenuGroup(R.string.settings_group_look, IconAccent.TERTIARY, listOf(
                    { Screen(R.string.settings_screen_theme, R.drawable.ic_settings_appearance, onClick = onClickTheme) },
                    { Screen(R.string.settings_screen_size_font, R.drawable.ic_settings_size, onClick = onClickAppearance) },
                    { Screen(R.string.settings_screen_toolbar, R.drawable.ic_settings_toolbar, onClick = onClickToolbar) },
                    { Screen(R.string.settings_screen_secondary_layouts, R.drawable.ic_settings_layout, onClick = onClickLayouts) },
                ))
                MenuGroup(R.string.settings_group_other, IconAccent.SECONDARY, listOf(
                    { AppLanguagePreference(stringResource(R.string.app_language), R.drawable.ic_settings_app_language) },
                    { BackupRestorePreference(stringResource(R.string.backup_restore_title), R.drawable.ic_settings_backup) },
                    { Screen(R.string.settings_screen_advanced, R.drawable.ic_settings_advanced, onClick = onClickAdvanced) },
                    { Screen(R.string.settings_screen_about, R.drawable.ic_settings_about, onClick = onClickAbout) },
                ))
            }
        }
    }
}

@Composable
private fun MenuGroup(@StringRes title: Int, accent: IconAccent, items: List<@Composable () -> Unit>) {
    CompositionLocalProvider(LocalIconAccent provides accent) {
        SettingsGroup(stringResource(title)) {
            items.forEachIndexed { i, item -> SettingsItem(i == 0, item) }
        }
    }
}

@Preview
@Composable
private fun PreviewScreen() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            MainSettingsScreen({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
    }
}
