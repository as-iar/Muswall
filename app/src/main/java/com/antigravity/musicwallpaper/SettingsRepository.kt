package com.antigravity.musicwallpaper

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    companion object {
        val ENABLED_ON_HOME = booleanPreferencesKey("enabled_on_home")
        val ENABLED_ON_LOCK = booleanPreferencesKey("enabled_on_lock")
        val BLUR_RADIUS = floatPreferencesKey("blur_radius")
        val RESTORE_ON_STOP = booleanPreferencesKey("restore_on_stop")
        val FULL_SCREEN = booleanPreferencesKey("full_screen")
    }

    val enabledOnHomeFlow: Flow<Boolean> = context.dataStore.data.map { it[ENABLED_ON_HOME] ?: true }
    val enabledOnLockFlow: Flow<Boolean> = context.dataStore.data.map { it[ENABLED_ON_LOCK] ?: true }
    val blurRadiusFlow: Flow<Float> = context.dataStore.data.map { it[BLUR_RADIUS] ?: 25f }
    val restoreOnStopFlow: Flow<Boolean> = context.dataStore.data.map { it[RESTORE_ON_STOP] ?: true }
    val fullScreenFlow: Flow<Boolean> = context.dataStore.data.map { it[FULL_SCREEN] ?: true }

    suspend fun updateEnabledOnHome(enabled: Boolean) {
        context.dataStore.edit { it[ENABLED_ON_HOME] = enabled }
    }

    suspend fun updateEnabledOnLock(enabled: Boolean) {
        context.dataStore.edit { it[ENABLED_ON_LOCK] = enabled }
    }

    suspend fun updateBlurRadius(radius: Float) {
        context.dataStore.edit { it[BLUR_RADIUS] = radius }
    }

    suspend fun updateRestoreOnStop(restore: Boolean) {
        context.dataStore.edit { it[RESTORE_ON_STOP] = restore }
    }
    
    suspend fun updateFullScreen(full: Boolean) {
        context.dataStore.edit { it[FULL_SCREEN] = full }
    }
}
