// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import androidx.annotation.DrawableRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.AppLanguage
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.dialogs.ListPickerDialog

/** SettingsActivity notices the changed setting and restarts itself with the new language */
@Composable
fun AppLanguagePreference(title: String, @DrawableRes icon: Int? = null) {
    val ctx = LocalContext.current
    var showDialog by rememberSaveable { mutableStateOf(false) }
    // languages are shown in their own language, so they can be found after choosing a wrong one
    val items = listOf(
        "English" to AppLanguage.ENGLISH,
        "Indonesia" to AppLanguage.INDONESIAN,
        stringResource(R.string.app_language_system) to AppLanguage.SYSTEM,
    )
    val selected = items.firstOrNull { it.second == AppLanguage.get(ctx) }
    Preference(
        name = title,
        description = selected?.first,
        icon = icon,
        onClick = { showDialog = true }
    )
    if (showDialog)
        ListPickerDialog(
            onDismissRequest = { showDialog = false },
            items = items,
            onItemSelected = { ctx.prefs().edit { putString(Settings.PREF_APP_LANGUAGE, it.second) } },
            selectedItem = selected,
            title = { Text(title) },
            getItemName = { it.first },
        )
}
