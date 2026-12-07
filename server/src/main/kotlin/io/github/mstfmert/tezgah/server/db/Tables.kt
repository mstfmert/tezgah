package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingStatus
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object Users : LongIdTable("users") {
    val email = varchar("email", 254).uniqueIndex()
    val passwordHash = varchar("password_hash", 100)
    val displayName = varchar("display_name", 40)
    val createdAt = long("created_at")
}

object Listings : LongIdTable("listings") {
    val seller = reference("seller_id", Users, onDelete = ReferenceOption.CASCADE)
    val title = varchar("title", 80)
    val description = text("description")
    val priceKurus = long("price_kurus")
    val category = enumerationByName("category", 20, Category::class)
    val condition = enumerationByName("item_condition", 20, ItemCondition::class)
    val city = varchar("city", 40)
    val cityKey = varchar("city_key", 40).index()
    /** Folded title + description used for accent- and case-insensitive search. */
    val searchText = text("search_text")
    val status = enumerationByName("status", 10, ListingStatus::class)
    val createdAt = long("created_at")

    init {
        index(false, status, createdAt)
        index(false, status, priceKurus)
    }
}

object Photos : LongIdTable("photos") {
    val listing = reference("listing_id", Listings, onDelete = ReferenceOption.CASCADE).index()
    val fileName = varchar("file_name", 64)
    val position = integer("position")
}

object Favorites : Table("favorites") {
    val user = reference("user_id", Users, onDelete = ReferenceOption.CASCADE)
    val listing = reference("listing_id", Listings, onDelete = ReferenceOption.CASCADE)
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(user, listing)
}

object Conversations : LongIdTable("conversations") {
    val listing = reference("listing_id", Listings, onDelete = ReferenceOption.CASCADE)
    val buyer = reference("buyer_id", Users, onDelete = ReferenceOption.CASCADE).index()
    val seller = reference("seller_id", Users, onDelete = ReferenceOption.CASCADE).index()
    val createdAt = long("created_at")
    val lastMessageAt = long("last_message_at").nullable()
    val buyerReadUpTo = long("buyer_read_up_to").default(0)
    val sellerReadUpTo = long("seller_read_up_to").default(0)

    init {
        uniqueIndex(listing, buyer)
    }
}

object Messages : LongIdTable("messages") {
    val conversation = reference("conversation_id", Conversations, onDelete = ReferenceOption.CASCADE)
    val sender = reference("sender_id", Users, onDelete = ReferenceOption.CASCADE)
    val text = varchar("text", 1000)
    val sentAt = long("sent_at")

    init {
        index(false, conversation, id)
    }
}
