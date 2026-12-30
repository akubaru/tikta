// SPDX-License-Identifier: GPL-3.0-only
// The way words are read, cached and given to the engine is based on SwipeDecoder.kt of LeanType (GPL-3.0)
package helium314.keyboard.latin.gesture

import android.content.Context
import android.os.Handler
import android.os.Looper
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.makedict.WordProperty
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getSecondaryLocales
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Built-in glide typing, used if the user did not provide a gesture library.
 * It finds the words of the installed dictionaries that match the path of the finger. Everything happens on the device.
 */
object GlideTyping {
    private const val TAG = "GlideTyping"
    private const val RELEASE_DELAY_MILLIS = 10 * 60 * 1000L
    private const val MIN_LETTER_KEYS = 10

    /** a gesture library provided by the user has priority */
    @JvmStatic
    val isUsed get() = !JniUtils.sHaveGestureLib && GlideEngine.isAvailable

    /** whether glide typing is possible, with any library */
    @JvmStatic
    val isPossible get() = JniUtils.sHaveGestureLib || GlideEngine.isAvailable

    /** used by the test screen, called for each completed gesture (not on the main thread) */
    @Volatile
    internal var resultListener: ((GlideResult) -> Unit)? = null

    @JvmStatic
    val isTesting get() = resultListener != null

    /** keys, points and suggested words of a gesture */
    internal class GlideResult(val area: LetterArea, val points: FloatArray, val words: List<String>)

    internal fun onResult(pointers: InputPointers, keyboard: Keyboard, words: List<String>) {
        val listener = resultListener ?: return
        if (!isUsed || pointers.pointerSize == 0) return
        val area = LetterArea(keyboard)
        // without this, words would count as wrong while the engine is still loading
        if (synchronized(this) { engine?.areaId == area.id }) listener(GlideResult(area, area.toEnginePoints(pointers), words))
    }

    /**
     * How much the previous words improve the score of a word. The values are small, so they only decide between
     * words with a similar shape. They were tuned with simulated gestures for Indonesian sentences.
     */
    fun contextBonus(contextGain: Float, isLearnedNextWord: Boolean): Float =
        (if (contextGain < 0) 0f else 0.02f + 0.05f * contextGain) + (if (isLearnedNextWord) 0.02f else 0f)

    /** Random frequently used words of the current main language, empty if the engine is not loaded. Reads a file. */
    internal fun getTestWords(context: Context, count: Int): List<String> {
        val locale = synchronized(this) { engine?.locale } ?: return emptyList()
        val file = wordFile(context, locale)
        if (!file.isFile) return emptyList()
        return selectTestWords(file.readLines().drop(1), count)
    }

    internal fun selectTestWords(lines: List<String>, count: Int): List<String> = lines
        .map { it.substringBefore('\t') to (it.substringAfter('\t').toIntOrNull() ?: 0) }
        .filter { (word, _) -> word.length >= 3 && word.all { it.isLetter() && !it.isUpperCase() } }
        .sortedByDescending { it.second }
        .take(count * 8)
        .shuffled()
        .take(count)
        .map { it.first }

    /** The letter keys and the rectangle around them. The engine uses coordinates relative to that rectangle. */
    internal class LetterArea(keyboard: Keyboard) {
        private val keys = keyboard.sortedKeys.filter { it.code > 0 && Character.isLetter(it.code) }
        val left = keys.minOfOrNull { it.x } ?: 0
        val top = keys.minOfOrNull { it.y } ?: 0
        val width = (keys.maxOfOrNull { it.x + it.width } ?: 0) - left
        val height = (keys.maxOfOrNull { it.y + it.height } ?: 0) - top
        val isUsable = keys.size >= MIN_LETTER_KEYS && width > 0 && height > 0
        val locales = listOf(keyboard.mId.locale) + getSecondaryLocales(keyboard.mId.subtype.rawSubtype.extraValue)
        // lower case, so the shifted keyboard is the same
        val labels = IntArray(keys.size) { String(Character.toChars(keys[it].code)).lowercase(locales[0]).codePointAt(0) }
        val boxes = FloatArray(keys.size * 4) {
            val key = keys[it / 4]
            when (it % 4) {
                0 -> (key.x + key.width / 2f - left) / width
                1 -> (key.y + key.height / 2f - top) / height
                2 -> key.width / 2f / width
                else -> key.height / 2f / height
            }
        }
        val id = "$locales ${labels.contentToString()} ${boxes.contentToString()}"

        /** x, y and time for each point */
        fun toEnginePoints(pointers: InputPointers): FloatArray {
            val x = pointers.xCoordinates
            val y = pointers.yCoordinates
            val times = pointers.times
            return FloatArray(pointers.pointerSize * 3) {
                val i = it / 3
                when (it % 3) {
                    0 -> (x[i] - left).toFloat() / width
                    1 -> (y[i] - top).toFloat() / height
                    else -> (times[i] - times[0]).toFloat()
                }
            }
        }
    }

    private class Engine(val locale: Locale, val areaId: String, val requestId: String, val handle: Long)

    // reading a dictionary and creating the engine can take seconds
    private val loader by lazy { Executors.newSingleThreadExecutor { Thread(it, "glide-load") } }
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val releaseRunnable = Runnable { release() }
    private var engine: Engine? = null
    private var wantedId: String? = null // of the most recent request, older ones are ignored
    private var failedId: String? = null // not tried again

    /** Loads the engine for [keyboard] in background, does nothing if it's already loaded. */
    @JvmStatic
    fun prepare(context: Context, keyboard: Keyboard?, facilitator: DictionaryFacilitator) {
        if (!isUsed || keyboard == null) return
        val settings = Settings.getValues() ?: return
        if (!settings.mGestureInputEnabled) return release()
        handler.removeCallbacks(releaseRunnable)
        val area = LetterArea(keyboard)
        if (!area.isUsable) return // e.g. symbols
        val appContext = context.applicationContext
        val useEmojis = settings.mSuggestEmojis
        val blockOffensive = settings.mBlockPotentiallyOffensive
        val requestId = "$useEmojis $blockOffensive ${area.locales.map { signature(appContext, it) }} ${area.id}"
        synchronized(this) {
            if (requestId == wantedId || requestId == failedId) return
            wantedId = requestId
        }
        loader.execute {
            try {
                load(appContext, area, requestId, facilitator, useEmojis, blockOffensive)
            } catch (e: Exception) {
                Log.e(TAG, "could not load glide typing", e)
                synchronized(this) {
                    failedId = requestId
                    if (wantedId == requestId) wantedId = null
                }
            }
        }
    }

    /** The engine needs a lot of memory, so it's released if the keyboard is not used for a while. */
    @JvmStatic
    fun releaseLater() {
        if (!GlideEngine.isAvailable) return
        handler.removeCallbacks(releaseRunnable)
        handler.postDelayed(releaseRunnable, RELEASE_DELAY_MILLIS)
    }

    @JvmStatic
    @Synchronized
    fun release() {
        engine?.let { GlideEngine.nativeDestroy(it.handle) }
        engine = null
        wantedId = null
    }

    /** Words matching the path, best first, with a score relative to the best one (0 or less). Empty if still loading. */
    @Synchronized
    fun getWords(pointers: InputPointers, keyboard: Keyboard, count: Int): List<Pair<String, Float>> {
        val current = engine ?: return emptyList()
        if (pointers.pointerSize == 0) return emptyList()
        val area = LetterArea(keyboard)
        if (area.id != current.areaId) return emptyList()
        val result = GlideEngine.nativeDecode(current.handle, area.toEnginePoints(pointers), area.height.toFloat() / area.width, count)
        return parseResult(String(result))
    }

    internal fun parseResult(result: String): List<Pair<String, Float>> = result.lineSequence().mapNotNull {
        val score = it.substringAfter('\t', "").toFloatOrNull() ?: return@mapNotNull null
        it.substringBefore('\t') to score
    }.toList()

    private fun load(context: Context, area: LetterArea, requestId: String, facilitator: DictionaryFacilitator,
                     useEmojis: Boolean, blockOffensive: Boolean) {
        val isWanted = { synchronized(this) { wantedId == requestId } }
        if (!isWanted()) return
        val start = System.currentTimeMillis()
        val words = ByteArrayOutputStream()
        area.locales.forEach { words.write(mainWords(context, it, useEmojis, blockOffensive)) }
        // learned and personal words are never written to a file
        if (facilitator.mainLocale == area.locales[0])
            listOf(Dictionary.TYPE_USER_HISTORY, Dictionary.TYPE_USER).forEach { type ->
                words.write(toLines(facilitator.getAllWords(type), blockOffensive))
            }
        if (!isWanted()) return
        val handle = GlideEngine.nativeCreate(area.labels, area.boxes, words.toByteArray())
        Log.i(TAG, "loaded ${area.locales}, ${words.size() / 1024} kB in ${System.currentTimeMillis() - start} ms, success: ${handle != 0L}")
        synchronized(this) {
            when {
                handle == 0L -> failedId = requestId
                wantedId != requestId -> GlideEngine.nativeDestroy(handle)
                else -> {
                    engine?.let { GlideEngine.nativeDestroy(it.handle) }
                    engine = Engine(area.locales[0], area.id, requestId, handle)
                }
            }
        }
    }

    /** Reading all words of a main dictionary is slow, so they are stored in a file until the dictionary changes. */
    private fun mainWords(context: Context, locale: Locale, useEmojis: Boolean, blockOffensive: Boolean): ByteArray {
        val file = wordFile(context, locale)
        val options = "$useEmojis $blockOffensive"
        val header = "$options ${signature(context, locale)}\n".toByteArray()
        if (file.isFile) {
            val content = file.readBytes()
            if (content.size > header.size && header.indices.all { content[it] == header[it] }) return content
        }
        // not using the dictionary of the facilitator, because it might be closed while reading
        val dictionary = DictionaryFactory.createMainDictionaryCollection(context, locale, useEmojis)
        val words = try {
            ByteArrayOutputStream().also { out ->
                dictionary.forEachWord { toLine(it, blockOffensive)?.let { line -> out.write(line) } }
            }.toByteArray()
        } finally {
            dictionary.close()
        }
        if (words.isEmpty()) return words
        // built-in dictionaries are extracted when they are used first, which changes the signature
        val newHeader = "$options ${signature(context, locale)}\n".toByteArray()
        val temp = File(file.path + ".tmp")
        temp.writeBytes(newHeader + words)
        if (!temp.renameTo(file)) temp.delete()
        return words
    }

    private fun wordFile(context: Context, locale: Locale) =
        File(context.noBackupFilesDir, "glide-words-${locale.toLanguageTag()}.tsv")

    /** changes when dictionaries are added, removed or updated */
    private fun signature(context: Context, locale: Locale) = BuildConfig.VERSION_CODE.toString() +
        DictionaryInfoUtils.getCachedDictsForLocale(locale, context).sortedBy { it.name }
            .joinToString("") { " ${it.name}:${it.length()}:${it.lastModified()}" }

    internal fun toLines(words: List<WordProperty>, blockOffensive: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        words.forEach { toLine(it, blockOffensive)?.let { line -> out.write(line) } }
        return out.toByteArray()
    }

    private fun toLine(word: WordProperty, blockOffensive: Boolean): ByteArray? {
        if (word.mIsNotAWord || word.mIsBeginningOfSentence || word.probability <= 0 || word.mWord.isNullOrEmpty()) return null
        if (blockOffensive && word.mIsPossiblyOffensive) return null
        return "${word.mWord}\t${word.probability}\n".toByteArray()
    }
}
