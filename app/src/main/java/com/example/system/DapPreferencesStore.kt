package com.example.system

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.DapPreferences
import com.example.model.LyricsDisplayBehavior
import com.example.model.LyricsProvider
import com.example.model.LyricsProviderSelectionMode
import com.example.model.PlaylistItem
import com.example.model.QueueEndBehavior
import com.example.model.RepeatMode
import com.example.model.ReplayGainMode
import com.example.model.ScreenOffVolumeBehavior
import com.example.model.TrackClickBehavior
import com.example.ui.theme.DapThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dapDataStore by preferencesDataStore(name = "tonedesk_prefs")

data class LastPlaybackState(
    val trackId: String = "",
    val trackUri: String = "",
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.ALL,
)

class DapPreferencesStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ALWAYS_SHOW_LYRICS = booleanPreferencesKey("always_show_lyrics")
        val LYRICS_SCALE = floatPreferencesKey("lyrics_scale")
        val LYRICS_OFFSET_MS = longPreferencesKey("lyrics_offset_ms")
        val LOCK_BLUR = booleanPreferencesKey("lock_blur")
        val LOCK_SCREEN_MODE = booleanPreferencesKey("lock_screen_mode")
        val FULL_SCREEN = booleanPreferencesKey("full_screen")
        val TRACK_CLICK = stringPreferencesKey("track_click")
        val QUEUE_END = stringPreferencesKey("queue_end")
        val EXCLUDED_FOLDERS = stringPreferencesKey("excluded_folders")
        val WHITELIST_FOLDER_URIS = stringPreferencesKey("whitelist_folder_uris")
        val WHITELIST_FOLDER_PATHS = stringPreferencesKey("whitelist_folder_paths")
        val FAVORITE_TRACK_IDS = stringPreferencesKey("favorite_track_ids")
        val NETWORK_FEATURES = booleanPreferencesKey("network_features")
        val AUTO_FETCH_LYRICS_ONLINE = booleanPreferencesKey("auto_fetch_lyrics_online")
        val LYRICS_DISPLAY_BEHAVIOR = stringPreferencesKey("lyrics_display_behavior")
        val LYRICS_PROVIDER_MODE = stringPreferencesKey("lyrics_provider_mode")
        val ENABLED_LYRICS_PROVIDERS = stringPreferencesKey("enabled_lyrics_providers")
        val MANUAL_LYRICS_PROVIDER = stringPreferencesKey("manual_lyrics_provider")
        val ENABLE_ROMANIZATION = booleanPreferencesKey("enable_romanization")
        val ENABLE_TRANSLATION_ID = booleanPreferencesKey("enable_translation_id")
        val GEMINI_API_KEY_LOCAL = stringPreferencesKey("gemini_api_key_local")
        val USB_DIRECT = booleanPreferencesKey("usb_direct")
        val BIT_PERFECT = booleanPreferencesKey("bit_perfect")
        val MAX_SAFE_VOL = stringPreferencesKey("max_safe_vol")
        val SOFT_RAMP_IN = booleanPreferencesKey("soft_ramp_in")
        val ALLOW_SPEAKER = booleanPreferencesKey("allow_speaker")
        val DIRECT_OUTPUT = booleanPreferencesKey("direct_output")
        val INTERNAL_RESAMPLING = booleanPreferencesKey("internal_resampling")
        val REPLAY_GAIN = stringPreferencesKey("replay_gain")
        val VOLUME_STEPS = stringPreferencesKey("volume_steps")
        val SCREEN_OFF_VOL = stringPreferencesKey("screen_off_vol")
        val EQ_BANDS = stringPreferencesKey("eq_bands")
        val PLAYLISTS_JSON = stringPreferencesKey("playlists_json")
        val TRACK_LRC_URIS_JSON = stringPreferencesKey("track_lrc_uris_json")
        val LAST_TRACK_ID = stringPreferencesKey("last_track_id")
        val LAST_TRACK_URI = stringPreferencesKey("last_track_uri")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val LAST_SHUFFLE = booleanPreferencesKey("last_shuffle")
        val LAST_REPEAT_MODE = stringPreferencesKey("last_repeat_mode")
    }

    val preferences: Flow<DapPreferences> = context.dapDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { name ->
            runCatching { DapThemeMode.valueOf(name) }.getOrNull()
        } ?: DapThemeMode.OBSIDIAN

        val replayGain = prefs[Keys.REPLAY_GAIN]?.let { name ->
            runCatching { ReplayGainMode.valueOf(name) }.getOrNull()
        } ?: ReplayGainMode.OFF

        val screenOffVol = prefs[Keys.SCREEN_OFF_VOL]?.let { name ->
            runCatching { ScreenOffVolumeBehavior.valueOf(name) }.getOrNull()
        } ?: ScreenOffVolumeBehavior.FINE_VOLUME

        val volSteps = prefs[Keys.VOLUME_STEPS]?.toIntOrNull()?.coerceIn(15, 100) ?: 30
        val maxSafeVol = prefs[Keys.MAX_SAFE_VOL]?.toIntOrNull()?.coerceIn(10, 100) ?: 20

        val eq = prefs[Keys.EQ_BANDS]
            ?.split(",")
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0f, 0f, 0f, 0f, 0f)

        val trackClick = prefs[Keys.TRACK_CLICK]?.let { name ->
            runCatching { TrackClickBehavior.valueOf(name) }.getOrNull()
        } ?: TrackClickBehavior.STAY_IN_LIBRARY

        val queueEnd = prefs[Keys.QUEUE_END]?.let { name ->
            runCatching { QueueEndBehavior.valueOf(name) }.getOrNull()
        } ?: QueueEndBehavior.REPEAT_LIST

        val excludedFolders = prefs[Keys.EXCLUDED_FOLDERS]
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()

        val whitelistUris = prefs[Keys.WHITELIST_FOLDER_URIS]
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()

        val whitelistPaths = prefs[Keys.WHITELIST_FOLDER_PATHS]
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()

        val favoriteIds = prefs[Keys.FAVORITE_TRACK_IDS]
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()

        val legacyAlwaysShow = prefs[Keys.ALWAYS_SHOW_LYRICS] ?: true
        val lyricsDisplayBehavior = prefs[Keys.LYRICS_DISPLAY_BEHAVIOR]?.let { name ->
            runCatching { LyricsDisplayBehavior.valueOf(name) }.getOrNull()
        } ?: if (legacyAlwaysShow) LyricsDisplayBehavior.ALWAYS_SHOW else LyricsDisplayBehavior.NEVER_SHOW

        val providerMode = prefs[Keys.LYRICS_PROVIDER_MODE]?.let { name ->
            runCatching { LyricsProviderSelectionMode.valueOf(name) }.getOrNull()
        } ?: LyricsProviderSelectionMode.AUTO

        val enabledProviders = prefs[Keys.ENABLED_LYRICS_PROVIDERS]
            ?.split(",")
            ?.mapNotNull { token ->
                runCatching { LyricsProvider.valueOf(token.trim()) }.getOrNull()
            }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: LyricsProvider.entries.toSet()

        val manualProvider = prefs[Keys.MANUAL_LYRICS_PROVIDER]?.let { name ->
            runCatching { LyricsProvider.valueOf(name) }.getOrNull()
        } ?: LyricsProvider.LRCLIB

        DapPreferences(
            themeMode = theme,
            alwaysShowLyrics = lyricsDisplayBehavior == LyricsDisplayBehavior.ALWAYS_SHOW ||
                lyricsDisplayBehavior == LyricsDisplayBehavior.SHOW_WHEN_AVAILABLE,
            lyricsScalePercent = prefs[Keys.LYRICS_SCALE] ?: 1.0f,
            lyricsOffsetMs = (prefs[Keys.LYRICS_OFFSET_MS] ?: 0L).coerceIn(-10_000L, 10_000L),
            lockScreenFrostedBlur = prefs[Keys.LOCK_BLUR] ?: true,
            lockScreenModeEnabled = prefs[Keys.LOCK_SCREEN_MODE] ?: true,
            fullScreenImmersive = prefs[Keys.FULL_SCREEN] ?: false,
            trackClickBehavior = trackClick,
            queueEndBehavior = queueEnd,
            excludedFolders = excludedFolders,
            whitelistFolderUris = whitelistUris,
            whitelistFolderPaths = whitelistPaths,
            favoriteTrackIds = favoriteIds,
            networkFeaturesEnabled = prefs[Keys.NETWORK_FEATURES] ?: true,
            autoFetchLyricsOnline = prefs[Keys.AUTO_FETCH_LYRICS_ONLINE] ?: true,
            lyricsDisplayBehavior = lyricsDisplayBehavior,
            lyricsProviderMode = providerMode,
            enabledLyricsProviders = enabledProviders,
            manualLyricsProvider = manualProvider,
            enableRomanization = prefs[Keys.ENABLE_ROMANIZATION] ?: false,
            enableTranslationId = prefs[Keys.ENABLE_TRANSLATION_ID] ?: false,
            geminiApiKey = prefs[Keys.GEMINI_API_KEY_LOCAL] ?: "",
            usbDirectPreferred = prefs[Keys.USB_DIRECT] ?: true,
            bitPerfectModeEnabled = prefs[Keys.BIT_PERFECT] ?: false,
            bitPerfectMaxSafeVolumePercent = maxSafeVol,
            softRampInEnabled = prefs[Keys.SOFT_RAMP_IN] ?: true,
            allowSpeakerPlayback = prefs[Keys.ALLOW_SPEAKER] ?: true,
            directOutputEnabled = prefs[Keys.DIRECT_OUTPUT] ?: false,
            internalResamplingEnabled = prefs[Keys.INTERNAL_RESAMPLING] ?: false,
            replayGainMode = replayGain,
            volumeSteps = volSteps,
            screenOffVolumeBehavior = screenOffVol,
            eqBandsDb = eq,
        )
    }

    val playlists: Flow<List<PlaylistItem>> = context.dapDataStore.data.map { prefs ->
        val raw = prefs[Keys.PLAYLISTS_JSON] ?: return@map emptyList()
        decodePlaylists(raw)
    }

    val customLrcUris: Flow<Map<String, String>> = context.dapDataStore.data.map { prefs ->
        val raw = prefs[Keys.TRACK_LRC_URIS_JSON] ?: return@map emptyMap()
        decodeStringMap(raw)
    }

    val lastPlaybackState: Flow<LastPlaybackState> = context.dapDataStore.data.map { prefs ->
        val repeat = prefs[Keys.LAST_REPEAT_MODE]?.let { name ->
            runCatching { RepeatMode.valueOf(name) }.getOrNull()
        } ?: RepeatMode.ALL
        LastPlaybackState(
            trackId = prefs[Keys.LAST_TRACK_ID] ?: "",
            trackUri = prefs[Keys.LAST_TRACK_URI] ?: "",
            positionMs = (prefs[Keys.LAST_POSITION_MS] ?: 0L).coerceAtLeast(0L),
            shuffleEnabled = prefs[Keys.LAST_SHUFFLE] ?: false,
            repeatMode = repeat,
        )
    }

    suspend fun setThemeMode(mode: DapThemeMode) {
        context.dapDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAlwaysShowLyrics(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.ALWAYS_SHOW_LYRICS] = enabled }
    }

    suspend fun setLyricsScale(scale: Float) {
        context.dapDataStore.edit { it[Keys.LYRICS_SCALE] = scale.coerceIn(0.85f, 1.35f) }
    }

    suspend fun setLyricsOffsetMs(offsetMs: Long) {
        context.dapDataStore.edit { it[Keys.LYRICS_OFFSET_MS] = offsetMs.coerceIn(-10_000L, 10_000L) }
    }

    suspend fun setLockScreenBlur(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.LOCK_BLUR] = enabled }
    }

    suspend fun setLockScreenModeEnabled(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.LOCK_SCREEN_MODE] = enabled }
    }

    suspend fun setFullScreenImmersive(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.FULL_SCREEN] = enabled }
    }

    suspend fun setTrackClickBehavior(behavior: TrackClickBehavior) {
        context.dapDataStore.edit { it[Keys.TRACK_CLICK] = behavior.name }
    }

    suspend fun setQueueEndBehavior(behavior: QueueEndBehavior) {
        context.dapDataStore.edit { it[Keys.QUEUE_END] = behavior.name }
    }

    suspend fun setExcludedFolders(paths: Set<String>) {
        context.dapDataStore.edit { it[Keys.EXCLUDED_FOLDERS] = paths.joinToString("\n") }
    }

    suspend fun setWhitelistFolderUris(uris: Set<String>) {
        context.dapDataStore.edit { it[Keys.WHITELIST_FOLDER_URIS] = uris.joinToString("\n") }
    }

    suspend fun setWhitelistFolderPaths(paths: Set<String>) {
        context.dapDataStore.edit { it[Keys.WHITELIST_FOLDER_PATHS] = paths.joinToString("\n") }
    }

    suspend fun setFavoriteTrackIds(ids: Set<String>) {
        context.dapDataStore.edit { it[Keys.FAVORITE_TRACK_IDS] = ids.joinToString("\n") }
    }

    suspend fun setNetworkFeaturesEnabled(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.NETWORK_FEATURES] = enabled }
    }

    suspend fun setAutoFetchLyricsOnline(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.AUTO_FETCH_LYRICS_ONLINE] = enabled }
    }

    suspend fun setLyricsDisplayBehavior(behavior: LyricsDisplayBehavior) {
        context.dapDataStore.edit {
            it[Keys.LYRICS_DISPLAY_BEHAVIOR] = behavior.name
            it[Keys.ALWAYS_SHOW_LYRICS] = behavior == LyricsDisplayBehavior.ALWAYS_SHOW ||
                behavior == LyricsDisplayBehavior.SHOW_WHEN_AVAILABLE
        }
    }

    suspend fun setLyricsProviderMode(mode: LyricsProviderSelectionMode) {
        context.dapDataStore.edit { it[Keys.LYRICS_PROVIDER_MODE] = mode.name }
    }

    suspend fun setEnabledLyricsProviders(providers: Set<LyricsProvider>) {
        val nonEmpty = providers.ifEmpty { setOf(LyricsProvider.LRCLIB) }
        context.dapDataStore.edit {
            it[Keys.ENABLED_LYRICS_PROVIDERS] = nonEmpty.joinToString(",") { p -> p.name }
        }
    }

    suspend fun setManualLyricsProvider(provider: LyricsProvider) {
        context.dapDataStore.edit { it[Keys.MANUAL_LYRICS_PROVIDER] = provider.name }
    }

    suspend fun setEnableRomanization(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.ENABLE_ROMANIZATION] = enabled }
    }

    suspend fun setEnableTranslationId(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.ENABLE_TRANSLATION_ID] = enabled }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.dapDataStore.edit { it[Keys.GEMINI_API_KEY_LOCAL] = apiKey.trim() }
    }

    suspend fun setUsbDirectPreferred(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.USB_DIRECT] = enabled }
    }

    suspend fun setBitPerfectModeEnabled(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.BIT_PERFECT] = enabled }
    }

    suspend fun setBitPerfectMaxSafeVolumePercent(percent: Int) {
        context.dapDataStore.edit { it[Keys.MAX_SAFE_VOL] = percent.coerceIn(10, 100).toString() }
    }

    suspend fun setSoftRampInEnabled(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.SOFT_RAMP_IN] = enabled }
    }

    suspend fun setAllowSpeakerPlayback(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.ALLOW_SPEAKER] = enabled }
    }

    suspend fun setDirectOutputEnabled(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.DIRECT_OUTPUT] = enabled }
    }

    suspend fun setInternalResamplingEnabled(enabled: Boolean) {
        context.dapDataStore.edit { it[Keys.INTERNAL_RESAMPLING] = enabled }
    }

    suspend fun setReplayGainMode(mode: ReplayGainMode) {
        context.dapDataStore.edit { it[Keys.REPLAY_GAIN] = mode.name }
    }

    suspend fun setVolumeSteps(steps: Int) {
        context.dapDataStore.edit { it[Keys.VOLUME_STEPS] = steps.coerceIn(15, 100).toString() }
    }

    suspend fun setScreenOffVolumeBehavior(behavior: ScreenOffVolumeBehavior) {
        context.dapDataStore.edit { it[Keys.SCREEN_OFF_VOL] = behavior.name }
    }

    suspend fun setEqBands(bandsDb: List<Float>) {
        context.dapDataStore.edit {
            it[Keys.EQ_BANDS] = bandsDb.joinToString(",") { value -> "%.1f".format(value) }
        }
    }

    suspend fun savePlaylists(playlists: List<PlaylistItem>) {
        context.dapDataStore.edit {
            it[Keys.PLAYLISTS_JSON] = encodePlaylists(playlists)
        }
    }

    suspend fun saveCustomLrcUris(map: Map<String, String>) {
        context.dapDataStore.edit {
            it[Keys.TRACK_LRC_URIS_JSON] = encodeStringMap(map)
        }
    }

    suspend fun saveLastPlaybackState(state: LastPlaybackState) {
        context.dapDataStore.edit {
            it[Keys.LAST_TRACK_ID] = state.trackId
            it[Keys.LAST_TRACK_URI] = state.trackUri
            it[Keys.LAST_POSITION_MS] = state.positionMs.coerceAtLeast(0L)
            it[Keys.LAST_SHUFFLE] = state.shuffleEnabled
            it[Keys.LAST_REPEAT_MODE] = state.repeatMode.name
        }
    }

    private fun encodePlaylists(items: List<PlaylistItem>): String {
        val arr = JSONArray()
        items.forEach { playlist ->
            val obj = JSONObject()
            obj.put("id", playlist.id)
            obj.put("name", playlist.name)
            obj.put("createdAtMs", playlist.createdAtMs)
            val ids = JSONArray()
            playlist.trackIds.forEach { ids.put(it) }
            obj.put("trackIds", ids)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodePlaylists(raw: String): List<PlaylistItem> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val idsArr = obj.optJSONArray("trackIds") ?: JSONArray()
                val ids = buildList {
                    for (j in 0 until idsArr.length()) {
                        add(idsArr.getString(j))
                    }
                }
                add(
                    PlaylistItem(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        trackIds = ids,
                        createdAtMs = obj.optLong("createdAtMs", 0L),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeStringMap(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    private fun decodeStringMap(raw: String): Map<String, String> = runCatching {
        val obj = JSONObject(raw)
        buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, obj.getString(k))
            }
        }
    }.getOrDefault(emptyMap())
}
