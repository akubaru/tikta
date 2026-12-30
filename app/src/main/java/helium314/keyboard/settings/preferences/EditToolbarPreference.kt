// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.UncachedInputMethodManagerUtils
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity

/** Opens the keyboard with the toolbar editor, so there is only one place for choosing toolbar keys */
@Composable
fun EditToolbarPreference(setting: Setting) {
    val ctx = LocalContext.current
    val changes = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value ?: 0
    val description = remember(changes) {
        getEnabledToolbarKeys(ctx.prefs()).joinToString { it.name.lowercase().getStringResourceOrName("", ctx) }
    }
    var field: EditText? by remember { mutableStateOf(null) }
    Box {
        // the keyboard is only shown for a focused text field
        AndroidView(
            factory = {
                EditText(it).apply {
                    inputType = InputType.TYPE_CLASS_TEXT
                    imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
                    isCursorVisible = false
                    background = null
                    field = this
                }
            },
            modifier = Modifier.size(1.dp).alpha(0f).clearAndSetSemantics { }
        )
        Preference(
            name = setting.title,
            description = description,
            onClick = {
                val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                val view = field
                if (!UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm)) {
                    Toast.makeText(ctx, R.string.edit_toolbar_select_keyboard, Toast.LENGTH_LONG).show()
                    imm.showInputMethodPicker()
                } else if (view != null) {
                    KeyboardSwitcher.getInstance().requestToolbarEditor()
                    view.requestFocus()
                    imm.restartInput(view) // in case the keyboard already is visible
                    imm.showSoftInput(view, 0)
                }
            }
        )
    }
}
