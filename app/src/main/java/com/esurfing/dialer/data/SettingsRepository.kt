package com.esurfing.dialer.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "esurfing_settings")

class SettingsRepository(private val context: Context) {
    private val writeMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val keyEncryptedBlob = stringPreferencesKey("settings_encrypted_v1")

    val settingsFlow: Flow<AppSettings> = context.dataStore.data
        .map { prefs ->
            val enc = prefs[keyEncryptedBlob].orEmpty()
            if (enc.isEmpty()) {
                AppSettings()
            } else {
                val plain = CryptoKeystore.decrypt(enc)
                if (plain.isEmpty()) {
                    AppSettings()
                } else {
                    runCatching { json.decodeFromString<AppSettings>(plain) }
                        .getOrDefault(AppSettings())
                }
            }
        }
        .catch { emit(AppSettings()) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    suspend fun getCurrent(): AppSettings = withContext(Dispatchers.IO) {
        settingsFlow.first()
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val updated = transform(getCurrent())
            save(updated)
        }
    }

    suspend fun save(settings: AppSettings) = withContext(Dispatchers.IO) {
        val raw = json.encodeToString(settings)
        val encrypted = CryptoKeystore.encrypt(raw)
        if (encrypted.isNotEmpty()) {
            context.dataStore.edit { prefs ->
                prefs[keyEncryptedBlob] = encrypted
            }
        }
    }

    suspend fun upsertAccount(profile: AccountProfile, setAsActive: Boolean = true) {
        update { current ->
            val exists = current.accounts.any { it.id == profile.id }
            val nextList = if (exists) {
                current.accounts.map { if (it.id == profile.id) profile else it }
            } else {
                current.accounts + profile
            }
            current.copy(
                accounts = nextList,
                activeAccountId = if (setAsActive || current.activeAccountId.isEmpty()) profile.id else current.activeAccountId,
            )
        }
    }

    suspend fun deleteAccount(id: String) {
        update { current ->
            val nextList = current.accounts.filterNot { it.id == id }
            val nextActive = if (current.activeAccountId == id) {
                nextList.firstOrNull()?.id.orEmpty()
            } else {
                current.activeAccountId
            }
            current.copy(accounts = nextList, activeAccountId = nextActive)
        }
    }

    suspend fun selectAccount(id: String) {
        update { it.copy(activeAccountId = id) }
    }
}
