// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.latin.InputAttributes
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class AppWorkaroundsTest {
    private val noSuggestions = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

    private fun editorInfo(type: Int, app: String) = EditorInfo().apply { inputType = type; packageName = app }

    private fun attributes(type: Int, app: String) = InputAttributes(editorInfo(type, app), false, "test")

    @Test fun suggestionsInGoogleKeep() {
        assertTrue(attributes(noSuggestions, "com.google.android.keep").mShouldShowSuggestions)
        assertFalse(attributes(noSuggestions, "some.other.app").mShouldShowSuggestions)
        // never for passwords
        val password = noSuggestions or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertFalse(attributes(password, "com.google.android.keep").mShouldShowSuggestions)
    }

    @Test fun adjustedFieldIsRecognizedAsSame() {
        for (app in listOf("com.google.android.keep", "org.mozilla.firefox", "some.other.app"))
            assertTrue(attributes(noSuggestions, app).isSameInputType(editorInfo(noSuggestions, app)))
        assertFalse(attributes(noSuggestions, "some.other.app").isSameInputType(editorInfo(InputType.TYPE_CLASS_NUMBER, "some.other.app")))
    }
}
