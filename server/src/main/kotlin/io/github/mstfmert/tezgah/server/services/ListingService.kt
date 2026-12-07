package io.github.mstfmert.tezgah.server.services

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.IdempotencyKeys
import io.github.mstfmert.tezgah.server.db.ListingRow
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.db.Tx
import io.github.mstfmert.tezgah.server.jobs.Outbox
import io.github.mstfmert.tezgah.server.media.ImagePipeline
import io.github.mstfmert.tezgah.server.media.MediaStorage
import io.github.mstfmert.tezgah.server.throwIfAny
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SystemMessageCode
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.Clock
import java.util.UUID

class ListingService(
    private val db: Database,
    private val listings: Listings,
    private val idempotency: IdempotencyKeys,
    private val chat: ChatService,
    private val media: MediaStorage,
    private val catalog: CatalogDto,
    private val clock: Clock,
) {
    /**
     * Creates a listing. With an Idempotency-Key, a retry (lost response, flaky network) returns the
     * listing created the first time instead of publishing a duplicate.
     */
    suspend fun create(sellerId: UUID, request: CreateListingRequest, idempotencyKey: String?): Pair<ListingDto, Boolean> {
        Rules.validate(request, catalog).throwIfAny()
        val key = idempotencyKey?.trim()?.takeIf { it.isNotEmpty() }
        if (key != null && key.length > 64) throw ApiException.badRequest("Idempotency-Key is too long")
        val (id, created) = db.tx {
            key?.let { idempotency.find(this, sellerId, it) }?.let { return@tx it to false }
            val now = clock.millis()
            val id = listings.create(this, sellerId, request, now)
            if (key != null && !idempotency.save(this, sellerId, key, id, now)) {
                throw ApiException.conflict("duplicate_request", "This request is already being processed")
            }
            id to true
        }
        val dto = db.read { listings.get(this, id, sellerId) } ?: throw ApiException.notFound("Listing")
        return dto to created
    }

    suspend fun update(userId: UUID, id: UUID, request: UpdateListingRequest): ListingDto {
        if (request.status != null && request.status !in OWNER_STATUSES) throw ApiException.badRequest("Status can only be ACTIVE, RESERVED or SOLD")
        val outgoing = db.tx {
            val before = owned(this, id, userId, forUpdate = true)
            if (before.status == ListingStatus.UNDER_REVIEW) throw ApiException.conflict("under_review", "This listing is being reviewed and can't be changed")
            Rules.validate(request, catalog.category(before.categoryId), catalog).throwIfAny()
            listings.update(this, before, request.title, request.description, request.priceKurus, request.negotiable, request.status, request.attributes, clock.millis())
            buildList {
                if (request.status == ListingStatus.SOLD && before.status != ListingStatus.SOLD) addAll(chat.announce(this@tx, id, SystemMessageCode.LISTING_SOLD))
                if (request.priceKurus != null && request.priceKurus != before.priceKurus) addAll(chat.announce(this@tx, id, SystemMessageCode.LISTING_PRICE_CHANGED))
            }
        }
        chat.push(outgoing)
        return db.read { listings.get(this, id, userId) } ?: throw ApiException.notFound("Listing")
    }

    suspend fun delete(userId: UUID, id: UUID) {
        val outgoing = db.tx {
            owned(this, id, userId, forUpdate = true)
            remove(this, id)
        }
        chat.push(outgoing)
    }

    /** Soft-deletes a listing, schedules its photo files for deletion and tells open conversations. */
    fun remove(tx: Tx, id: UUID): List<Outgoing> {
        val now = clock.millis()
        val keys = listings.softDelete(tx, id, now)
        if (keys.isNotEmpty()) Outbox.add(tx, Outbox.MEDIA_DELETE, mediaPayload(keys), now)
        return chat.announce(tx, id, SystemMessageCode.LISTING_REMOVED)
    }

    suspend fun addPhoto(userId: UUID, listingId: UUID, bytes: ByteArray): PhotoDto {
        db.read { checkPhotoSlot(this, owned(this, listingId, userId)) }
        // Decoding and resizing is CPU work: keep it off the IO threads and outside any transaction.
        val processed = withContext(Dispatchers.Default) { ImagePipeline.process(bytes) }
        val photoId = Ids.new(clock.millis())
        val shard = photoId.toString().takeLast(2)
        val largeKey = "p/$shard/${photoId}_l.jpg"
        val thumbKey = "p/$shard/${photoId}_t.jpg"
        withContext(Dispatchers.IO) {
            media.put(largeKey, processed.large, "image/jpeg")
            media.put(thumbKey, processed.thumb, "image/jpeg")
        }
        try {
            return db.tx {
                // Checked again under a row lock, so two parallel uploads can't exceed the limit.
                checkPhotoSlot(this, owned(this, listingId, userId, forUpdate = true))
                listings.addPhoto(this, listingId, photoId, largeKey, thumbKey, processed.width, processed.height, processed.thumbHash, clock.millis())
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.IO) {
                media.delete(largeKey)
                media.delete(thumbKey)
            }
            throw e
        }
    }

    suspend fun deletePhoto(userId: UUID, listingId: UUID, photoId: UUID) {
        db.tx {
            owned(this, listingId, userId, forUpdate = true)
            val keys = listings.deletePhoto(this, listingId, photoId) ?: throw ApiException.notFound("Photo")
            Outbox.add(this, Outbox.MEDIA_DELETE, mediaPayload(keys), clock.millis())
        }
    }

    private fun checkPhotoSlot(tx: Tx, listing: ListingRow) {
        if (listings.photoCount(tx, listing.id) >= Rules.MAX_PHOTOS) {
            throw ApiException.badRequest("A listing can have at most ${Rules.MAX_PHOTOS} photos")
        }
    }

    private fun owned(tx: Tx, id: UUID, userId: UUID, forUpdate: Boolean = false): ListingRow {
        val row = listings.row(tx, id, forUpdate)?.takeIf { !it.deleted } ?: throw ApiException.notFound("Listing")
        if (row.sellerId != userId) throw ApiException.forbidden()
        return row
    }

    private fun mediaPayload(keys: List<String>) = buildJsonObject { put("keys", JsonArray(keys.map { JsonPrimitive(it) })) }

    companion object {
        private val OWNER_STATUSES = setOf(ListingStatus.ACTIVE, ListingStatus.RESERVED, ListingStatus.SOLD)
    }
}
