package com.example.lyrics

import android.content.Context
import com.example.model.LyricLine
import com.example.model.LyricsDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Optional end-user-key Gemini enhancer for instant romanization (Japanese/Korean/Mandarin)
 * and Indonesian translation of active lyrics. Uses the user's own API key stored locally
 * in DataStore via the x-goog-api-key header (HTTPS only, cached on disk for offline replay).
 */
object LyricsAiEnhancer {

    private const val GEMINI_ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
    private const val TIMEOUT_MS = 18_000
    private const val CACHE_DIR_NAME = "lyrics_ai_cache"

    private val memoryCache = ConcurrentHashMap<String, List<String>>()

    sealed class EnhanceOutcome {
        data class Enhanced(val document: LyricsDocument) : EnhanceOutcome()
        data object Skipped : EnhanceOutcome()
        data class Failed(val message: String) : EnhanceOutcome()
    }

    fun containsCjkKanaOrHangul(text: String): Boolean = text.any { ch ->
        val code = ch.code
        code in 0x3040..0x30FF || // Hiragana & Katakana
            code in 0x4E00..0x9FFF || // CJK Unified Ideographs (Japanese/Chinese)
            code in 0x3400..0x4DBF || // CJK Extension A
            code in 0xAC00..0xD7AF || // Hangul Syllables (Korean)
            code in 0x1100..0x11FF // Hangul Jamo
    }

    suspend fun enhanceIfRequested(
        context: Context,
        document: LyricsDocument,
        enableRomanization: Boolean,
        enableTranslationId: Boolean,
        apiKey: String,
    ): EnhanceOutcome = withContext(Dispatchers.IO) {
        if (document.isEmpty) return@withContext EnhanceOutcome.Skipped
        val cleanKey = apiKey.trim()
        val hasCjk = document.lines.any { containsCjkKanaOrHangul(it.text) }
        val wantRoman = enableRomanization && hasCjk
        val wantTranslate = enableTranslationId

        if (!wantRoman && !wantTranslate) {
            return@withContext EnhanceOutcome.Skipped
        }
        if (cleanKey.isBlank()) {
            return@withContext EnhanceOutcome.Skipped
        }

        val cacheKey = buildCacheKey(document.lines, wantRoman, wantTranslate)
        memoryCache[cacheKey]?.let { cached ->
            return@withContext EnhanceOutcome.Enhanced(applyAnnotations(document, cached, wantRoman, wantTranslate))
        }

        val cacheFile = File(File(context.filesDir, CACHE_DIR_NAME), "$cacheKey.json")
        if (cacheFile.exists() && cacheFile.canRead()) {
            val cached = runCatching {
                val arr = JSONArray(cacheFile.readText(StandardCharsets.UTF_8))
                List(arr.length()) { idx -> arr.optString(idx, "") }
            }.getOrNull()
            if (cached != null && cached.size == document.lines.size) {
                memoryCache[cacheKey] = cached
                return@withContext EnhanceOutcome.Enhanced(applyAnnotations(document, cached, wantRoman, wantTranslate))
            }
        }

        // Send lines (cap at 140 lines to stay compact and fast)
        val targetLines = document.lines.take(140)
        val linesJson = JSONArray().apply {
            targetLines.forEach { put(it.text) }
        }
        val instruction = buildString {
            append("You are a lyric romanization and translation helper. ")
            append("Given a JSON array of song lyric lines, return a JSON array of strings with the EXACT SAME length (")
            append(targetLines.size)
            append("). ")
            when {
                wantRoman && wantTranslate -> append(
                    "For each line, write a concise single-line combination: '<Latin romanization> · <natural Indonesian translation>'. If a line is blank or instrumental, return \"\".",
                )
                wantRoman -> append(
                    "For each line, write the natural Latin romanization (romaji/romanized Korean/pinyin without tones). If already Latin or blank, return \"\".",
                )
                else -> append(
                    "For each line, write a concise, natural Indonesian translation. If a line is blank or instrumental, return \"\".",
                )
            }
            append(" Output ONLY a valid JSON array of strings, nothing else.\n\nLines:\n")
            append(linesJson.toString())
        }

        val requestBody = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", instruction)),
                    ),
                ),
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("temperature", 0.2)
                },
            )
        }

        var conn: HttpURLConnection? = null
        try {
            val url = URL(GEMINI_ENDPOINT)
            if (!url.protocol.equals("https", ignoreCase = true)) {
                return@withContext EnhanceOutcome.Failed("Koneksi tidak aman.")
            }
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", cleanKey)
            }
            conn.outputStream.use { os ->
                os.write(requestBody.toString().toByteArray(StandardCharsets.UTF_8))
            }

            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                return@withContext EnhanceOutcome.Failed("Gemini API Key tidak valid atau akses ditolak.")
            }
            if (code != HttpURLConnection.HTTP_OK) {
                return@withContext EnhanceOutcome.Failed("Gagal memproses lirik AI (HTTP $code).")
            }

            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val textResp = JSONObject(body)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                ?.trim()
                .orEmpty()

            val cleanedJson = textResp
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val parsedArr = JSONArray(cleanedJson)
            val annotations = List(document.lines.size) { idx ->
                if (idx < parsedArr.length()) parsedArr.optString(idx, "").trim() else ""
            }

            memoryCache[cacheKey] = annotations
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(JSONArray(annotations).toString(), StandardCharsets.UTF_8)
            }

            EnhanceOutcome.Enhanced(applyAnnotations(document, annotations, wantRoman, wantTranslate))
        } catch (_: Exception) {
            EnhanceOutcome.Failed("Gagal menghubungi Gemini API untuk romanisasi/terjemahan.")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun applyAnnotations(
        doc: LyricsDocument,
        annotations: List<String>,
        wantRoman: Boolean,
        wantTranslate: Boolean,
    ): LyricsDocument {
        val tag = when {
            wantRoman && wantTranslate -> "AI ROM·ID"
            wantRoman -> "AI ROM"
            else -> "AI ID"
        }
        val updatedLabel = if (doc.sourceLabel.contains(tag)) doc.sourceLabel
        else listOf(doc.sourceLabel, tag).filter { it.isNotBlank() }.joinToString(" · ")

        val updatedLines = doc.lines.mapIndexed { idx, line ->
            val extra = annotations.getOrNull(idx)?.takeIf { it.isNotBlank() }
            if (extra != null) {
                line.copy(secondaryText = extra)
            } else {
                line
            }
        }
        return doc.copy(lines = updatedLines, sourceLabel = updatedLabel)
    }

    private fun buildCacheKey(lines: List<LyricLine>, wantRoman: Boolean, wantTranslate: Boolean): String {
        val joined = buildString {
            append(if (wantRoman) "R1" else "R0")
            append(if (wantTranslate) "T1|" else "T0|")
            lines.forEach { append(it.text).append('\n') }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(joined.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
