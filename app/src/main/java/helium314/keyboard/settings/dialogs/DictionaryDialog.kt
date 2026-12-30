// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import helium314.keyboard.compat.locale
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.DownloadableDictionary
import helium314.keyboard.latin.utils.IntentUtils
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.dictionaryChanges
import helium314.keyboard.latin.utils.getDownloadableDictionaries
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.dictionaryFilePicker
import helium314.keyboard.settings.screens.dictionaryTypeName
import helium314.keyboard.settings.screens.getUserAndInternalDictionaries
import java.io.File
import java.util.Locale

@Composable
fun DictionaryDialog(
    onDismissRequest: () -> Unit,
    locale: Locale,
) {
    val ctx = LocalContext.current
    val (dictionaries, hasInternal) = remember(locale, dictionaryChanges) { getUserAndInternalDictionaries(ctx, locale) }
    val mainDict = dictionaries.firstOrNull { it.name == Dictionary.TYPE_MAIN + "_" + DictionaryInfoUtils.USER_DICTIONARY_SUFFIX }
    val addonDicts = dictionaries.filterNot { it == mainDict }
    val userTypes = dictionaries.map { it.name.substringBefore("_${DictionaryInfoUtils.USER_DICTIONARY_SUFFIX}") }
    val (replacements, downloads) = remember(locale, dictionaryChanges) {
        getDownloadableDictionaries(locale, ctx).partition { it.type in userTypes }
    }
    var showReplacements by remember { mutableStateOf(false) }
    val picker = dictionaryFilePicker(locale)
    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        onConfirmed = {},
        confirmButtonText = null,
        cancelButtonText = stringResource(R.string.dialog_close),
        title = { Text(locale.localizedDisplayName(LocalResources.current)) },
        content = {
            Column {
                if (hasInternal || dictionaries.isNotEmpty())
                    SectionTitle(stringResource(R.string.dictionary_installed))
                if (mainDict != null)
                    DictionaryDetails(mainDict)
                else if (hasInternal)
                    DictionaryTitle(stringResource(R.string.dictionary_type_main), stringResource(R.string.dictionary_built_in))
                addonDicts.forEach { DictionaryDetails(it) }
                if (downloads.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.dictionary_available))
                    downloads.forEach { DownloadRow(it) }
                }
                if (replacements.isNotEmpty()) {
                    if (showReplacements) {
                        SectionTitle(stringResource(R.string.dictionary_download_again))
                        replacements.forEach { DownloadRow(it) }
                    } else {
                        TextButton({ showReplacements = true }) { Text(stringResource(R.string.dictionary_download_again)) }
                    }
                }
                if (downloads.isNotEmpty() || showReplacements)
                    Text(stringResource(R.string.dictionary_download_hint, stringResource(R.string.add_new_dictionary_title)),
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
            }
        },
        scrollContent = true,
        neutralButtonText = stringResource(R.string.add_new_dictionary_title),
        onNeutral = {
            val intent = IntentUtils.getResolvableTypeIntent(ctx, "*/*")
                .setAction(Intent.ACTION_OPEN_DOCUMENT)
            picker.launch(intent)
        }
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun DictionaryTitle(title: String, description: String?, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (!description.isNullOrBlank())
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** opens the download link in the browser */
@Composable
private fun DownloadRow(dict: DownloadableDictionary) {
    val uriHandler = LocalUriHandler.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { runCatching { uriHandler.openUri(dict.link) } }
    ) {
        DictionaryTitle(dictionaryTypeName(dict.type), dict.name, Modifier.weight(1f))
        Icon(painterResource(R.drawable.ic_download), null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun DictionaryDetails(dict: File) {
    val header = DictionaryInfoUtils.getDictionaryFileHeaderOrNull(dict) ?: return
    val type = header.mIdString.substringBefore(":")
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    val title = dictionaryTypeName(type)
    val description = header.mDictionaryOptions.mAttributes["description"]
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { showDetails = !showDetails }
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            DictionaryTitle(title, description, Modifier.weight(1f, false))
            Icon(
                painterResource(R.drawable.ic_arrow_left),
                stringResource(R.string.dictionary_details),
                Modifier.padding(start = 8.dp).size(18.dp).rotate(if (showDetails) 90f else -90f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // the offset aligns the icon with the download icons, which don't have the padding of a button
        IconButton({ showDeleteDialog = true }, Modifier.offset(x = 12.dp)) {
            Icon(
                painterResource(R.drawable.ic_bin_rounded),
                stringResource(R.string.remove_dictionary_title),
                Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
    // default animations look better but make the dialog flash, see also MultiSliderPreference
    AnimatedVisibility(showDetails, enter = fadeIn(), exit = fadeOut()) {
        Text(
            header.info(LocalConfiguration.current.locale()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp)
        )
    }
    if (showDeleteDialog) {
        val context = LocalContext.current
        ConfirmationDialog(
            onDismissRequest = { showDeleteDialog = false },
            confirmButtonText = stringResource(R.string.remove),
            isDestructive = true,
            onConfirmed = {
                dict.delete()
                context.sendBroadcast(Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION))
                dictionaryChanges++
            },
            title = { Text(stringResource(R.string.remove_dictionary_title)) },
            content = {
                val name = if (description.isNullOrBlank()) title else "$title: $description"
                Text(stringResource(R.string.remove_dictionary_explanation, name))
            }
        )
    }
}

@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        DictionaryDialog({}, Locale.ENGLISH)
    }
}
