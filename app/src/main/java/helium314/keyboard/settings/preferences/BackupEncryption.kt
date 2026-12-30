// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import android.util.Base64
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts backups using AES-256-GCM with a random key, which the user has to store as key file.
 * File format: [MAGIC], IV, encrypted data including the authentication tag.
 * Increase the number in [MAGIC] when changing anything here, older backups must stay readable.
 */
object BackupEncryption {
    private val MAGIC = "TIKTABK1".toByteArray(Charsets.US_ASCII)
    private const val KEY_PREFIX = "TIKTA-BACKUP-KEY-1:"
    private const val KEY_SIZE = 32
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private val HEADER_SIZE = MAGIC.size + IV_SIZE

    class WrongKeyException : GeneralSecurityException()
    class InvalidKeyFileException : IOException()

    fun isEncrypted(data: ByteArray) = data.size >= MAGIC.size && data.copyOf(MAGIC.size).contentEquals(MAGIC)

    fun encrypt(data: ByteArray, key: ByteArray): ByteArray {
        val iv = ByteArray(IV_SIZE).also { SecureRandom().nextBytes(it) }
        val header = MAGIC + iv
        return header + cipher(Cipher.ENCRYPT_MODE, header, key).doFinal(data)
    }

    /** throws [WrongKeyException] if the key is wrong or the data was modified, there is no way to know which */
    fun decrypt(data: ByteArray, key: ByteArray): ByteArray {
        if (data.size < HEADER_SIZE + TAG_BITS / 8) throw WrongKeyException()
        val cipher = cipher(Cipher.DECRYPT_MODE, data.copyOf(HEADER_SIZE), key)
        return try {
            cipher.doFinal(data, HEADER_SIZE, data.size - HEADER_SIZE)
        } catch (_: GeneralSecurityException) {
            throw WrongKeyException()
        }
    }

    private fun cipher(mode: Int, header: ByteArray, key: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, header, MAGIC.size, IV_SIZE))
        updateAAD(header)
    }

    fun createKey() = ByteArray(KEY_SIZE).also { SecureRandom().nextBytes(it) }

    fun toKeyFile(key: ByteArray) = """
        # Tikta backup key. DO NOT SHARE: whoever has this file can open your backups.
        # Keep a copy in a safe place, encrypted backups can't be restored without it.
        $KEY_PREFIX${Base64.encodeToString(key, Base64.NO_WRAP)}
    """.trimIndent() + "\n"

    fun fromKeyFile(content: String): ByteArray {
        val encoded = content.lineSequence().map { it.trim() }.firstOrNull { it.startsWith(KEY_PREFIX) }
            ?: throw InvalidKeyFileException()
        val key = try {
            Base64.decode(encoded.substringAfter(KEY_PREFIX), Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            throw InvalidKeyFileException()
        }
        if (key.size != KEY_SIZE) throw InvalidKeyFileException()
        return key
    }

    // not in filesDir, because this one is replaced when restoring a backup, and used for backups made by Android
    private fun storedKeyFile(context: Context) = File(context.noBackupFilesDir, "backup_key")

    /** The key used for new backups. Null if there is none, i.e. the user has not saved a key file yet. */
    fun getStoredKey(context: Context): ByteArray? = try {
        fromKeyFile(storedKeyFile(context).readText())
    } catch (_: IOException) {
        null
    }

    /** Only call this when the user has the key file, otherwise there will be backups that can't be restored after a reinstall. */
    fun storeKey(context: Context, key: ByteArray) = storedKeyFile(context).writeText(toKeyFile(key))
}
