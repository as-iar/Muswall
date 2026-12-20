package com.antigravity.musicwallpaper

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed class WallpaperEvent {
    object RestoreDefault : WallpaperEvent()
    data class UpdateMusicWallpaper(val homeBitmap: Bitmap?, val lockBitmap: Bitmap?) : WallpaperEvent()
}

object WallpaperState {
    private val _currentEvent = MutableStateFlow<WallpaperEvent>(WallpaperEvent.RestoreDefault)
    val currentEvent: StateFlow<WallpaperEvent> = _currentEvent

    fun broadcastUpdate(homeBitmap: Bitmap?, lockBitmap: Bitmap?) {
        _currentEvent.value = WallpaperEvent.UpdateMusicWallpaper(homeBitmap, lockBitmap)
    }

    fun broadcastRestore() {
        _currentEvent.value = WallpaperEvent.RestoreDefault
    }
}
