// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.Context
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.preferences.restoreBackup
import helium314.keyboard.settings.preferences.saveBackupToDownloads
import helium314.keyboard.settings.preferences.writeBackup
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupRestoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val font get() = File(DeviceProtectedUtils.getFilesDir(context), "custom_font")
    private val unrelatedFile get() = File(DeviceProtectedUtils.getFilesDir(context), "unrelated")
    private val blacklist get() = File(context.filesDir, "blacklists/id.txt")

    // preferences are cached statically, so they survive between tests
    @BeforeTest @AfterTest fun clear() {
        context.prefs().edit { clear() }
        context.protectedPrefs().edit { clear() }
    }

    private fun setData(value: String) {
        context.prefs().edit(true) {
            putString(Settings.PREF_ICON_STYLE, value)
            putBoolean("bool", true)
            putInt("int", 5)
            putFloat("float", 1.5f)
            putLong("long", 1L shl 40)
            putStringSet("set", setOf(value, "é\n"))
        }
        context.protectedPrefs().edit(true) { putString("protected", value) }
        listOf(font, blacklist).forEach {
            it.parentFile!!.mkdirs()
            it.writeText(value)
        }
    }

    private fun checkData(value: String) {
        assertEquals(value, context.prefs().getString(Settings.PREF_ICON_STYLE, null))
        assertTrue(context.prefs().getBoolean("bool", false))
        assertEquals(5, context.prefs().getInt("int", 0))
        assertEquals(1.5f, context.prefs().getFloat("float", 0f))
        assertEquals(1L shl 40, context.prefs().getLong("long", 0))
        assertEquals(setOf(value, "é\n"), context.prefs().getStringSet("set", null))
        assertEquals(value, context.protectedPrefs().getString("protected", null))
        assertEquals(value, font.readText())
        assertEquals(value, blacklist.readText())
    }

    private fun backup() = ByteArrayOutputStream().also { writeBackup(context, it) }.toByteArray()

    @Test fun restoresSettingsAndFiles() {
        setData(KeyboardTheme.STYLE_HOLO)
        val backup = backup()
        setData(KeyboardTheme.STYLE_MATERIAL)
        context.prefs().edit(true) { putString("added later", "") }
        unrelatedFile.writeText("keep")

        restoreBackup(context, ByteArrayInputStream(backup))
        checkData(KeyboardTheme.STYLE_HOLO)
        assertFalse(context.prefs().contains("added later"))
        assertEquals("keep", unrelatedFile.readText())
    }

    @Test fun wrongFileChangesNothing() {
        setData(KeyboardTheme.STYLE_HOLO)
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use {
            it.putNextEntry(ZipEntry("something.txt"))
            it.write(1)
        }
        assertFailsWith<Exception> { restoreBackup(context, ByteArrayInputStream(zip.toByteArray())) }
        checkData(KeyboardTheme.STYLE_HOLO)
    }

    @Test fun incompleteFileChangesNothing() {
        setData(KeyboardTheme.STYLE_HOLO)
        val backup = backup()
        setData(KeyboardTheme.STYLE_MATERIAL)
        assertFailsWith<Exception> { restoreBackup(context, ByteArrayInputStream(backup.copyOf(backup.size / 2))) }
        checkData(KeyboardTheme.STYLE_MATERIAL)
    }

    @Test fun savesToDownloads() {
        setData(KeyboardTheme.STYLE_HOLO)
        val file = ByteArrayOutputStream()
        val resolver = shadowOf(context.contentResolver)
        resolver.registerOutputStream(android.net.Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "1"), file)
        val path = saveBackupToDownloads(context)
        assertTrue(path.matches("Download/Tikta/Tikta_backup_[0-9_-]+\\.zip".toRegex()), path)
        val names = ZipInputStream(ByteArrayInputStream(file.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
        assertTrue("preferences.json" in names, names.toString())
        assertEquals(0, resolver.updateStatements.single().contentValues.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
    }
}
