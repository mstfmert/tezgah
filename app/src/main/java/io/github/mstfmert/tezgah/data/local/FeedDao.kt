package io.github.mstfmert.tezgah.data.local

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface FeedDao {
    @Query("SELECT * FROM feed_items WHERE queryKey = :queryKey ORDER BY position")
    fun pagingSource(queryKey: String): PagingSource<Int, FeedItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<FeedItemEntity>)

    @Query("SELECT COALESCE(MAX(position), -1) FROM feed_items WHERE queryKey = :queryKey")
    suspend fun maxPosition(queryKey: String): Int

    @Query("DELETE FROM feed_items WHERE queryKey = :queryKey")
    suspend fun clear(queryKey: String)

    /** Keeps the cache small: only the default feed and the query being refreshed survive. */
    @Query("DELETE FROM feed_items WHERE queryKey NOT IN (:keep)")
    suspend fun clearAllExcept(keep: List<String>)

    @Query("DELETE FROM feed_remote_keys WHERE queryKey NOT IN (:keep)")
    suspend fun clearKeysExcept(keep: List<String>)

    @Query("UPDATE feed_items SET isFavorite = :favorite WHERE listingId = :listingId")
    suspend fun setFavorite(listingId: String, favorite: Boolean)

    @Query("DELETE FROM feed_items WHERE listingId = :listingId")
    suspend fun deleteListing(listingId: String)

    @Query("SELECT * FROM feed_remote_keys WHERE queryKey = :queryKey")
    suspend fun remoteKey(queryKey: String): FeedRemoteKey?

    @Upsert
    suspend fun upsertKey(key: FeedRemoteKey)

    @Query("DELETE FROM feed_items")
    suspend fun clearEverything()

    @Query("DELETE FROM feed_remote_keys")
    suspend fun clearAllKeys()
}
