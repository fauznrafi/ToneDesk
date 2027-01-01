package com.example.lyrics

import android.util.Base64
import com.example.lyrics.OnlineLyricsClient.LyricSearchResult
import com.example.model.LyricsProvider
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.abs

/**
 * Fallback lyrics provider adapters inspired by multi-provider plugin engines.
 * Supports NetEase Cloud Music and KuGou Music public HTTPS endpoints.
 */
internal object AltLyricsProviders {

    private const val TIMEOUT_MS = 7_000
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    private const val NETEASE_SEARCH_URL = "https://music.163.com/api/search/get"
    private const val NETEASE_LYRIC_URL = "https://music.163.com/api/song/lyric"
    private const val KUGOU_SEARCH_URL = "https://mobileservice.kugou.com/api/v3/search/song"
    private const val KUGOU_LYRIC_SEARCH_URL = "https://lyrics.kugou.com/search"
    private const val KUGOU_LYRIC_DOWNLOAD_URL = "https://lyrics.kugou.com/download"

    data class ProviderFetchResult(
        val rawPayload: String,
        val sourceLabel: String,
        val isSynced: Boolean,
    )

    fun fetchNetease(title: String, artist: String, durationMs: Long): ProviderFetchResult? {
        val query = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null
        val results = searchNetease(query, durationMs, maxItems = 4)
        val best = results.firstOrNull { it.isSynced } ?: results.firstOrNull() ?: return null
        val payload = best.bestPayload
        if (payload.isBlank()) return null
        return ProviderFetchResult(
            rawPayload = payload,
            sourceLabel = if (best.isSynced) "NETEASE SYNCED" else "NETEASE",
            isSynced = best.isSynced,
        )
    }

    fun searchNetease(
        query: String,
        preferredDurationMs: Long = 0L,
        maxItems: Int = 6,
    ): List<LyricSearchResult> {
        val url = "$NETEASE_SEARCH_URL?s=${encode(query)}&type=1&limit=$maxItems"
        val body = httpGet(url, referer = "https://music.163.com/") ?: return emptyList()
        return runCatching {
            val songs = JSONObject(body)
                .optJSONObject("result")
                ?.optJSONArray("songs")
                ?: return emptyList()
            val preferredSec = (preferredDurationMs / 1000L).coerceAtLeast(0L)
            val candidates = buildList {
                for (i in 0 until songs.length()) {
                    val song = songs.optJSONObject(i) ?: continue
                    val id = song.optLong("id", -1L)
                    if (id <= 0L) continue
                    val name = song.optString("name", "").trim()
                    if (name.isBlank()) continue
                    val artistsArr = song.optJSONArray("artists")
                    val artistName = if (artistsArr != null && artistsArr.length() > 0) {
                        artistsArr.optJSONObject(0)?.optString("name", "").orEmpty().trim()
                    } else ""
                    val albumName = song.optJSONObject("album")?.optString("name", "").orEmpty().trim()
                    val durSec = (song.optLong("duration", 0L) / 1000L).coerceAtLeast(0L)
                    add(Triple(id, Triple(name, artistName.ifBlank { "Unknown Artist" }, albumName), durSec))
                }
            }.sortedBy { (_, _, durSec) ->
                if (preferredSec > 0L && durSec > 0L) abs(durSec - preferredSec) else Long.MAX_VALUE / 2
            }.take(maxItems.coerceAtMost(5))

            buildList {
                for ((songId, meta, durSec) in candidates) {
                    val lyricJson = httpGet(
                        "$NETEASE_LYRIC_URL?id=$songId&lv=1&kv=1&tv=-1",
                        referer = "https://music.163.com/",
                    ) ?: continue
                    val lyricObj = runCatching { JSONObject(lyricJson) }.getOrNull() ?: continue
                    val rawLrc = lyricObj.optJSONObject("lrc")?.optString("lyric", "").orEmpty().trim()
                    if (rawLrc.isBlank()) continue
                    val hasTimestamps = LRC_TIMESTAMP_REGEX.containsMatchIn(rawLrc)
                    add(
                        LyricSearchResult(
                            id = 2_000_000_000L + songId,
                            trackName = meta.first,
                            artistName = meta.second,
                            albumName = meta.third,
                            durationSec = durSec,
                            syncedLyrics = if (hasTimestamps) rawLrc else null,
                            plainLyrics = if (!hasTimestamps) rawLrc else null,
                            provider = LyricsProvider.NETEASE,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun fetchKugou(title: String, artist: String, durationMs: Long): ProviderFetchResult? {
        val query = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null
        val results = searchKugou(query, durationMs, maxItems = 4)
        val best = results.firstOrNull { it.isSynced } ?: results.firstOrNull() ?: return null
        val payload = best.bestPayload
        if (payload.isBlank()) return null
        return ProviderFetchResult(
            rawPayload = payload,
            sourceLabel = if (best.isSynced) "KUGOU SYNCED" else "KUGOU",
            isSynced = best.isSynced,
        )
    }

    fun searchKugou(
        query: String,
        preferredDurationMs: Long = 0L,
        maxItems: Int = 5,
    ): List<LyricSearchResult> {
        val searchUrl =
            "$KUGOU_SEARCH_URL?format=json&keyword=${encode(query)}&page=1&pagesize=$maxItems"
        val body = httpGet(searchUrl) ?: return emptyList()
        return runCatching {
            val infoArr = JSONObject(body)
                .optJSONObject("data")
                ?.optJSONArray("info")
                ?: return emptyList()
            val preferredSec = (preferredDurationMs / 1000L).coerceAtLeast(0L)
            val results = mutableListOf<LyricSearchResult>()
            val limit = minOf(infoArr.length(), maxItems.coerceAtMost(4))
            for (i in 0 until limit) {
                val song = infoArr.optJSONObject(i) ?: continue
                val hash = song.optString("hash", "").trim()
                if (hash.isBlank()) continue
                val songName = song.optString("songname", "").trim()
                    .ifBlank { song.optString("filename", "").trim() }
                if (songName.isBlank()) continue
                val singer = song.optString("singername", "").trim().ifBlank { "Unknown Artist" }
                val album = song.optString("album_name", "").trim()
                val durSec = song.optLong("duration", 0L).coerceAtLeast(0L)
                val durMs = if (durSec > 0L) durSec * 1000L else preferredDurationMs

                val candidateKeyword = encode("$singer - $songName")
                val candBody = httpGet(
                    "$KUGOU_LYRIC_SEARCH_URL?ver=1&man=yes&client=pc&keyword=$candidateKeyword&duration=$durMs&hash=$hash",
                ) ?: continue
                val candidates = runCatching {
                    JSONObject(candBody).optJSONArray("candidates")
                }.getOrNull() ?: continue
                val first = candidates.optJSONObject(0) ?: continue
                val lyricId = first.optString("id", "").trim()
                val accessKey = first.optString("accesskey", "").trim()
                if (lyricId.isBlank() || accessKey.isBlank()) continue

                val dlBody = httpGet(
                    "$KUGOU_LYRIC_DOWNLOAD_URL?ver=1&client=pc&id=$lyricId&accesskey=$accessKey&fmt=lrc&charset=utf8",
                ) ?: continue
                val base64Content = runCatching {
                    JSONObject(dlBody).optString("content", "").trim()
                }.getOrNull().orEmpty()
                if (base64Content.isBlank()) continue

                val decoded = runCatching {
                    String(Base64.decode(base64Content, Base64.DEFAULT), StandardCharsets.UTF_8).trim()
                }.getOrNull().orEmpty()
                if (decoded.isBlank()) continue

                val hasTimestamps = LRC_TIMESTAMP_REGEX.containsMatchIn(decoded)
                val syntheticId = 3_000_000_000L + (hash.hashCode().toLong() and 0x0FFFFFFFL)
                results.add(
                    LyricSearchResult(
                        id = syntheticId,
                        trackName = songName,
                        artistName = singer,
                        albumName = album,
                        durationSec = durSec,
                        syncedLyrics = if (hasTimestamps) decoded else null,
                        plainLyrics = if (!hasTimestamps) decoded else null,
                        provider = LyricsProvider.KUGOU,
                    ),
                )
            }
            results.sortedBy { item ->
                if (preferredSec > 0L && item.durationSec > 0L) abs(item.durationSec - preferredSec)
                else Long.MAX_VALUE / 2
            }
        }.getOrDefault(emptyList())
    }

    private fun httpGet(urlStr: String, referer: String? = null): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            if (!url.protocol.equals("https", ignoreCase = true)) return null
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                if (!referer.isNullOrBlank()) {
                    setRequestProperty("Referer", referer)
                }
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private val LRC_TIMESTAMP_REGEX = Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]""")
}
