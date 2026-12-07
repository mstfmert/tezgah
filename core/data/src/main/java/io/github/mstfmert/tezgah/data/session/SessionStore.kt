package io.github.mstfmert.tezgah.data.session

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.TezgahJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

@Serializable
data class Session(
    val userId: String,
    val displayName: String,
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
) {
    fun withTokens(tokens: AuthTokens) = copy(accessToken = tokens.accessToken, refreshToken = tokens.refreshToken, accessExpiresAt = tokens.accessExpiresAt)
}

interface SessionStore {
    val session: Flow<Session?>
    suspend fun current(): Session?
    suspend fun save(session: Session)
    suspend fun clear()
}

/** Encrypts small secrets before they are written to disk. */
interface SecretCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
}

/**
 * Tink AES-256-GCM whose key is itself encrypted by a key in the Android Keystore. Tokens on disk
 * are useless without this device's hardware-backed key, and app data is excluded from backups.
 */
class TinkSecretCipher(context: Context) : SecretCipher {
    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, "tezgah_keyset", "tezgah_secure_prefs")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://tezgah_master_key")
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override fun encrypt(plaintext: ByteArray): ByteArray = aead.encrypt(plaintext, AAD)
    override fun decrypt(ciphertext: ByteArray): ByteArray = aead.decrypt(ciphertext, AAD)

    private companion object {
        val AAD = "tezgah-session".toByteArray()
    }
}

class DataStoreSessionStore(private val dataStore: DataStore<Preferences>, private val cipher: SecretCipher) : SessionStore {
    private val key = stringPreferencesKey("session_v2")

    override val session: Flow<Session?> = dataStore.data.map { prefs ->
        prefs[key]?.let { stored ->
            // A session that can't be decrypted (keystore reset, restored device) means signing in again.
            runCatching {
                val json = String(cipher.decrypt(Base64.decode(stored, Base64.NO_WRAP)))
                TezgahJson.decodeFromString(Session.serializer(), json)
            }.getOrNull()
        }
    }.distinctUntilChanged()

    override suspend fun current(): Session? = session.first()

    override suspend fun save(session: Session) {
        val sealed = cipher.encrypt(TezgahJson.encodeToString(Session.serializer(), session).toByteArray())
        dataStore.edit { it[key] = Base64.encodeToString(sealed, Base64.NO_WRAP) }
    }

    override suspend fun clear() {
        dataStore.edit { it.clear() }
    }
}

/** In-memory store for tests and previews. */
class InMemorySessionStore(initial: Session? = null) : SessionStore {
    private val state = MutableStateFlow(initial)
    override val session: Flow<Session?> = state
    override suspend fun current() = state.value
    override suspend fun save(session: Session) {
        state.value = session
    }
    override suspend fun clear() {
        state.value = null
    }
}
