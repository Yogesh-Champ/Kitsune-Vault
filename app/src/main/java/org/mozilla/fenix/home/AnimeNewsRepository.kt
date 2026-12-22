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
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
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

data class MangaNewsItem(
    val title: String,
    val link: String,
    val summary: String,
    val category: String,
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

data class UpcomingAnimeItem(
    val id: Int,
    val title: String,
    val releaseDateLabel: String,
    val format: String,
    val genres: List<String>,
    val coverUrl: String?,
    val siteUrl: String,
)

data class CustomNewsSource(
    val id: String,
    val name: String,
    val url: String,
)

data class CustomNewsArticle(
    val title: String,
    val link: String,
    val summary: String,
    val sourceName: String,
    val sourceId: String,
    val thumbnailUrl: String?,
    val publishedAtMs: Long,
) {
    fun relativeTime(): String {
        if (publishedAtMs <= 0L) return sourceName
        val rel = DateUtils.getRelativeTimeSpanString(
            publishedAtMs,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        )
        return "$sourceName • $rel"
    }
}

/**
 * Clean News Hub repository:
 * - Anime News: MyAnimeList RSS (fallback: ANN)
 * - Manga News: Anime News Network RSS filtered to Manga / Comics / Novels
 * - Upcoming Anime: AniList GraphQL (no API key, SFW only, genre-filterable with dates)
 * - Custom Sources: User-added RSS 2.0 / Atom feeds persisted locally in SharedPreferences
 */
object AnimeNewsRepository {
    private const val PREFS_NAME = "kitsune_home_prefs"
    private const val KEY_ANIME_NEWS_ENABLED = "anime_news_enabled"
    private const val KEY_CUSTOM_SOURCES = "custom_news_sources"

    private const val MAL_RSS_URL = "https://myanimelist.net/rss/news.xml"
    private const val ANN_RSS_URL = "https://www.animenewsnetwork.com/all/rss.xml?ann-edition=us"
    private const val ANILIST_GRAPHQL_URL = "https://graphql.anilist.co"

    private const val CACHE_TTL_MS = 15L * 60L * 1000L
    private const val MAX_ITEMS = 20
    private const val MAX_MANGA_ITEMS = 25
    private const val MAX_CUSTOM_PER_SOURCE = 15

    val UPCOMING_GENRES = listOf(
        "All",
        "Action",
        "Adventure",
        "Comedy",
        "Drama",
        "Fantasy",
        "Horror",
        "Mecha",
        "Music",
        "Mystery",
        "Psychological",
        "Romance",
        "Sci-Fi",
        "Slice of Life",
        "Sports",
        "Supernatural",
        "Thriller",
    )

    val PRESET_SOURCES = listOf(
        "ANN All News" to ANN_RSS_URL,
        "MyAnimeList" to MAL_RSS_URL,
    )

    private val _enabledFlow = MutableStateFlow(true)
    val enabledFlow: StateFlow<Boolean> = _enabledFlow.asStateFlow()

    private val _customSourcesFlow = MutableStateFlow<List<CustomNewsSource>>(emptyList())
    val customSourcesFlow: StateFlow<List<CustomNewsSource>> = _customSourcesFlow.asStateFlow()

    @Volatile
    private var cachedAnimeItems: List<AnimeNewsItem> = emptyList()

    @Volatile
    private var lastAnimeFetchMs: Long = 0L

    @Volatile
    private var cachedMangaItems: List<MangaNewsItem> = emptyList()

    @Volatile
    private var lastMangaFetchMs: Long = 0L

    private val upcomingCache = mutableMapOf<String, Pair<Long, List<UpcomingAnimeItem>>>()
    private val customFeedCache = mutableMapOf<String, Pair<Long, List<CustomNewsArticle>>>()
    private val thumbCache = object : LruCache<String, Bitmap>(48) {}

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _enabledFlow.value = prefs.getBoolean(KEY_ANIME_NEWS_ENABLED, true)
        _customSourcesFlow.value = readCustomSources(prefs.getString(KEY_CUSTOM_SOURCES, null))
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

    suspend fun getCustomSources(context: Context): List<CustomNewsSource> = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val list = readCustomSources(prefs.getString(KEY_CUSTOM_SOURCES, null))
        _customSourcesFlow.value = list
        list
    }

    suspend fun addCustomSource(context: Context, name: String, rawUrl: String): Result<CustomNewsSource> =
        withContext(Dispatchers.IO) {
            val cleanName = name.trim()
            val cleanUrl = rawUrl.trim()
            if (cleanName.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Enter a source name"))
            if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
                return@withContext Result.failure(IllegalArgumentException("Feed URL must start with https:// or http://"))
            }
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val current = readCustomSources(prefs.getString(KEY_CUSTOM_SOURCES, null)).toMutableList()
            if (current.any { it.url.equals(cleanUrl, ignoreCase = true) }) {
                return@withContext Result.failure(IllegalArgumentException("This feed URL is already added"))
            }
            val added = CustomNewsSource(
                id = UUID.randomUUID().toString(),
                name = cleanName.take(40),
                url = cleanUrl,
            )
            current.add(added)
            writeCustomSources(context, current)
            _customSourcesFlow.value = current
            Result.success(added)
        }

    suspend fun removeCustomSource(context: Context, id: String) = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = readCustomSources(prefs.getString(KEY_CUSTOM_SOURCES, null)).filterNot { it.id == id }
        writeCustomSources(context, updated)
        synchronized(customFeedCache) { customFeedCache.remove(id) }
        _customSourcesFlow.value = updated
    }

    private fun readCustomSources(rawJson: String?): List<CustomNewsSource> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val url = obj.optString("url").takeIf { it.startsWith("http") } ?: continue
                    add(CustomNewsSource(id = id, name = name, url = url))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeCustomSources(context: Context, list: List<CustomNewsSource>) {
        val arr = JSONArray()
        list.forEach { src ->
            arr.put(
                JSONObject().apply {
                    put("id", src.id)
                    put("name", src.name)
                    put("url", src.url)
                },
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_SOURCES, arr.toString())
            .apply()
    }

    suspend fun loadNews(context: Context, forceRefresh: Boolean = false): List<AnimeNewsItem> {
        return withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!forceRefresh && cachedAnimeItems.isNotEmpty() && (now - lastAnimeFetchMs) < CACHE_TTL_MS) {
                return@withContext cachedAnimeItems
            }
            val fresh = runCatching { fetchAnimeRss(MAL_RSS_URL, "MyAnimeList") }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: runCatching { fetchAnimeRss(ANN_RSS_URL, "ANN") }.getOrNull().orEmpty()
            if (fresh.isNotEmpty()) {
                cachedAnimeItems = fresh
                lastAnimeFetchMs = System.currentTimeMillis()
            }
            cachedAnimeItems
        }
    }

    suspend fun loadMangaNews(context: Context, forceRefresh: Boolean = false): List<MangaNewsItem> {
        return withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!forceRefresh && cachedMangaItems.isNotEmpty() && (now - lastMangaFetchMs) < CACHE_TTL_MS) {
                return@withContext cachedMangaItems
            }
            val fresh = runCatching { fetchMangaRss(ANN_RSS_URL) }.getOrNull().orEmpty()
            if (fresh.isNotEmpty()) {
                cachedMangaItems = fresh
                lastMangaFetchMs = System.currentTimeMillis()
            }
            cachedMangaItems
        }
    }

    suspend fun loadUpcomingAnime(
        context: Context,
        genre: String,
        forceRefresh: Boolean = false,
    ): List<UpcomingAnimeItem> {
        return withContext(Dispatchers.IO) {
            val cacheKey = genre.ifBlank { "All" }
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                synchronized(upcomingCache) {
                    upcomingCache[cacheKey]?.let { (ts, list) ->
                        if (list.isNotEmpty() && (now - ts) < CACHE_TTL_MS) {
                            return@withContext list
                        }
                    }
                }
            }
            val fresh = runCatching { fetchUpcomingFromAniList(cacheKey) }.getOrNull().orEmpty()
            if (fresh.isNotEmpty()) {
                synchronized(upcomingCache) {
                    upcomingCache[cacheKey] = System.currentTimeMillis() to fresh
                }
                return@withContext fresh
            }
            synchronized(upcomingCache) { upcomingCache[cacheKey]?.second.orEmpty() }
        }
    }

    suspend fun loadCustomNews(
        context: Context,
        sourceIdFilter: String? = null,
        forceRefresh: Boolean = false,
    ): List<CustomNewsArticle> {
        return withContext(Dispatchers.IO) {
            val sources = getCustomSources(context)
            val targets = if (sourceIdFilter != null) {
                sources.filter { it.id == sourceIdFilter }
            } else {
                sources
            }
            val now = System.currentTimeMillis()
            val merged = mutableListOf<CustomNewsArticle>()
            targets.forEach { src ->
                val cached = if (!forceRefresh) {
                    synchronized(customFeedCache) {
                        customFeedCache[src.id]?.takeIf { (ts, list) ->
                            list.isNotEmpty() && (now - ts) < CACHE_TTL_MS
                        }?.second
                    }
                } else {
                    null
                }
                val items = cached ?: runCatching { fetchGenericFeed(src) }.getOrNull().orEmpty().also { fresh ->
                    if (fresh.isNotEmpty()) {
                        synchronized(customFeedCache) {
                            customFeedCache[src.id] = System.currentTimeMillis() to fresh
                        }
                    }
                }
                merged.addAll(items)
            }
            merged.sortedByDescending { it.publishedAtMs }
        }
    }

    suspend fun loadThumbnail(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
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
                    while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) {
                        sample *= 2
                    }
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

    private fun fetchAnimeRss(urlStr: String, source: String): List<AnimeNewsItem> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "KitsuneVault/2.0")
        }
        return try {
            if (conn.responseCode !in 200..299) return emptyList()
            conn.inputStream.use { parseAnimeRss(it, source) }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchMangaRss(urlStr: String): List<MangaNewsItem> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "KitsuneVault/2.0")
        }
        return try {
            if (conn.responseCode !in 200..299) return emptyList()
            conn.inputStream.use { parseMangaRss(it) }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchGenericFeed(src: CustomNewsSource): List<CustomNewsArticle> {
        val conn = (URL(src.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "KitsuneVault/2.0")
        }
        return try {
            if (conn.responseCode !in 200..299) return emptyList()
            conn.inputStream.use { parseGenericRssOrAtom(it, src) }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchUpcomingFromAniList(genre: String): List<UpcomingAnimeItem> {
        val todayInt = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()).toInt()
        val hasGenre = genre != "All" && genre.isNotBlank()
        val query = if (hasGenre) {
            """
            query (${'$'}genre: String, ${'$'}startAfter: FuzzyDateInt) {
              Page(page: 1, perPage: 30) {
                media(
                  type: ANIME,
                  isAdult: false,
                  status: NOT_YET_RELEASED,
                  genre: ${'$'}genre,
                  startDate_greater: ${'$'}startAfter,
                  sort: [START_DATE, POPULARITY_DESC]
                ) {
                  id
                  title { romaji english }
                  startDate { year month day }
                  format
                  season
                  seasonYear
                  genres
                  siteUrl
                  coverImage { large medium }
                }
              }
            }
            """.trimIndent()
        } else {
            """
            query (${'$'}startAfter: FuzzyDateInt) {
              Page(page: 1, perPage: 30) {
                media(
                  type: ANIME,
                  isAdult: false,
                  status: NOT_YET_RELEASED,
                  startDate_greater: ${'$'}startAfter,
                  sort: [START_DATE, POPULARITY_DESC]
                ) {
                  id
                  title { romaji english }
                  startDate { year month day }
                  format
                  season
                  seasonYear
                  genres
                  siteUrl
                  coverImage { large medium }
                }
              }
            }
            """.trimIndent()
        }
        val variables = JSONObject().apply {
            put("startAfter", todayInt)
            if (hasGenre) put("genre", genre)
        }
        val body = JSONObject().apply {
            put("query", query)
            put("variables", variables)
        }.toString().toByteArray(Charsets.UTF_8)

        val conn = (URL(ANILIST_GRAPHQL_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "KitsuneVault/2.0")
        }
        return try {
            conn.outputStream.use { it.write(body) }
            if (conn.responseCode !in 200..299) return emptyList()
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val mediaArr = JSONObject(text)
                .optJSONObject("data")
                ?.optJSONObject("Page")
                ?.optJSONArray("media")
                ?: return emptyList()

            val result = mutableListOf<UpcomingAnimeItem>()
            for (i in 0 until mediaArr.length()) {
                val obj = mediaArr.optJSONObject(i) ?: continue
                val id = obj.optInt("id", 0)
                val titleObj = obj.optJSONObject("title")
                val english = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                val romaji = titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                val title = english ?: romaji ?: continue

                val startObj = obj.optJSONObject("startDate")
                val year = startObj?.optInt("year", 0)?.takeIf { it > 0 }
                val month = startObj?.optInt("month", 0)?.takeIf { it > 0 }
                val day = startObj?.optInt("day", 0)?.takeIf { it > 0 }
                val season = obj.optString("season").takeIf { it.isNotBlank() && it != "null" }
                val seasonYear = obj.optInt("seasonYear", 0).takeIf { it > 0 }
                val dateLabel = formatUpcomingDate(year, month, day, season, seasonYear)

                val fmt = obj.optString("format").takeIf { it.isNotBlank() && it != "null" }
                    ?.replace("_", " ")
                    ?: "TV"
                val genresArr = obj.optJSONArray("genres")
                val genres = mutableListOf<String>()
                if (genresArr != null) {
                    for (j in 0 until genresArr.length()) {
                        genresArr.optString(j).takeIf { it.isNotBlank() }?.let { genres.add(it) }
                    }
                }
                val coverObj = obj.optJSONObject("coverImage")
                val coverUrl = coverObj?.optString("large")?.takeIf { it.startsWith("http") }
                    ?: coverObj?.optString("medium")?.takeIf { it.startsWith("http") }
                val siteUrl = obj.optString("siteUrl").takeIf { it.startsWith("http") }
                    ?: "https://anilist.co/anime/$id"

                result.add(
                    UpcomingAnimeItem(
                        id = id,
                        title = title,
                        releaseDateLabel = dateLabel,
                        format = fmt,
                        genres = genres,
                        coverUrl = coverUrl,
                        siteUrl = siteUrl,
                    ),
                )
            }
            result
        } finally {
            conn.disconnect()
        }
    }

    private fun formatUpcomingDate(
        year: Int?,
        month: Int?,
        day: Int?,
        season: String?,
        seasonYear: Int?,
    ): String {
        val monthNames = arrayOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
        )
        return when {
            year != null && month in 1..12 && day in 1..31 -> "${monthNames[month!! - 1]} $day, $year"
            year != null && month in 1..12 -> "${monthNames[month!! - 1]} $year"
            season != null && seasonYear != null -> {
                val prettySeason = season.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) }
                "$prettySeason $seasonYear"
            }
            year != null -> year.toString()
            else -> "TBA"
        }
    }

    @Suppress("NestedBlockDepth", "CyclomaticComplexMethod")
    private fun parseAnimeRss(stream: InputStream, source: String): List<AnimeNewsItem> {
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
                                thumb = attrUrl?.takeIf { it.isNotBlank() }
                                    ?: parser.nextText().trim().takeIf { it.isNotBlank() }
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
                                    publishedAtMs = parseFeedDate(pubDateStr),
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

    @Suppress("NestedBlockDepth", "CyclomaticComplexMethod")
    private fun parseMangaRss(stream: InputStream): List<MangaNewsItem> {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(stream, "UTF-8")

        val items = mutableListOf<MangaNewsItem>()
        var inItem = false
        var title = ""
        var link = ""
        var desc = ""
        var pubDateStr = ""
        val categories = mutableListOf<String>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && items.size < MAX_MANGA_ITEMS) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name?.lowercase(Locale.US).orEmpty()
                    if (name == "item") {
                        inItem = true
                        title = ""
                        link = ""
                        desc = ""
                        pubDateStr = ""
                        categories.clear()
                    } else if (inItem) {
                        when (name) {
                            "title" -> title = cleanHtml(parser.nextText())
                            "link" -> link = parser.nextText().trim()
                            "description" -> desc = cleanHtml(parser.nextText())
                            "pubdate" -> pubDateStr = parser.nextText().trim()
                            "category" -> {
                                val cat = cleanHtml(parser.nextText())
                                if (cat.isNotBlank()) categories.add(cat)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name?.lowercase(Locale.US) == "item" && inItem) {
                        inItem = false
                        val matchedCat = categories.firstOrNull { cat ->
                            val low = cat.lowercase(Locale.US)
                            low == "manga" || low == "comics" || low == "novels" || low == "light novels"
                        }
                        val isManga = matchedCat != null ||
                            title.contains("manga", ignoreCase = true) ||
                            title.contains("webtoon", ignoreCase = true) ||
                            title.contains("light novel", ignoreCase = true)
                        if (isManga && title.isNotBlank() && link.startsWith("http")) {
                            items.add(
                                MangaNewsItem(
                                    title = title,
                                    link = link,
                                    summary = desc.take(160),
                                    category = matchedCat ?: "Manga",
                                    publishedAtMs = parseFeedDate(pubDateStr),
                                    source = "ANN",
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

    /** Parses both RSS 2.0 (<item>) and Atom (<entry>) feeds for user-added news sources. */
    @Suppress("NestedBlockDepth", "CyclomaticComplexMethod")
    private fun parseGenericRssOrAtom(stream: InputStream, src: CustomNewsSource): List<CustomNewsArticle> {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(stream, "UTF-8")

        val items = mutableListOf<CustomNewsArticle>()
        var inEntry = false
        var title = ""
        var link = ""
        var desc = ""
        var thumb: String? = null
        var dateStr = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && items.size < MAX_CUSTOM_PER_SOURCE) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name?.lowercase(Locale.US).orEmpty()
                    if (name == "item" || name == "entry") {
                        inEntry = true
                        title = ""
                        link = ""
                        desc = ""
                        thumb = null
                        dateStr = ""
                    } else if (inEntry) {
                        when (name) {
                            "title" -> title = cleanHtml(parser.nextText())
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                if (!href.isNullOrBlank()) {
                                    if (link.isBlank()) link = href.trim()
                                } else {
                                    val txt = parser.nextText().trim()
                                    if (txt.startsWith("http")) link = txt
                                }
                            }
                            "description", "summary", "content" -> {
                                if (desc.isBlank()) desc = cleanHtml(parser.nextText())
                            }
                            "pubdate", "published", "updated" -> {
                                if (dateStr.isBlank()) dateStr = parser.nextText().trim()
                            }
                            "thumbnail" -> {
                                val attrUrl = parser.getAttributeValue(null, "url")
                                if (!attrUrl.isNullOrBlank()) {
                                    thumb = attrUrl.trim()
                                } else {
                                    val txt = parser.nextText().trim()
                                    if (txt.startsWith("http")) thumb = txt
                                }
                            }
                            "enclosure" -> {
                                val type = parser.getAttributeValue(null, "type").orEmpty()
                                val url = parser.getAttributeValue(null, "url").orEmpty()
                                if (thumb == null && type.startsWith("image/") && url.startsWith("http")) {
                                    thumb = url
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val endName = parser.name?.lowercase(Locale.US).orEmpty()
                    if ((endName == "item" || endName == "entry") && inEntry) {
                        inEntry = false
                        if (title.isNotBlank() && link.startsWith("http")) {
                            items.add(
                                CustomNewsArticle(
                                    title = title,
                                    link = link,
                                    summary = desc.take(160),
                                    sourceName = src.name,
                                    sourceId = src.id,
                                    thumbnailUrl = thumb,
                                    publishedAtMs = parseFeedDate(dateStr),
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

    private fun parseFeedDate(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).parse(raw)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }
}
