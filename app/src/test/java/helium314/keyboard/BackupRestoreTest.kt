// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.Manifest
import android.app.Application
import android.content.Context
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.SettingsContainer
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.preferences.BackupEncryption
import helium314.keyboard.settings.preferences.createEncryptedBackup
import helium314.keyboard.settings.preferences.restoreBackup
import helium314.keyboard.settings.preferences.restoreMaybeEncryptedBackup
import helium314.keyboard.settings.preferences.saveBackupToDownloads
import helium314.keyboard.settings.preferences.writeBackup
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
        removeKey()
    }

    private fun removeKey() { context.noBackupFilesDir.listFiles()?.forEach { it.delete() } }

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
        val key = BackupEncryption.createKey()
        assertFailsWith<IOException>("must not create a backup without key") { saveBackupToDownloads(context) }
        BackupEncryption.storeKey(context, key)
        val file = ByteArrayOutputStream()
        val resolver = shadowOf(context.contentResolver)
        resolver.registerOutputStream(android.net.Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "1"), file)
        val path = saveBackupToDownloads(context)
        assertTrue(path.matches("Download/Tikta/Tikta_backup_[0-9_-]+\\.bin".toRegex()), path)
        assertEquals(0, resolver.updateStatements.single().contentValues.getAsInteger(MediaStore.MediaColumns.IS_PENDING))

        setData(KeyboardTheme.STYLE_MATERIAL)
        assertTrue(restoreMaybeEncryptedBackup(context, file.toByteArray(), null))
        checkData(KeyboardTheme.STYLE_HOLO)
        assertContentEquals(key, BackupEncryption.getStoredKey(context), "restoring must not remove the key")
    }

    @Test fun keyIsNotInBackup() {
        val key = BackupEncryption.createKey()
        BackupEncryption.storeKey(context, key)
        setData(KeyboardTheme.STYLE_HOLO)
        val encodedKey = BackupEncryption.toKeyFile(key).trim().substringAfterLast(":")
        ZipInputStream(ByteArrayInputStream(backup())).use { zip ->
            generateSequence { zip.nextEntry }.forEach { _ ->
                assertFalse(encodedKey in String(zip.readBytes()))
            }
        }
        val encrypted = createEncryptedBackup(context)
        assertTrue(BackupEncryption.isEncrypted(encrypted))
        assertFalse("preferences.json" in String(encrypted, Charsets.ISO_8859_1))
        assertFalse(encrypted.contentEquals(createEncryptedBackup(context)), "iv must be random")
    }

    @Test fun restoreAfterReinstallNeedsKeyFile() {
        val key = BackupEncryption.createKey()
        BackupEncryption.storeKey(context, key)
        setData(KeyboardTheme.STYLE_HOLO)
        val backup = createEncryptedBackup(context)
        val keyFile = BackupEncryption.toKeyFile(key)

        removeKey()
        setData(KeyboardTheme.STYLE_MATERIAL)
        assertFalse(restoreMaybeEncryptedBackup(context, backup, null))
        assertFailsWith<BackupEncryption.WrongKeyException> {
            restoreMaybeEncryptedBackup(context, backup, BackupEncryption.createKey())
        }
        checkData(KeyboardTheme.STYLE_MATERIAL)
        assertNull(BackupEncryption.getStoredKey(context))

        // line breaks may change when transferring the file
        val readKey = BackupEncryption.fromKeyFile(keyFile.replace("\n", "\r\n"))
        assertTrue(restoreMaybeEncryptedBackup(context, backup, readKey))
        checkData(KeyboardTheme.STYLE_HOLO)
        assertContentEquals(key, BackupEncryption.getStoredKey(context))
    }

    @Test fun differentStoredKeyIsKept() {
        setData(KeyboardTheme.STYLE_HOLO)
        val otherKey = BackupEncryption.createKey()
        BackupEncryption.storeKey(context, otherKey)
        val backup = createEncryptedBackup(context)
        val key = BackupEncryption.createKey()
        BackupEncryption.storeKey(context, key)
        assertFalse(restoreMaybeEncryptedBackup(context, backup, null))
        assertTrue(restoreMaybeEncryptedBackup(context, backup, otherKey))
        assertContentEquals(key, BackupEncryption.getStoredKey(context))
    }

    @Test fun noticesModifiedBackup() {
        val key = BackupEncryption.createKey()
        val backup = BackupEncryption.encrypt(ByteArray(100), key)
        assertContentEquals(ByteArray(100), BackupEncryption.decrypt(backup, key))
        listOf(10, 30, 100, backup.lastIndex).forEach { i ->
            val modified = backup.copyOf().also { it[i] = (it[i] + 1).toByte() }
            assertFailsWith<BackupEncryption.WrongKeyException> { BackupEncryption.decrypt(modified, key) }
        }
        assertFailsWith<BackupEncryption.WrongKeyException> { BackupEncryption.decrypt(backup.copyOf(20), key) }
    }

    @Test fun rejectsInvalidKeyFiles() {
        listOf("", "something", "TIKTA-BACKUP-KEY-1:", "TIKTA-BACKUP-KEY-1:abcd", "TIKTA-BACKUP-KEY-1:%%%").forEach {
            assertFailsWith<BackupEncryption.InvalidKeyFileException>(it) { BackupEncryption.fromKeyFile(it) }
        }
    }

    @Test fun restoresUnencryptedBackup() {
        setData(KeyboardTheme.STYLE_HOLO)
        val backup = backup()
        setData(KeyboardTheme.STYLE_MATERIAL)
        assertTrue(restoreMaybeEncryptedBackup(context, backup, null))
        checkData(KeyboardTheme.STYLE_HOLO)
    }

    @Test fun canBeFoundInSearch() {
        // it's only on the main screen, but all settings should be found
        val results = SettingsContainer(context).filter("backup")
        assertEquals(listOf(SettingsWithoutKey.BACKUP_RESTORE), results.map { it.key })
    }

    /** finds every setting that has a default value, and checks whether a changed value is restored with the correct type */
    @Test fun restoresAllSettings() {
        val expected = mutableMapOf<String, Any>()
        val subtype = SubtypeSettings.getResourceSubtypesForLocale("fr".constructLocale()).first().toSettingsSubtype().toPref()
        val defaults = Defaults::class.java.declaredFields.onEach { it.isAccessible = true }.associate { it.name to it.get(Defaults) }
        Settings::class.java.declaredFields.filter { it.type == String::class.java && it.name in defaults }.forEach {
            it.isAccessible = true
            val value: Any = when (val default = defaults[it.name]) {
                is Boolean -> !default
                is Int -> default + 1
                is Long -> default + 1
                is Float -> default + 0.25f
                is String -> when (it.name) { // invalid values are not accepted, or removed when reading settings
                    "PREF_TOOLBAR_MODE" -> ToolbarMode.HIDDEN.name
                    "PREF_ENABLED_SUBTYPES", "PREF_SELECTED_SUBTYPE" -> subtype
                    "PREF_ADDITIONAL_SUBTYPES" -> default
                    else -> default + "x"
                }
                else -> return@forEach
            }
            expected[it.get(null) as String] = value
        }
        // the contacts setting is disabled when loading settings without having the permission
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CONTACTS)
        Settings.getInstance().loadSettings(context) // like in the app, changed settings are read immediately
        assertTrue(expected.size > 80, "only found ${expected.size} settings")
        context.prefs().edit(true) {
            expected.forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                }
            }
        }
        BackupEncryption.storeKey(context, BackupEncryption.createKey())
        val backup = createEncryptedBackup(context)
        context.prefs().edit(true) { clear() }
        assertTrue(restoreMaybeEncryptedBackup(context, backup, null))
        val restored = context.prefs().all
        expected.forEach { (key, value) -> assertEquals(value, restored[key], key) }
        println("restored ${expected.size} settings")
    }
}
