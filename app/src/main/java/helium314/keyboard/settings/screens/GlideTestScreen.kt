// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.gesture.GlideTyping
import helium314.keyboard.latin.utils.UncachedInputMethodManagerUtils
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.SettingsGroup
import helium314.keyboard.settings.preferences.SettingsItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val TEST_WORDS = 50

/** [words] are the suggestions in the order they are shown, [data] is what will be saved */
internal class GlideTestResult(val target: String, val words: List<String>, val data: JSONObject? = null) {
    val isFirst = words.firstOrNull().equals(target, true)
    val isTop3 = words.take(3).any { it.equals(target, true) }
}

/** Shows words that should be swiped, and counts how many are recognized. Nothing is stored unless the user saves the result. */
@Composable
fun GlideTestScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val imm = remember { ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager }
    var isSelected by remember { mutableStateOf(UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm)) }
    var words by remember { mutableStateOf(emptyList<String>()) }
    var index by remember { mutableIntStateOf(0) }
    var isFinished by remember { mutableStateOf(false) }
    val results = remember { mutableStateListOf<GlideTestResult>() }

    fun openKeyboard() {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    fun next() {
        index++
        if (index >= words.size) isFinished = true
    }
    DisposableEffect(Unit) {
        // called on a background thread
        val listener: (GlideTyping.GlideResult) -> Unit = { result ->
            scope.launch(Dispatchers.Main) {
                val target = words.getOrNull(index)
                if (target != null && !isFinished) {
                    results.add(GlideTestResult(target, result.words, result.toJson(target)))
                    next()
                }
            }
        }
        GlideTyping.resultListener = listener
        onDispose { if (GlideTyping.resultListener === listener) GlideTyping.resultListener = null }
    }
    LaunchedEffect(isSelected, isFinished) {
        while (!isSelected) {
            delay(300)
            isSelected = UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm)
        }
        if (isFinished) {
            keyboard?.hide()
            return@LaunchedEffect
        }
        openKeyboard()
        // the words are available as soon as the keyboard has loaded the engine
        while (words.isEmpty()) {
            words = withContext(Dispatchers.IO) { GlideTyping.getTestWords(ctx, TEST_WORDS) }
            delay(300)
        }
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val content = resultsToJson(results).toString()
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(content.toByteArray()) } }.isSuccess
            }
            Toast.makeText(ctx, if (saved) R.string.glide_test_saved else R.string.glide_test_save_error, Toast.LENGTH_LONG).show()
        }
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.glide_test),
        settings = emptyList(),
        header = {
            // stays outside the changing content, so the keyboard is not closed between the words
            if (!isFinished) Box(Modifier.size(1.dp).alpha(0f)) {
                TextField(
                    value = TextFieldValue(),
                    onValueChange = { }, // the suggestions are used, not the text
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                    modifier = Modifier.focusRequester(focusRequester)
                )
            }
            when {
                isFinished -> GlideTestResults(
                    results = results,
                    onClickAgain = {
                        results.clear()
                        words = emptyList()
                        index = 0
                        isFinished = false
                    },
                    onClickSave = { saveLauncher.launch("tikta-glide-test.json") }
                )
                !isSelected -> TextButton({ imm.showInputMethodPicker() }, Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.gesture_data_please_switch_keyboard, stringResource(R.string.english_ime_name)))
                }
                else -> GlideTestWord(
                    word = words.getOrNull(index),
                    index = index,
                    count = words.size,
                    onClickWord = ::openKeyboard,
                    onClickSkip = ::next,
                    onClickFinish = { isFinished = true }
                )
            }
        }
    )
}

@Composable
internal fun GlideTestWord(word: String?, index: Int, count: Int, onClickWord: () -> Unit, onClickSkip: () -> Unit, onClickFinish: () -> Unit) {
    SettingsGroup {
        SettingsItem(true) {
            Column(
                Modifier.fillMaxWidth().clickable(onClick = onClickWord).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (word == null) {
                    Text(stringResource(R.string.glide_test_loading), textAlign = TextAlign.Center)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    Text(stringResource(R.string.glide_test_progress, index + 1, count), style = MaterialTheme.typography.labelLarge)
                    Text(word, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                    LinearProgressIndicator({ index.toFloat() / count }, Modifier.fillMaxWidth())
                    Text(
                        stringResource(R.string.glide_test_info),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
    if (word != null)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClickSkip, Modifier.weight(1f)) { Text(stringResource(R.string.glide_test_skip)) }
            OutlinedButton(onClickFinish, Modifier.weight(1f)) { Text(stringResource(R.string.glide_test_finish)) }
        }
}

@Composable
internal fun GlideTestResults(results: List<GlideTestResult>, onClickAgain: () -> Unit, onClickSave: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        SettingsGroup {
            SettingsItem(true) { Score(stringResource(R.string.glide_test_first), results.count { it.isFirst }, results.size) }
            SettingsItem(false) { Score(stringResource(R.string.glide_test_top3), results.count { it.isTop3 }, results.size) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClickAgain, Modifier.weight(1f)) { Text(stringResource(R.string.glide_test_again)) }
            OutlinedButton(onClickSave, Modifier.weight(1f), enabled = results.isNotEmpty()) { Text(stringResource(R.string.glide_test_save)) }
        }
        Text(
            stringResource(R.string.glide_test_save_info),
            Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val wrong = results.filterNot { it.isFirst }
        if (wrong.isNotEmpty())
            SettingsGroup(stringResource(R.string.glide_test_wrong)) {
                wrong.forEachIndexed { i, result ->
                    SettingsItem(i == 0) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(result.target, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "→ " + result.words.take(3).joinToString().ifEmpty { stringResource(R.string.glide_test_nothing) },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
    }
}

@Composable
private fun Score(title: String, count: Int, total: Int) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text("$count / $total", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            if (total == 0) "–" else "${count * 100 / total}%",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

private fun GlideTyping.GlideResult.toJson(target: String) = JSONObject()
    .put("word", target)
    .put("suggestions", JSONArray(words))
    .put("points", points.toJson())
    .put("keys", area.labels.joinToString("") { String(Character.toChars(it)) })
    .put("boxes", area.boxes.toJson())
    .put("aspect", (area.height.toFloat() / area.width).toDouble())
    .put("language", area.locales[0].toLanguageTag())

private fun FloatArray.toJson() = JSONArray().also { array -> forEach { array.put((it * 10000).toInt() / 10000.0) } }

internal fun resultsToJson(results: List<GlideTestResult>) = JSONObject()
    .put("version", BuildConfig.VERSION_NAME)
    .put("results", JSONArray(results.mapNotNull { it.data }))
