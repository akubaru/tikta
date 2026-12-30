// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.makedict.DictIO
import helium314.keyboard.latin.utils.getDictionaryLocales
import helium314.keyboard.latin.utils.getKnownDictionariesForLocale
import helium314.keyboard.latin.utils.getMissingDictionaryLocales
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IndonesianDictionaryTest {
    private val dictFile = File("../dictionaries/main_id.dict")

    /** not an actual test, creates the dictionary from the output of tools/dict-id/build.py, see the readme there */
    @Test fun a_createDictionary() {
        val source = System.getenv("TIKTA_DICT_SOURCE")
        assumeTrue(source != null)
        dictFile.parentFile!!.mkdirs()
        DictIO.writeBinaryDictionary(dictFile.path, DictIO.readCombinedDictionary(source!!))
    }

    // reading the dictionary needs the native library, so only check the header
    @Test fun dictionaryHasCorrectHeader() {
        val bytes = dictFile.readBytes()
        assertTrue(bytes.size > 100_000)
        assertEquals("9bc13afe", bytes.take(4).joinToString("") { "%02x".format(it) })
        val header = bytes.take(500).toByteArray().toString(Charsets.ISO_8859_1).split('\u001f')
        assertTrue(header.any { it.endsWith("dictionary") }, "$header")
        assertEquals("main:id", header[header.indexOfFirst { it.endsWith("dictionary") } + 1])
        assertEquals("id", header[header.indexOf("locale") + 1])
    }

    @Test fun dictionaryIsOfferedIfMissing() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val indonesian = "id".constructLocale()
        val missing = getMissingDictionaryLocales(context, getDictionaryLocales(context))
        assertTrue(missing.any { it.language == indonesian.language }, "$missing")
        assertTrue(getKnownDictionariesForLocale(indonesian, context).any { it.second == Links.INDONESIAN_DICTIONARY })
        assertTrue(getMissingDictionaryLocales(context, listOf(indonesian)).none { it.language == indonesian.language })
        // the link needs to match the file in the repository
        assertTrue(Links.INDONESIAN_DICTIONARY.endsWith("/tikta/${dictFile.path.substringAfter("../")}"))
    }
}
