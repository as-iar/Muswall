package com.antigravity.musicwallpaper

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow

/** Rendered album art. A null bitmap means that screen is switched off in settings. */
class MusicArt(val home: Bitmap?, val lock: Bitmap?, val title: String? = null, val artist: String? = null)

/** Shared between the notification listener, the wallpaper engines and the UI (all one process). */
object WallpaperState {
    /** Null when the idle background should be showing. */
    val music = MutableStateFlow<MusicArt?>(null)

    /** Bumped whenever the idle background file is replaced. */
    val idleVersion = MutableStateFlow(0)
}
