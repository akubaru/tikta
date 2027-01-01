// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.Context
import android.content.res.XmlResourceParser
import androidx.annotation.XmlRes
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.R
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What users type must not be part of the cloud backup made by Android */
@RunWith(RobolectricTestRunner::class)
class SystemBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val domains = listOf("root", "file", "database", "sharedpref").flatMap { listOf(it, "device_$it") } + "external"

    /** domains that are completely excluded, by name of the parent tag */
    private fun excluded(@XmlRes id: Int): Map<String, Set<String>> {
        val result = mutableMapOf<String, MutableSet<String>>()
        val parents = mutableListOf<String>()
        val parser: XmlResourceParser = context.resources.getXml(id)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                assertTrue(parser.name != "include")
                if (parser.name == "exclude" && parser.getAttributeValue(null, "path") == ".")
                    result.getOrPut(parents.last()) { mutableSetOf() }.add(parser.getAttributeValue(null, "domain"))
                parents.add(parser.name)
            } else if (parser.eventType == XmlPullParser.END_TAG) {
                parents.removeAt(parents.lastIndex)
            }
        }
        return result
    }

    @Test fun `nothing is backed up to the cloud`() {
        assertEquals(mapOf("cloud-backup" to domains.toSet()), excluded(R.xml.data_extraction_rules))
        assertEquals(mapOf("full-backup-content" to domains.toSet()), excluded(R.xml.full_backup_content))
    }
}
