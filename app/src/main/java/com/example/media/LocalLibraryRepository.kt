package com.example.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import com.example.R
import com.example.model.AudioFormatType
import com.example.model.TrackItem
import com.example.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Queries real device audio files via MediaStore (FLAC, WAV, MP3, ALAC)
 * and loads individual files picked via Storage Access Framework.
 */
object LocalLibraryRepository {

    fun requiredAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, requiredAudioPermission()) ==
            PackageManager.PERMISSION_GRANTED

    data class CachedLibrarySnapshot(
        val mediaTracks: List<TrackItem>,
        val safTracks: List<TrackItem>,
    )

    private const val LIBRARY_CACHE_FILE = "library_cache.json"
    private const val FIRST_BATCH_SIZE = 25
    private const val SUBSEQUENT_BATCH_SIZE = 60
    private const val ARTWORK_BATCH_SIZE = 8

    suspend fun loadLibraryCache(context: Context): CachedLibrarySnapshot = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, LIBRARY_CACHE_FILE)
        if (!file.exists() || file.length() == 0L) {
            return@withContext CachedLibrarySnapshot(emptyList(), emptyList())
        }
        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val media = parseCachedTrackArray(root.optJSONArray("mediaTracks"), R.drawable.img_cover_amber)
            val saf = parseCachedTrackArray(root.optJSONArray("safTracks"), R.drawable.img_cover_midnight)
            CachedLibrarySnapshot(mediaTracks = media, safTracks = saf)
        }.getOrElse {
            CachedLibrarySnapshot(emptyList(), emptyList())
        }
    }

    suspend fun saveLibraryCache(
        context: Context,
        mediaTracks: List<TrackItem>,
        safTracks: List<TrackItem>,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject().apply {
                put("mediaTracks", serializeTrackArray(mediaTracks))
                put("safTracks", serializeTrackArray(safTracks))
            }
            val tmp = File(context.filesDir, "$LIBRARY_CACHE_FILE.tmp")
            val target = File(context.filesDir, LIBRARY_CACHE_FILE)
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }
    }

    private fun serializeTrackArray(tracks: List<TrackItem>): JSONArray = JSONArray().apply {
        tracks.forEach { t ->
            if (t.source == TrackSource.DEMO) return@forEach
            put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("durationMs", t.durationMs)
                    put("format", t.format.name)
                    put("bitDepth", t.bitDepth)
                    put("sampleRateHz", t.sampleRateHz)
                    put("bitrateKbps", t.bitrateKbps)
                    put("contentUri", t.contentUri?.toString().orEmpty())
                    put("filePath", t.filePath.orEmpty())
                    put("albumArtUri", t.albumArtUri?.toString().orEmpty())
                    put("dateAddedSec", t.dateAddedSec)
                    put("sourceFolderKey", t.sourceFolderKey.orEmpty())
                },
            )
        }
    }

    private fun parseCachedTrackArray(arr: JSONArray?, fallbackRes: Int): List<TrackItem> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = ArrayList<TrackItem>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val formatName = obj.optString("format")
            val format = runCatching { AudioFormatType.valueOf(formatName) }.getOrNull() ?: continue
            val contentUriStr = obj.optString("contentUri")
            val artUriStr = obj.optString("albumArtUri")
            val filePathStr = obj.optString("filePath")
            val folderKeyStr = obj.optString("sourceFolderKey")
            list.add(
                TrackItem(
                    id = id,
                    title = obj.optString("title").ifBlank { "Untitled" },
                    artist = obj.optString("artist").ifBlank { "Unknown Artist" },
                    album = obj.optString("album").ifBlank { "Single" },
                    durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                    format = format,
                    bitDepth = obj.optInt("bitDepth", 16),
                    sampleRateHz = obj.optInt("sampleRateHz", 44100),
                    bitrateKbps = obj.optInt("bitrateKbps", 0),
                    source = TrackSource.LOCAL,
                    contentUri = contentUriStr.takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
                    filePath = filePathStr.takeIf { it.isNotBlank() },
                    albumArtUri = artUriStr.takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
                    fallbackArtRes = fallbackRes,
                    dateAddedSec = obj.optLong("dateAddedSec", 0L),
                    sourceFolderKey = folderKeyStr.takeIf { it.isNotBlank() },
                ),
            )
        }
        return list
    }

    private fun existingArtworkCacheNames(context: Context): HashSet<String> {
        val dir = File(context.cacheDir, "album_art")
        if (!dir.exists() || !dir.isDirectory) return HashSet()
        return dir.list()?.toHashSet() ?: HashSet()
    }

    private fun cachedArtworkUriIfPresent(
        artDir: File,
        existingNames: HashSet<String>,
        cacheKey: String,
    ): Uri? {
        val fileName = "${sanitizeCacheKey(cacheKey)}.jpg"
        return if (existingNames.contains(fileName)) {
            Uri.fromFile(File(artDir, fileName))
        } else {
            null
        }
    }

    /**
     * Fast progressive MediaStore scan on [Dispatchers.IO].
     * Never invokes MediaMetadataRetriever inside the cursor loop so hundreds of tracks appear
     * immediately; embedded artwork is enriched lazily via [enrichMissingArtwork].
     */
    suspend fun scanDeviceLibrary(
        context: Context,
        onBatch: suspend (List<TrackItem>) -> Unit = {},
    ): List<TrackItem> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission(context)) return@withContext emptyList()

        val result = mutableListOf<TrackItem>()
        val artDir = File(context.cacheDir, "album_art")
        val existingArtNames = existingArtworkCacheNames(context)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"
        val albumArtBase = Uri.parse("content://media/external/audio/albumart")
        var nextEmitAt = FIRST_BATCH_SIZE

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)

                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val mime = cursor.getString(mimeCol).orEmpty().lowercase()
                    val displayName = cursor.getString(nameCol).orEmpty().lowercase()
                    val format = detectFormat(displayName, mime) ?: continue

                    val id = cursor.getLong(idCol)
                    val cacheKey = "local_$id"
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.')
                    val artist = cursor.getString(artistCol)?.takeIf { it != "<unknown>" && it.isNotBlank() }
                        ?: "Unknown Artist"
                    val album = cursor.getString(albumCol)?.takeIf { it != "<unknown>" && it.isNotBlank() }
                        ?: "Single"
                    val duration = cursor.getLong(durCol).coerceAtLeast(0L)
                    val albumId = cursor.getLong(albumIdCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id,
                    )
                    val mediaStoreArtUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBase, albumId)
                    } else null
                    // Instant lookup: cached extracted art -> MediaStore album art URI (no disk/MMR stall)
                    val artUri = cachedArtworkUriIfPresent(artDir, existingArtNames, cacheKey)
                        ?: mediaStoreArtUri

                    val spec = probeQuickFormat(format)
                    val dateAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L
                    result.add(
                        TrackItem(
                            id = cacheKey,
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = duration,
                            format = format,
                            bitDepth = spec.first,
                            sampleRateHz = spec.second,
                            bitrateKbps = if (format == AudioFormatType.MP3) 320 else 0,
                            source = TrackSource.LOCAL,
                            contentUri = contentUri,
                            filePath = path,
                            albumArtUri = artUri,
                            fallbackArtRes = R.drawable.img_cover_amber,
                            dateAddedSec = dateAdded,
                            sourceFolderKey = path?.let { File(it).parentFile?.absolutePath },
                        ),
                    )
                    if (result.size >= nextEmitAt) {
                        onBatch(result.toList())
                        nextEmitAt += SUBSEQUENT_BATCH_SIZE
                    }
                }
            }
        }
        result
    }

    /**
     * Lazily extracts embedded album art, folder cover images, and missing SAF metadata
     * on [Dispatchers.IO] only for tracks that need enrichment.
     * Emits batched TrackItem updates so the UI renders immediately and stays responsive.
     */
    suspend fun enrichTracksInBackground(
        context: Context,
        tracks: List<TrackItem>,
        onBatchUpdated: suspend (Map<String, TrackItem>) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext
        val artDir = File(context.cacheDir, "album_art")
        val existingArtNames = existingArtworkCacheNames(context)
        val pendingUpdates = mutableMapOf<String, TrackItem>()

        for (track in tracks) {
            currentCoroutineContext().ensureActive()
            val uri = track.contentUri ?: continue
            if (track.source == TrackSource.DEMO) continue

            val needsSafMetadata = track.id.startsWith("saf_") && track.durationMs <= 0L
            val existingCached = cachedArtworkUriIfPresent(artDir, existingArtNames, track.id)
            val needsArt = track.albumArtUri?.scheme != "file" && existingCached == null

            if (!needsSafMetadata && !needsArt) {
                if (existingCached != null && track.albumArtUri != existingCached) {
                    pendingUpdates[track.id] = track.copy(albumArtUri = existingCached)
                }
                continue
            }

            var updated = track
            if (needsSafMetadata) {
                val retriever = MediaMetadataRetriever()
                runCatching {
                    retriever.setDataSource(context, uri)
                    val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                        ?.takeIf { it.isNotBlank() } ?: updated.title
                    val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.takeIf { it.isNotBlank() } ?: updated.artist
                    val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        ?.takeIf { it.isNotBlank() } ?: updated.album
                    val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()?.coerceAtLeast(0L) ?: updated.durationMs
                    val embeddedArt = if (needsArt) {
                        saveEmbeddedPictureToCache(context, retriever.embeddedPicture, track.id)
                    } else null
                    updated = updated.copy(
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs,
                        albumArtUri = embeddedArt ?: updated.albumArtUri,
                    )
                    if (embeddedArt != null) {
                        existingArtNames.add("${sanitizeCacheKey(track.id)}.jpg")
                    }
                }
                runCatching { retriever.release() }
            } else if (needsArt) {
                val resolved = resolveLocalArtworkUri(
                    context = context,
                    audioUri = uri,
                    filePath = track.filePath,
                    mediaStoreFallbackUri = track.albumArtUri,
                    cacheKey = track.id,
                )
                if (resolved != null && resolved != track.albumArtUri) {
                    updated = updated.copy(albumArtUri = resolved)
                    if (resolved.scheme == "file") {
                        existingArtNames.add("${sanitizeCacheKey(track.id)}.jpg")
                    }
                }
            }

            if (updated != track) {
                pendingUpdates[track.id] = updated
            }
            if (pendingUpdates.size >= ARTWORK_BATCH_SIZE) {
                onBatchUpdated(pendingUpdates.toMap())
                pendingUpdates.clear()
            }
        }
        if (pendingUpdates.isNotEmpty()) {
            onBatchUpdated(pendingUpdates.toMap())
        }
    }

    /**
     * Recursively scans all audio files (FLAC, WAV, MP3, ALAC/M4A) inside the user-whitelisted
     * Storage Access Framework document tree URIs, including all nested subfolders.
     * Reuses cached metadata when file timestamps are unchanged and emits batches progressively.
     */
    suspend fun scanSafTreeFolders(
        context: Context,
        treeUris: Set<String>,
        cachedById: Map<String, TrackItem> = emptyMap(),
        onBatch: suspend (List<TrackItem>) -> Unit = {},
    ): List<TrackItem> = withContext(Dispatchers.IO) {
        if (treeUris.isEmpty()) return@withContext emptyList()
        val collected = mutableListOf<TrackItem>()

        for (treeUriStr in treeUris) {
            currentCoroutineContext().ensureActive()
            val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull() ?: continue
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: continue
            val rootFolderName = resolveSafFolderDisplayName(treeUriStr)
            val visited = mutableSetOf<String>()

            traverseSafFolder(
                context = context,
                treeUri = treeUri,
                treeUriStr = treeUriStr,
                folderDocId = rootDocId,
                currentFolderLabel = rootFolderName,
                depth = 0,
                visited = visited,
                cachedById = cachedById,
                out = collected,
                onBatch = onBatch,
            )
        }
        collected.sortedBy { it.title.lowercase() }
    }

    private suspend fun traverseSafFolder(
        context: Context,
        treeUri: Uri,
        treeUriStr: String,
        folderDocId: String,
        currentFolderLabel: String,
        depth: Int,
        visited: MutableSet<String>,
        cachedById: Map<String, TrackItem>,
        out: MutableList<TrackItem>,
        onBatch: suspend (List<TrackItem>) -> Unit,
    ) {
        if (depth > 8 || !visited.add(folderDocId)) return
        currentCoroutineContext().ensureActive()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        val childDirs = mutableListOf<Pair<String, String>>()
        val audioDocs = mutableListOf<Triple<String, String, Pair<String, Long>>>()
        var folderCoverUri: Uri? = null
        var folderCoverPriority = Int.MAX_VALUE

        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idCol) ?: continue
                    val displayName = cursor.getString(nameCol).orEmpty()
                    val mime = cursor.getString(mimeCol).orEmpty()
                    val lastModifiedSec = if (modCol >= 0) cursor.getLong(modCol) / 1000L else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        childDirs.add(docId to displayName)
                    } else {
                        val coverPrio = folderCoverPriority(displayName)
                        if (coverPrio < folderCoverPriority) {
                            folderCoverPriority = coverPrio
                            folderCoverUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        }
                        if (detectFormat(displayName.lowercase(), mime.lowercase()) != null) {
                            audioDocs.add(Triple(docId, displayName, mime to lastModifiedSec))
                        }
                    }
                }
            }
        }

        for ((docId, displayName) in childDirs) {
            traverseSafFolder(
                context = context,
                treeUri = treeUri,
                treeUriStr = treeUriStr,
                folderDocId = docId,
                currentFolderLabel = displayName.ifBlank { currentFolderLabel },
                depth = depth + 1,
                visited = visited,
                cachedById = cachedById,
                out = out,
                onBatch = onBatch,
            )
        }

        val addedBefore = out.size
        for ((docId, displayName, meta) in audioDocs) {
            currentCoroutineContext().ensureActive()
            val mime = meta.first
            val lastModifiedSec = meta.second
            val format = detectFormat(displayName.lowercase(), mime.lowercase()) ?: continue
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val cacheKey = "saf_${docUri.toString().hashCode()}"
            val cached = cachedById[cacheKey]
            if (cached != null && cached.dateAddedSec == lastModifiedSec && cached.durationMs > 0L) {
                out.add(
                    cached.copy(
                        contentUri = docUri,
                        albumArtUri = cached.albumArtUri ?: folderCoverUri,
                        sourceFolderKey = treeUriStr,
                    ),
                )
            } else {
                val spec = probeQuickFormat(format)
                val title = displayName.substringBeforeLast('.').ifBlank { displayName }
                out.add(
                    TrackItem(
                        id = cacheKey,
                        title = title,
                        artist = cached?.artist ?: "Unknown Artist",
                        album = cached?.album ?: currentFolderLabel.ifBlank { "Folder" },
                        durationMs = cached?.durationMs ?: 0L,
                        format = format,
                        bitDepth = spec.first,
                        sampleRateHz = spec.second,
                        bitrateKbps = if (format == AudioFormatType.MP3) 320 else 0,
                        source = TrackSource.LOCAL,
                        contentUri = docUri,
                        filePath = "$currentFolderLabel/$displayName",
                        albumArtUri = cached?.albumArtUri ?: folderCoverUri,
                        fallbackArtRes = R.drawable.img_cover_midnight,
                        dateAddedSec = lastModifiedSec,
                        sourceFolderKey = treeUriStr,
                    ),
                )
            }
            if (out.size >= FIRST_BATCH_SIZE && out.size % 20 == 0) {
                onBatch(out.sortedBy { it.title.lowercase() })
            }
        }
        if (out.size > addedBefore) {
            onBatch(out.sortedBy { it.title.lowercase() })
        }
    }

    fun resolveSafFolderDisplayName(treeUriStr: String): String {
        val subtitle = resolveSafFolderSubtitle(treeUriStr)
        return subtitle.substringAfterLast('/').ifBlank { subtitle }
    }

    fun resolveSafFolderSubtitle(treeUriStr: String): String {
        val parsed = runCatching { Uri.parse(treeUriStr) }.getOrNull() ?: return treeUriStr
        val docId = runCatching { DocumentsContract.getTreeDocumentId(parsed) }.getOrNull()
            ?: return parsed.lastPathSegment ?: treeUriStr
        return docId.substringAfter(':').ifBlank { docId }
    }

    fun isInsideAnyFolder(filePath: String?, allowedFolders: Set<String>): Boolean {
        if (filePath.isNullOrBlank() || allowedFolders.isEmpty()) return false
        val parentPath = File(filePath).parentFile?.absolutePath ?: return false
        return allowedFolders.any { rawAllowed ->
            val allowed = rawAllowed.trimEnd('/')
            parentPath == allowed || parentPath.startsWith("$allowed/")
        }
    }

    suspend fun inspectTrackTechnicalSpec(context: Context, track: TrackItem): TrackItem =
        withContext(Dispatchers.IO) {
            val uri = track.contentUri ?: return@withContext track
            var sampleRate = track.sampleRateHz
            var bitDepth = track.bitDepth
            var bitrateKbps = track.bitrateKbps

            runCatching {
                val extractor = MediaExtractor()
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            bitrateKbps = (fmt.getInteger(MediaFormat.KEY_BIT_RATE) / 1000).coerceAtLeast(0)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                            fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                        ) {
                            bitDepth = when (fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                                android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                                android.media.AudioFormat.ENCODING_PCM_32BIT -> 32
                                android.media.AudioFormat.ENCODING_PCM_FLOAT -> 32
                                else -> 16
                            }
                        } else if (track.format == AudioFormatType.FLAC && sampleRate >= 88200) {
                            bitDepth = 24
                        }
                        break
                    }
                }
                extractor.release()
            }

            val resolvedArt = if (track.albumArtUri?.scheme == "file") {
                track.albumArtUri
            } else {
                resolveLocalArtworkUri(
                    context = context,
                    audioUri = uri,
                    filePath = track.filePath,
                    mediaStoreFallbackUri = track.albumArtUri,
                    cacheKey = track.id,
                )
            }

            track.copy(
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                bitrateKbps = bitrateKbps,
                albumArtUri = resolvedArt,
            )
        }

    suspend fun loadTrackFromUri(context: Context, uri: Uri): TrackItem? = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: "Audio Track"
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val format = detectFormat(displayName.lowercase(), mime) ?: AudioFormatType.MP3

        val retriever = MediaMetadataRetriever()
        val cacheKey = "saf_${uri.toString().hashCode()}"
        var title = displayName.substringBeforeLast('.')
        var artist = "Local File"
        var album = "Imported"
        var durationMs = 0L
        var embeddedArtUri: Uri? = null

        runCatching {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }?.let { album = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.let { durationMs = it }
            embeddedArtUri = saveEmbeddedPictureToCache(
                context = context,
                embeddedBytes = retriever.embeddedPicture,
                cacheKey = cacheKey,
            )
        }
        runCatching { retriever.release() }

        val spec = probeQuickFormat(format)
        val raw = TrackItem(
            id = cacheKey,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            format = format,
            bitDepth = spec.first,
            sampleRateHz = spec.second,
            source = TrackSource.LOCAL,
            contentUri = uri,
            albumArtUri = embeddedArtUri,
            fallbackArtRes = R.drawable.img_cover_midnight,
        )
        inspectTrackTechnicalSpec(context, raw)
    }

    private fun resolveLocalArtworkUri(
        context: Context,
        audioUri: Uri,
        filePath: String?,
        mediaStoreFallbackUri: Uri?,
        cacheKey: String,
    ): Uri? {
        // Reuse cached embedded picture when already extracted
        val cacheFile = artworkCacheFile(context, cacheKey)
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            return Uri.fromFile(cacheFile)
        }

        // Priority 1: Embedded album art via MediaMetadataRetriever.getEmbeddedPicture()
        val retriever = MediaMetadataRetriever()
        val embeddedUri = runCatching {
            retriever.setDataSource(context, audioUri)
            saveEmbeddedPictureToCache(context, retriever.embeddedPicture, cacheKey)
        }.getOrNull()
        runCatching { retriever.release() }
        if (embeddedUri != null) return embeddedUri

        // Priority 2: Folder cover image fallback (cover.jpg, folder.jpg, front.jpg, etc.)
        findFolderCoverFile(filePath)?.let { coverFile ->
            return Uri.fromFile(coverFile)
        }

        // Priority 3: MediaStore album art URI if available
        return mediaStoreFallbackUri
    }

    private fun sanitizeCacheKey(cacheKey: String): String =
        cacheKey.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    private fun artworkCacheFile(context: Context, cacheKey: String): File {
        val dir = File(context.cacheDir, "album_art")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "${sanitizeCacheKey(cacheKey)}.jpg")
    }

    private fun saveEmbeddedPictureToCache(
        context: Context,
        embeddedBytes: ByteArray?,
        cacheKey: String,
    ): Uri? {
        if (embeddedBytes == null || embeddedBytes.isEmpty()) return null
        val target = artworkCacheFile(context, cacheKey)
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(embeddedBytes, 0, embeddedBytes.size, bounds)
            val largest = max(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (largest / sample > MAX_CACHED_ART_PX) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(embeddedBytes, 0, embeddedBytes.size, opts)
                ?: return null
            FileOutputStream(target).use { out ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            decoded.recycle()
            Uri.fromFile(target)
        }.getOrNull()
    }

    private fun findFolderCoverFile(audioFilePath: String?): File? {
        if (audioFilePath.isNullOrBlank()) return null
        val parent = File(audioFilePath).parentFile ?: return null
        if (!parent.exists() || !parent.isDirectory) return null
        val children = runCatching { parent.listFiles() }.getOrNull() ?: return null
        return children
            .filter { it.isFile }
            .mapNotNull { file ->
                val prio = folderCoverPriority(file.name)
                if (prio < Int.MAX_VALUE) prio to file else null
            }
            .minByOrNull { it.first }
            ?.second
    }

    private fun folderCoverPriority(fileName: String): Int = when (fileName.lowercase()) {
        "cover.jpg", "cover.jpeg" -> 0
        "cover.png" -> 1
        "folder.jpg", "folder.jpeg" -> 2
        "folder.png" -> 3
        "front.jpg", "front.jpeg" -> 4
        "front.png" -> 5
        else -> Int.MAX_VALUE
    }

    private const val MAX_CACHED_ART_PX = 640

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    private fun detectFormat(lowerName: String, lowerMime: String): AudioFormatType? = when {
        lowerName.endsWith(".flac") || lowerMime.contains("flac") -> AudioFormatType.FLAC
        lowerName.endsWith(".wav") || lowerMime.contains("wav") || lowerMime.contains("x-wav") -> AudioFormatType.WAV
        lowerName.endsWith(".mp3") || lowerMime.contains("mpeg") || lowerMime.contains("mp3") -> AudioFormatType.MP3
        lowerName.endsWith(".alac") || lowerName.endsWith(".m4a") || lowerMime.contains("alac") -> AudioFormatType.ALAC
        else -> null
    }

    private fun probeQuickFormat(format: AudioFormatType): Pair<Int, Int> = when (format) {
        AudioFormatType.FLAC -> 24 to 96000
        AudioFormatType.WAV -> 16 to 44100
        AudioFormatType.ALAC -> 24 to 48000
        AudioFormatType.MP3 -> 16 to 44100
        else -> 16 to 48000
    }

    /**
     * Clearly-badged DEMO calibration tracks shown only when no device files or external sessions
     * are active, allowing immediate testing of synced LRC lyrics, transport controls, and Lock Screen.
     */
    fun createDemoTracks(): List<TrackItem> = listOf(
        TrackItem(
            id = "demo_1",
            title = "Rain on Shinjuku Glass",
            artist = "Kaito Nakamura",
            album = "Quiet Hours · Sample",
            durationMs = 214_000L,
            format = AudioFormatType.FLAC,
            bitDepth = 24,
            sampleRateHz = 96000,
            source = TrackSource.DEMO,
            fallbackArtRes = R.drawable.img_cover_midnight,
            dateAddedSec = 1760000300L,
            embeddedLrc = """
                [ti:Rain on Shinjuku Glass]
                [ar:Kaito Nakamura]
                [00:00.00]Neon settles softly on the wet concrete
                [00:05.50]Subway echoes fade beneath the amber street
                [00:11.00]Hold the quiet moment while the evening turns
                [00:16.80]Warm analog static where the lantern burns
                [00:22.40]Counting every droplet on the window pane
                [00:28.20]Tape reels spinning slowly through the midnight rain
                [00:34.00]No notifications, only needle groove
                [00:39.80]Every minor chord begins to drift and move
                [00:46.00]City lights are breathing in a gentle hum
                [00:52.00]Waiting for the stillness that is yet to come
                [00:58.50]Hold the quiet moment while the evening turns
                [01:05.00]Warm analog static where the lantern burns
                [01:12.00]Footsteps disappear into the indigo
                [01:18.50]Soft piano voices echo far below
                [01:26.00]Let the room grow darker, let the signal clear
                [01:33.00]Every subtle overtone is crystal here
                [01:40.00]Counting every droplet on the window pane
                [01:47.00]Tape reels spinning slowly through the midnight rain
                [01:55.00]Halfway through the album, closing out the noise
                [02:03.00]Midnight finds its balance in a quiet voice
                [02:11.00]Lanterns blur like watercolor down the lane
                [02:19.00]Holding onto silence in the Tokyo rain
                [02:28.00]Shadows lean together on the marble floor
                [02:36.00]Soft reverberation reaching for the door
                [02:45.00]Neon settles softly on the wet concrete
                [02:54.00]Subway echoes fade beneath the amber street
                [03:04.00]Let the final harmonic ring into the grey
                [03:16.00]Quiet hours linger as the night gives way
            """.trimIndent(),
        ),
        TrackItem(
            id = "demo_2",
            title = "Silver Fjord Drift",
            artist = "Nora Lindholm",
            album = "Solstice Tapes · Sample",
            durationMs = 198_000L,
            format = AudioFormatType.WAV,
            bitDepth = 16,
            sampleRateHz = 44100,
            source = TrackSource.DEMO,
            fallbackArtRes = R.drawable.img_cover_solstice,
            dateAddedSec = 1760000200L,
            embeddedLrc = """
                [ti:Silver Fjord Drift]
                [ar:Nora Lindholm]
                [00:00.00]Low clouds rest upon the mirrored bay
                [00:06.00]First light brushes iron peaks to grey
                [00:12.50]Cold air carries whispers from the shore
                [00:19.00]Opening the quiet morning door
                [00:26.00]Glass water holds the horizon line
                [00:33.00]Slow strings unravel out of time
                [00:40.50]Silver mist ascends without a sound
                [00:48.00]Turning every edge of stone around
                [00:56.00]Breath becomes a cadence in the hall
                [01:04.00]Sunlight barely warms the northern wall
                [01:12.50]Glass water holds the horizon line
                [01:21.00]Slow strings unravel out of time
                [01:30.00]No rush between the notes that stay
                [01:39.00]Drifting past the boundary of day
                [01:48.00]Far horizons silver in the haze
                [01:58.00]Listening to morning as it plays
            """.trimIndent(),
        ),
        TrackItem(
            id = "demo_3",
            title = "Brushed Brass Study",
            artist = "Atelier Trio",
            album = "Microgroove · Sample",
            durationMs = 185_000L,
            format = AudioFormatType.ALAC,
            bitDepth = 24,
            sampleRateHz = 48000,
            source = TrackSource.DEMO,
            fallbackArtRes = R.drawable.img_cover_amber,
            dateAddedSec = 1760000100L,
            embeddedLrc = null, // Intentionally empty to demonstrate clean "No lyrics available" fallback
        ),
    )
}
