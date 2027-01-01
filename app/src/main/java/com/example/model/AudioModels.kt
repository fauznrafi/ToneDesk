package com.example.model

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.annotation.DrawableRes
import com.example.ui.theme.DapThemeMode

enum class AudioFormatType(val label: String) {
    ALL("ALL"),
    FLAC("FLAC"),
    WAV("WAV"),
    MP3("MP3"),
    ALAC("ALAC"),
    STREAM("STREAM"),
}

enum class TrackSource(val badge: String) {
    LOCAL("LOCAL"),
    SESSION("SESSION"),
    DEMO("DEMO"),
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

enum class DapTab {
    LIBRARY,
    STREAM,
    SOUND,
    SETTINGS,
}

enum class LibrarySubTab(val label: String) {
    ALBUMS("ALBUMS"),
    ARTISTS("ARTISTS"),
    TRACKS("TRACKS"),
    PLAYLISTS("PLAYLISTS"),
}

enum class TrackSortOption(val label: String) {
    TITLE("Name"),
    ARTIST("Artist"),
    DURATION("Duration"),
    RECENT("Recently Added"),
}

data class PlaylistItem(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class AlbumGroup(
    val key: String,
    val album: String,
    val artist: String,
    val tracks: List<TrackItem>,
    val representativeTrack: TrackItem,
)

data class ArtistGroup(
    val key: String,
    val artist: String,
    val albumCount: Int,
    val tracks: List<TrackItem>,
    val representativeTrack: TrackItem,
)

data class LyricLine(
    val timestampMs: Long,
    val text: String,
    val secondaryText: String? = null,
)

data class LyricsDocument(
    val lines: List<LyricLine> = emptyList(),
    val isSynced: Boolean = false,
    val sourceLabel: String = "",
) {
    val isEmpty: Boolean get() = lines.isEmpty()

    companion object {
        val Empty = LyricsDocument()
    }
}

data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val format: AudioFormatType,
    val bitDepth: Int = 16,
    val sampleRateHz: Int = 44100,
    val bitrateKbps: Int = 0,
    val source: TrackSource,
    val contentUri: Uri? = null,
    val filePath: String? = null,
    val albumArtUri: Uri? = null,
    val artworkBitmap: Bitmap? = null,
    @param:DrawableRes val fallbackArtRes: Int? = null,
    val packageName: String? = null,
    val embeddedLrc: String? = null,
    val dateAddedSec: Long = 0L,
    val sourceFolderKey: String? = null,
) {
    fun formatSpec(): String {
        val khz = sampleRateHz / 1000.0
        val khzLabel = if (khz % 1.0 == 0.0) "${khz.toInt()}" else "%.1f".format(khz)
        return when (format) {
            AudioFormatType.MP3 -> if (bitrateKbps > 0) "MP3 $bitrateKbps kbps" else "MP3 $khzLabel kHz"
            AudioFormatType.STREAM -> "STREAM $khzLabel kHz"
            else -> "${format.label} $bitDepth/$khzLabel"
        }
    }
}

enum class ReplayGainMode(val label: String) {
    OFF("Off"),
    TRACK("Track"),
    ALBUM("Album"),
}

enum class ScreenOffVolumeBehavior(val label: String, val subtitle: String) {
    FINE_VOLUME("Fine Volume", "Use custom step count when adjusting"),
    SKIP_TRACK("Skip Tracks", "Long-press volume to change songs"),
    SYSTEM_DEFAULT("System", "Follow standard Android volume keys"),
}

data class SignalPathInfo(
    val outputName: String = "SPEAKER",
    val outputSampleRateHz: Int = 48000,
    val isUsbDac: Boolean = false,
    val isWired: Boolean = false,
    val isBluetooth: Boolean = false,
    val bitPerfectMode: Boolean = false,
    val directOutputEnabled: Boolean = false,
    val internalResamplingEnabled: Boolean = false,
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val safeVolumeActive: Boolean = false,
    val activeDeviceLabel: String = "Built-in Speaker",
) {
    val isExternalOutput: Boolean get() = isUsbDac || isWired || isBluetooth

    fun formatLine(track: TrackItem?): String {
        val inputSpec = track?.formatSpec() ?: "IDLE 16/44.1"
        val outKhz = outputSampleRateHz / 1000.0
        val outKhzLabel = if (outKhz % 1.0 == 0.0) "${outKhz.toInt()} kHz" else "%.1f kHz".format(outKhz)
        val targetLabel = when {
            bitPerfectMode && isUsbDac -> "BIT-PERFECT USB DAC"
            bitPerfectMode -> "BIT-PERFECT $outputName"
            isUsbDac && directOutputEnabled -> "DIRECT USB DAC"
            isUsbDac -> "USB DAC"
            directOutputEnabled -> "DIRECT $outputName"
            else -> outputName
        }
        val engineSuffix = if (internalResamplingEnabled && !bitPerfectMode) " • INT. RESAMPLE" else ""
        return "$inputSpec → $targetLabel • $outKhzLabel$engineSuffix"
    }
}

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isAudioApp: Boolean,
)

data class EqBand(
    val index: Int,
    val frequencyHz: Int,
    val levelDb: Float,
    val minDb: Float = -12f,
    val maxDb: Float = 12f,
) {
    val label: String
        get() = if (frequencyHz >= 1000) "${frequencyHz / 1000}k" else "${frequencyHz}"
}

data class SystemStatus(
    val timeFormatted: String = "00:00",
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
)

enum class TrackClickBehavior(val label: String) {
    OPEN_PLAYER("Opens the player"),
    STAY_IN_LIBRARY("Stay in library"),
}

enum class QueueEndBehavior(val label: String) {
    STOP("Stop"),
    REPEAT_LIST("Repeat list"),
}

enum class LyricsProvider(val label: String, val subtitle: String) {
    LRCLIB("LRCLIB", "Open-source synced lyrics (.lrc)"),
    NETEASE("Netease", "NetEase Cloud Music synced lyrics"),
    KUGOU("KuGou", "KuGou Music KRC/LRC fallback"),
}

enum class LyricsProviderSelectionMode(val label: String) {
    AUTO("Auto"),
    MANUAL("Manual"),
}

enum class LyricsDisplayBehavior(val label: String, val subtitle: String) {
    LEAVE_MANUAL("Leave Manual", "Tampilkan hanya saat dibuka manual"),
    SHOW_WHEN_AVAILABLE("Show When Available", "Tampilkan otomatis saat lirik tersedia"),
    ALWAYS_SHOW("Always Show", "Selalu tampilkan area lirik di Main Menu"),
    NEVER_SHOW("Never Show", "Sembunyikan lirik inline di Main Menu"),
}

data class LibraryFolderInfo(
    val path: String,
    val displayName: String,
    val trackCount: Int,
)

data class DapPreferences(
    val themeMode: DapThemeMode = DapThemeMode.OBSIDIAN,
    val alwaysShowLyrics: Boolean = true,
    val lyricsScalePercent: Float = 1.0f,
    val lyricsOffsetMs: Long = 0L,
    val lockScreenFrostedBlur: Boolean = true,
    val lockScreenModeEnabled: Boolean = true,
    val fullScreenImmersive: Boolean = false,
    val trackClickBehavior: TrackClickBehavior = TrackClickBehavior.STAY_IN_LIBRARY,
    val queueEndBehavior: QueueEndBehavior = QueueEndBehavior.REPEAT_LIST,
    val excludedFolders: Set<String> = emptySet(),
    val whitelistFolderUris: Set<String> = emptySet(),
    val whitelistFolderPaths: Set<String> = emptySet(),
    val favoriteTrackIds: Set<String> = emptySet(),
    val networkFeaturesEnabled: Boolean = true,
    val autoFetchLyricsOnline: Boolean = true,
    val lyricsDisplayBehavior: LyricsDisplayBehavior = LyricsDisplayBehavior.ALWAYS_SHOW,
    val lyricsProviderMode: LyricsProviderSelectionMode = LyricsProviderSelectionMode.AUTO,
    val enabledLyricsProviders: Set<LyricsProvider> = setOf(
        LyricsProvider.LRCLIB,
        LyricsProvider.NETEASE,
        LyricsProvider.KUGOU,
    ),
    val manualLyricsProvider: LyricsProvider = LyricsProvider.LRCLIB,
    val enableRomanization: Boolean = false,
    val enableTranslationId: Boolean = false,
    val geminiApiKey: String = "",
    val usbDirectPreferred: Boolean = true,
    val bitPerfectModeEnabled: Boolean = false,
    val bitPerfectMaxSafeVolumePercent: Int = 20,
    val softRampInEnabled: Boolean = true,
    val allowSpeakerPlayback: Boolean = true,
    val directOutputEnabled: Boolean = false,
    val internalResamplingEnabled: Boolean = false,
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val volumeSteps: Int = 30,
    val screenOffVolumeBehavior: ScreenOffVolumeBehavior = ScreenOffVolumeBehavior.FINE_VOLUME,
    val eqBandsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
) {
    val hasWhitelistFolders: Boolean
        get() = whitelistFolderUris.isNotEmpty() || whitelistFolderPaths.isNotEmpty()
}

data class ExternalSessionState(
    val isActive: Boolean = false,
    val packageName: String? = null,
    val appLabel: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val lastPositionUpdateElapsedMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isPlaying: Boolean = false,
    val artwork: Bitmap? = null,
    val artworkUri: Uri? = null,
)
