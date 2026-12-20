package com.antigravity.musicwallpaper.service

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.antigravity.musicwallpaper.SettingsRepository
import com.antigravity.musicwallpaper.WallpaperState
import com.antigravity.musicwallpaper.util.ImageProcessor
import com.antigravity.musicwallpaper.util.WallpaperController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class MusicNotificationListener : NotificationListenerService() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var wallpaperController: WallpaperController
    private lateinit var mediaSessionManager: MediaSessionManager
    
    private var activeController: MediaController? = null
    private var restoreJob: Job? = null
    
    private var screenWidth = 1080
    private var screenHeight = 1920

    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            super.onMetadataChanged(metadata)
            metadata?.let { updateWallpaper(it) }
            syncRestoreTimer()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            super.onPlaybackStateChanged(state)
            syncRestoreTimer()
        }
    }

    private fun syncRestoreTimer() {
        val state = activeController?.playbackState?.state
        if (state == PlaybackState.STATE_PLAYING) {
            restoreJob?.cancel()
        } else if (state == PlaybackState.STATE_PAUSED || state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_NONE) {
            checkRestoreWallpaper()
        }
    }

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        wallpaperController = WallpaperController(applicationContext)
        mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d("MusicWallpaper", "Listener Connected")
        findActiveMediaSession()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn?.notification?.extras?.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION) == true) {
            findActiveMediaSession()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn?.notification?.extras?.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION) == true) {
            checkRestoreWallpaper()
        }
    }

    private fun findActiveMediaSession() {
        try {
            val componentName = ComponentName(this, MusicNotificationListener::class.java)
            val controllers = mediaSessionManager.getActiveSessions(componentName)
            
            // Find a playing controller
            val playingController = controllers.firstOrNull { 
                it.playbackState?.state == PlaybackState.STATE_PLAYING 
            } ?: controllers.firstOrNull()

            if (playingController != activeController) {
                activeController?.unregisterCallback(mediaControllerCallback)
                activeController = playingController
                activeController?.registerCallback(mediaControllerCallback)
                
                activeController?.metadata?.let { updateWallpaper(it) }
                syncRestoreTimer()
            }
        } catch (e: SecurityException) {
            Log.e("MusicWallpaper", "Missing permission for media sessions", e)
        }
    }

    private fun updateWallpaper(metadata: MediaMetadata) {
        val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) 
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: return
            
        Log.d("MusicWallpaper", "Found album art. Updating wallpaper...")
        
        serviceScope.launch {
            val isHomeEnabled = settingsRepository.enabledOnHomeFlow.first()
            val isLockEnabled = settingsRepository.enabledOnLockFlow.first()
            
            if (!isHomeEnabled && !isLockEnabled) return@launch

            val blurRadius = settingsRepository.blurRadiusFlow.first()

            // Cache current logic before overriding
            wallpaperController.cacheCurrentWallpaper()

            var lockBitmap: Bitmap? = null
            var homeBitmap: Bitmap? = null

            if (isLockEnabled) {
                lockBitmap = withContext(Dispatchers.Default) {
                    ImageProcessor.prepareLockScreenWallpaper(bitmap, screenWidth, screenHeight, blurRadius)
                }
            }
            
            if (isHomeEnabled) {
                homeBitmap = withContext(Dispatchers.Default) {
                    ImageProcessor.prepareHomeScreenWallpaper(bitmap, screenWidth, screenHeight, blurRadius)
                }
            }
            
            WallpaperState.broadcastUpdate(homeBitmap, lockBitmap)
        }
    }
    
    private fun checkRestoreWallpaper() {
        restoreJob?.cancel()
        restoreJob = serviceScope.launch {
            delay(10000)
            val shouldRestore = settingsRepository.restoreOnStopFlow.first()
            if (shouldRestore) {
                WallpaperState.broadcastRestore()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        activeController?.unregisterCallback(mediaControllerCallback)
        serviceJob.cancel()
    }
}
