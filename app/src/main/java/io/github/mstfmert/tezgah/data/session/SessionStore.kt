package io.github.mstfmert.tezgah.data.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Session(val token: String, val userId: Long, val displayName: String)

interface SessionStore {
    val session: Flow<Session?>
    suspend fun current(): Session?
    suspend fun save(session: Session)
    suspend fun clear()
}

class DataStoreSessionStore(private val dataStore: DataStore<Preferences>) : SessionStore {
    private val token = stringPreferencesKey("token")
    private val userId = longPreferencesKey("user_id")
    private val name = stringPreferencesKey("display_name")

    override val session: Flow<Session?> = dataStore.data.map { prefs ->
        val t = prefs[token] ?: return@map null
        Session(t, prefs[userId] ?: return@map null, prefs[name].orEmpty())
    }

    override suspend fun current(): Session? = session.first()

    override suspend fun save(session: Session) {
        dataStore.edit {
            it[token] = session.token
            it[userId] = session.userId
            it[name] = session.displayName
        }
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
    override suspend fun save(session: Session) { state.value = session }
    override suspend fun clear() { state.value = null }
}
