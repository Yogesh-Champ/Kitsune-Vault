/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.support.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Isolated storage and lock manager for the Hidden Space ("second browser") mode.
 *
 * Uses GeckoView container context [HIDDEN_CONTEXT_ID] for separate cookies/logins/site storage,
 * stores browsing history and shortcuts strictly in app-private JSON, and manages separate custom
 * wallpapers for Normal Home vs Hidden Space Home.
 */
@Suppress("TooManyFunctions", "LargeClass")
object HiddenSpaceStorage {
    const val HIDDEN_CONTEXT_ID = "kitsune_hidden_space"
    private const val HIDDEN_DIR_NAME = "hidden_space"
    private const val NORMAL_WALLPAPER_DIR_NAME = "custom_wallpapers"
    private const val HISTORY_FILE_NAME = "hidden_history.json"
    private const val SHORTCUTS_FILE_NAME = "hidden_shortcuts.json"
    private const val NORMAL_WALLPAPER_FILE = "normal_wallpaper.jpg"
    private const val HIDDEN_WALLPAPER_FILE = "hidden_wallpaper.jpg"
    private const val MAX_HISTORY_ENTRIES = 1500
    private const val MAX_WALLPAPER_DIM = 1920
    private const val GRACE_PERIOD_MS = 60_000L

    data class HiddenHistoryEntry(
        val url: String,
        val title: String,
        val timestamp: Long,
    )

    data class HiddenShortcut(
        val id: String,
        val title: String,
        val url: String,
    )

    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastBackgroundRealtimeMs: Long = 0L

    @Volatile
    private var loadedFromDisk = false

    @Volatile
    var isActiveInForeground: Boolean = false

    private val historyEntries = mutableListOf<HiddenHistoryEntry>()
    private val shortcutEntries = mutableListOf<HiddenShortcut>()

    private val _unlockedFlow = MutableStateFlow(false)
    val unlockedFlow: StateFlow<Boolean> = _unlockedFlow.asStateFlow()

    private val _historyFlow = MutableStateFlow<List<HiddenHistoryEntry>>(emptyList())
    val historyFlow: StateFlow<List<HiddenHistoryEntry>> = _historyFlow.asStateFlow()

    private val _shortcutsFlow = MutableStateFlow<List<HiddenShortcut>>(emptyList())
    val shortcutsFlow: StateFlow<List<HiddenShortcut>> = _shortcutsFlow.asStateFlow()

    private val _normalWallpaperVersionFlow = MutableStateFlow(0L)
    val normalWallpaperVersionFlow: StateFlow<Long> = _normalWallpaperVersionFlow.asStateFlow()

    private val _hiddenWallpaperVersionFlow = MutableStateFlow(0L)
    val hiddenWallpaperVersionFlow: StateFlow<Long> = _hiddenWallpaperVersionFlow.asStateFlow()

    val isUnlocked: Boolean
        get() = _unlockedFlow.value

    fun isHiddenContext(contextId: String?): Boolean = contextId == HIDDEN_CONTEXT_ID

    fun init(context: Context) {
        appContext = context.applicationContext
        ensureLoaded(context.applicationContext)
    }

    fun unlock() {
        lastBackgroundRealtimeMs = 0L
        _unlockedFlow.value = true
    }

    fun lock() {
        lastBackgroundRealtimeMs = 0L
        isActiveInForeground = false
        _unlockedFlow.value = false
    }

    fun onAppBackgrounded() {
        if (_unlockedFlow.value) {
            lastBackgroundRealtimeMs = SystemClock.elapsedRealtime()
        }
    }

    /**
     * Checks whether the 1-minute grace period elapsed while backgrounded.
     *
     * @return true if Hidden Space was unlocked and has now auto-locked.
     */
    fun onAppForegrounded(): Boolean {
        val bgAt = lastBackgroundRealtimeMs
        lastBackgroundRealtimeMs = 0L
        if (_unlockedFlow.value && bgAt > 0L) {
            val elapsed = SystemClock.elapsedRealtime() - bgAt
            if (elapsed >= GRACE_PERIOD_MS) {
                isActiveInForeground = false
                _unlockedFlow.value = false
                return true
            }
        }
        return false
    }

    fun shouldStoreUri(uri: String): Boolean {
        val normalized = uri.trim().lowercase(Locale.ROOT)
        return normalized.startsWith("http://") || normalized.startsWith("https://")
    }

    fun recordVisit(
        url: String,
        title: String = "",
        context: Context? = appContext,
    ) {
        if (!shouldStoreUri(url)) return
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            ctx?.let { ensureLoaded(it) }
            val existingTitle = historyEntries.firstOrNull { it.url == url }?.title.orEmpty()
            historyEntries.removeAll { it.url == url }
            val resolvedTitle = title.ifBlank { existingTitle.ifBlank { url } }
            historyEntries.add(
                0,
                HiddenHistoryEntry(
                    url = url,
                    title = resolvedTitle,
                    timestamp = System.currentTimeMillis(),
                ),
            )
            if (historyEntries.size > MAX_HISTORY_ENTRIES) {
                historyEntries.subList(MAX_HISTORY_ENTRIES, historyEntries.size).clear()
            }
            ctx?.let { persistHistoryLocked(it) }
            _historyFlow.value = historyEntries.toList()
        }
    }

    fun updateTitle(
        url: String,
        title: String,
        context: Context? = appContext,
    ) {
        if (!shouldStoreUri(url) || title.isBlank()) return
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            ctx?.let { ensureLoaded(it) }
            val idx = historyEntries.indexOfFirst { it.url == url }
            if (idx >= 0) {
                val old = historyEntries[idx]
                if (old.title != title) {
                    historyEntries[idx] = old.copy(title = title)
                    ctx?.let { persistHistoryLocked(it) }
                    _historyFlow.value = historyEntries.toList()
                }
            }
        }
    }

    fun getHistory(context: Context? = appContext): List<HiddenHistoryEntry> {
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            ctx?.let { ensureLoaded(it) }
            return historyEntries.toList()
        }
    }

    fun getVisited(urls: List<String>): List<Boolean> {
        synchronized(lock) {
            appContext?.let { ensureLoaded(it) }
            val visitedSet = historyEntries.mapTo(HashSet(historyEntries.size)) { it.url }
            return urls.map { it in visitedSet }
        }
    }

    fun deleteEntry(url: String, context: Context? = appContext) {
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            ctx?.let { ensureLoaded(it) }
            if (historyEntries.removeAll { it.url == url }) {
                ctx?.let { persistHistoryLocked(it) }
                _historyFlow.value = historyEntries.toList()
            }
        }
    }

    fun clearHistory(context: Context? = appContext) {
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            historyEntries.clear()
            loadedFromDisk = true
            ctx?.let { getHistoryFile(it).delete() }
            _historyFlow.value = emptyList()
        }
    }

    // --- Hidden Shortcuts ---

    fun getShortcuts(context: Context? = appContext): List<HiddenShortcut> {
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            ctx?.let { ensureLoaded(it) }
            return shortcutEntries.toList()
        }
    }

    fun addShortcut(
        title: String,
        rawUrl: String,
        context: Context? = appContext,
    ) {
        val normalizedUrl = normalizeShortcutUrl(rawUrl) ?: return
        val resolvedTitle = title.trim().ifBlank { deriveShortcutTitle(normalizedUrl) }
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            ctx?.let { ensureLoaded(it) }
            shortcutEntries.add(
                HiddenShortcut(
                    id = UUID.randomUUID().toString(),
                    title = resolvedTitle,
                    url = normalizedUrl,
                ),
            )
            ctx?.let { persistShortcutsLocked(it) }
            _shortcutsFlow.value = shortcutEntries.toList()
        }
    }

    fun updateShortcut(
        id: String,
        title: String,
        rawUrl: String,
        context: Context? = appContext,
    ) {
        val normalizedUrl = normalizeShortcutUrl(rawUrl) ?: return
        val resolvedTitle = title.trim().ifBlank { deriveShortcutTitle(normalizedUrl) }
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            ctx?.let { ensureLoaded(it) }
            val idx = shortcutEntries.indexOfFirst { it.id == id }
            if (idx >= 0) {
                shortcutEntries[idx] = shortcutEntries[idx].copy(title = resolvedTitle, url = normalizedUrl)
                ctx?.let { persistShortcutsLocked(it) }
                _shortcutsFlow.value = shortcutEntries.toList()
            }
        }
    }

    fun removeShortcut(id: String, context: Context? = appContext) {
        val ctx = context?.applicationContext ?: appContext
        synchronized(lock) {
            ctx?.let { ensureLoaded(it) }
            if (shortcutEntries.removeAll { it.id == id }) {
                ctx?.let { persistShortcutsLocked(it) }
                _shortcutsFlow.value = shortcutEntries.toList()
            }
        }
    }

    private fun normalizeShortcutUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun deriveShortcutTitle(url: String): String {
        val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
        val clean = host.removePrefix("www.")
        return clean.substringBefore('.').replaceFirstChar { it.uppercase() }.ifBlank { url }
    }

    // --- Custom Wallpapers (Normal vs Hidden isolated) ---

    fun getCustomWallpaperFile(context: Context, isHidden: Boolean): File {
        return if (isHidden) {
            File(File(context.filesDir, HIDDEN_DIR_NAME), HIDDEN_WALLPAPER_FILE)
        } else {
            File(File(context.filesDir, NORMAL_WALLPAPER_DIR_NAME), NORMAL_WALLPAPER_FILE)
        }
    }

    fun hasCustomWallpaper(context: Context, isHidden: Boolean): Boolean {
        val file = getCustomWallpaperFile(context, isHidden)
        return file.exists() && file.length() > 0L
    }

    fun saveCustomWallpaper(context: Context, sourceUri: Uri, isHidden: Boolean): Boolean {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            var sampleSize = 1
            val maxOrig = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            if (maxOrig > MAX_WALLPAPER_DIM) {
                while (maxOrig / sampleSize > MAX_WALLPAPER_DIM) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return false

            writeWallpaperBitmap(context, bitmap, isHidden)
        }.getOrDefault(false)
    }

    fun saveCustomWallpaperFile(context: Context, sourceFile: File, isHidden: Boolean): Boolean {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, boundsOpts)
            var sampleSize = 1
            val maxOrig = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            if (maxOrig > MAX_WALLPAPER_DIM) {
                while (maxOrig / sampleSize > MAX_WALLPAPER_DIM) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts) ?: return false
            writeWallpaperBitmap(context, bitmap, isHidden)
        }.getOrDefault(false)
    }

    fun clearCustomWallpaper(context: Context, isHidden: Boolean) {
        val file = getCustomWallpaperFile(context, isHidden)
        if (file.exists()) {
            file.delete()
        }
        bumpWallpaperVersion(isHidden)
    }

    private fun writeWallpaperBitmap(context: Context, bitmap: Bitmap, isHidden: Boolean): Boolean {
        val target = getCustomWallpaperFile(context, isHidden)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        return try {
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            bumpWallpaperVersion(isHidden)
            true
        } finally {
            bitmap.recycle()
        }
    }

    private fun bumpWallpaperVersion(isHidden: Boolean) {
        if (isHidden) {
            _hiddenWallpaperVersionFlow.value = System.currentTimeMillis()
        } else {
            _normalWallpaperVersionFlow.value = System.currentTimeMillis()
        }
    }

    private fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (loadedFromDisk) return
            loadedFromDisk = true
            val histFile = getHistoryFile(context)
            if (histFile.exists()) {
                runCatching {
                    val arr = JSONArray(histFile.readText())
                    historyEntries.clear()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val url = obj.optString("url")
                        if (url.isNotBlank()) {
                            historyEntries.add(
                                HiddenHistoryEntry(
                                    url = url,
                                    title = obj.optString("title", url),
                                    timestamp = obj.optLong("ts", 0L),
                                ),
                            )
                        }
                    }
                    _historyFlow.value = historyEntries.toList()
                }
            }
            val scFile = getShortcutsFile(context)
            if (scFile.exists()) {
                runCatching {
                    val arr = JSONArray(scFile.readText())
                    shortcutEntries.clear()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val url = obj.optString("url")
                        if (id.isNotBlank() && url.isNotBlank()) {
                            shortcutEntries.add(
                                HiddenShortcut(
                                    id = id,
                                    title = obj.optString("title", url),
                                    url = url,
                                ),
                            )
                        }
                    }
                    _shortcutsFlow.value = shortcutEntries.toList()
                }
            }
        }
    }

    private fun persistHistoryLocked(context: Context) {
        runCatching {
            val file = getHistoryFile(context)
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            historyEntries.forEach { entry ->
                arr.put(
                    JSONObject().apply {
                        put("url", entry.url)
                        put("title", entry.title)
                        put("ts", entry.timestamp)
                    },
                )
            }
            val tmp = File(file.parentFile, "${HISTORY_FILE_NAME}.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun persistShortcutsLocked(context: Context) {
        runCatching {
            val file = getShortcutsFile(context)
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            shortcutEntries.forEach { sc ->
                arr.put(
                    JSONObject().apply {
                        put("id", sc.id)
                        put("title", sc.title)
                        put("url", sc.url)
                    },
                )
            }
            val tmp = File(file.parentFile, "${SHORTCUTS_FILE_NAME}.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun getHistoryFile(context: Context): File =
        File(File(context.filesDir, HIDDEN_DIR_NAME), HISTORY_FILE_NAME)

    private fun getShortcutsFile(context: Context): File =
        File(File(context.filesDir, HIDDEN_DIR_NAME), SHORTCUTS_FILE_NAME)
}
