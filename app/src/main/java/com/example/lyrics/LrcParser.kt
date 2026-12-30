package com.example.lyrics

import com.example.model.LyricLine
import com.example.model.LyricsDocument

/**
 * Parses standard and enhanced LRC lyrics with [mm:ss.xx], [mm:ss.xxx], or [mm:ss] timestamps.
 * Supports multiple timestamps per line and [offset:+/-ms] tags.
 * Falls back cleanly to unsynced lines when plain text without timestamps is supplied.
 */
object LrcParser {

    private val timestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offsetRegex = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val metaTagRegex = Regex("""^\[(?:ti|ar|al|au|by|offset|re|ve|length|id):.*]$""", RegexOption.IGNORE_CASE)

    fun parse(raw: String?, sourceLabel: String = "LRC"): LyricsDocument {
        if (raw.isNullOrBlank()) return LyricsDocument.Empty

        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n")
        val offsetMatch = offsetRegex.find(normalized)
        val globalOffsetMs = offsetMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L

        val syncedLines = mutableListOf<LyricLine>()
        val plainLines = mutableListOf<String>()

        normalized.lineSequence().forEach { originalLine ->
            val trimmed = originalLine.trim()
            if (trimmed.isEmpty()) return@forEach
            if (metaTagRegex.matches(trimmed)) return@forEach

            val matches = timestampRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val lastEnd = matches.last().range.last + 1
                val lyricText = if (lastEnd <= trimmed.length) {
                    trimmed.substring(lastEnd).trim()
                } else {
                    ""
                }
                if (lyricText.isNotEmpty()) {
                    matches.forEach { match ->
                        val min = match.groupValues[1].toLongOrNull() ?: 0L
                        val sec = match.groupValues[2].toLongOrNull() ?: 0L
                        val fracStr = match.groupValues.getOrNull(3).orEmpty()
                        val fracMs = when (fracStr.length) {
                            0 -> 0L
                            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                            else -> fracStr.take(3).toLongOrNull() ?: 0L
                        }
                        val timestamp = (min * 60_000L + sec * 1_000L + fracMs - globalOffsetMs)
                            .coerceAtLeast(0L)
                        syncedLines.add(LyricLine(timestampMs = timestamp, text = lyricText))
                    }
                }
            } else if (!trimmed.startsWith("[")) {
                plainLines.add(trimmed)
            }
        }

        return if (syncedLines.isNotEmpty()) {
            val grouped = linkedMapOf<Long, MutableList<String>>()
            syncedLines.sortedBy { it.timestampMs }.forEach { entry ->
                val list = grouped.getOrPut(entry.timestampMs) { mutableListOf() }
                if (list.isEmpty() || !list.last().equals(entry.text, ignoreCase = false)) {
                    list.add(entry.text)
                }
            }
            val mergedLines = grouped.map { (ts, texts) ->
                LyricLine(
                    timestampMs = ts,
                    text = texts.first(),
                    secondaryText = texts.drop(1).joinToString(" · ").takeIf { it.isNotBlank() },
                )
            }
            LyricsDocument(
                lines = mergedLines,
                isSynced = true,
                sourceLabel = sourceLabel,
            )
        } else if (plainLines.isNotEmpty()) {
            LyricsDocument(
                lines = plainLines.mapIndexed { index, text ->
                    LyricLine(timestampMs = index * 4_000L, text = text)
                },
                isSynced = false,
                sourceLabel = "$sourceLabel · Unsynced",
            )
        } else {
            LyricsDocument.Empty
        }
    }

    /**
     * Returns the index of the currently active lyric line for [positionMs], or -1 if none yet.
     */
    fun findActiveIndex(document: LyricsDocument, positionMs: Long): Int {
        val lines = document.lines
        if (lines.isEmpty()) return -1
        if (!document.isSynced) return 0

        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timestampMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result.coerceAtLeast(0)
    }
}
