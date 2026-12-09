package com.esurfing.dialer.data

import android.content.Context
import com.esurfing.dialer.core.engine.HeartbeatRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PersistedSession(
    val active: Boolean = false,
    val clientId: String = "",
    val algoId: String = "",
    val isDynamic: Boolean = false,
    val mac: String = "",
    val hostName: String = "",
    val userAgent: String = "",
    val ticket: String = "",
    val userIp: String = "",
    val acIp: String = "",
    val schoolId: String = "",
    val domain: String = "",
    val area: String = "",
    val keepUrl: String = "",
    val termUrl: String = "",
    val keepRetrySec: Int = 0,
    val lastKeepAtMs: Long = 0L,
    val connectedSinceMs: Long = 0L,
    val keepSuccessCount: Int = 0,
    val wifiSsid: String = "",
    val savedAtMs: Long = 0L,
    val heartbeatHistory: List<HeartbeatRecord> = emptyList(),
)

/**
 * Persists the active CCTP keep-alive session and heartbeat history in Keystore-encrypted
 * SharedPreferences so swiping the app away from recents seamlessly resumes KEEP heartbeats
 * instead of losing session state and misreporting "already online".
 */
class SessionPersistence(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun load(): PersistedSession? {
        val enc = prefs.getString(KEY_BLOB, null).orEmpty()
        if (enc.isEmpty()) return null
        val plain = CryptoKeystore.decrypt(enc)
        if (plain.isEmpty()) return null
        return runCatching { json.decodeFromString<PersistedSession>(plain) }.getOrNull()
    }

    @Synchronized
    fun save(session: PersistedSession) {
        runCatching {
            val raw = json.encodeToString(session)
            val enc = CryptoKeystore.encrypt(raw)
            if (enc.isNotEmpty()) {
                prefs.edit().putString(KEY_BLOB, enc).apply()
            }
        }
    }

    @Synchronized
    fun clearActiveSession(keepHistory: Boolean = true) {
        val existing = load()
        if (!keepHistory || existing == null) {
            prefs.edit().remove(KEY_BLOB).apply()
        } else {
            save(
                PersistedSession(
                    active = false,
                    heartbeatHistory = existing.heartbeatHistory,
                ),
            )
        }
    }

    @Synchronized
    fun clearHistory() {
        val existing = load() ?: return
        save(existing.copy(heartbeatHistory = emptyList()))
    }

    companion object {
        private const val PREFS_NAME = "esurfing_session_cache"
        private const val KEY_BLOB = "session_v1"
        const val MAX_HISTORY = 100
        const val MAX_SESSION_AGE_MS = 30 * 60 * 1000L
    }
}
