/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import android.util.LruCache
import androidx.core.text.HtmlCompat
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.mozilla.fenix.components.TorProxyController
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

data class AnimeNewsItem(
    val title: String,
    val link: String,
    val summary: String,
    val thumbnailUrl: String?,
    val publishedAtMs: Long,
    val source: String,
) {
    fun relativeTime(): String {
        if (publishedAtMs <= 0L) return source
        val rel = DateUtils.getRelativeTimeSpanString(
            publishedAtMs,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        )
        return "$source • $rel"
    }
}

/**
 * Lightweight, privacy-friendly Anime News RSS reader backed by MyAnimeList (fallback: ANN).
 * Uses in-memory caching (15 min) and pauses direct fetching while Tor Mode is active.
 */
object AnimeNewsRepository {
    private const val PREFS_NAME = "kitsune_home_prefs"
    private const val KEY_ANIME_NEWS_ENABLED = "anime_news_enabled"
    private const val MAL_RSS_URL = "https://myanimelist.net/rss/news.xml"
    private const val ANN_RSS_URL = "https://www.animenewsnetwork.com/all/rss.xml?ann-edition=us"
    private const val CACHE_TTL_MS = 15L * 60L * 1000L
    private const val MAX_ITEMS = 8

    private val _enabledFlow = MutableStateFlow(true)
    val enabledFlow: StateFlow<Boolean> = _enabledFlow.asStateFlow()

    @Volatile
    private var cachedItems: List<AnimeNewsItem> = emptyList()

    @Volatile
    private var lastFetchMs: Long = 0L

    private val thumbCache = object : LruCache<String, Bitmap>(16) {}

    fun init(context: Context) {
        _enabledFlow.value = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ANIME_NEWS_ENABLED, true)
    }

    fun isEnabled(context: Context): Boolean {
        val enabled = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ANIME_NEWS_ENABLED, true)
        _enabledFlow.value = enabled
        return enabled
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ANIME_NEWS_ENABLED, enabled)
            .apply()
        _enabledFlow.value = enabled
    }

    suspend fun loadNews(context: Context, forceRefresh: Boolean = false): List<AnimeNewsItem> {
        if (TorProxyController.isEnabled(context)) return emptyList()
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedItems.isNotEmpty() && (now - lastFetchMs) < CACHE_TTL_MS) {
            return cachedItems
        }
        return withContext(Dispatchers.IO) {
            val fresh = runCatching { fetchRss(MAL_RSS_URL, "MyAnimeList") }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: runCatching { fetchRss(ANN_RSS_URL, "ANN") }.getOrNull().orEmpty()
            if (fresh.isNotEmpty()) {
                cachedItems = fresh
                lastFetchMs = System.currentTimeMillis()
            }
            cachedItems
        }
    }

    suspend fun loadThumbnail(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank() || TorProxyController.isEnabled(context)) return null
        thumbCache.get(url)?.takeIf { !it.isRecycled }?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6_000
                    readTimeout = 6_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "KitsuneVault/2.0")
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val bytes = conn.inputStream.use { it.readBytes() }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= 320) sample *= 2
                    val bmp = BitmapFactory.decodeByteArray(
                        bytes,
                        0,
                        bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    )
                    if (bmp != null) thumbCache.put(url, bmp)
                    bmp
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
    }

    private fun fetchRss(urlStr: String, source: String): List<AnimeNewsItem> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "KitsuneVault/2.0")
        }
        return try {
            if (conn.responseCode !in 200..299) return emptyList()
            conn.inputStream.use { parseRss(it, source) }
        } finally {
            conn.disconnect()
        }
    }

    @Suppress("NestedBlockDepth", "CyclomaticComplexMethod")
    private fun parseRss(stream: InputStream, source: String): List<AnimeNewsItem> {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(stream, "UTF-8")

        val items = mutableListOf<AnimeNewsItem>()
        var inItem = false
        var title = ""
        var link = ""
        var desc = ""
        var thumb: String? = null
        var pubDateStr = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && items.size < MAX_ITEMS) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name?.lowercase(Locale.US).orEmpty()
                    if (name == "item") {
                        inItem = true
                        title = ""
                        link = ""
                        desc = ""
                        thumb = null
                        pubDateStr = ""
                    } else if (inItem) {
                        when (name) {
                            "title" -> title = cleanHtml(parser.nextText())
                            "link" -> link = parser.nextText().trim()
                            "description" -> desc = cleanHtml(parser.nextText())
                            "pubdate" -> pubDateStr = parser.nextText().trim()
                            "thumbnail" -> {
                                val attrUrl = parser.getAttributeValue(null, "url")
                                thumb = attrUrl?.takeIf { it.isNotBlank() } ?: parser.nextText().trim().takeIf { it.isNotBlank() }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name?.lowercase(Locale.US) == "item" && inItem) {
                        inItem = false
                        if (title.isNotBlank() && link.startsWith("http")) {
                            items.add(
                                AnimeNewsItem(
                                    title = title,
                                    link = link,
                                    summary = desc.take(140),
                                    thumbnailUrl = thumb,
                                    publishedAtMs = parseRfc822Date(pubDateStr),
                                    source = source,
                                ),
                            )
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return items
    }

    private fun cleanHtml(raw: String): String =
        HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun parseRfc822Date(raw: String): Long {
        if (raw.isBlank()) return 0L
        return runCatching {
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).parse(raw)?.time ?: 0L
        }.getOrDefault(0L)
    }
}
