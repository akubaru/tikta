// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.CloseIcon
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.settings.SettingsActivity
import kotlinx.coroutines.delay

/** Text field for looking at the keyboard while changing its appearance. The text is not stored. */
@Composable
fun TryKeyboardField() {
    val ctx = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    var text by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    // restarting input closes the emoji view, so this must not happen when the keyboard stores the scroll position
    val changes = (ctx.getActivity() as? SettingsActivity)?.keyboardSettingChanged?.collectAsState()?.value ?: 0
    var shownChanges by remember { mutableIntStateOf(changes) }
    LaunchedEffect(changes) {
        if (changes == shownChanges) return@LaunchedEffect
        shownChanges = changes
        if (!focused) return@LaunchedEffect
        delay(100) // setThemeNeedsReload is called after changing the setting
        // the keyboard updates its theme when starting input
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).restartInput(view)
    }
    TextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp)
            .onFocusChanged { focused = it.isFocused },
        placeholder = { Text(stringResource(R.string.try_keyboard)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_settings_layout), null) },
        trailingIcon = if (!focused) null else { {
            IconButton({ text = ""; focusManager.clearFocus() }) { CloseIcon(R.string.dialog_close) }
        } },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        )
    )
}
