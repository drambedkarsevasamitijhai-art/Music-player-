package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "madhuram_prefs")

data class AudioAndVaultPrefs(
    val privatePin: String = "12345",
    val hidePrivateNotifTitle: Boolean = true,
    val autoLockVault: Boolean = false,
    val dualBtEnabled: Boolean = false,
    val deviceAVolume: Float = 0.95f,
    val deviceBVolume: Float = 0.95f,
    val syncOffsetMs: Int = 0,
    val splitStereoMode: Boolean = false,
    val crossfadeSec: Int = 3,
    val offlineModeEnabled: Boolean = false,
    val autoCacheOnPlay: Boolean = true,
    val catalogSeedVersion: Int = 0,
    val deletedSongIds: Set<String> = emptySet(),
    val appOpenPassword: String = "JAAT"
)

class PrefsRepository(private val context: Context) {

    private object Keys {
        val PRIVATE_PIN = stringPreferencesKey("private_pin")
        val HIDE_PRIVATE_NOTIF = booleanPreferencesKey("hide_private_notif")
        val AUTO_LOCK_VAULT = booleanPreferencesKey("auto_lock_vault")
        val DUAL_BT_ENABLED = booleanPreferencesKey("dual_bt_enabled")
        val DEVICE_A_VOLUME = floatPreferencesKey("device_a_volume")
        val DEVICE_B_VOLUME = floatPreferencesKey("device_b_volume")
        val SYNC_OFFSET_MS = intPreferencesKey("sync_offset_ms")
        val SPLIT_STEREO_MODE = booleanPreferencesKey("split_stereo_mode")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_sec")
        val OFFLINE_MODE_ENABLED = booleanPreferencesKey("offline_mode_enabled")
        val AUTO_CACHE_ON_PLAY = booleanPreferencesKey("auto_cache_on_play")
        val CATALOG_SEED_VERSION = intPreferencesKey("catalog_seed_version")
        val DELETED_SONG_IDS = stringSetPreferencesKey("deleted_song_ids")
        val APP_OPEN_PASSWORD = stringPreferencesKey("app_open_password")
    }

    val prefsFlow: Flow<AudioAndVaultPrefs> = context.dataStore.data.map { prefs ->
        AudioAndVaultPrefs(
            privatePin = prefs[Keys.PRIVATE_PIN] ?: "12345",
            hidePrivateNotifTitle = prefs[Keys.HIDE_PRIVATE_NOTIF] ?: true,
            autoLockVault = prefs[Keys.AUTO_LOCK_VAULT] ?: false,
            dualBtEnabled = prefs[Keys.DUAL_BT_ENABLED] ?: false,
            deviceAVolume = prefs[Keys.DEVICE_A_VOLUME] ?: 0.95f,
            deviceBVolume = prefs[Keys.DEVICE_B_VOLUME] ?: 0.95f,
            syncOffsetMs = prefs[Keys.SYNC_OFFSET_MS] ?: 0,
            splitStereoMode = prefs[Keys.SPLIT_STEREO_MODE] ?: false,
            crossfadeSec = (prefs[Keys.CROSSFADE_SEC] ?: 3).coerceIn(0, 8),
            offlineModeEnabled = prefs[Keys.OFFLINE_MODE_ENABLED] ?: false,
            autoCacheOnPlay = prefs[Keys.AUTO_CACHE_ON_PLAY] ?: true,
            catalogSeedVersion = prefs[Keys.CATALOG_SEED_VERSION] ?: 0,
            deletedSongIds = prefs[Keys.DELETED_SONG_IDS] ?: emptySet(),
            appOpenPassword = prefs[Keys.APP_OPEN_PASSWORD] ?: "JAAT"
        )
    }

    suspend fun updatePin(newPin: String) {
        context.dataStore.edit { it[Keys.PRIVATE_PIN] = newPin }
    }

    suspend fun setHidePrivateNotif(hide: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_PRIVATE_NOTIF] = hide }
    }

    suspend fun setAutoLockVault(autoLock: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_LOCK_VAULT] = autoLock }
    }

    suspend fun setDualBtEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DUAL_BT_ENABLED] = enabled }
    }

    suspend fun setDeviceAVolume(vol: Float) {
        context.dataStore.edit { it[Keys.DEVICE_A_VOLUME] = vol.coerceIn(0f, 1f) }
    }

    suspend fun setDeviceBVolume(vol: Float) {
        context.dataStore.edit { it[Keys.DEVICE_B_VOLUME] = vol.coerceIn(0f, 1f) }
    }

    suspend fun setSyncOffsetMs(offsetMs: Int) {
        context.dataStore.edit { it[Keys.SYNC_OFFSET_MS] = offsetMs.coerceIn(-100, 100) }
    }

    suspend fun setSplitStereoMode(split: Boolean) {
        context.dataStore.edit { it[Keys.SPLIT_STEREO_MODE] = split }
    }

    suspend fun setCrossfadeSec(seconds: Int) {
        context.dataStore.edit { it[Keys.CROSSFADE_SEC] = seconds.coerceIn(0, 8) }
    }

    suspend fun setOfflineModeEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OFFLINE_MODE_ENABLED] = enabled }
    }

    suspend fun setAutoCacheOnPlay(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CACHE_ON_PLAY] = enabled }
    }

    suspend fun setCatalogSeedVersion(version: Int) {
        context.dataStore.edit { it[Keys.CATALOG_SEED_VERSION] = version }
    }

    suspend fun addDeletedSongId(songId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.DELETED_SONG_IDS] ?: emptySet()
            prefs[Keys.DELETED_SONG_IDS] = current + songId
        }
    }

    suspend fun clearDeletedSongIds() {
        context.dataStore.edit { it[Keys.DELETED_SONG_IDS] = emptySet() }
    }

    suspend fun updateAppOpenPassword(newPassword: String) {
        val clean = newPassword.trim()
        if (clean.isNotEmpty()) {
            context.dataStore.edit { it[Keys.APP_OPEN_PASSWORD] = clean }
        }
    }
}
