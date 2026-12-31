package com.example.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.TrackItem
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Coordinates between ToneDeskViewModel (which owns LocalAudioEngine) and TonePlaybackService
 * so native MediaSession + MediaStyle notification stay synchronized with real playback state.
 */
object PlaybackServiceBridge {
    @Volatile var onPlay: (() -> Unit)? = null
    @Volatile var onPause: (() -> Unit)? = null
    @Volatile var onTogglePlayPause: (() -> Unit)? = null
    @Volatile var onNext: (() -> Unit)? = null
    @Volatile var onPrevious: (() -> Unit)? = null
    @Volatile var onSeekTo: ((Long) -> Unit)? = null

    data class Snapshot(
        val trackId: String = "",
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val durationMs: Long = 0L,
        val positionMs: Long = 0L,
        val isPlaying: Boolean = false,
        val artwork: Bitmap? = null,
    )

    @Volatile
    var snapshot: Snapshot = Snapshot()
        private set

    @Volatile
    internal var activeService: TonePlaybackService? = null

    fun update(
        context: Context,
        track: TrackItem?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        artwork: Bitmap?,
        startServiceIfStopped: Boolean = false,
    ) {
        if (track == null || track.title.isBlank()) {
            snapshot = Snapshot()
            activeService?.clearAndStop()
            return
        }

        val safeDuration = durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(0L)
        val safePosition = positionMs.coerceIn(0L, safeDuration.coerceAtLeast(positionMs.coerceAtLeast(0L)))
        snapshot = Snapshot(
            trackId = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = safeDuration,
            positionMs = safePosition,
            isPlaying = isPlaying,
            artwork = artwork?.takeUnless { it.isRecycled },
        )

        val service = activeService
        if (service != null) {
            service.syncFromSnapshot(snapshot)
        } else if (isPlaying || startServiceIfStopped) {
            val intent = Intent(context, TonePlaybackService::class.java).apply {
                action = TonePlaybackService.ACTION_SYNC
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }

    fun loadScaledArtwork(context: Context, track: TrackItem): Bitmap? {
        val existing = track.artworkBitmap?.takeUnless { it.isRecycled }
        if (existing != null) return scaleDownIfNeeded(existing)

        track.albumArtUri?.let { uri ->
            decodeBitmapFromUri(context, uri)?.let { return scaleDownIfNeeded(it) }
        }

        val resId = track.fallbackArtRes ?: R.drawable.img_cover_midnight
        return runCatching {
            val opts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeResource(context.resources, resId, opts)
            opts.inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, MAX_ART_PX)
            opts.inJustDecodeBounds = false
            BitmapFactory.decodeResource(context.resources, resId, opts)
        }.getOrNull()
    }

    private fun decodeBitmapFromUri(context: Context, uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_ART_PX)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }.getOrNull()

    private fun scaleDownIfNeeded(bitmap: Bitmap): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= MAX_ART_PX) return bitmap
        val ratio = MAX_ART_PX.toFloat() / largest.toFloat()
        val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return runCatching { Bitmap.createScaledBitmap(bitmap, w, h, true) }.getOrDefault(bitmap)
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxPx: Int): Int {
        var sample = 1
        val largest = max(width, height)
        if (largest > maxPx && maxPx > 0) {
            while (largest / sample > maxPx) {
                sample *= 2
            }
        }
        return sample
    }

    private const val MAX_ART_PX = 512
}

/**
 * Foreground mediaPlayback service exposing a real platform MediaSession and persistent
 * Notification.MediaStyle card with Previous, Play/Pause, Next, and seekbar integration
 * across Android notification shade, Quick Settings, and system lock screen.
 */
class TonePlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private var notificationManager: NotificationManager? = null
    private var isInForeground: Boolean = false
    private var lastMetadataKey: String = ""

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureNotificationChannel()
        setupMediaSession()
        PlaybackServiceBridge.activeService = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PREV -> PlaybackServiceBridge.onPrevious?.invoke()
            ACTION_PLAY_PAUSE -> PlaybackServiceBridge.onTogglePlayPause?.invoke()
            ACTION_NEXT -> PlaybackServiceBridge.onNext?.invoke()
            ACTION_STOP -> {
                PlaybackServiceBridge.onPause?.invoke()
                clearAndStop()
                return START_NOT_STICKY
            }
        }
        syncFromSnapshot(PlaybackServiceBridge.snapshot)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (PlaybackServiceBridge.activeService === this) {
            PlaybackServiceBridge.activeService = null
        }
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    internal fun clearAndStop() {
        isInForeground = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        runCatching { notificationManager?.cancel(NOTIFICATION_ID) }
        stopSelf()
    }

    internal fun syncFromSnapshot(snapshot: PlaybackServiceBridge.Snapshot) {
        if (snapshot.title.isBlank()) {
            val emptyNotif = buildNotification(
                PlaybackServiceBridge.Snapshot(
                    title = getString(R.string.app_name),
                    artist = "",
                    isPlaying = false,
                ),
            )
            promoteToForeground(emptyNotif)
            clearAndStop()
            return
        }

        val session = mediaSession ?: run {
            setupMediaSession()
            mediaSession
        }

        session?.let { ms ->
            ms.isActive = true

            val metadataKey = "${snapshot.trackId}|${snapshot.title}|${snapshot.artist}|${snapshot.durationMs}|${snapshot.artwork != null}"
            if (metadataKey != lastMetadataKey) {
                lastMetadataKey = metadataKey
                val metaBuilder = MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, snapshot.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, snapshot.artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, snapshot.album)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, snapshot.durationMs)
                snapshot.artwork?.takeUnless { it.isRecycled }?.let { bmp ->
                    metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
                    metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, bmp)
                }
                ms.setMetadata(metaBuilder.build())
            }

            val pbState = PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_SEEK_TO or
                        PlaybackState.ACTION_STOP,
                )
                .setState(
                    if (snapshot.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    snapshot.positionMs,
                    if (snapshot.isPlaying) 1.0f else 0.0f,
                )
                .build()
            ms.setPlaybackState(pbState)
        }

        val notification = buildNotification(snapshot)
        if (snapshot.isPlaying) {
            promoteToForeground(notification)
        } else {
            // Ensure startForeground was called if launched via startForegroundService, then detach
            // so the MediaStyle card stays visible in Quick Settings/shade while allowing dismissal.
            if (!isInForeground) {
                promoteToForeground(notification)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
            } else {
                @Suppress("DEPRECATION")
                runCatching { stopForeground(false) }
            }
            isInForeground = false
            runCatching { notificationManager?.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun promoteToForeground(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isInForeground = true
        }.onFailure {
            runCatching { notificationManager?.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun setupMediaSession() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            REQ_CONTENT,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession(this, "ToneDeskMediaSession").apply {
            setSessionActivity(sessionActivity)
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        PlaybackServiceBridge.onPlay?.invoke()
                    }

                    override fun onPause() {
                        PlaybackServiceBridge.onPause?.invoke()
                    }

                    override fun onSkipToNext() {
                        PlaybackServiceBridge.onNext?.invoke()
                    }

                    override fun onSkipToPrevious() {
                        PlaybackServiceBridge.onPrevious?.invoke()
                    }

                    override fun onSeekTo(pos: Long) {
                        PlaybackServiceBridge.onSeekTo?.invoke(pos)
                    }

                    override fun onStop() {
                        PlaybackServiceBridge.onPause?.invoke()
                        clearAndStop()
                    }
                },
            )
            isActive = true
        }
    }

    private fun buildNotification(snapshot: PlaybackServiceBridge.Snapshot): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_CONTENT,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous,
            getString(R.string.cd_previous),
            serviceActionIntent(ACTION_PREV, REQ_PREV),
        ).build()

        val playPauseAction = Notification.Action.Builder(
            if (snapshot.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            getString(if (snapshot.isPlaying) R.string.cd_pause else R.string.cd_play),
            serviceActionIntent(ACTION_PLAY_PAUSE, REQ_PLAY_PAUSE),
        ).build()

        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            getString(R.string.cd_next),
            serviceActionIntent(ACTION_NEXT, REQ_NEXT),
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(
                if (snapshot.isPlaying) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
            )
            .setContentTitle(snapshot.title)
            .setContentText(snapshot.artist)
            .setSubText(snapshot.album.takeIf { it.isNotBlank() })
            .setContentIntent(contentPendingIntent)
            .setDeleteIntent(serviceActionIntent(ACTION_STOP, REQ_STOP))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(snapshot.isPlaying)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(mediaStyle)

        snapshot.artwork?.takeUnless { it.isRecycled }?.let { bmp ->
            builder.setLargeIcon(bmp)
        }

        return builder.build()
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TonePlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_playback),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_playback_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "tonedesk_playback"
        const val NOTIFICATION_ID = 4102

        const val ACTION_SYNC = "com.example.action.SYNC_PLAYBACK"
        const val ACTION_PREV = "com.example.action.PREVIOUS"
        const val ACTION_PLAY_PAUSE = "com.example.action.PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.action.NEXT"
        const val ACTION_STOP = "com.example.action.STOP_PLAYBACK"

        private const val REQ_CONTENT = 100
        private const val REQ_PREV = 101
        private const val REQ_PLAY_PAUSE = 102
        private const val REQ_NEXT = 103
        private const val REQ_STOP = 104
    }
}
