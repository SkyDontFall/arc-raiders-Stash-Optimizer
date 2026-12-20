package app.stashopt.security

import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.flow.first
import app.stashopt.core.Profiles

enum class KeyKind(val pref: String, val prefix: String?, val label: String) {
    ARC_APP("arc_app", "arc_k1_", "App key"),
    ARC_USER("arc_user", "arc_u1_", "API key (stash)"),
    METAFORGE("metaforge", null, "MetaForge API key"),
}

data class KeyInfo(val set: Boolean, val last4: String)

private val Context.secureStore by preferencesDataStore(name = "secure_keys")

/**
 * Keys are encrypted with Tink AEAD. The Tink keyset lives in its own SharedPreferences file and
 * is wrapped by an Android Keystore master key, so it never leaves the phone's secure hardware.
 * Both files are excluded from backup and device transfer (see res/xml/data_extraction_rules.xml).
 * Nothing in here logs a key.
 */
class KeyVault(private val ctx: Context) {
    /** True when stored keys could not be decrypted and were wiped. */
    @Volatile var wasReset = false
        private set

    private var aeadCache: Aead? = null

    /**
     * The open account. Each account has its own ARC Tracker API key; the app key and the
     * MetaForge key are shared. Main keeps the storage name from before accounts existed.
     */
    @Volatile var active: String = Profiles.MAIN

    private fun prefName(kind: KeyKind, profile: String): String =
        if (kind == KeyKind.ARC_USER && profile != Profiles.MAIN && Profiles.validId(profile)) "${kind.pref}_$profile" else kind.pref

    @Synchronized
    private fun aead(): Aead {
        aeadCache?.let { return it }
        AeadConfig.register()
        val handle = AndroidKeysetManager.Builder()
            .withSharedPref(ctx, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        return handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java).also { aeadCache = it }
    }

    suspend fun get(kind: KeyKind, profile: String = active): String? {
        val name = prefName(kind, profile)
        val enc = ctx.secureStore.data.first()[stringPreferencesKey(name)] ?: return null
        return try {
            val ct = Base64.decode(enc, Base64.NO_WRAP)
            String(aead().decrypt(ct, name.toByteArray()), Charsets.UTF_8)
        } catch (e: Exception) {
            // Keystore key lost (new phone, lock-screen change, OS update) or data damaged.
            wipeAll()
            wasReset = true
            null
        }
    }

    suspend fun info(kind: KeyKind, profile: String = active): KeyInfo {
        val k = get(kind, profile)
        return if (k.isNullOrEmpty()) KeyInfo(false, "") else KeyInfo(true, k.takeLast(4))
    }

    suspend fun set(kind: KeyKind, value: String, profile: String = active) {
        val name = prefName(kind, profile)
        val ct = try {
            aead().encrypt(value.toByteArray(Charsets.UTF_8), name.toByteArray())
        } catch (e: Exception) {
            wipeAll()
            aeadCache = null
            aead().encrypt(value.toByteArray(Charsets.UTF_8), name.toByteArray())
        }
        ctx.secureStore.edit { it[stringPreferencesKey(name)] = Base64.encodeToString(ct, Base64.NO_WRAP) }
    }

    suspend fun clear(kind: KeyKind, profile: String = active) {
        ctx.secureStore.edit { it.remove(stringPreferencesKey(prefName(kind, profile))) }
    }

    fun acknowledgeReset() { wasReset = false }

    private suspend fun wipeAll() {
        ctx.secureStore.edit { p: androidx.datastore.preferences.core.MutablePreferences -> p.clear() }
        ctx.getSharedPreferences(KEYSET_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        synchronized(this) { aeadCache = null }
    }

    companion object {
        private const val KEYSET_NAME = "stashopt_keyset"
        const val KEYSET_PREFS = "stashopt_tink_keyset"
        private const val MASTER_KEY_URI = "android-keystore://stashopt_master_key"

        sealed interface Cleaned {
            /** [kind] is where the key belongs, which may differ from the field it was pasted into. */
            data class Ok(val kind: KeyKind, val value: String, val swapped: Boolean) : Cleaned
            data class Bad(val why: String) : Cleaned
        }

        private val STRIP = charArrayOf('"', '\'', '`', '\u201c', '\u201d', '\u2018', '\u2019', '<', '>')

        /**
         * Tidies a pasted key (spaces, line breaks, quote marks picked up while copying), moves an
         * ARC Tracker key to the right field if it was pasted into the other one, and checks its shape.
         * Messages never repeat the key.
         */
        fun clean(intended: KeyKind, raw: String): Cleaned {
            val v = raw.filterNot { it.isWhitespace() }.trim(*STRIP)
            if (v.isEmpty()) return Cleaned.Bad("Paste the key first.")
            if (v.length > 300 || v.any { it.code < 33 || it.code > 126 }) return Cleaned.Bad("That doesn't look like a key: it has unusual characters. Copy it again from arctracker.io.")
            if (intended == KeyKind.METAFORGE) {
                if (v.startsWith("arc_")) return Cleaned.Bad("That's an ARC Tracker key, not a MetaForge key. Paste it in the ARC Tracker setup instead.")
                return Cleaned.Ok(KeyKind.METAFORGE, v, false)
            }
            val kind = when {
                v.startsWith(KeyKind.ARC_APP.prefix!!) -> KeyKind.ARC_APP
                v.startsWith(KeyKind.ARC_USER.prefix!!) -> KeyKind.ARC_USER
                else -> return Cleaned.Bad(
                    if (intended == KeyKind.ARC_APP) "An app key starts with arc_k1_. It's the key the DEVELOPER APPS page showed after you tapped Register app."
                    else "An API key starts with arc_u1_. It's the key shown after Create API key in Settings, Developer access."
                )
            }
            if (v.length < kind.prefix!!.length + 16) return Cleaned.Bad("That key looks cut short. Copy the whole key and paste it again.")
            return Cleaned.Ok(kind, v, kind != intended)
        }

        /** Basic shape check before saving. Never echoes the key back. */
        fun check(kind: KeyKind, value: String): String? = (clean(kind, value) as? Cleaned.Bad)?.why
    }
}
