package io.github.mstfmert.tezgah.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus

/**
 * One listing as it appeared in one feed query. The same listing can sit in several cached
 * queries, so the key is (queryKey, listingId) and [position] keeps the server's order.
 */
@Entity(
    tableName = "feed_items",
    primaryKeys = ["queryKey", "listingId"],
    indices = [Index("listingId"), Index("queryKey", "position")],
)
data class FeedItemEntity(
    val queryKey: String,
    val listingId: Long,
    val position: Int,
    val sellerId: Long,
    val sellerName: String,
    val title: String,
    val description: String,
    val priceKurus: Long,
    val category: Category,
    val condition: ItemCondition,
    val city: String,
    val status: ListingStatus,
    val photoUrls: List<String>,
    val createdAt: Long,
    val isFavorite: Boolean,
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
    sellerId = sellerId,
    sellerName = sellerName,
    title = title,
    description = description,
    priceKurus = priceKurus,
    category = category,
    condition = condition,
    city = city,
    status = status,
    photoUrls = photoUrls,
    createdAt = createdAt,
    isFavorite = isFavorite,
)

fun FeedItemEntity.toDto() = ListingDto(
    id = listingId,
    sellerId = sellerId,
    sellerName = sellerName,
    title = title,
    description = description,
    priceKurus = priceKurus,
    category = category,
    condition = condition,
    city = city,
    status = status,
    photoUrls = photoUrls,
    createdAt = createdAt,
    isFavorite = isFavorite,
)
