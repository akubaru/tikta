// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin.utils

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.core.content.edit
import helium314.keyboard.compat.locale
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.common.LocaleUtils
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.screens.getUserAndInternalDictionaries
import java.io.File
import java.util.Locale

private val INDONESIAN = "id".constructLocale()

/** Changes when the user adds or removes a dictionary, so the settings can show the current state */
var dictionaryChanges by mutableIntStateOf(0)

class DownloadableDictionary(val type: String, val name: String, val link: String)

fun getDownloadableDictionaries(locale: Locale, context: Context) = getKnownDictionariesForLocale(locale, context)
    .map { (name, link) -> DownloadableDictionary(name.substringBefore(": "), name.substringAfter(": "), link) }

/** locales in [all] that are used in an enabled language, or that have a dictionary added by the user */
fun getUsedDictionaryLocales(all: Collection<Locale>, context: Context): List<Locale> {
    val enabled = SubtypeSettings.getEnabledSubtypes(true)
        .flatMap { listOf(it.locale()) + getSecondaryLocales(it.extraValue) }.distinct()
    // only use other regions if there is no exact match
    val used = enabled.flatMapTo(LinkedHashSet()) { locale ->
        all.filter { it == locale }.ifEmpty { all.filter { it.language == locale.language } }
    }
    all.filterTo(used) { getUserAndInternalDictionaries(context, it).first.isNotEmpty() }
    return used.toList()
}

/** locales without dictionary that should be shown anyway, so the user can find and download a dictionary */
fun getMissingDictionaryLocales(context: Context, available: Collection<Locale>): List<Locale> {
    val languages = available.mapTo(HashSet()) { it.language }
    return (SubtypeSettings.getEnabledSubtypes(true).map { it.locale() } + INDONESIAN)
        .filter { it.language !in languages && getKnownDictionariesForLocale(it, context).isNotEmpty() }
        .distinctBy { it.language }
}

fun getDictionaryLocales(context: Context): MutableSet<Locale> {
    val locales = HashSet<Locale>()

    // get cached dictionaries: extracted or user-added dictionaries
    DictionaryInfoUtils.getCacheDirectories(context).forEach { directory ->
        if (!hasAnythingOtherThanExtractedMainDictionary(directory)) return@forEach
        val locale = DictionaryInfoUtils.getWordListIdFromFileName(directory.name).constructLocale()
        locales.add(locale)
    }
    // get assets dictionaries
    val assetsDictionaryList = DictionaryInfoUtils.getAssetsDictionaryList(context)
    if (assetsDictionaryList != null) {
        for (dictionary in assetsDictionaryList) {
            locales.add(DictionaryInfoUtils.extractLocaleFromAssetsDictionaryFile(dictionary))
        }
    }
    return locales
}

@Composable
fun MissingDictionaryDialog(onDismissRequest: () -> Unit, locale: Locale) {
    val prefs = LocalContext.current.prefs()
    if (prefs.getBoolean(Settings.PREF_DONT_SHOW_MISSING_DICTIONARY_DIALOG, Defaults.PREF_DONT_SHOW_MISSING_DICTIONARY_DIALOG)) {
        onDismissRequest()
        return
    }
    val availableDicts = createDictionaryTextAnnotated(locale)
    val repositoryLink = stringResource(R.string.dictionary_link_text).withHtmlLink(Links.DICTIONARY_URL)
    val dictUrl = if (locale.language == INDONESIAN.language) Links.INDONESIAN_DICTIONARY
        else "${Links.DICTIONARY_URL}${Links.DICTIONARY_DOWNLOAD_SUFFIX}dictionaries/main_$locale.dict"
    val dictionaryLink = stringResource(R.string.dictionary_link_text).withHtmlLink(dictUrl)
    val message = stringResource(R.string.no_dictionary_message, repositoryLink, locale.toString(), dictionaryLink)
    var annotatedString = message.htmlToAnnotated()
    if (availableDicts.isNotEmpty())
        annotatedString += AnnotatedString("\n") + availableDicts

    ConfirmationDialog(
        onDismissRequest = onDismissRequest,
        cancelButtonText = stringResource(R.string.dialog_close),
        onConfirmed = { prefs.edit { putBoolean(Settings.PREF_DONT_SHOW_MISSING_DICTIONARY_DIALOG, true) } },
        confirmButtonText = stringResource(R.string.no_dictionary_dont_show_again_button),
        content = { Text(annotatedString) }
    )
}

/** if dictionaries for [locale] or language are available returns links to them */
@Composable
fun createDictionaryTextAnnotated(locale: Locale): AnnotatedString {
    val context = LocalContext.current
    val knownDicts = getKnownDictionariesForLocale(locale, context)
    if (knownDicts.isEmpty()) return AnnotatedString("")
    val knownDictLinks = knownDicts.map { (name, link) ->
        "<li>${name.withHtmlLink(link)}</li>"
    }
    return "<ul>${knownDictLinks.joinToString("\n")}</ul>".htmlToAnnotated()
}

/** returns a pair of dictionary description and link for each dictionary  */
fun getKnownDictionariesForLocale(locale: Locale, context: Context): List<Pair<String, String>> {
    val knownDicts = mutableListOf<Pair<String, String>>()
    if (locale.language == INDONESIAN.language) // not in the dictionaries repository
        knownDicts.add("main: ${INDONESIAN.getDisplayName(context.resources.configuration.locale())} (Tikta)" to Links.INDONESIAN_DICTIONARY)
    context.assets.open("dictionaries_in_dict_repo.txt").reader().forEachLine {
        if (it.isBlank()) return@forEachLine
        if (it.startsWith("cldr,")) {
            val localeString = it.substringAfter("cldr,")
            val dictLocale = localeString.constructLocale()
            if (LocaleUtils.getMatchLevel(locale, dictLocale) < LocaleUtils.LOCALE_GOOD_MATCH) return@forEachLine
            val dictBaseUrl = Links.DICTIONARY_URL + Links.DICTIONARY_DOWNLOAD_SUFFIX + Links.DICTIONARY_EMOJI_CLDR_SUFFIX
            val dictLink = dictBaseUrl + "emoji" + "_" + localeString + ".dict"
            val dictString = "emoji: ${dictLocale.getDisplayName(context.resources.configuration.locale())}"
            knownDicts.add(dictString to dictLink)
            return@forEachLine
        }

        val (type, rest) = it.split("_", limit = 2)
        val localeString = rest.substringBefore("__")
        val extra = if (localeString == rest) null else rest.substringAfter("__")
        // we use a locale string here because that's in the dictionaries repo
        // ideally the repo would switch to language tag, but not sure how this is handled in the dictionary header
        // further, the dicts in the dictionaries repo should be compatible with other AOSP-based keyboards
        val dictLocale = localeString.constructLocale()
        if (LocaleUtils.getMatchLevel(locale, dictLocale) < LocaleUtils.LOCALE_GOOD_MATCH) return@forEachLine
        val rawDictString = "$type: ${dictLocale.getDisplayName(context.resources.configuration.locale())}"
        val dictString = when (extra) {
            null -> rawDictString
            "experimental" -> context.getString(R.string.available_dictionary_experimental, rawDictString)
            else -> "$rawDictString ($extra)"
        }
        val dictBaseUrl = Links.DICTIONARY_URL + Links.DICTIONARY_DOWNLOAD_SUFFIX + Links.DICTIONARY_NORMAL_SUFFIX
        val dictLink = "$dictBaseUrl$it.dict"
        knownDicts.add(dictString to dictLink)
    }
    return knownDicts
}

fun cleanUnusedMainDicts(context: Context) {
    val dictionaryDir = File(DictionaryInfoUtils.getWordListCacheDirectory(context))
    val dirs = dictionaryDir.listFiles() ?: return
    val usedLocaleLanguageTags = hashSetOf<String>()
    SubtypeSettings.getEnabledSubtypes().forEach { subtype ->
        val locale = subtype.locale()
        usedLocaleLanguageTags.add(locale.toLanguageTag())
    }
    SubtypeSettings.getAdditionalSubtypes().forEach { subtype ->
        getSecondaryLocales(subtype.extraValue).forEach { usedLocaleLanguageTags.add(it.toLanguageTag()) }
    }
    for (dir in dirs) {
        if (!dir.isDirectory) continue
        if (dir.name in usedLocaleLanguageTags) continue
        if (hasAnythingOtherThanExtractedMainDictionary(dir))
            continue
        dir.deleteRecursively()
    }
}

private fun hasAnythingOtherThanExtractedMainDictionary(dir: File) =
    dir.listFiles()?.any { it.name != DictionaryInfoUtils.MAIN_DICT_FILE_NAME } != false
