package com.example.lyrics

import android.content.Context
import com.example.model.LyricsDocument
import com.example.model.LyricsProvider
import com.example.model.LyricsProviderSelectionMode
import com.example.system.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Fetches synced (or plain fallback) lyrics from the free public LRCLIB API
 * (https://lrclib.net/api/get) with local disk + in-memory caching so the same
 * song is never queried repeatedly.
 */
object OnlineLyricsClient {

    private const val BASE_GET_URL = "https://lrclib.net/api/get"
    private const val BASE_SEARCH_URL = "https://lrclib.net/api/search"
    private const val USER_AGENT = "ToneDesk/1.0 (Android DAP Music Player)"
    private const val TIMEOUT_MS = 6_000
    private const val SEARCH_TIMEOUT_MS = 8_000
    private const val CACHE_DIR_NAME = "lyrics_cache"
    private const val SAVED_DIR_NAME = "saved_lyrics"
    private const val MISS_SENTINEL = "__NO_LYRICS__"

    private val memoryCache = ConcurrentHashMap<String, LyricsDocument>()
    private val manualMemoryCache = ConcurrentHashMap<String, LyricsDocument>()
    private val sessionMisses = ConcurrentHashMap.newKeySet<String>()

    data class LyricSearchResult(
        val id: Long,
        val trackName: String,
        val artistName: String,
        val albumName: String,
        val durationSec: Long,
        val syncedLyrics: String?,
        val plainLyrics: String?,
        val provider: LyricsProvider = LyricsProvider.LRCLIB,
    ) {
        val isSynced: Boolean get() = !syncedLyrics.isNullOrBlank()
        val bestPayload: String get() = syncedLyrics?.takeIf { it.isNotBlank() } ?: plainLyrics.orEmpty()
        val previewLines: List<String>
            get() = bestPayload.lines()
                .map { it.replace(Regex("""\[[0-9:.]+]"""), "").trim() }
                .filter { it.isNotBlank() }
                .take(4)
    }

    sealed class LyricSearchOutcome {
        data class Success(val results: List<LyricSearchResult>) : LyricSearchOutcome()
        data object NotFound : LyricSearchOutcome()
        data object NetworkError : LyricSearchOutcome()
        data object EmptyQuery : LyricSearchOutcome()
    }

    suspend fun fetchLyrics(
        context: Context,
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L,
        providerMode: LyricsProviderSelectionMode = LyricsProviderSelectionMode.AUTO,
        enabledProviders: Set<LyricsProvider> = LyricsProvider.entries.toSet(),
        manualProvider: LyricsProvider = LyricsProvider.LRCLIB,
    ): LyricsDocument = withContext(Dispatchers.IO) {
        val cleanTitle = cleanQuery(title)
        val cleanArtist = cleanQuery(artist)
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) {
            return@withContext LyricsDocument.Empty
        }

        val providerOrder = resolveProviderOrder(providerMode, enabledProviders, manualProvider)
        if (providerOrder.isEmpty()) return@withContext LyricsDocument.Empty

        val durationSec = (durationMs / 1000L).coerceAtLeast(0L)
        val cacheKey = buildCacheKey(cleanTitle, cleanArtist, durationSec)

        // 1) Fast in-memory cache hit (auto mode reuses cached synced/plain lyrics)
        if (providerMode == LyricsProviderSelectionMode.AUTO) {
            memoryCache[cacheKey]?.let { return@withContext it }
            if (cacheKey in sessionMisses) return@withContext LyricsDocument.Empty

            val cacheFile = cacheFileFor(context, cacheKey)
            if (cacheFile.exists() && cacheFile.canRead()) {
                val cachedRaw = runCatching { cacheFile.readText(StandardCharsets.UTF_8) }.getOrNull()
                if (!cachedRaw.isNullOrBlank()) {
                    if (cachedRaw == MISS_SENTINEL) {
                        sessionMisses.add(cacheKey)
                        return@withContext LyricsDocument.Empty
                    }
                    val parsed = parseCachedPayload(cachedRaw)
                    if (!parsed.isEmpty) {
                        memoryCache[cacheKey] = parsed
                        return@withContext parsed
                    }
                }
            }
        }

        // 2) Sequential fallback across enabled providers (prioritize synced over plain)
        var bestPlainFallback: LrclibResult? = null
        var winner: LrclibResult? = null
        for (provider in providerOrder) {
            val fetched = when (provider) {
                LyricsProvider.LRCLIB -> {
                    queryLrclib(
                        title = cleanTitle,
                        artist = cleanArtist,
                        album = cleanQuery(album),
                        durationSec = durationSec.takeIf { it > 0L },
                    ) ?: if (durationSec > 0L) {
                        queryLrclib(
                            title = cleanTitle,
                            artist = cleanArtist,
                            album = "",
                            durationSec = null,
                        )
                    } else null
                }
                LyricsProvider.NETEASE -> {
                    AltLyricsProviders.fetchNetease(cleanTitle, cleanArtist, durationMs)?.let {
                        LrclibResult(rawPayload = it.rawPayload, sourceLabel = it.sourceLabel)
                    }
                }
                LyricsProvider.KUGOU -> {
                    AltLyricsProviders.fetchKugou(cleanTitle, cleanArtist, durationMs)?.let {
                        LrclibResult(rawPayload = it.rawPayload, sourceLabel = it.sourceLabel)
                    }
                }
            }
            if (fetched != null && fetched.rawPayload.isNotBlank()) {
                val parsed = LrcParser.parse(fetched.rawPayload, sourceLabel = fetched.sourceLabel)
                if (parsed.isSynced) {
                    winner = fetched
                    break
                } else if (!parsed.isEmpty && bestPlainFallback == null) {
                    bestPlainFallback = fetched
                }
            }
        }

        val finalResult = winner ?: bestPlainFallback
        if (finalResult == null || finalResult.rawPayload.isBlank()) {
            if (providerMode == LyricsProviderSelectionMode.AUTO) sessionMisses.add(cacheKey)
            return@withContext LyricsDocument.Empty
        }

        val doc = LrcParser.parse(finalResult.rawPayload, sourceLabel = finalResult.sourceLabel)
        if (!doc.isEmpty) {
            memoryCache[cacheKey] = doc
            runCatching {
                val cacheFile = cacheFileFor(context, cacheKey)
                cacheFile.parentFile?.mkdirs()
                val json = JSONObject().apply {
                    put("sourceLabel", finalResult.sourceLabel)
                    put("lyrics", finalResult.rawPayload)
                }
                cacheFile.writeText(json.toString(), StandardCharsets.UTF_8)
            }
            doc
        } else {
            if (providerMode == LyricsProviderSelectionMode.AUTO) sessionMisses.add(cacheKey)
            LyricsDocument.Empty
        }
    }

    /**
     * Searches enabled lyrics providers sequentially (LRCLIB -> Netease -> KuGou in Auto mode,
     * or only the selected provider in Manual mode). Ranked synced-first, closest duration, then priority.
     */
    suspend fun searchLyrics(
        query: String,
        preferredDurationMs: Long = 0L,
        providerMode: LyricsProviderSelectionMode = LyricsProviderSelectionMode.AUTO,
        enabledProviders: Set<LyricsProvider> = LyricsProvider.entries.toSet(),
        manualProvider: LyricsProvider = LyricsProvider.LRCLIB,
    ): LyricSearchOutcome = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext LyricSearchOutcome.EmptyQuery

        val providerOrder = resolveProviderOrder(providerMode, enabledProviders, manualProvider)
        if (providerOrder.isEmpty()) return@withContext LyricSearchOutcome.NotFound

        val collected = mutableListOf<LyricSearchResult>()
        var anyHttpSuccess = false
        var anyNetworkError = false

        for (provider in providerOrder) {
            when (provider) {
                LyricsProvider.LRCLIB -> {
                    when (val res = searchLrclibInternal(clean)) {
                        is LyricSearchOutcome.Success -> {
                            anyHttpSuccess = true
                            collected.addAll(res.results)
                        }
                        LyricSearchOutcome.NotFound -> anyHttpSuccess = true
                        LyricSearchOutcome.NetworkError -> anyNetworkError = true
                        LyricSearchOutcome.EmptyQuery -> Unit
                    }
                }
                LyricsProvider.NETEASE -> {
                    val neteaseItems = AltLyricsProviders.searchNetease(clean, preferredDurationMs)
                    if (neteaseItems.isNotEmpty()) {
                        anyHttpSuccess = true
                        collected.addAll(neteaseItems)
                    }
                }
                LyricsProvider.KUGOU -> {
                    val kugouItems = AltLyricsProviders.searchKugou(clean, preferredDurationMs)
                    if (kugouItems.isNotEmpty()) {
                        anyHttpSuccess = true
                        collected.addAll(kugouItems)
                    }
                }
            }
            // In Auto mode, stop early once LRCLIB yields strong synced matches to keep search snappy
            if (providerMode == LyricsProviderSelectionMode.AUTO &&
                provider == LyricsProvider.LRCLIB &&
                collected.count { it.isSynced } >= 4
            ) {
                break
            }
        }

        if (collected.isEmpty()) {
            return@withContext if (anyHttpSuccess || !anyNetworkError) {
                LyricSearchOutcome.NotFound
            } else {
                LyricSearchOutcome.NetworkError
            }
        }

        val preferredSec = (preferredDurationMs / 1000L).coerceAtLeast(0L)
        val ranked = collected
            .distinctBy { "${it.provider.name}|${it.trackName.lowercase()}|${it.artistName.lowercase()}|${it.isSynced}|${it.durationSec}" }
            .sortedWith(
                compareByDescending<LyricSearchResult> { it.isSynced }
                    .thenBy { item ->
                        if (preferredSec > 0L && item.durationSec > 0L) {
                            kotlin.math.abs(item.durationSec - preferredSec)
                        } else {
                            Long.MAX_VALUE / 2
                        }
                    }
                    .thenBy { it.provider.ordinal },
            )
            .take(25)

        LyricSearchOutcome.Success(ranked)
    }

    private fun resolveProviderOrder(
        mode: LyricsProviderSelectionMode,
        enabledProviders: Set<LyricsProvider>,
        manualProvider: LyricsProvider,
    ): List<LyricsProvider> = when (mode) {
        LyricsProviderSelectionMode.MANUAL -> listOf(manualProvider)
        LyricsProviderSelectionMode.AUTO -> {
            val priority = listOf(LyricsProvider.LRCLIB, LyricsProvider.NETEASE, LyricsProvider.KUGOU)
            val filtered = priority.filter { it in enabledProviders }
            filtered.ifEmpty { listOf(LyricsProvider.LRCLIB) }
        }
    }

    private fun searchLrclibInternal(clean: String): LyricSearchOutcome {
        val urlStr = "$BASE_SEARCH_URL?q=${encode(clean)}"
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            if (!url.protocol.equals("https", ignoreCase = true)) {
                return LyricSearchOutcome.NetworkError
            }
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = SEARCH_TIMEOUT_MS
                readTimeout = SEARCH_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return LyricSearchOutcome.NotFound
            }
            if (code != HttpURLConnection.HTTP_OK) {
                return LyricSearchOutcome.NetworkError
            }

            val body = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use {
                it.readText()
            }
            val array = JSONArray(body)
            val results = buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val synced = obj.optString("syncedLyrics", "").trim()
                        .takeIf { it.isNotEmpty() && it != "null" }
                    val plain = obj.optString("plainLyrics", "").trim()
                        .takeIf { it.isNotEmpty() && it != "null" }
                    if (synced == null && plain == null) continue

                    add(
                        LyricSearchResult(
                            id = obj.optLong("id", i.toLong()),
                            trackName = obj.optString("trackName", "").trim().ifBlank { "Untitled" },
                            artistName = obj.optString("artistName", "").trim().ifBlank { "Unknown Artist" },
                            albumName = obj.optString("albumName", "").trim(),
                            durationSec = obj.optDouble("duration", 0.0).toLong().coerceAtLeast(0L),
                            syncedLyrics = synced,
                            plainLyrics = plain,
                            provider = LyricsProvider.LRCLIB,
                        ),
                    )
                }
            }
            if (results.isEmpty()) LyricSearchOutcome.NotFound
            else LyricSearchOutcome.Success(results)
        } catch (e: Exception) {
            AppLogger.warn("OnlineLyrics", "LRCLIB search failed for '$clean': ${e.javaClass.simpleName}: ${e.message}", e)
            LyricSearchOutcome.NetworkError
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    /**
     * Persists a user-selected lyric result locally under both trackId and normalized
     * title+artist keys so it immediately loads offline on future playbacks.
     */
    suspend fun saveManualLyrics(
        context: Context,
        trackId: String,
        title: String,
        artist: String,
        durationMs: Long,
        result: LyricSearchResult,
    ): LyricsDocument = withContext(Dispatchers.IO) {
        val label = if (result.isSynced) "SAVED SYNCED" else "SAVED"
        val payload = result.bestPayload
        val doc = LrcParser.parse(payload, sourceLabel = label)
        if (doc.isEmpty) return@withContext LyricsDocument.Empty

        val jsonStr = JSONObject().apply {
            put("sourceLabel", label)
            put("lyrics", payload)
            put("title", result.trackName)
            put("artist", result.artistName)
        }.toString()

        val idKey = buildTrackIdKey(trackId)
        val songKey = buildSongKey(title, artist)
        val durationSec = (durationMs / 1000L).coerceAtLeast(0L)
        val autoKey = buildCacheKey(cleanQuery(title), cleanQuery(artist), durationSec)

        manualMemoryCache[idKey] = doc
        if (songKey != null) manualMemoryCache[songKey] = doc
        memoryCache[autoKey] = doc
        sessionMisses.remove(autoKey)

        runCatching {
            val dir = File(context.filesDir, SAVED_DIR_NAME).apply { mkdirs() }
            File(dir, "$idKey.json").writeText(jsonStr, StandardCharsets.UTF_8)
            if (songKey != null) {
                File(dir, "$songKey.json").writeText(jsonStr, StandardCharsets.UTF_8)
            }
        }
        // Also mirror into auto-fetch disk cache so offline lookup always hits
        runCatching {
            val cacheFile = cacheFileFor(context, autoKey)
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeText(jsonStr, StandardCharsets.UTF_8)
        }
        doc
    }

    /**
     * Loads a previously saved user-selected lyric (100% offline, no network).
     */
    suspend fun loadSavedManualLyrics(
        context: Context,
        trackId: String,
        title: String,
        artist: String,
    ): LyricsDocument = withContext(Dispatchers.IO) {
        val idKey = buildTrackIdKey(trackId)
        val songKey = buildSongKey(title, artist)

        manualMemoryCache[idKey]?.let { return@withContext it }
        if (songKey != null) manualMemoryCache[songKey]?.let { return@withContext it }

        val dir = File(context.filesDir, SAVED_DIR_NAME)
        val candidateKeys = buildList {
            add(idKey)
            if (songKey != null) add(songKey)
        }
        for (key in candidateKeys) {
            val file = File(dir, "$key.json")
            if (file.exists() && file.canRead()) {
                val raw = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull()
                if (!raw.isNullOrBlank()) {
                    val parsed = parseCachedPayload(raw)
                    if (!parsed.isEmpty) {
                        manualMemoryCache[idKey] = parsed
                        if (songKey != null) manualMemoryCache[songKey] = parsed
                        return@withContext parsed
                    }
                }
            }
        }
        LyricsDocument.Empty
    }

    /**
     * Loads previously auto-fetched lyrics from local disk cache without making any network call.
     */
    suspend fun loadCachedAutoLyrics(
        context: Context,
        title: String,
        artist: String,
        durationMs: Long = 0L,
    ): LyricsDocument = withContext(Dispatchers.IO) {
        val cleanTitle = cleanQuery(title)
        val cleanArtist = cleanQuery(artist)
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) {
            return@withContext LyricsDocument.Empty
        }
        val durationSec = (durationMs / 1000L).coerceAtLeast(0L)
        val cacheKey = buildCacheKey(cleanTitle, cleanArtist, durationSec)
        memoryCache[cacheKey]?.let { return@withContext it }

        val cacheFile = cacheFileFor(context, cacheKey)
        if (cacheFile.exists() && cacheFile.canRead()) {
            val raw = runCatching { cacheFile.readText(StandardCharsets.UTF_8) }.getOrNull()
            if (!raw.isNullOrBlank() && raw != MISS_SENTINEL) {
                val parsed = parseCachedPayload(raw)
                if (!parsed.isEmpty) {
                    memoryCache[cacheKey] = parsed
                    return@withContext parsed
                }
            }
        }
        LyricsDocument.Empty
    }

    private data class LrclibResult(
        val rawPayload: String,
        val sourceLabel: String,
    )

    private fun queryLrclib(
        title: String,
        artist: String,
        album: String,
        durationSec: Long?,
    ): LrclibResult? {
        val params = buildList {
            add("track_name=${encode(title)}")
            add("artist_name=${encode(artist)}")
            if (album.isNotBlank()) add("album_name=${encode(album)}")
            if (durationSec != null && durationSec > 0L) add("duration=$durationSec")
        }.joinToString("&")

        val urlStr = "$BASE_GET_URL?$params"
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            if (!url.protocol.equals("https", ignoreCase = true)) return null
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) return null

            val body = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use {
                it.readText()
            }
            val obj = JSONObject(body)
            val synced = obj.optString("syncedLyrics", "").trim()
            val plain = obj.optString("plainLyrics", "").trim()
            when {
                synced.isNotEmpty() && synced != "null" -> LrclibResult(
                    rawPayload = synced,
                    sourceLabel = "LRCLIB SYNCED",
                )
                plain.isNotEmpty() && plain != "null" -> LrclibResult(
                    rawPayload = plain,
                    sourceLabel = "LRCLIB",
                )
                else -> null
            }
        } catch (e: Exception) {
            AppLogger.warn("OnlineLyrics", "LRCLIB get failed for '$title': ${e.javaClass.simpleName}: ${e.message}", e)
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun parseCachedPayload(raw: String): LyricsDocument = runCatching {
        val obj = JSONObject(raw)
        val label = obj.optString("sourceLabel", "LRCLIB")
        val lyrics = obj.optString("lyrics", "")
        LrcParser.parse(lyrics, sourceLabel = label)
    }.getOrDefault(LyricsDocument.Empty)

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun cleanQuery(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.equals("Unknown Artist", ignoreCase = true) ||
            trimmed.equals("External Player", ignoreCase = true)
        ) {
            return ""
        }
        return trimmed
    }

    private fun buildCacheKey(title: String, artist: String, durationSec: Long): String {
        val source = "${artist.lowercase()}|${title.lowercase()}|$durationSec"
        val digest = MessageDigest.getInstance("SHA-256").digest(source.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun buildTrackIdKey(trackId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("id:$trackId".toByteArray(StandardCharsets.UTF_8))
        return "tid_" + digest.joinToString("") { "%02x".format(it) }.take(28)
    }

    private fun buildSongKey(title: String, artist: String): String? {
        val cleanTitle = cleanQuery(title)
        val cleanArtist = cleanQuery(artist)
        if (cleanTitle.isBlank()) return null
        val source = "song:${cleanArtist.lowercase()}|${cleanTitle.lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(source.toByteArray(StandardCharsets.UTF_8))
        return "sng_" + digest.joinToString("") { "%02x".format(it) }.take(28)
    }

    private fun cacheFileFor(context: Context, key: String): File =
        File(File(context.filesDir, CACHE_DIR_NAME), "$key.json")
}
