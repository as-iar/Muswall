package com.antigravity.musicwallpaper

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val home: Boolean = true,
    val lock: Boolean = true,
    val blur: Float = 25f,
    val restoreOnStop: Boolean = true,
)

class SettingsRepository(private val context: Context) {

    companion object {
        val ENABLED_ON_HOME = booleanPreferencesKey("enabled_on_home")
        val ENABLED_ON_LOCK = booleanPreferencesKey("enabled_on_lock")
        val BLUR_RADIUS = floatPreferencesKey("blur_radius")
        val RESTORE_ON_STOP = booleanPreferencesKey("restore_on_stop")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map {
        AppSettings(
            home = it[ENABLED_ON_HOME] ?: true,
            lock = it[ENABLED_ON_LOCK] ?: true,
            blur = it[BLUR_RADIUS] ?: 25f,
            restoreOnStop = it[RESTORE_ON_STOP] ?: true,
        )
    }.distinctUntilChanged()

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}
