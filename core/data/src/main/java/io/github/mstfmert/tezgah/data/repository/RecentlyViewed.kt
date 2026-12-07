package io.github.mstfmert.tezgah.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.TezgahJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer

/**
 * Listings the user opened, newest first. Kept on this device only (never sent to the server) and
 * wiped when the account on the device changes, so a shared phone doesn't show someone else's browsing.
 */
class RecentlyViewed(private val dataStore: DataStore<Preferences>) {
    private val key = stringPreferencesKey("recent_listings")
    private val serializer = ListSerializer(ListingDto.serializer())

    val items: Flow<List<ListingDto>> = dataStore.data
        .map { prefs -> prefs[key]?.let { decode(it) }.orEmpty() }
        .catch { emit(emptyList()) }

    /** Moves [listing] to the front, keeping a snapshot to show without a network call. */
    suspend fun record(listing: ListingDto) {
        dataStore.edit { prefs ->
            val current = prefs[key]?.let { decode(it) }.orEmpty()
            val updated = (listOf(listing.copy(isFavorite = false)) + current.filterNot { it.id == listing.id }).take(MAX)
            prefs[key] = TezgahJson.encodeToString(serializer, updated)
        }
    }

    suspend fun remove(listingId: String) {
        dataStore.edit { prefs ->
            val current = prefs[key]?.let { decode(it) } ?: return@edit
            prefs[key] = TezgahJson.encodeToString(serializer, current.filterNot { it.id == listingId })
        }
    }

    suspend fun clear() {
        dataStore.edit { it.remove(key) }
    }

    // A snapshot from an older app version that no longer parses is simply dropped.
    private fun decode(json: String): List<ListingDto>? = runCatching { TezgahJson.decodeFromString(serializer, json) }.getOrNull()

    companion object {
        const val MAX = 20
    }
}
