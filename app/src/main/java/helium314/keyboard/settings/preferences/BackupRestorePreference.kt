// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import helium314.keyboard.settings.filePicker
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import androidx.core.content.edit
import helium314.keyboard.latin.checkVersionUpgrade
import helium314.keyboard.latin.transferOldPinnedClips
import helium314.keyboard.latin.utils.IntentUtils

@Composable
fun BackupRestorePreference(setting: Setting) = BackupRestorePreference(setting.title)

@Composable
fun BackupRestorePreference(name: String, @DrawableRes icon: Int? = null) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    var error: String? by rememberSaveable { mutableStateOf(null) }
    val backupLauncher = filePicker { uri ->
        error = runInBackground {
            (ctx.contentResolver.openOutputStream(uri) ?: throw IOException("can't open file")).use { writeBackup(ctx, it) }
        }?.let { "b$it" }
        if (error == null)
            Toast.makeText(ctx, ctx.getString(R.string.backup_saved), Toast.LENGTH_LONG).show()
    }
    val restoreLauncher = filePicker { uri ->
        error = runInBackground {
            (ctx.contentResolver.openInputStream(uri) ?: throw IOException("can't open file")).use { restoreBackup(ctx, it) }
        }?.let { "r$it" }
        onRestoreFinished(ctx)
        if (error == null)
            Toast.makeText(ctx, ctx.getString(R.string.backup_restored), Toast.LENGTH_LONG).show()
    }
    Preference(name = name, onClick = { showDialog = true }, icon = icon)
    if (showDialog) {
        ThreeButtonAlertDialog(
            onDismissRequest = { showDialog = false },
            onConfirmed = { },
            confirmButtonText = null,
            scrollContent = true,
            title = { Text(stringResource(R.string.backup_restore_title)) },
            content = {
                Column {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                        Preference(
                            name = stringResource(R.string.backup_to_downloads),
                            description = stringResource(R.string.backup_to_downloads_summary, BACKUP_FOLDER),
                            onClick = {
                                showDialog = false
                                var path = ""
                                error = runInBackground { path = saveBackupToDownloads(ctx) }?.let { "b$it" }
                                if (error == null)
                                    Toast.makeText(ctx, ctx.getString(R.string.backup_saved_to, path), Toast.LENGTH_LONG).show()
                            }
                        )
                    Preference(
                        name = stringResource(R.string.backup_choose_location),
                        onClick = {
                            showDialog = false
                            val intent = IntentUtils.getResolvableTypeIntent(ctx, "application/zip")
                                .setAction(Intent.ACTION_CREATE_DOCUMENT)
                                .putExtra(Intent.EXTRA_TITLE, backupFileName(ctx))
                            backupLauncher.launch(intent)
                        }
                    )
                    Preference(
                        name = stringResource(R.string.button_restore),
                        description = stringResource(R.string.restore_summary),
                        onClick = {
                            showDialog = false
                            val intent = IntentUtils.getResolvableTypeIntent(ctx, "application/zip")
                                .setAction(Intent.ACTION_OPEN_DOCUMENT)
                            restoreLauncher.launch(intent)
                        }
                    )
                }
            }
        )
    }
    if (error != null) {
        InfoDialog(
            if (error!!.startsWith("b"))
                stringResource(R.string.backup_error, error!!.drop(1))
            else stringResource(R.string.restore_error, error!!.drop(1))
        ) { error = null }
    }
}

/** runs [block] on the keyboard thread and waits for it, returns the error message or null if there was no error */
private fun runInBackground(block: () -> Unit): String? {
    var error: String? = null
    val wait = CountDownLatch(1)
    ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
        try {
            block()
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
            Log.w("BackupRestore", "error during backup or restore", t)
        } finally {
            wait.countDown()
        }
    }
    wait.await()
    return error
}

private fun backupFileName(ctx: Context): String {
    val date = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Calendar.getInstance().time)
    return ctx.getString(R.string.english_ime_name).replace(" ", "_") + "_backup_$date.zip"
}

/** Saves a backup in [BACKUP_FOLDER] and returns its path. This doesn't need any permission. */
@RequiresApi(Build.VERSION_CODES.Q)
internal fun saveBackupToDownloads(ctx: Context): String {
    val resolver = ctx.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, backupFileName(ctx))
        put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
        put(MediaStore.MediaColumns.RELATIVE_PATH, BACKUP_FOLDER)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("can't create file")
    try {
        (resolver.openOutputStream(uri) ?: throw IOException("can't open file")).use { writeBackup(ctx, it) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (t: Throwable) {
        resolver.delete(uri, null, null) // don't leave an incomplete backup
        throw t
    }
    // the name is different if the file existed already
    val name = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    return "$BACKUP_FOLDER/${name ?: values.getAsString(MediaStore.MediaColumns.DISPLAY_NAME)}"
}

fun writeBackup(ctx: Context, os: OutputStream) {
    // zip all files matching the backup patterns
    // essentially this is the typed words information, and user-added dictionaries
    val filesDir = ctx.filesDir!!
    val filesPath = filesDir.path + File.separator
    val files = mutableListOf<File>()
    filesDir.walk().forEach { file ->
        val path = file.path.replace(filesPath, "")
        if (file.isFile && backupFilePatterns.any { path.matches(it) })
            files.add(file)
    }
    val protectedFilesDir = DeviceProtectedUtils.getFilesDir(ctx)
    val protectedFilesPath = protectedFilesDir.path + File.separator
    val protectedFiles = mutableListOf<File>()
    protectedFilesDir.walk().forEach { file ->
        val path = file.path.replace(protectedFilesPath, "")
        if (file.isFile && backupFilePatterns.any { path.matches(it) })
            protectedFiles.add(file)
    }
    // write files to zip
    val zipStream = ZipOutputStream(os)
    files.forEach {
        val fileStream = FileInputStream(it).buffered()
        zipStream.putNextEntry(ZipEntry(it.path.replace(filesPath, "")))
        fileStream.copyTo(zipStream, 1024)
        fileStream.close()
        zipStream.closeEntry()
    }
    protectedFiles.forEach {
        val fileStream = FileInputStream(it).buffered()
        zipStream.putNextEntry(ZipEntry(it.path.replace(protectedFilesDir.path, "unprotected")))
        fileStream.copyTo(zipStream, 1024)
        fileStream.close()
        zipStream.closeEntry()
    }
    val dbFile = ctx.getDatabasePath(Database.NAME)
    if (dbFile.exists()) {
        val fileStream = FileInputStream(dbFile).buffered()
        zipStream.putNextEntry(ZipEntry(Database.NAME))
        fileStream.copyTo(zipStream, 1024)
        fileStream.close()
        zipStream.closeEntry()
    }
    zipStream.putNextEntry(ZipEntry(PREFS_FILE_NAME))
    settingsToJsonStream(ctx.prefs().all, zipStream)
    zipStream.closeEntry()
    zipStream.putNextEntry(ZipEntry(PROTECTED_PREFS_FILE_NAME))
    settingsToJsonStream(ctx.protectedPrefs().all, zipStream)
    zipStream.closeEntry()
    zipStream.close()
}

/** Restores the backup, or throws an exception after going back to the previous state. */
fun restoreBackup(ctx: Context, inputStream: InputStream) {
    val restoredDb = ctx.getDatabasePath(Database.NAME + "_restored")
    val oldPrefs = ctx.prefs().all.toMap()
    val oldProtectedPrefs = ctx.protectedPrefs().all.toMap()
    val filesDir = ctx.filesDir!!
    val deviceProtectedFilesDir = DeviceProtectedUtils.getFilesDir(ctx)
    val filesDir2 = File(filesDir.absolutePath + "2")
    val deviceProtectedFilesDir2 = File(deviceProtectedFilesDir.absolutePath + "2")
    filesDir.renameTo(filesDir2)
    val hasDeviceProtectedDir = deviceProtectedFilesDir != filesDir // it's the same folder before Android 7
    if (hasDeviceProtectedDir) {
        // copy instead of rename, because not everything in this folder is part of the backup
        deviceProtectedFilesDir2.deleteRecursively()
        deviceProtectedFilesDir.copyRecursively(deviceProtectedFilesDir2)
    }
    try {
        var anyMatch = false
        ZipInputStream(inputStream).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            LayoutUtilsCustom.onLayoutFileChanged()
            Settings.getInstance().stopListener()
            while (entry != null) {
                if (entry.name.startsWith("unprotected${File.separator}")) {
                    val adjustedName = entry.name.substringAfter("unprotected${File.separator}")
                    if (backupFilePatterns.any { adjustedName.matches(it) }) {
                        if (!restoreEntryToDir(zip, deviceProtectedFilesDir, adjustedName)) {
                            Log.w("AdvancedScreen", "skipping unsafe backup entry $adjustedName")
                        }
                    }
                    anyMatch = true
                } else if (backupFilePatterns.any { entry.name.matches(it) }) {
                    if (!restoreEntryToDir(zip, filesDir, entry.name)) {
                        Log.w("AdvancedScreen", "skipping unsafe backup entry ${entry.name}")
                    }
                    anyMatch = true
                } else if (entry.name == Database.NAME) {
                    anyMatch = true
                    FileUtils.copyStreamToNewFile(zip, restoredDb)
                } else if (entry.name == PREFS_FILE_NAME) {
                    val prefLines = String(zip.readBytes()).split("\n")
                    val prefs = ctx.prefs()
                    prefs.edit { clear() }
                    anyMatch = true
                    readJsonLinesToSettings(prefLines, prefs)
                } else if (entry.name == PROTECTED_PREFS_FILE_NAME) {
                    val prefLines = String(zip.readBytes()).split("\n")
                    val protectedPrefs = ctx.protectedPrefs()
                    protectedPrefs.edit { clear() }
                    readJsonLinesToSettings(prefLines, protectedPrefs)
                    anyMatch = true
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (!anyMatch)
            throw Exception("nothing to restore in the given file")

        Database.copyFromDb(restoredDb, ctx)
        filesDir2.deleteRecursively()
        deviceProtectedFilesDir2.deleteRecursively()
    } catch (t: Throwable) {
        filesDir.deleteRecursively()
        filesDir2.renameTo(filesDir)
        if (hasDeviceProtectedDir) {
            deviceProtectedFilesDir.deleteRecursively()
            deviceProtectedFilesDir2.renameTo(deviceProtectedFilesDir)
        }
        ctx.prefs().edit {
            clear()
            oldPrefs.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
        }
        ctx.protectedPrefs().edit {
            clear()
            oldProtectedPrefs.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
        }
        throw t
    }
}

private fun onRestoreFinished(ctx: Context) {
    checkVersionUpgrade(ctx)
    transferOldPinnedClips(ctx)
    Settings.getInstance().startListener()
    SubtypeSettings.reloadEnabledSubtypes(ctx)
    val newDictBroadcast = Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION)
    ctx.getActivity()?.sendBroadcast(newDictBroadcast)
    LayoutUtilsCustom.onLayoutFileChanged()
    LayoutUtilsCustom.removeMissingLayouts(ctx)
    (ctx.getActivity() as? SettingsActivity)?.prefChanged()
    SupportedEmojis.load(ctx)
    KeyboardSwitcher.getInstance().setThemeNeedsReload()
}

@Suppress("UNCHECKED_CAST") // it is checked... but whatever (except string set, because can't check for that))
private fun settingsToJsonStream(settings: Map<String?, Any?>, out: OutputStream) {
    val booleans = settings.filter { it.key is String && it.value is Boolean } as Map<String, Boolean>
    val ints = settings.filter { it.key is String && it.value is Int } as Map<String, Int>
    val longs = settings.filter { it.key is String && it.value is Long } as Map<String, Long>
    val floats = settings.filter { it.key is String && it.value is Float } as Map<String, Float>
    val strings = settings.filter { it.key is String && it.value is String } as Map<String, String>
    val stringSets = settings.filter { it.key is String && it.value is Set<*> } as Map<String, Set<String>>
    // now write
    out.write("boolean settings\n".toByteArray())
    out.write(Json.encodeToString(booleans).toByteArray())
    out.write("\nint settings\n".toByteArray())
    out.write(Json.encodeToString(ints).toByteArray())
    out.write("\nlong settings\n".toByteArray())
    out.write(Json.encodeToString(longs).toByteArray())
    out.write("\nfloat settings\n".toByteArray())
    out.write(Json.encodeToString(floats).toByteArray())
    out.write("\nstring settings\n".toByteArray())
    out.write(Json.encodeToString(strings).toByteArray())
    out.write("\nstring set settings\n".toByteArray())
    out.write(Json.encodeToString(stringSets).toByteArray())
}

private fun readJsonLinesToSettings(list: List<String>, prefs: SharedPreferences): Boolean {
    val i = list.iterator()
    val e = prefs.edit()
    try {
        while (i.hasNext()) {
            when (i.next()) {
                "boolean settings" -> Json.decodeFromString<Map<String, Boolean>>(i.next()).forEach { e.putBoolean(it.key, it.value) }
                "int settings" -> Json.decodeFromString<Map<String, Int>>(i.next()).forEach { e.putInt(it.key, it.value) }
                "long settings" -> Json.decodeFromString<Map<String, Long>>(i.next()).forEach { e.putLong(it.key, it.value) }
                "float settings" -> Json.decodeFromString<Map<String, Float>>(i.next()).forEach { e.putFloat(it.key, it.value) }
                "string settings" -> Json.decodeFromString<Map<String, String>>(i.next()).forEach { e.putString(it.key, it.value) }
                "string set settings" -> Json.decodeFromString<Map<String, Set<String>>>(i.next()).forEach { e.putStringSet(it.key, it.value) }
            }
        }
        e.apply()
        return true
    } catch (e: Exception) {
        return false
    }
}

private fun restoreEntryToDir(zip: ZipInputStream, baseDir: File, entryName: String): Boolean {
    val file = File(baseDir, entryName)
    val canonicalBase = baseDir.canonicalFile
    val canonicalTarget = file.canonicalFile
    if (canonicalTarget.path != canonicalBase.path
        && !canonicalTarget.path.startsWith(canonicalBase.path + File.separator)
    ) return false
    FileUtils.copyStreamToNewFile(zip, file)
    return true
}

private const val BACKUP_FOLDER = "Download/Tikta"
private const val PREFS_FILE_NAME = "preferences.json"
private const val PROTECTED_PREFS_FILE_NAME = "protected_preferences.json"

private val backupFilePatterns by lazy { listOf(
    "blacklists${File.separator}.*\\.txt".toRegex(),
    "layouts${File.separator}.*${LayoutUtilsCustom.CUSTOM_LAYOUT_PREFIX}+\\..{0,4}".toRegex(), // can't expect a period at the end, as this would break restoring older backups
    "dicts${File.separator}.*${File.separator}.*user\\.dict".toRegex(),
    "UserHistoryDictionary.*${File.separator}UserHistoryDictionary.*\\.(body|header)".toRegex(),
    "custom_background_image.*".toRegex(),
    "custom_font".toRegex(),
    "custom_emoji_font".toRegex(),
    "clipboard/.*".toRegex(),
) }
