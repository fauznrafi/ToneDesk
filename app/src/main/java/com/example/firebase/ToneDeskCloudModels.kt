package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserCloudProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val favoriteTrackIds: List<String> = emptyList(),
    val lyricsDisplayBehavior: String = "ALWAYS_SHOW",
    val lyricsProviderMode: String = "AUTO",
    val manualLyricsProvider: String = "LRCLIB",
    val romanizationEnabled: Boolean = false,
    val translationIdEnabled: Boolean = false,
    val lyricsOffsetMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudPlaylist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val trackIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudSavedLyric(
    @DocumentId val id: String = "",
    val userId: String = "",
    val trackTitle: String = "",
    val artistName: String = "",
    val albumName: String = "",
    val provider: String = "LRCLIB",
    val synced: Boolean = false,
    val payload: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
