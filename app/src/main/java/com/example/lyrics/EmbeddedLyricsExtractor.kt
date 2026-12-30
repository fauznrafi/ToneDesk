package com.example.lyrics

import android.content.Context
import android.net.Uri
import com.example.model.LyricsDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Extracts lyrics from:
 * 1) Sidecar .lrc file sharing the same basename next to the audio file
 * 2) Embedded ID3v2 USLT frame (MP3/WAV)
 * 3) Embedded FLAC Vorbis comment (LYRICS / SYNCEDLYRICS / UNSYNCEDLYRICS)
 * 4) Embedded MP4/ALAC ©lyr atom
 */
object EmbeddedLyricsExtractor {

    suspend fun loadLyricsForTrack(
        context: Context,
        filePath: String?,
        contentUri: Uri?,
        embeddedLrcFallback: String? = null,
    ): LyricsDocument = withContext(Dispatchers.IO) {
        if (!embeddedLrcFallback.isNullOrBlank()) {
            val doc = LrcParser.parse(embeddedLrcFallback, sourceLabel = "EMBEDDED LRC")
            if (!doc.isEmpty) return@withContext doc
        }

        // 1) Sidecar .lrc file
        if (!filePath.isNullOrBlank()) {
            val audioFile = File(filePath)
            val baseName = audioFile.nameWithoutExtension
            val parent = audioFile.parentFile
            if (parent != null) {
                val sidecar = listOf(
                    File(parent, "$baseName.lrc"),
                    File(parent, "$baseName.LRC"),
                ).firstOrNull { it.exists() && it.canRead() }
                if (sidecar != null) {
                    val parsed = runCatching {
                        LrcParser.parse(sidecar.readText(StandardCharsets.UTF_8), sourceLabel = ".LRC FILE")
                    }.getOrNull()
                    if (parsed != null && !parsed.isEmpty) return@withContext parsed
                }
            }
        }

        // 2) Embedded metadata extraction from bytes (bounded header scan for speed)
        val rawBytes = readHeaderBytes(context, filePath, contentUri)
        if (rawBytes != null && rawBytes.size > 12) {
            val extracted = extractFromId3v2(rawBytes)
                ?: extractFromFlacVorbis(rawBytes)
                ?: extractFromMp4Atom(rawBytes)
            if (!extracted.isNullOrBlank()) {
                val parsed = LrcParser.parse(extracted, sourceLabel = "EMBEDDED")
                if (!parsed.isEmpty) return@withContext parsed
            }
        }

        LyricsDocument.Empty
    }

    suspend fun loadFromLrcUri(context: Context, uri: Uri): LyricsDocument = withContext(Dispatchers.IO) {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(StandardCharsets.UTF_8)?.use {
                it.readText()
            }
        }.getOrNull()
        LrcParser.parse(text, sourceLabel = "EXTERNAL .LRC")
    }

    private fun readHeaderBytes(context: Context, filePath: String?, contentUri: Uri?): ByteArray? {
        val maxBytes = 512 * 1024 // 512 KB covers ID3v2 / FLAC metadata blocks / most MP4 headers
        return runCatching {
            val input = when {
                contentUri != null -> context.contentResolver.openInputStream(contentUri)
                !filePath.isNullOrBlank() -> File(filePath).inputStream()
                else -> null
            } ?: return null
            input.use { stream ->
                val buffer = ByteArray(maxBytes)
                var total = 0
                while (total < maxBytes) {
                    val read = stream.read(buffer, total, maxBytes - total)
                    if (read <= 0) break
                    total += read
                }
                if (total == maxBytes) buffer else buffer.copyOf(total)
            }
        }.getOrNull()
    }

    private fun extractFromId3v2(bytes: ByteArray): String? {
        if (bytes.size < 10) return null
        if (bytes[0] != 'I'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != '3'.code.toByte()) {
            return null
        }
        val majorVersion = bytes[3].toInt() and 0xFF
        val tagSize = readSyncSafeInt(bytes, 6)
        val endOffset = (10 + tagSize).coerceAtMost(bytes.size)
        var offset = 10

        while (offset + 10 <= endOffset) {
            val frameId = String(bytes, offset, 4, StandardCharsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' }) break
            val frameSize = if (majorVersion >= 4) {
                readSyncSafeInt(bytes, offset + 4)
            } else {
                readBigEndianInt(bytes, offset + 4)
            }
            if (frameSize <= 0 || offset + 10 + frameSize > bytes.size) break

            if (frameId == "USLT") {
                val payloadStart = offset + 10
                val payloadEnd = payloadStart + frameSize
                if (frameSize > 4) {
                    val encoding = bytes[payloadStart].toInt() and 0xFF
                    // Skip encoding (1 byte) + language (3 bytes)
                    val contentStart = payloadStart + 4
                    val charset: Charset = when (encoding) {
                        1 -> StandardCharsets.UTF_16
                        2 -> StandardCharsets.UTF_16BE
                        3 -> StandardCharsets.UTF_8
                        else -> StandardCharsets.ISO_8859_1
                    }
                    val raw = String(bytes, contentStart, payloadEnd - contentStart, charset)
                    // Strip content descriptor before first null byte
                    val text = raw.substringAfter('\u0000', raw).trim('\u0000', ' ', '\n', '\r')
                    if (text.isNotEmpty()) return text
                }
            }
            offset += 10 + frameSize
        }
        return null
    }

    private fun extractFromFlacVorbis(bytes: ByteArray): String? {
        if (bytes.size < 8) return null
        if (String(bytes, 0, 4, StandardCharsets.ISO_8859_1) != "fLaC") return null
        var offset = 4
        while (offset + 4 <= bytes.size) {
            val headerByte = bytes[offset].toInt() and 0xFF
            val isLast = (headerByte and 0x80) != 0
            val blockType = headerByte and 0x7F
            val blockLen = ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
            val blockStart = offset + 4
            if (blockStart + blockLen > bytes.size) break

            if (blockType == 4) { // VORBIS_COMMENT
                val parsed = parseVorbisCommentBlock(bytes, blockStart, blockStart + blockLen)
                if (!parsed.isNullOrBlank()) return parsed
            }
            if (isLast) break
            offset = blockStart + blockLen
        }
        return null
    }

    private fun parseVorbisCommentBlock(bytes: ByteArray, start: Int, end: Int): String? {
        var pos = start
        if (pos + 4 > end) return null
        val vendorLen = readLittleEndianInt(bytes, pos)
        pos += 4 + vendorLen
        if (pos + 4 > end) return null
        val commentCount = readLittleEndianInt(bytes, pos)
        pos += 4

        repeat(commentCount.coerceAtMost(256)) {
            if (pos + 4 > end) return null
            val entryLen = readLittleEndianInt(bytes, pos)
            pos += 4
            if (entryLen < 0 || pos + entryLen > end) return null
            val entry = String(bytes, pos, entryLen, StandardCharsets.UTF_8)
            pos += entryLen
            val sepIdx = entry.indexOf('=')
            if (sepIdx > 0) {
                val key = entry.substring(0, sepIdx).uppercase()
                if (key == "LYRICS" || key == "SYNCEDLYRICS" || key == "UNSYNCEDLYRICS") {
                    val value = entry.substring(sepIdx + 1).trim()
                    if (value.isNotEmpty()) return value
                }
            }
        }
        return null
    }

    private fun extractFromMp4Atom(bytes: ByteArray): String? {
        // Locate "©lyr" atom (0xA9, 'l', 'y', 'r') followed by "data" box
        val target0 = 0xA9.toByte()
        var i = 0
        while (i + 24 < bytes.size) {
            if (bytes[i] == target0 &&
                bytes[i + 1] == 'l'.code.toByte() &&
                bytes[i + 2] == 'y'.code.toByte() &&
                bytes[i + 3] == 'r'.code.toByte()
            ) {
                val dataAtomStart = i + 4
                if (dataAtomStart + 16 <= bytes.size &&
                    String(bytes, dataAtomStart + 4, 4, StandardCharsets.ISO_8859_1) == "data"
                ) {
                    val dataSize = readBigEndianInt(bytes, dataAtomStart)
                    val payloadStart = dataAtomStart + 16
                    val payloadEnd = (dataAtomStart + dataSize).coerceAtMost(bytes.size)
                    if (payloadEnd > payloadStart) {
                        val text = String(bytes, payloadStart, payloadEnd - payloadStart, StandardCharsets.UTF_8).trim()
                        if (text.isNotEmpty()) return text
                    }
                }
            }
            i++
        }
        return null
    }

    private fun readSyncSafeInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)
    }

    private fun readBigEndianInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private fun readLittleEndianInt(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }
}
