package com.example.firebase

import android.content.Context
import com.example.R
import com.example.model.DapPreferences
import com.example.model.LyricsDisplayBehavior
import com.example.model.LyricsProvider
import com.example.model.LyricsProviderSelectionMode
import com.example.model.PlaylistItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Authenticated Firestore repository syncing ToneDesk user preferences, favorites,
 * playlists, and selected lyrics under /users/{uid}.
 * Always initialized using R.string.firestore_database_id (never default DB).
 */
class ToneDeskCloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun sanitizeDocId(raw: String, prefix: String = "doc"): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").trim('_').take(120)
        return cleaned.ifBlank { "${prefix}_${System.currentTimeMillis()}" }
    }

    fun buildLyricDocId(title: String, artist: String): String {
        val key = "${title.trim().lowercase()}|${artist.trim().lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(StandardCharsets.UTF_8))
        return "lyr_" + digest.joinToString("") { "%02x".format(it) }.take(28)
    }

    fun observeProfile(userId: String): Flow<UserCloudProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserCloudProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                },
        )
    }

    fun observePlaylists(userId: String): Flow<List<CloudPlaylist>> = flow {
        val path = "users/$userId/playlists"
        emitAll(
            db.collection("users").document(userId).collection("playlists")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudPlaylist::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    fun observeSavedLyrics(userId: String): Flow<List<CloudSavedLyric>> = flow {
        val path = "users/$userId/savedLyrics"
        emitAll(
            db.collection("users").document(userId).collection("savedLyrics")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudSavedLyric::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    suspend fun syncProfile(
        displayName: String,
        prefs: DapPreferences,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val safeName = displayName.trim().take(80)
            val favorites = prefs.favoriteTrackIds.take(500).toList()
            val safeOffset = prefs.lyricsOffsetMs.coerceIn(-10_000L, 10_000L)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path

            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "favoriteTrackIds" to favorites,
                        "lyricsDisplayBehavior" to prefs.lyricsDisplayBehavior.name,
                        "lyricsProviderMode" to prefs.lyricsProviderMode.name,
                        "manualLyricsProvider" to prefs.manualLyricsProvider.name,
                        "romanizationEnabled" to prefs.enableRomanization,
                        "translationIdEnabled" to prefs.enableTranslationId,
                        "lyricsOffsetMs" to safeOffset,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "favoriteTrackIds" to favorites,
                        "lyricsDisplayBehavior" to prefs.lyricsDisplayBehavior.name,
                        "lyricsProviderMode" to prefs.lyricsProviderMode.name,
                        "manualLyricsProvider" to prefs.manualLyricsProvider.name,
                        "romanizationEnabled" to prefs.enableRomanization,
                        "translationIdEnabled" to prefs.enableTranslationId,
                        "lyricsOffsetMs" to safeOffset,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertPlaylist(playlist: PlaylistItem): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/${playlist.id}"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(playlist.id, prefix = "pl")
            val safeName = playlist.name.trim().take(100)
            require(safeName.isNotEmpty()) { "Playlist name must not be blank." }
            val safeTracks = playlist.trackIds.take(500)
            val docRef = db.collection("users").document(uid).collection("playlists").document(safeId)
            docPath = docRef.path

            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "name" to safeName,
                        "trackIds" to safeTracks,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to safeName,
                        "trackIds" to safeTracks,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/$playlistId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(playlistId, prefix = "pl")
            val docRef = db.collection("users").document(uid).collection("playlists").document(safeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSelectedLyric(
        trackTitle: String,
        artistName: String,
        albumName: String,
        provider: LyricsProvider,
        synced: Boolean,
        payload: String,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/savedLyrics"
        return try {
            val uid = requireUserId()
            val safeTitle = trackTitle.trim().take(200)
            val safePayload = payload.take(40_000)
            require(safeTitle.isNotEmpty() && safePayload.isNotEmpty()) {
                "Lyric title and payload must not be blank."
            }
            val docId = buildLyricDocId(safeTitle, artistName)
            val docRef = db.collection("users").document(uid).collection("savedLyrics").document(docId)
            docPath = docRef.path

            val safeArtist = artistName.trim().take(200)
            val safeAlbum = albumName.trim().take(200)
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "trackTitle" to safeTitle,
                        "artistName" to safeArtist,
                        "albumName" to safeAlbum,
                        "provider" to provider.name,
                        "synced" to synced,
                        "payload" to safePayload,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "trackTitle" to safeTitle,
                        "artistName" to safeArtist,
                        "albumName" to safeAlbum,
                        "provider" to provider.name,
                        "synced" to synced,
                        "payload" to safePayload,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        fun parseDisplayBehavior(raw: String): LyricsDisplayBehavior =
            LyricsDisplayBehavior.entries.firstOrNull { it.name == raw } ?: LyricsDisplayBehavior.ALWAYS_SHOW

        fun parseProviderMode(raw: String): LyricsProviderSelectionMode =
            LyricsProviderSelectionMode.entries.firstOrNull { it.name == raw } ?: LyricsProviderSelectionMode.AUTO

        fun parseProvider(raw: String): LyricsProvider =
            LyricsProvider.entries.firstOrNull { it.name == raw } ?: LyricsProvider.LRCLIB
    }
}
