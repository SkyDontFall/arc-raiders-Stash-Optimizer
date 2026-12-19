package com.stashoptimizer.data.keys

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The file names below are excluded from Auto Backup and device transfer in the app's
 * data_extraction_rules.xml and backup_rules.xml. Change them together.
 */
private const val KEYS_STORE = "secure_keys"
private const val KEYSET_NAME = "stash_keyset"
private const val KEYSET_PREFS = "stash_keyset_prefs"
private const val MASTER_KEY_URI = "android-keystore://stash_master_key"

private val Context.secureKeys: DataStore<Preferences> by preferencesDataStore(name = KEYS_STORE)

enum class ArcKey(val label: String, val prefix: String, internal val pref: String) {
    APP("ARC Tracker app key", "arc_k1_", "app_key"),
    PERSONAL("ARC Tracker personal key", "arc_u1_", "personal_key"),
}

data class ArcKeys(val appKey: String, val personalKey: String)

/** What the Settings screen may show: set or missing, and the last 4 characters. Never the key itself. */
data class KeyStatus(val appKeyLast4: String?, val personalKeyLast4: String?) {
    val complete: Boolean get() = appKeyLast4 != null && personalKeyLast4 != null
}

/**
 * Stores the ARC Tracker keys encrypted with Tink AEAD (AES-256-GCM). The Tink keyset is itself encrypted by a
 * master key in the Android Keystore, which never leaves the phone's secure hardware. Keys are never logged.
 */
@Singleton
class SecureKeyStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val store = context.secureKeys

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    val status: Flow<KeyStatus> = store.data.map { p ->
        KeyStatus(
            appKeyLast4 = p[stringPreferencesKey(ArcKey.APP.pref)]?.let { last4(ArcKey.APP, it) },
            personalKeyLast4 = p[stringPreferencesKey(ArcKey.PERSONAL.pref)]?.let { last4(ArcKey.PERSONAL, it) },
        )
    }

    /** Checks a key's format. Returns a plain-English problem, or null when it looks right. */
    fun validate(key: ArcKey, value: String): String? {
        val v = value.trim()
        return when {
            v.isEmpty() -> "Paste the key first."
            v.any { it.isWhitespace() } -> "The key has a space in it. Copy it again without spaces."
            !v.startsWith(key.prefix) -> "This doesn't look like an ${key.label.removePrefix("ARC Tracker ")}: it should start with ${key.prefix}"
            v.length < key.prefix.length + 8 -> "This key looks too short. Copy the whole key."
            else -> null
        }
    }

    suspend fun save(key: ArcKey, value: String) = withContext(Dispatchers.Default) {
        val v = value.trim()
        val cipher = aead.encrypt(v.toByteArray(Charsets.UTF_8), key.pref.toByteArray())
        val stored = "${v.takeLast(4)}:${Base64.encodeToString(cipher, Base64.NO_WRAP)}"
        store.edit { it[stringPreferencesKey(key.pref)] = stored }
    }

    suspend fun clear(key: ArcKey) {
        store.edit { it.remove(stringPreferencesKey(key.pref)) }
    }

    /** Both keys, decrypted, or null if either is missing or can't be read. */
    suspend fun keys(): ArcKeys? {
        val p = store.data.first()
        val app = p[stringPreferencesKey(ArcKey.APP.pref)]?.let { decrypt(ArcKey.APP, it) } ?: return null
        val personal = p[stringPreferencesKey(ArcKey.PERSONAL.pref)]?.let { decrypt(ArcKey.PERSONAL, it) } ?: return null
        return ArcKeys(app, personal)
    }

    private suspend fun decrypt(key: ArcKey, stored: String): String? = withContext(Dispatchers.Default) {
        runCatching {
            val b64 = stored.substringAfter(':')
            String(aead.decrypt(Base64.decode(b64, Base64.NO_WRAP), key.pref.toByteArray()), Charsets.UTF_8)
        }.getOrNull()
    }

    // The last 4 characters are stored in the clear next to the ciphertext so the Settings screen can show them
    // without decrypting. Four characters of a long random key give nothing useful away.
    private fun last4(key: ArcKey, stored: String): String = stored.substringBefore(':', "????").takeLast(4)
}
