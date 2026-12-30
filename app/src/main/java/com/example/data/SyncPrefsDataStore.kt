package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.syncPrefsDataStore by preferencesDataStore(name = "blueheart_sync_prefs")

class SyncPrefsDataStore(context: Context) {
    private val appContext = context.applicationContext

    private fun folderUriKey(uid: String) = stringPreferencesKey("sync_folder_uri_$uid")
    private fun syncedKeysKey(uid: String) = stringSetPreferencesKey("synced_doc_keys_$uid")
    private fun darkModeKey() = stringPreferencesKey("theme_mode")

    fun observeFolderUri(uid: String): Flow<String> =
        appContext.syncPrefsDataStore.data.map { prefs ->
            prefs[folderUriKey(uid)].orEmpty()
        }

    suspend fun saveFolderUri(uid: String, uri: String) {
        appContext.syncPrefsDataStore.edit { prefs ->
            prefs[folderUriKey(uid)] = uri
        }
    }

    suspend fun clearFolderUri(uid: String) {
        appContext.syncPrefsDataStore.edit { prefs ->
            prefs.remove(folderUriKey(uid))
        }
    }

    suspend fun getSyncedKeys(uid: String): Set<String> =
        appContext.syncPrefsDataStore.data.first()[syncedKeysKey(uid)] ?: emptySet()

    suspend fun addSyncedKey(uid: String, key: String) {
        appContext.syncPrefsDataStore.edit { prefs ->
            val current = prefs[syncedKeysKey(uid)] ?: emptySet()
            prefs[syncedKeysKey(uid)] = (current + key).toList().takeLast(250).toSet()
        }
    }

    fun observeThemeMode(): Flow<String> =
        appContext.syncPrefsDataStore.data.map { prefs ->
            prefs[darkModeKey()] ?: "system"
        }

    suspend fun setThemeMode(mode: String) {
        appContext.syncPrefsDataStore.edit { prefs ->
            prefs[darkModeKey()] = mode
        }
    }
}
