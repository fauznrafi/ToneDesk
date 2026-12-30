package com.example.system

import android.content.Context
import android.content.Intent
import com.example.model.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Discovers installed launchable apps via PackageManager (compliant <queries> manifest entry),
 * highlighting audiophile and music streaming apps for the STREAM tab.
 */
object AppLauncherRepository {

    private val knownAudioPackages = setOf(
        "com.spotify.music",
        "com.apple.android.music",
        "com.aspiro.tidal",
        "com.qobuz.music",
        "com.google.android.apps.youtube.music",
        "com.soundcloud.android",
        "com.bandcamp.android",
        "deezer.android.app",
        "com.amazon.mp3",
        "org.videolan.vlc",
        "com.maxmpz.audioplayer",
        "com.extreamsd.usbaudioplayerpro",
        "com.neutroncode.mp",
        "com.foobar2000.foobar2000",
        "tv.plex.labs.plexamp",
        "com.hiby.music",
        "com.fiio.music",
        "com.symfonium.music.player",
    )

    private val audioKeywords = listOf(
        "music", "audio", "sound", "player", "radio", "podcast",
        "spotify", "tidal", "qobuz", "flac", "dac", "stream", "fm",
    )

    suspend fun loadInstalledApps(context: Context): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = runCatching {
            pm.queryIntentActivities(intent, 0)
        }.getOrDefault(emptyList())

        resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString()
                val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                val lowerPkg = pkg.lowercase()
                val lowerLabel = label.lowercase()
                val isAudio = pkg in knownAudioPackages ||
                    audioKeywords.any { lowerPkg.contains(it) || lowerLabel.contains(it) }
                InstalledAppInfo(
                    packageName = pkg,
                    label = label,
                    icon = icon,
                    isAudioApp = isAudio,
                )
            }
            .distinctBy { it.packageName }
            .sortedWith(compareByDescending<InstalledAppInfo> { it.isAudioApp }.thenBy { it.label.lowercase() })
    }

    fun launchApp(context: Context, packageName: String) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launchIntent) }
    }
}
