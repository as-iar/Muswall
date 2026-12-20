package com.antigravity.musicwallpaper.service

import android.app.Notification
import android.content.ComponentName
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.antigravity.musicwallpaper.AppSettings
import com.antigravity.musicwallpaper.MusicArt
import com.antigravity.musicwallpaper.SettingsRepository
import com.antigravity.musicwallpaper.WallpaperState
import com.antigravity.musicwallpaper.util.ImageProcessor
import com.antigravity.musicwallpaper.util.screenSize
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

private const val TAG = "MusicWallpaper"
private const val RESTORE_DELAY_MS = 10_000L

class MusicNotificationListener : NotificationListenerService() {

    private class Request(val art: Bitmap, val title: String?, val artist: String?, val settings: AppSettings)

    private val scope = MainScope()
    private val sessionManager by lazy { getSystemService(MediaSessionManager::class.java) }
    private val component by lazy { ComponentName(this, MusicNotificationListener::class.java) }

    private var connected = false
    private var settings: AppSettings? = null
    private var activeController: MediaController? = null
    private var restoreJob: Job? = null

    /** What should be on screen; null means the idle background. */
    private val request = MutableStateFlow<Request?>(null)

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { sync() }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = sync()
        override fun onPlaybackStateChanged(state: PlaybackState?) = sync()
        override fun onSessionDestroyed() = sync()
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            SettingsRepository(applicationContext).settings.collect {
                settings = it
                sync()
            }
        }
        // collect on a StateFlow renders one image at a time and skips stale requests, so quick
        // track changes can't pile up renders and run out of memory.
        scope.launch {
            request.collect {
                try {
                    WallpaperState.music.value = it?.let { r -> render(r) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Skipped unusable album art", e)
                } catch (e: OutOfMemoryError) { // one missed picture beats killing the wallpaper
                    Log.e(TAG, "Not enough memory for album art", e)
                }
            }
        }
    }

    override fun onListenerConnected() {
        connected = true
        try {
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, component)
        } catch (e: SecurityException) {
            Log.e(TAG, "No access to media sessions", e)
        }
        sync()
    }

    override fun onListenerDisconnected() {
        connected = false
        sessionManager.removeOnActiveSessionsChangedListener(sessionsListener)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = syncIfMedia(sbn)
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = syncIfMedia(sbn)

    private fun syncIfMedia(sbn: StatusBarNotification?) {
        if (sbn?.notification?.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) sync()
    }

    /** Brings [request] in line with the current player and settings. Safe to call at any time. */
    private fun sync() {
        val settings = settings ?: return
        if (!connected) return
        pickController()

        val playing = activeController.isPlaying()
        val showing = request.value
        if (playing || showing != null) {
            val metadata = activeController?.metadata
            val art = metadata?.art() ?: showing?.art
            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: showing?.title
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: showing?.artist
            if (art != null && (showing == null || showing.settings != settings || showing.title != title ||
                    showing.artist != artist || !showing.art.sameAs(art))
            ) {
                request.value = Request(art, title, artist, settings)
            }
        }

        if (playing) {
            restoreJob?.cancel()
        } else if (request.value != null && settings.restoreOnStop && restoreJob?.isActive != true) {
            restoreJob = scope.launch {
                delay(RESTORE_DELAY_MS)
                if (this@MusicNotificationListener.settings?.restoreOnStop == true) request.value = null
            }
        }
    }

    private fun pickController() {
        val controllers = try {
            sessionManager.getActiveSessions(component)
        } catch (e: SecurityException) {
            Log.e(TAG, "No access to media sessions", e)
            return
        }
        // getActiveSessions returns new controller objects every time, so compare session tokens.
        val current = controllers.firstOrNull { it.sessionToken == activeController?.sessionToken }
        val best = current?.takeIf { it.isPlaying() }
            ?: controllers.firstOrNull { it.isPlaying() }
            ?: current
            ?: controllers.firstOrNull()
        if (best?.sessionToken == activeController?.sessionToken) return

        activeController?.unregisterCallback(controllerCallback)
        activeController = best
        best?.registerCallback(controllerCallback)
    }

    private fun MediaController?.isPlaying() = when (this?.playbackState?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> true
        else -> false
    }

    private fun MediaMetadata.art(): Bitmap? =
        (getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON))
            // Hardware bitmaps can't be read by the blur
            ?.let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }

    private suspend fun render(request: Request): MusicArt = withContext(Dispatchers.Default) {
        val (width, height) = screenSize(this@MusicNotificationListener)
        val s = request.settings
        val start = System.nanoTime()
        val lock = if (s.home || s.lock) ImageProcessor.lockScreen(request.art, width, height, s.blur) else null
        MusicArt(
            home = if (s.home) lock?.let(ImageProcessor::homeScreen) else null,
            lock = lock.takeIf { s.lock },
            title = request.title,
            artist = request.artist,
        ).also { Log.i(TAG, "Rendered album art in ${(System.nanoTime() - start) / 1_000_000} ms") }
    }

    override fun onDestroy() {
        super.onDestroy()
        activeController?.unregisterCallback(controllerCallback)
        sessionManager.removeOnActiveSessionsChangedListener(sessionsListener)
        scope.cancel()
    }
}
