package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder as SqlOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

class ListingRepository(private val db: Db) {

    suspend fun create(sellerId: Long, request: CreateListingRequest, now: Long = System.currentTimeMillis()): ListingDto =
        db.query {
            val id = Listings.insertAndGetId {
                it[seller] = sellerId
                it[title] = request.title.trim()
                it[description] = request.description.trim()
                it[priceKurus] = request.priceKurus
                it[category] = request.category
                it[condition] = request.condition
                it[city] = request.city.trim()
                it[cityKey] = SearchText.fold(request.city)
                it[searchText] = SearchText.fold("${request.title} ${request.description}")
                it[status] = ListingStatus.ACTIVE
                it[createdAt] = now
            }
            loadDtos(listOf(id.value), viewerId = sellerId).single()
        }

    suspend fun get(id: Long, viewerId: Long?): ListingDto =
        db.query { loadDtos(listOf(id), viewerId).singleOrNull() } ?: throw ApiException.notFound("Listing")

    suspend fun ownerOf(id: Long): Long = db.query {
        Listings.selectAll().where { Listings.id eq id }.singleOrNull()?.get(Listings.seller)?.value
    } ?: throw ApiException.notFound("Listing")

    suspend fun update(id: Long, request: UpdateListingRequest, viewerId: Long): ListingDto = db.query {
        val current = Listings.selectAll().where { Listings.id eq id }.single()
        val newTitle = request.title?.trim() ?: current[Listings.title]
        val newDescription = request.description?.trim() ?: current[Listings.description]
        Listings.update({ Listings.id eq id }) {
            it[title] = newTitle
            it[description] = newDescription
            it[searchText] = SearchText.fold("$newTitle $newDescription")
            request.priceKurus?.let { p -> it[priceKurus] = p }
            request.status?.let { s -> it[status] = s }
        }
        loadDtos(listOf(id), viewerId).single()
    }

    /** Deletes the listing and returns the photo file names so the caller can remove the files. */
    suspend fun delete(id: Long): List<String> = db.query {
        val files = Photos.selectAll().where { Photos.listing eq id }.map { it[Photos.fileName] }
        Listings.deleteWhere { Listings.id eq id }
        files
    }

    suspend fun photoCount(listingId: Long): Int = db.query {
        Photos.selectAll().where { Photos.listing eq listingId }.count().toInt()
    }

    suspend fun addPhoto(listingId: Long, fileName: String, viewerId: Long): ListingDto = db.query {
        val position = Photos.selectAll().where { Photos.listing eq listingId }.count().toInt()
        Photos.insert {
            it[listing] = listingId
            it[Photos.fileName] = fileName
            it[Photos.position] = position
        }
        loadDtos(listOf(listingId), viewerId).single()
    }

    suspend fun bySeller(sellerId: Long): List<ListingDto> = db.query {
        val ids = Listings.selectAll().where { Listings.seller eq sellerId }
            .orderBy(Listings.createdAt to SqlOrder.DESC, Listings.id to SqlOrder.DESC)
            .map { it[Listings.id].value }
        loadDtos(ids, sellerId)
    }

    suspend fun search(query: ListingQuery, cursor: String?, limit: Int, viewerId: Long?): ListingPage = db.query {
        val after = cursor?.let { Cursor.parse(it) }
        var condition: Op<Boolean> = Listings.status eq ListingStatus.ACTIVE
        SearchText.terms(query.text).forEach { term -> condition = condition and (Listings.searchText like "%$term%") }
        query.category?.let { condition = condition and (Listings.category eq it) }
        if (query.city.isNotBlank()) condition = condition and (Listings.cityKey eq SearchText.fold(query.city))
        query.minPriceKurus?.let { condition = condition and (Listings.priceKurus greaterEq it) }
        query.maxPriceKurus?.let { condition = condition and (Listings.priceKurus lessEq it) }
        if (after != null) condition = condition and keysetAfter(query.sort, after)

        val rows = Listings.selectAll().where { condition }
            .orderBy(*orderFor(query.sort))
            .limit(limit + 1)
            .toList()
        val page = rows.take(limit)
        val next = if (rows.size > limit) page.last().let { Cursor(sortValue(query.sort, it), it[Listings.id].value).encode() } else null
        ListingPage(loadDtos(page.map { it[Listings.id].value }, viewerId), next)
    }

    suspend fun setFavorite(userId: Long, listingId: Long, favorite: Boolean, now: Long = System.currentTimeMillis()) = db.query {
        val exists = Favorites.selectAll().where { (Favorites.user eq userId) and (Favorites.listing eq listingId) }.any()
        if (favorite && !exists) {
            Favorites.insert {
                it[user] = userId
                it[listing] = listingId
                it[createdAt] = now
            }
        } else if (!favorite && exists) {
            Favorites.deleteWhere { (Favorites.user eq userId) and (Favorites.listing eq listingId) }
        }
    }

    suspend fun favorites(userId: Long): List<ListingDto> = db.query {
        val ids = Favorites.selectAll().where { Favorites.user eq userId }
            .orderBy(Favorites.createdAt to SqlOrder.DESC)
            .map { it[Favorites.listing].value }
        loadDtos(ids, userId)
    }

    private fun orderFor(sort: SortOrder): Array<Pair<org.jetbrains.exposed.v1.core.Expression<*>, SqlOrder>> = when (sort) {
        SortOrder.NEWEST -> arrayOf(Listings.createdAt to SqlOrder.DESC, Listings.id to SqlOrder.DESC)
        SortOrder.PRICE_ASC -> arrayOf(Listings.priceKurus to SqlOrder.ASC, Listings.id to SqlOrder.ASC)
        SortOrder.PRICE_DESC -> arrayOf(Listings.priceKurus to SqlOrder.DESC, Listings.id to SqlOrder.DESC)
    }

    private fun sortValue(sort: SortOrder, row: ResultRow): Long = when (sort) {
        SortOrder.NEWEST -> row[Listings.createdAt]
        SortOrder.PRICE_ASC, SortOrder.PRICE_DESC -> row[Listings.priceKurus]
    }

    /** Keyset pagination: rows strictly after the last row of the previous page, in sort order. */
    private fun keysetAfter(sort: SortOrder, c: Cursor): Op<Boolean> = when (sort) {
        SortOrder.NEWEST ->
            (Listings.createdAt less c.value) or ((Listings.createdAt eq c.value) and (Listings.id less c.id))
        SortOrder.PRICE_ASC ->
            (Listings.priceKurus greater c.value) or ((Listings.priceKurus eq c.value) and (Listings.id greater c.id))
        SortOrder.PRICE_DESC ->
            (Listings.priceKurus less c.value) or ((Listings.priceKurus eq c.value) and (Listings.id less c.id))
    }

    /** Loads full DTOs (seller name, photos, favorite flag) for [ids], keeping their order. */
    private fun JdbcTransaction.loadDtos(ids: List<Long>, viewerId: Long?): List<ListingDto> {
        if (ids.isEmpty()) return emptyList()
        val photos = Photos.selectAll().where { Photos.listing inList ids }
            .orderBy(Photos.position to SqlOrder.ASC)
            .groupBy({ it[Photos.listing].value }, { "/images/${it[Photos.fileName]}" })
        val favorites = if (viewerId == null) emptySet() else
            Favorites.selectAll().where { (Favorites.user eq viewerId) and (Favorites.listing inList ids) }
                .map { it[Favorites.listing].value }.toSet()
        val rows = Listings.innerJoin(Users).selectAll().where { Listings.id inList ids }
            .associateBy { it[Listings.id].value }
        return ids.mapNotNull { id ->
            val row = rows[id] ?: return@mapNotNull null
            ListingDto(
                id = id,
                sellerId = row[Listings.seller].value,
                sellerName = row[Users.displayName],
                title = row[Listings.title],
                description = row[Listings.description],
                priceKurus = row[Listings.priceKurus],
                category = row[Listings.category],
                condition = row[Listings.condition],
                city = row[Listings.city],
                status = row[Listings.status],
                photoUrls = photos[id].orEmpty(),
                createdAt = row[Listings.createdAt],
                isFavorite = id in favorites,
            )
        }
    }
}

/** Opaque page cursor: the sort value and id of the last row on the previous page. */
data class Cursor(val value: Long, val id: Long) {
    fun encode(): String = "${value}_$id"

    companion object {
        fun parse(raw: String): Cursor {
            val parts = raw.split('_')
            val value = parts.getOrNull(0)?.toLongOrNull()
            val id = parts.getOrNull(1)?.toLongOrNull()
            if (parts.size != 2 || value == null || id == null) throw ApiException.badRequest("Invalid cursor")
            return Cursor(value, id)
        }
    }
}
