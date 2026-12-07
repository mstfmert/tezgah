package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.media.MediaStorage
import io.github.mstfmert.tezgah.shared.AttributeFilter
import io.github.mstfmert.tezgah.shared.AttributeType
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.PriceHintDto
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.github.mstfmert.tezgah.shared.TurkishText
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.sql.ResultSet
import java.time.Instant
import java.util.Base64
import java.util.UUID

/** The parts of a listing the server checks before acting on it. */
class ListingRow(
    val id: UUID,
    val sellerId: UUID,
    val title: String,
    val description: String,
    val priceKurus: Long,
    val negotiable: Boolean,
    val categoryId: String,
    val attributes: Map<String, String>,
    val status: ListingStatus,
    val deleted: Boolean,
)

class Listings(private val catalog: CatalogDto, private val media: MediaStorage) {
    private val attributesSerializer = MapSerializer(String.serializer(), String.serializer())

    fun create(tx: Tx, sellerId: UUID, request: CreateListingRequest, now: Long): UUID {
        val id = Ids.new(now)
        val attributes = cleanAttributes(request.attributes)
        val search = searchParams(request.title, request.description, request.categoryId, attributes)
        tx.update(
            """
            INSERT INTO listings (id, seller_id, title, description, price_kurus, negotiable, category_id, condition,
                city, district, city_key, district_key, attributes, status, search, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, $SEARCH_VECTOR, ?, ?)
            """.trimIndent(),
            id, sellerId, request.title.trim(), request.description.trim(), request.priceKurus, request.negotiable,
            request.categoryId, request.condition, request.city.trim(), request.district.trim(),
            TurkishText.fold(request.city), TurkishText.fold(request.district), encode(attributes), ListingStatus.ACTIVE,
            *search, Instant.ofEpochMilli(now), Instant.ofEpochMilli(now),
        )
        return id
    }

    fun row(tx: Tx, id: UUID, forUpdate: Boolean = false): ListingRow? = tx.queryOne(
        """
        SELECT id, seller_id, title, description, price_kurus, negotiable, category_id, attributes::text AS attrs, status, deleted_at IS NOT NULL AS deleted
        FROM listings WHERE id = ?${if (forUpdate) " FOR UPDATE" else ""}
        """.trimIndent(),
        id,
    ) { rs ->
        ListingRow(
            id = rs.uuid("id"),
            sellerId = rs.uuid("seller_id"),
            title = rs.getString("title"),
            description = rs.getString("description"),
            priceKurus = rs.getLong("price_kurus"),
            negotiable = rs.getBoolean("negotiable"),
            categoryId = rs.getString("category_id"),
            attributes = decode(rs.getString("attrs")),
            status = ListingStatus.valueOf(rs.getString("status")),
            deleted = rs.getBoolean("deleted"),
        )
    }

    /** A listing as the viewer may see it: deleted ones never, listings under review only by their seller. */
    fun get(tx: Tx, id: UUID, viewerId: UUID?): ListingDto? {
        val dto = load(tx, "l.id = ? AND l.deleted_at IS NULL", listOf(id), "", viewerId).firstOrNull() ?: return null
        if (dto.status == ListingStatus.UNDER_REVIEW && dto.seller.id != viewerId?.toString()) return null
        return dto
    }

    fun feed(tx: Tx, query: ListingQuery, cursor: String?, limit: Int, viewerId: UUID?): ListingPage {
        val (where, params) = filters(query, viewerId)

        val decoded = cursor?.let { Cursor.decode(it) }
        val (keyset, order) = when (query.sort) {
            SortOrder.NEWEST -> "(l.created_at, l.id) < (?, ?)" to "l.created_at DESC, l.id DESC"
            SortOrder.PRICE_ASC -> "(l.price_kurus, l.id) > (?, ?)" to "l.price_kurus ASC, l.id ASC"
            SortOrder.PRICE_DESC -> "(l.price_kurus, l.id) < (?, ?)" to "l.price_kurus DESC, l.id DESC"
        }
        if (decoded != null) {
            where += keyset
            params += if (query.sort == SortOrder.NEWEST) Instant.ofEpochMilli(decoded.value) else decoded.value
            params += decoded.id
        }
        params += limit + 1

        val rows = load(tx, where.joinToString(" AND "), params, "ORDER BY $order LIMIT ?", viewerId)
        val page = rows.take(limit)
        val next = if (rows.size > limit) {
            page.last().let { last ->
                Cursor(if (query.sort == SortOrder.NEWEST) last.createdAt else last.priceKurus, UUID.fromString(last.id)).encode()
            }
        } else {
            null
        }
        return ListingPage(page, next)
    }

    /**
     * How many listings matching [query] arrived after [sinceMillis], counted up to [cap] (the app
     * shows "20+" beyond it), so a saved search can say what is new without loading the results.
     */
    fun countNewer(tx: Tx, query: ListingQuery, sinceMillis: Long, viewerId: UUID, cap: Int): Int {
        val (where, params) = filters(query, viewerId)
        where += "l.created_at > ?"
        params += Instant.ofEpochMilli(sinceMillis)
        params += cap
        return tx.queryOne(
            "SELECT count(*) FROM (SELECT 1 FROM listings l WHERE ${where.joinToString(" AND ")} LIMIT ?) n",
            *params.toTypedArray(),
        ) { it.getInt(1) } ?: 0
    }

    /** The WHERE clauses, and their parameters, for everything a query filters on. */
    private fun filters(query: ListingQuery, viewerId: UUID?): Pair<MutableList<String>, MutableList<Any?>> {
        val where = mutableListOf("l.status IN ('ACTIVE', 'RESERVED')", "l.deleted_at IS NULL")
        val params = mutableListOf<Any?>()

        query.categoryId?.let { categoryId ->
            if (catalog.category(categoryId) == null) throw ApiException.badRequest("Unknown category")
            where += "l.category_id = ANY(?)"
            params += SqlArray("text", catalog.subtreeIds(categoryId))
        }
        if (query.city.isNotBlank()) {
            where += "l.city_key = ?"
            params += TurkishText.fold(query.city)
        }
        if (query.district.isNotBlank()) {
            where += "l.district_key = ?"
            params += TurkishText.fold(query.district)
        }
        query.minPriceKurus?.let {
            where += "l.price_kurus >= ?"
            params += it
        }
        query.maxPriceKurus?.let {
            where += "l.price_kurus <= ?"
            params += it
        }

        for ((key, filter) in attributeFilters(query)) {
            when (filter) {
                // Each value is a containment check, so the GIN index on attributes serves it.
                is AttributeFilter.AnyOf -> {
                    where += filter.values.joinToString(" OR ", "(", ")") { "l.attributes @> CAST(? AS jsonb)" }
                    filter.values.forEach { params += encode(mapOf(key to it)) }
                }

                // Numbers are stored as text in jsonb; the CASE keeps a malformed value from failing the cast.
                is AttributeFilter.Range -> {
                    val number = "(CASE WHEN l.attributes->>? ~ '^-?[0-9]{1,15}$' THEN (l.attributes->>?)::bigint END)"
                    filter.min?.let {
                        where += "$number >= ?"
                        params += key
                        params += key
                        params += it
                    }
                    filter.max?.let {
                        where += "$number <= ?"
                        params += key
                        params += key
                        params += it
                    }
                }
            }
        }
        for (term in searchTerms(query.text)) {
            // Each term matches the start of a folded word, after common endings are taken off: "telefonlar"
            // finds "telefonu", "camasir" finds "çamaşır", "iph" finds "iPhone". Terms hold only letters and digits.
            where += "l.search @@ to_tsquery('simple', ?)"
            params += "${TurkishText.searchStem(term)}:*"
        }
        if (viewerId != null) {
            where += "NOT EXISTS (SELECT 1 FROM blocks b WHERE b.blocker_id = ? AND b.blocked_id = l.seller_id)"
            params += viewerId
        }
        return where to params
    }

    /**
     * Rebuilds every listing's search vector if they were built by an older recipe ([SEARCH_VERSION]).
     * Runs once at startup, in batches, so a deploy that changes search needs no hand-written migration.
     */
    suspend fun rebuildSearchIfStale(db: Database): Int {
        val built = db.read { queryOne("SELECT value FROM app_state WHERE key = 'search_version'") { it.getString(1) } }
        if (built == SEARCH_VERSION) return 0
        class Source(val id: UUID, val title: String, val description: String, val categoryId: String, val attributes: Map<String, String>)
        val select = "SELECT id, title, description, category_id, attributes::text AS attrs FROM listings"
        val toSource: (java.sql.ResultSet) -> Source = { rs ->
            Source(rs.uuid("id"), rs.getString("title"), rs.getString("description"), rs.getString("category_id"), decode(rs.getString("attrs")))
        }
        var after: UUID? = null
        var count = 0
        while (true) {
            val from = after
            val batch = db.read {
                if (from == null) {
                    query("$select ORDER BY id LIMIT ?", REINDEX_BATCH, map = toSource)
                } else {
                    query("$select WHERE id > ? ORDER BY id LIMIT ?", from, REINDEX_BATCH, map = toSource)
                }
            }
            if (batch.isEmpty()) break
            db.tx {
                for (row in batch) {
                    update(
                        "UPDATE listings SET search = $SEARCH_VECTOR WHERE id = ?",
                        *searchParams(row.title, row.description, row.categoryId, row.attributes),
                        row.id,
                    )
                }
            }
            after = batch.last().id
            count += batch.size
        }
        db.tx {
            update("INSERT INTO app_state (key, value) VALUES ('search_version', ?) ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value", SEARCH_VERSION)
        }
        return count
    }

    fun bySeller(tx: Tx, sellerId: UUID, viewerId: UUID?, includeHidden: Boolean): List<ListingDto> {
        val statusFilter = if (includeHidden) "" else " AND l.status IN ('ACTIVE', 'RESERVED', 'SOLD')"
        return load(tx, "l.seller_id = ? AND l.deleted_at IS NULL$statusFilter", listOf(sellerId), "ORDER BY l.created_at DESC, l.id DESC LIMIT 200", viewerId)
    }

    fun favorites(tx: Tx, userId: UUID): List<ListingDto> = load(
        tx,
        "l.id IN (SELECT listing_id FROM favorites WHERE user_id = ?) AND l.deleted_at IS NULL AND l.status <> 'UNDER_REVIEW'",
        listOf(userId),
        "ORDER BY l.created_at DESC, l.id DESC LIMIT 500",
        userId,
    )

    /** Applies an owner's edit on top of [before], recomputing the search vector. */
    fun update(
        tx: Tx,
        before: ListingRow,
        title: String?,
        description: String?,
        priceKurus: Long?,
        negotiable: Boolean?,
        status: ListingStatus?,
        attributes: Map<String, String>?,
        now: Long,
    ) {
        val newTitle = title?.trim() ?: before.title
        val newDescription = description?.trim() ?: before.description
        val newAttributes = attributes?.let { cleanAttributes(it) } ?: before.attributes
        tx.update(
            """
            UPDATE listings SET title = ?, description = ?, price_kurus = ?, negotiable = ?, status = ?, attributes = CAST(? AS jsonb),
                search = $SEARCH_VECTOR, updated_at = ?
            WHERE id = ?
            """.trimIndent(),
            newTitle, newDescription, priceKurus ?: before.priceKurus, negotiable ?: before.negotiable, status ?: before.status,
            encode(newAttributes), *searchParams(newTitle, newDescription, before.categoryId, newAttributes), Instant.ofEpochMilli(now), before.id,
        )
    }

    fun setStatus(tx: Tx, id: UUID, status: ListingStatus, now: Long) {
        tx.update("UPDATE listings SET status = ?, updated_at = ? WHERE id = ?", status, Instant.ofEpochMilli(now), id)
    }

    /** Hides the listing for good and removes its photo rows; returns the media keys to delete. */
    fun softDelete(tx: Tx, id: UUID, now: Long): List<String> {
        val keys = tx.query("DELETE FROM photos WHERE listing_id = ? RETURNING large_key, thumb_key", id) {
            listOf(it.getString("large_key"), it.getString("thumb_key"))
        }.flatten()
        tx.update("DELETE FROM favorites WHERE listing_id = ?", id)
        tx.update(
            "UPDATE listings SET deleted_at = ?, status = 'REMOVED', favorite_count = 0, updated_at = ? WHERE id = ?",
            Instant.ofEpochMilli(now),
            Instant.ofEpochMilli(now),
            id,
        )
        return keys
    }

    fun liveIdsBySeller(tx: Tx, sellerId: UUID): List<UUID> =
        tx.query("SELECT id FROM listings WHERE seller_id = ? AND deleted_at IS NULL", sellerId) { it.uuid("id") }

    fun photoCount(tx: Tx, listingId: UUID): Int =
        tx.queryOne("SELECT count(*) FROM photos WHERE listing_id = ?", listingId) { it.getInt(1) } ?: 0

    fun addPhoto(tx: Tx, listingId: UUID, photoId: UUID, largeKey: String, thumbKey: String, width: Int, height: Int, thumbHash: String, now: Long): PhotoDto {
        tx.update(
            """
            INSERT INTO photos (id, listing_id, position, large_key, thumb_key, width, height, thumb_hash, created_at)
            VALUES (?, ?, (SELECT coalesce(max(position), -1) + 1 FROM photos WHERE listing_id = ?), ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            photoId, listingId, listingId, largeKey, thumbKey, width, height, thumbHash, Instant.ofEpochMilli(now),
        )
        tx.update("UPDATE listings SET updated_at = ? WHERE id = ?", Instant.ofEpochMilli(now), listingId)
        return PhotoDto(media.url(largeKey), media.url(thumbKey), width, height, thumbHash)
    }

    /** Removes one photo; returns its media keys, or null if the listing has no such photo. */
    fun deletePhoto(tx: Tx, listingId: UUID, photoId: UUID): List<String>? =
        tx.queryOne("DELETE FROM photos WHERE id = ? AND listing_id = ? RETURNING large_key, thumb_key", photoId, listingId) {
            listOf(it.getString("large_key"), it.getString("thumb_key"))
        }

    /** Returns true when the state changed. */
    fun setFavorite(tx: Tx, userId: UUID, listingId: UUID, favorite: Boolean, now: Long): Boolean {
        val changed = if (favorite) {
            tx.update("INSERT INTO favorites (user_id, listing_id, created_at) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", userId, listingId, Instant.ofEpochMilli(now))
        } else {
            tx.update("DELETE FROM favorites WHERE user_id = ? AND listing_id = ?", userId, listingId)
        }
        if (changed > 0) tx.update("UPDATE listings SET favorite_count = favorite_count + ? WHERE id = ?", if (favorite) 1 else -1, listingId)
        return changed > 0
    }

    /** Price spread of similar listings from the last six months, shown when the seller sets a price. */
    fun priceHint(tx: Tx, categoryId: String, now: Long): PriceHintDto = tx.queryOne(
        """
        SELECT count(*) AS n,
               percentile_disc(0.25) WITHIN GROUP (ORDER BY price_kurus) AS low,
               percentile_disc(0.5)  WITHIN GROUP (ORDER BY price_kurus) AS median,
               percentile_disc(0.75) WITHIN GROUP (ORDER BY price_kurus) AS high
        FROM listings
        WHERE category_id = ? AND status IN ('ACTIVE', 'RESERVED', 'SOLD') AND deleted_at IS NULL AND price_kurus > 0 AND created_at > ?
        """.trimIndent(),
        categoryId,
        Instant.ofEpochMilli(now - 180L * 86_400_000),
    ) { rs ->
        val n = rs.getInt("n")
        if (n < MIN_PRICE_SAMPLE) {
            PriceHintDto(categoryId, n, null, null, null)
        } else {
            PriceHintDto(categoryId, n, rs.getLong("low"), rs.getLong("median"), rs.getLong("high"))
        }
    } ?: PriceHintDto(categoryId, 0, null, null, null)

    /** Media keys still referenced by any photo; used by tests and the cleanup job. */
    fun photoKeys(tx: Tx, listingId: UUID): List<String> =
        tx.query("SELECT large_key, thumb_key FROM photos WHERE listing_id = ? ORDER BY position", listingId) {
            listOf(it.getString("large_key"), it.getString("thumb_key"))
        }.flatten()

    private fun load(tx: Tx, where: String, params: List<Any?>, tail: String, viewerId: UUID?): List<ListingDto> {
        val rows = tx.query(
            """
            SELECT l.id, l.title, l.description, l.price_kurus, l.negotiable, l.category_id, l.condition, l.city, l.district,
                   l.attributes::text AS attrs, l.status, l.favorite_count, l.created_at, l.updated_at,
                   u.id AS u_id, u.display_name AS u_display_name, u.created_at AS u_created_at,
                   u.phone_verified_at IS NOT NULL AS u_phone_verified
            FROM listings l JOIN users u ON u.id = l.seller_id
            WHERE $where $tail
            """.trimIndent(),
            *params.toTypedArray(),
        ) { rs -> rs.toPartialDto() }
        if (rows.isEmpty()) return emptyList()
        val ids = rows.map { UUID.fromString(it.id) }
        val photos = tx.query(
            "SELECT listing_id, large_key, thumb_key, width, height, thumb_hash FROM photos WHERE listing_id = ANY(?) ORDER BY position",
            SqlArray("uuid", ids),
        ) { rs ->
            rs.uuid("listing_id").toString() to PhotoDto(
                media.url(rs.getString("large_key")),
                media.url(rs.getString("thumb_key")),
                rs.getInt("width"),
                rs.getInt("height"),
                rs.getString("thumb_hash"),
            )
        }.groupBy({ it.first }, { it.second })
        val favorites = if (viewerId == null) {
            emptySet()
        } else {
            tx.query(
                "SELECT listing_id FROM favorites WHERE user_id = ? AND listing_id = ANY(?)",
                viewerId,
                SqlArray("uuid", ids),
            ) { it.uuid("listing_id").toString() }.toSet()
        }
        return rows.map { it.copy(photos = photos[it.id].orEmpty(), isFavorite = it.id in favorites) }
    }

    private fun ResultSet.toPartialDto() = ListingDto(
        id = uuid("id").toString(),
        seller = toUserDto("u_"),
        title = getString("title"),
        description = getString("description"),
        priceKurus = getLong("price_kurus"),
        negotiable = getBoolean("negotiable"),
        categoryId = getString("category_id"),
        condition = ItemCondition.valueOf(getString("condition")),
        city = getString("city"),
        district = getString("district"),
        attributes = decode(getString("attrs")),
        status = ListingStatus.valueOf(getString("status")),
        photos = emptyList(),
        createdAt = millis("created_at"),
        updatedAt = millis("updated_at"),
        favoriteCount = getInt("favorite_count"),
    )

    /** Filters for the category's filterable attributes only; anything else in the query is ignored. */
    private fun attributeFilters(query: ListingQuery): Map<String, AttributeFilter> {
        if (query.attributes.isEmpty()) return emptyMap()
        val categoryId = query.categoryId ?: return emptyMap()
        val allowed = catalog.filterableAttributes(categoryId).associateBy { it.key }
        return query.attributes.mapNotNull { (key, raw) ->
            val definition = allowed[key] ?: return@mapNotNull null
            AttributeFilter.parse(definition, raw)?.let { key to it }
        }.toMap()
    }

    private fun cleanAttributes(values: Map<String, String>) = values.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }

    /** Words the listing can be found by: title first, then description and attribute values (brand, model). */
    private fun searchParams(title: String, description: String, categoryId: String, attributes: Map<String, String>): Array<Any?> {
        val attributeText = attributes.map { (key, value) ->
            val definition = catalog.attribute(key)
            when (definition?.type) {
                AttributeType.SELECT -> definition.options.firstOrNull { it.value == value }?.tr ?: value
                AttributeType.BOOLEAN -> ""
                else -> value
            }
        }.joinToString(" ")
        val category = catalog.category(categoryId)?.nameTr.orEmpty()
        val body = "$description $attributeText $category"
        return arrayOf(TurkishText.fold(title), TurkishText.fold(body))
    }

    private fun searchTerms(text: String): List<String> =
        TurkishText.lower(text).split(' ').map { term -> term.filter { it.isLetterOrDigit() } }.filter { it.isNotEmpty() }.distinct().take(6)

    private fun encode(map: Map<String, String>) = TezgahJson.encodeToString(attributesSerializer, map)
    private fun decode(json: String?) = if (json.isNullOrBlank()) emptyMap() else TezgahJson.decodeFromString(attributesSerializer, json)

    private data class Cursor(val value: Long, val id: UUID) {
        fun encode(): String = Base64.getUrlEncoder().withoutPadding().encodeToString("${value}_$id".toByteArray())

        companion object {
            fun decode(raw: String): Cursor {
                val text = runCatching { String(Base64.getUrlDecoder().decode(raw)) }.getOrNull()
                val parts = text?.split('_')
                val value = parts?.getOrNull(0)?.toLongOrNull()
                val id = parts?.getOrNull(1)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                if (parts?.size != 2 || value == null || id == null) throw ApiException.badRequest("Invalid cursor")
                return Cursor(value, id)
            }
        }
    }

    companion object {
        const val MIN_PRICE_SAMPLE = 3

        /**
         * Folded words, title (A) above body (B). No stemming here: the query side takes endings off
         * (TurkishText.searchStem) and matches word starts, which Postgres's Turkish stemmer did unreliably.
         */
        private const val SEARCH_VECTOR = "setweight(to_tsvector('simple', ?), 'A') || setweight(to_tsvector('simple', ?), 'B')"

        /**
         * Bump when SEARCH_VECTOR or searchParams change: the server then rebuilds every vector at startup.
         * 3: folded words only; endings are handled at query time.
         */
        const val SEARCH_VERSION = "3"
        private const val REINDEX_BATCH = 500
    }
}
