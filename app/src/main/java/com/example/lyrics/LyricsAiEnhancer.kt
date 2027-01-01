package com.example.lyrics

import android.content.Context
import android.util.Log
import com.example.model.LyricLine
import com.example.model.LyricsDocument
import com.example.system.AppLogger
import com.example.system.awaitOrConfigureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Gemini enhancer powered by Firebase AI Logic & App Check (no client API key required)
 * for instant romanization (Japanese/Korean/Mandarin) and Indonesian translation of lyrics.
 * Results are cached in memory and on disk for offline replay.
 */
object LyricsAiEnhancer {

    private const val TAG = "LyricsAiEnhancer"
    private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
    private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
    private const val PRIMARY_TIMEOUT_MS = 25_000L
    private const val FALLBACK_TIMEOUT_MS = 35_000L
    private const val CACHE_DIR_NAME = "lyrics_ai_cache"
    private const val MAX_LINES = 140

    private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
    private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
    private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
        "unavailable",
        "overloaded",
        "high demand",
        "resource exhausted",
        "resource_exhausted",
        "quota",
        "rate limit",
        "too many requests",
        "deadline exceeded",
    )

    private val lyricsEnhancementSchema = Schema.obj(
        properties = mapOf(
            "lines" to Schema.array(
                items = Schema.string(
                    description = "Annotated line corresponding 1:1 to each input lyric line, or empty string if blank/instrumental.",
                ),
                description = "Array of annotated lyric strings with exact same length and order as input lines.",
            ),
        ),
    )

    private fun createConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = lyricsEnhancementSchema
        temperature = 0.2f
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW minimizes latency safely.
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = createConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = createConfig(ThinkingLevel.MINIMAL),
        )
    }

    private val memoryCache = ConcurrentHashMap<String, List<String>>()

    sealed class EnhanceOutcome {
        data class Enhanced(val document: LyricsDocument) : EnhanceOutcome()
        data object Skipped : EnhanceOutcome()
        data class Failed(val message: String) : EnhanceOutcome()
    }

    fun containsCjkKanaOrHangul(text: String): Boolean = text.any { ch ->
        val code = ch.code
        code in 0x3040..0x30FF || // Hiragana & Katakana
            code in 0x3100..0x312F || // Bopomofo
            code in 0xFF66..0xFF9D || // Halfwidth Katakana
            code in 0x4E00..0x9FFF || // CJK Unified Ideographs (Japanese/Chinese)
            code in 0x3400..0x4DBF || // CJK Extension A
            code in 0xF900..0xFAFF || // CJK Compatibility Ideographs
            code in 0xAC00..0xD7AF || // Hangul Syllables (Korean)
            code in 0x1100..0x11FF || // Hangul Jamo
            code in 0x3130..0x318F // Hangul Compatibility Jamo
    }

    private fun formatAiError(e: Exception): String {
        val raw = e.message.orEmpty().trim()
        val lower = raw.lowercase()
        val detail = raw.replace(Regex("\\s+"), " ").take(110)
        return when {
            "app check" in lower || "appcheck" in lower || "403" in lower ->
                "App Check error (403): ${detail.ifBlank { "Token App Check ditolak atau belum valid." }}"
            "unknownhost" in lower || "unable to resolve" in lower || "network" in lower || "connect" in lower ->
                "Jaringan gagal: Periksa koneksi internet Anda."
            "429" in lower || "quota" in lower || "rate limit" in lower || "resource_exhausted" in lower ->
                "Kuota AI sementara habis (429). Coba lagi sebentar."
            "503" in lower || "overloaded" in lower || "unavailable" in lower || "high demand" in lower ->
                "Server Gemini sedang sibuk (503). Coba lagi sebentar."
            "404" in lower || "not found" in lower ->
                "Model AI tidak ditemukan (404): $detail"
            "400" in lower ->
                "Permintaan AI ditolak (400): $detail"
            e is java.io.IOException ->
                "Koneksi terputus: ${detail.ifBlank { "Gagal menghubungi server AI." }}"
            detail.isNotBlank() ->
                "AI error (${e.javaClass.simpleName}): $detail"
            else ->
                "Gagal memproses Romaji dengan Firebase AI (${e.javaClass.simpleName})."
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            AppLogger.warn(TAG, "Primary model ($PRIMARY_MODEL_NAME) timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            AppLogger.warn(TAG, "Primary model ($PRIMARY_MODEL_NAME) transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun enhanceIfRequested(
        context: Context,
        document: LyricsDocument,
        enableRomanization: Boolean,
        enableTranslationId: Boolean,
        allowNetwork: Boolean = true,
    ): EnhanceOutcome = withContext(Dispatchers.IO) {
        if (document.isEmpty) return@withContext EnhanceOutcome.Skipped
        val hasCjk = document.lines.any { containsCjkKanaOrHangul(it.text) }
        val wantRoman = enableRomanization && hasCjk
        val wantTranslate = enableTranslationId

        if (!wantRoman && !wantTranslate) {
            return@withContext EnhanceOutcome.Skipped
        }

        val cacheKey = buildCacheKey(document.lines, wantRoman, wantTranslate)
        memoryCache[cacheKey]?.let { cached ->
            if (cached.any { it.isNotBlank() }) {
                return@withContext EnhanceOutcome.Enhanced(applyAnnotations(document, cached, wantRoman, wantTranslate))
            } else {
                memoryCache.remove(cacheKey)
            }
        }

        val cacheFile = File(File(context.filesDir, CACHE_DIR_NAME), "$cacheKey.json")
        if (cacheFile.exists() && cacheFile.canRead()) {
            val cached = runCatching {
                val arr = JSONArray(cacheFile.readText(StandardCharsets.UTF_8))
                List(arr.length()) { idx -> arr.optString(idx, "") }
            }.getOrNull()
            if (cached != null && cached.size == document.lines.size && cached.any { it.isNotBlank() }) {
                memoryCache[cacheKey] = cached
                return@withContext EnhanceOutcome.Enhanced(applyAnnotations(document, cached, wantRoman, wantTranslate))
            } else {
                runCatching { cacheFile.delete() }
            }
        }

        if (!allowNetwork) {
            val msg = "Mode offline aktif. Aktifkan Network features di Settings untuk memproses Romaji/terjemahan."
            AppLogger.warn(TAG, msg)
            return@withContext EnhanceOutcome.Failed(msg)
        }

        // Ensure FirebaseApp & App Check finish background init before accessing Firebase.ai
        awaitOrConfigureAppCheck(context)
        if (!AppLogger.ensureFirebaseInitialized(context, TAG)) {
            val msg = "Firebase belum siap di build APK ini (google-services.json tidak ditemukan atau gagal inisialisasi). Cek Settings → Debug / Error Logs."
            return@withContext EnhanceOutcome.Failed(msg)
        }

        // Send lines (cap at 140 lines to stay compact and fast)
        val targetLines = document.lines.take(MAX_LINES)
        val linesJson = JSONArray().apply {
            targetLines.forEach { put(it.text) }
        }
        val prompt = buildString {
            append("You are a lyric romanization and translation helper. ")
            append("Given a JSON array of song lyric lines, return a JSON object with a \"lines\" array of strings having the EXACT SAME length (")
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
            append("\n\nInput lines:\n")
            append(linesJson.toString())
        }

        try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return@withContext EnhanceOutcome.Failed("Respons AI kosong. Coba lagi nanti.")
            }

            val parsedArr = JSONObject(jsonString).getJSONArray("lines")
            val annotations = List(document.lines.size) { idx ->
                if (idx < parsedArr.length()) parsedArr.optString(idx, "").trim() else ""
            }

            if (annotations.none { it.isNotBlank() }) {
                return@withContext EnhanceOutcome.Failed(
                    "Gemini tidak mengembalikan teks Romaji/terjemahan. Coba tekan A/あ lagi.",
                )
            }

            memoryCache[cacheKey] = annotations
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(JSONArray(annotations).toString(), StandardCharsets.UTF_8)
            }

            EnhanceOutcome.Enhanced(applyAnnotations(document, annotations, wantRoman, wantTranslate))
        } catch (e: TimeoutCancellationException) {
            AppLogger.error(TAG, "Lyric enhancement timed out after fallback attempt", e)
            EnhanceOutcome.Failed("Waktu proses Firebase AI habis (timeout). Periksa koneksi lalu coba lagi.")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Firebase AI lyric enhancement failed", t)
            val errMsg = if (t is Exception) {
                formatAiError(t)
            } else {
                "AI error (${t.javaClass.simpleName}): ${t.localizedMessage ?: "unexpected error"}"
            }
            EnhanceOutcome.Failed(errMsg)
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
