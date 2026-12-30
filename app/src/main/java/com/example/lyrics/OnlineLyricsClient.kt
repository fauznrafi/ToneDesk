package com.example.lyrics

import android.content.Context
import com.example.model.LyricsDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    private const val USER_AGENT = "ToneDesk/1.0 (Android DAP Music Player)"
    private const val TIMEOUT_MS = 6_000
    private const val CACHE_DIR_NAME = "lyrics_cache"
    private const val MISS_SENTINEL = "__NO_LYRICS__"

    private val memoryCache = ConcurrentHashMap<String, LyricsDocument>()
    private val sessionMisses = ConcurrentHashMap.newKeySet<String>()

    suspend fun fetchLyrics(
        context: Context,
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L,
    ): LyricsDocument = withContext(Dispatchers.IO) {
        val cleanTitle = cleanQuery(title)
        val cleanArtist = cleanQuery(artist)
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) {
            return@withContext LyricsDocument.Empty
        }

        val durationSec = (durationMs / 1000L).coerceAtLeast(0L)
        val cacheKey = buildCacheKey(cleanTitle, cleanArtist, durationSec)

        // 1) Fast in-memory cache hit
        memoryCache[cacheKey]?.let { return@withContext it }
        if (cacheKey in sessionMisses) return@withContext LyricsDocument.Empty

        // 2) Persistent disk cache hit (survives app restarts)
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

        // 3) Query LRCLIB with exact duration first, then retry without duration if 404
        val result = queryLrclib(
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

        if (result == null || result.rawPayload.isBlank()) {
            // Only cache negative miss in memory so later connectivity restores can retry
            sessionMisses.add(cacheKey)
            return@withContext LyricsDocument.Empty
        }

        val doc = LrcParser.parse(result.rawPayload, sourceLabel = result.sourceLabel)
        if (!doc.isEmpty) {
            memoryCache[cacheKey] = doc
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val json = JSONObject().apply {
                    put("sourceLabel", result.sourceLabel)
                    put("lyrics", result.rawPayload)
                }
                cacheFile.writeText(json.toString(), StandardCharsets.UTF_8)
            }
            doc
        } else {
            sessionMisses.add(cacheKey)
            LyricsDocument.Empty
        }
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
        } catch (_: Exception) {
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

    private fun cacheFileFor(context: Context, key: String): File =
        File(File(context.filesDir, CACHE_DIR_NAME), "$key.json")
}
