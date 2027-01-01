// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.Context
import helium314.keyboard.keyboard.emoji.EmojiSearchActivity
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.SingleDictionaryFacilitator
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.Locale

/** The native library is not available in tests, so this finds [emojis] when the word starts with the key */
class FakeEmojiDictionary(locale: Locale, private val emojis: Map<String, List<String>>) : Dictionary(TYPE_EMOJI, locale) {
    override fun getSuggestions(
        composedData: ComposedData, ngramContext: NgramContext, proximityInfoHandle: Long,
        settingsValuesForSuggestion: SettingsValuesForSuggestion, sessionId: Int, weightForLocale: Float,
        inOutWeightOfLangModelVsSpatialModel: FloatArray
    ): ArrayList<SuggestedWordInfo> = ArrayList(emojis.filterKeys { composedData.mTypedWord.startsWith(it) }.values.flatten()
        .mapIndexed { i, it -> SuggestedWordInfo(it, "", 1000 - i, SuggestedWordInfo.KIND_SHORTCUT, this,
            SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE) })

    override fun isInDictionary(word: String) = false

    companion object {
        fun createFile(context: Context, locale: Locale) =
            File(DictionaryInfoUtils.getCacheDirectoryForLocale(locale, context)!!, "emoji_test.dict").apply { writeText("x") }

        fun install(context: Context, locale: Locale, emojis: Map<String, List<String>>) {
            createFile(context, locale)
            ReflectionHelpers.setStaticField(EmojiSearchActivity::class.java, "dictionaryFacilitator",
                SingleDictionaryFacilitator(FakeEmojiDictionary(locale, emojis)))
        }

        fun remove(context: Context) {
            File(DictionaryInfoUtils.getWordListCacheDirectory(context)).deleteRecursively()
            ReflectionHelpers.setStaticField(EmojiSearchActivity::class.java, "dictionaryFacilitator", null)
            ReflectionHelpers.setStaticField(EmojiSearchActivity::class.java, "searchText", "")
        }
    }
}
