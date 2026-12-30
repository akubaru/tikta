// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.common.LocaleUtils
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.common.splitOnWhitespace
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.IntentUtils
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.dictionaryChanges
import helium314.keyboard.latin.utils.getDictionaryLocales
import helium314.keyboard.latin.utils.getMissingDictionaryLocales
import helium314.keyboard.latin.utils.getUsedDictionaryLocales
import helium314.keyboard.latin.utils.htmlToAnnotated
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.latin.utils.withHtmlLink
import helium314.keyboard.settings.SearchScreen
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.DictionaryDialog
import helium314.keyboard.settings.dictionaryFilePicker
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.IconAccent
import helium314.keyboard.settings.preferences.LocalIconAccent
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SettingsGroup
import helium314.keyboard.settings.preferences.SettingsItem
import java.io.File
import java.util.Locale

@Composable
fun DictionaryScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val (used, missing, builtIn) = remember(dictionaryChanges) {
        val installed = getDictionaryLocales(ctx)
        val missing = getMissingDictionaryLocales(ctx, installed)
        val used = getUsedDictionaryLocales(installed + missing, ctx)
        val rest = (installed - used.toSet()).sortedBy { it.localizedDisplayName(ctx.resources) }
        Triple(used, missing, rest)
    }
    val downloadable = missing - used.toSet()
    var selectedLocale: Locale? by remember { mutableStateOf(null) }
    var showAddDictDialog by remember { mutableStateOf(false) }
    var showBuiltIn by rememberSaveable { mutableStateOf(false) }
    val dictPicker = dictionaryFilePicker(selectedLocale)
    val row = @Composable { locale: Locale -> DictionaryLocaleRow(locale, locale in missing) { selectedLocale = locale } }
    SearchScreen(
        onClickBack = onClickBack,
        title = { Text(stringResource(R.string.dictionary_settings_category)) },
        filteredItems = { term ->
            (used + downloadable + builtIn).filter { loc ->
                loc.localizedDisplayName(ctx.resources).replace("(", "")
                    .splitOnWhitespace().any { it.startsWith(term, true) }
            }
        },
        itemContent = { row(it) },
        content = {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
                containerColor = Color.Transparent
            ) { innerPadding ->
                Column(Modifier.verticalScroll(rememberScrollState()).padding(innerPadding)) {
                    if (used.isNotEmpty())
                        SettingsGroup(stringResource(R.string.dictionary_my_languages)) {
                            used.forEach { SettingsItem(it == used.first()) { row(it) } }
                        }
                    CompositionLocalProvider(LocalIconAccent provides IconAccent.TERTIARY) {
                        SettingsGroup(stringResource(R.string.dictionary_add_more)) {
                            downloadable.forEach { SettingsItem(it == downloadable.first()) { row(it) } }
                            SettingsItem(downloadable.isEmpty()) {
                                Preference(
                                    name = stringResource(R.string.add_new_dictionary_title),
                                    description = stringResource(R.string.dictionary_from_file_summary),
                                    icon = R.drawable.ic_plus,
                                    onClick = { showAddDictDialog = true }
                                )
                            }
                        }
                    }
                    if (builtIn.isNotEmpty())
                        CompositionLocalProvider(LocalIconAccent provides IconAccent.SECONDARY) {
                            SettingsGroup {
                                SettingsItem(true) {
                                    Preference(
                                        name = stringResource(R.string.dictionary_other_built_in),
                                        description = stringResource(R.string.dictionary_other_built_in_summary, builtIn.size),
                                        icon = R.drawable.ic_dictionary,
                                        onClick = { showBuiltIn = !showBuiltIn }
                                    ) {
                                        Icon(painterResource(R.drawable.ic_arrow_left), null, Modifier.rotate(if (showBuiltIn) 90f else -90f))
                                    }
                                }
                                if (showBuiltIn)
                                    builtIn.forEach { SettingsItem(false) { row(it) } }
                            }
                        }
                }
            }
        }
    )
    if (showAddDictDialog) {
        ConfirmationDialog(
            onDismissRequest = { showAddDictDialog = false },
            onConfirmed = {
                val intent = IntentUtils.getResolvableTypeIntent(ctx, "*/*")
                    .setAction(Intent.ACTION_OPEN_DOCUMENT)
                dictPicker.launch(intent)
            },
            title = { Text(stringResource(R.string.add_new_dictionary_title)) },
            content = {
                val link = stringResource(R.string.dictionary_link_text).withHtmlLink(Links.DICTIONARY_URL)
                val addDictString = stringResource(R.string.add_dictionary, link)
                Text(addDictString.htmlToAnnotated())
            }
        )
    }
    if (selectedLocale != null) {
        DictionaryDialog(
            onDismissRequest = { selectedLocale = null },
            locale = selectedLocale!!
        )
    }
}

@Composable
private fun DictionaryLocaleRow(locale: Locale, isMissing: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val (dicts, hasInternal) = remember(locale, dictionaryChanges) { getUserAndInternalDictionaries(ctx, locale) }
    val types = dicts.mapTo(mutableListOf()) { it.name.substringBefore("_${DictionaryInfoUtils.USER_DICTIONARY_SUFFIX}") }
    if (hasInternal && Dictionary.TYPE_MAIN !in types)
        types.add(Dictionary.TYPE_MAIN)
    types.sortBy { it != Dictionary.TYPE_MAIN }
    Preference(
        name = locale.localizedDisplayName(LocalResources.current),
        description = if (isMissing) stringResource(R.string.dictionary_not_installed)
            else types.map { dictionaryTypeName(it) }.joinToString(" \u2022 "),
        icon = if (isMissing) R.drawable.ic_download else R.drawable.ic_dictionary,
        onClick = onClick
    )
}

/** a name that tells what the dictionary is used for */
@Composable
fun dictionaryTypeName(type: String) = when (type) {
    Dictionary.TYPE_MAIN -> stringResource(R.string.dictionary_type_main)
    "emoji" -> stringResource(R.string.dictionary_type_emoji)
    else -> type
}

/** @return list of user dictionary files and whether an internal dictionary exists */
fun getUserAndInternalDictionaries(context: Context, locale: Locale): Pair<List<File>, Boolean> {
    val userDicts = mutableListOf<File>()
    var hasInternalDict = false
    val userLocaleDir = DictionaryInfoUtils.getCacheDirectoryForLocale(locale, context)?.let { File(it) }
    if (userLocaleDir?.exists() == true && userLocaleDir.isDirectory) {
        userLocaleDir.listFiles()?.forEach {
            if (it.name.endsWith(DictionaryInfoUtils.USER_DICTIONARY_SUFFIX))
                userDicts.add(it)
            else if (it.name.startsWith(DictionaryInfoUtils.MAIN_DICT_PREFIX))
                hasInternalDict = true
        }
    }
    if (hasInternalDict)
        return userDicts to true
    val internalDicts = DictionaryInfoUtils.getAssetsDictionaryList(context) ?: return userDicts to false
    val best = LocaleUtils.getBestMatch(locale, internalDicts.toList()) {
        DictionaryInfoUtils.extractLocaleFromAssetsDictionaryFile(it)
    }
    return userDicts to (best != null)
}

@Preview
@Composable
private fun Preview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            DictionaryScreen { }
        }
    }
}
