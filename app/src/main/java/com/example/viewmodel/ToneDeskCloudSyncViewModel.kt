package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firebase.CloudPlaylist
import com.example.firebase.CloudSavedLyric
import com.example.firebase.ToneDeskCloudRepository
import com.example.firebase.UserCloudProfile
import com.example.lyrics.OnlineLyricsClient.LyricSearchResult
import com.example.model.DapPreferences
import com.example.model.PlaylistItem
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudStreamState<out T> {
    data object Loading : CloudStreamState<Nothing>
    data class Success<T>(val data: T) : CloudStreamState<T>
    data class Error(val message: String) : CloudStreamState<Nothing>
}

class ToneDeskCloudSyncViewModel(
    private val repository: ToneDeskCloudRepository,
    val currentUserId: String,
) : ViewModel() {

    val profileState: StateFlow<CloudStreamState<UserCloudProfile?>> =
        repository.observeProfile(currentUserId)
            .map<UserCloudProfile?, CloudStreamState<UserCloudProfile?>> { CloudStreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud profile", rootError)
                emit(CloudStreamState.Error(rootError.message ?: "Failed to sync profile"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = CloudStreamState.Loading,
            )

    val playlistsState: StateFlow<CloudStreamState<List<CloudPlaylist>>> =
        repository.observePlaylists(currentUserId)
            .map<List<CloudPlaylist>, CloudStreamState<List<CloudPlaylist>>> { CloudStreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud playlists", rootError)
                emit(CloudStreamState.Error(rootError.message ?: "Failed to sync playlists"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = CloudStreamState.Loading,
            )

    val savedLyricsState: StateFlow<CloudStreamState<List<CloudSavedLyric>>> =
        repository.observeSavedLyrics(currentUserId)
            .map<List<CloudSavedLyric>, CloudStreamState<List<CloudSavedLyric>>> { CloudStreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud saved lyrics", rootError)
                emit(CloudStreamState.Error(rootError.message ?: "Failed to sync saved lyrics"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = CloudStreamState.Loading,
            )

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastSyncLabel = MutableStateFlow<String?>(null)
    val lastSyncLabel: StateFlow<String?> = _lastSyncLabel.asStateFlow()

    fun syncAll(
        displayName: String,
        prefs: DapPreferences,
        playlists: List<PlaylistItem>,
        onStatusMessage: (String) -> Unit = {},
    ) {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val profileResult = repository.syncProfile(displayName, prefs)
                var failures = if (profileResult.isFailure) 1 else 0
                playlists.forEach { playlist ->
                    if (repository.upsertPlaylist(playlist).isFailure) {
                        failures++
                    }
                }
                if (failures == 0) {
                    _lastSyncLabel.value = "Tersinkronisasi ke Cloud"
                    onStatusMessage("Sinkronisasi Cloud selesai.")
                } else {
                    _lastSyncLabel.value = "Gagal sebagian ($failures item)"
                    onStatusMessage("Sebagian data gagal disinkronkan ke Cloud.")
                }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun syncProfileQuietly(displayName: String, prefs: DapPreferences) {
        viewModelScope.launch {
            val result = repository.syncProfile(displayName, prefs)
            if (result.isSuccess) {
                _lastSyncLabel.value = "Tersinkronisasi ke Cloud"
            }
        }
    }

    fun syncPlaylistQuietly(playlist: PlaylistItem) {
        viewModelScope.launch {
            repository.upsertPlaylist(playlist)
        }
    }

    fun deleteCloudPlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
    }

    fun syncSavedLyric(result: LyricSearchResult) {
        viewModelScope.launch {
            repository.saveSelectedLyric(
                trackTitle = result.trackName,
                artistName = result.artistName,
                albumName = result.albumName,
                provider = result.provider,
                synced = result.isSynced,
                payload = result.bestPayload,
            )
        }
    }

    private companion object {
        const val TAG = "ToneDeskCloudSyncVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
