package io.github.mstfmert.tezgah.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.TezgahJson

/**
 * One listing as it appeared in one feed query. The same listing can sit in several cached
 * queries, so the key is (queryKey, listingId) and [position] keeps the server's order.
 *
 * The listing itself is stored as JSON: the feed only ever reads it whole, and new fields on the
 * wire need no Room migration. Only what queries touch gets a column of its own.
 */
@Entity(
    tableName = "feed_items",
    primaryKeys = ["queryKey", "listingId"],
    indices = [Index("listingId"), Index("queryKey", "position")],
)
data class FeedItemEntity(
    val queryKey: String,
    val listingId: String,
    val position: Int,
    val isFavorite: Boolean,
    val json: String,
)

/** Where to continue a cached query and when it was last refreshed. */
@Entity(tableName = "feed_remote_keys")
data class FeedRemoteKey(
    @PrimaryKey val queryKey: String,
    val nextCursor: String?,
    val refreshedAt: Long,
)

fun ListingDto.toEntity(queryKey: String, position: Int) = FeedItemEntity(
    queryKey = queryKey,
    listingId = id,
    position = position,
    isFavorite = isFavorite,
    json = TezgahJson.encodeToString(ListingDto.serializer(), this),
)

fun FeedItemEntity.toDto(): ListingDto =
    TezgahJson.decodeFromString(ListingDto.serializer(), json).copy(isFavorite = isFavorite)
