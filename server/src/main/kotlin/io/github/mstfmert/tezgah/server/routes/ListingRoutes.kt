package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.db.SavedSearches
import io.github.mstfmert.tezgah.server.db.Users
import io.github.mstfmert.tezgah.server.media.ImagePipeline
import io.github.mstfmert.tezgah.server.services.ListingService
import io.github.mstfmert.tezgah.shared.ATTRIBUTE_PREFIX
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SaveSearchRequest
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.github.mstfmert.tezgah.shared.listingQueryOf
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray

fun Route.listingRoutes(
    db: Database,
    listings: Listings,
    users: Users,
    service: ListingService,
    catalog: CatalogDto,
    clock: java.time.Clock,
    savedSearches: SavedSearches,
) {
    // Browsing works signed out; a signed-in viewer also gets favorite hearts and blocked sellers hidden.
    authenticate(AUTH_JWT, optional = true) {
        get("$API/listings") {
            val query = parseQuery(call.request.queryParameters)
            val limit = (call.optionalLong("limit")?.toInt() ?: 20).coerceIn(1, 50)
            val viewer = call.principalOrNull()?.userId
            call.respond(db.read { listings.feed(this, query, call.request.queryParameters["cursor"], limit, viewer) })
        }

        get("$API/listings/{id}") {
            val id = call.uuidParam("id")
            val viewer = call.principalOrNull()?.userId
            call.respond(db.read { listings.get(this, id, viewer) } ?: throw ApiException.notFound("Listing"))
        }

        get("$API/users/{id}") {
            val id = call.uuidParam("id")
            call.respond(db.read { users.publicUser(this, id) } ?: throw ApiException.notFound("User"))
        }

        get("$API/users/{id}/listings") {
            val id = call.uuidParam("id")
            val viewer = call.principalOrNull()?.userId
            call.respond(db.read { listings.bySeller(this, id, viewer, includeHidden = false) })
        }

        get("$API/price-hint") {
            val categoryId = call.request.queryParameters["category"]?.takeIf { catalog.category(it) != null }
                ?: throw ApiException.badRequest("Unknown category")
            call.respond(db.read { listings.priceHint(this, categoryId, clock.millis()) })
        }
    }

    authenticate(AUTH_JWT) {
        rateLimit(LISTING_LIMIT) {
            post("$API/listings") {
                val (listing, created) = service.create(call.userId(), call.receive<CreateListingRequest>(), call.request.headers["Idempotency-Key"])
                call.respond(if (created) HttpStatusCode.Created else HttpStatusCode.OK, listing)
            }

            post("$API/listings/{id}/photos") {
                val id = call.uuidParam("id")
                var bytes: ByteArray? = null
                // Oversized bodies fail inside the multipart parser; StatusPages maps that to 413.
                call.receiveMultipart(formFieldLimit = ImagePipeline.MAX_UPLOAD_BYTES.toLong() + 1).forEachPart { part ->
                    if (part is PartData.FileItem && part.name == "photo" && bytes == null) {
                        bytes = part.provider().readRemaining(ImagePipeline.MAX_UPLOAD_BYTES.toLong() + 1).readByteArray()
                    }
                    part.dispose()
                }
                val data = bytes ?: throw ApiException.badRequest("Missing 'photo' file part")
                if (data.size > ImagePipeline.MAX_UPLOAD_BYTES) throw ApiException.tooLarge()
                call.respond(HttpStatusCode.Created, service.addPhoto(call.userId(), id, data))
            }
        }

        patch("$API/listings/{id}") {
            call.respond(service.update(call.userId(), call.uuidParam("id"), call.receive<UpdateListingRequest>()))
        }

        delete("$API/listings/{id}") {
            service.delete(call.userId(), call.uuidParam("id"))
            call.respond(HttpStatusCode.NoContent)
        }

        delete("$API/listings/{id}/photos/{photoId}") {
            service.deletePhoto(call.userId(), call.uuidParam("id"), call.uuidParam("photoId"))
            call.respond(HttpStatusCode.NoContent)
        }

        put("$API/favorites/{listingId}") {
            val userId = call.userId()
            val id = call.uuidParam("listingId")
            db.tx {
                val listing = listings.row(this, id)
                if (listing == null || listing.deleted || listing.status == ListingStatus.UNDER_REVIEW) throw ApiException.notFound("Listing")
                listings.setFavorite(this, userId, id, true, clock.millis())
            }
            call.respond(HttpStatusCode.NoContent)
        }

        delete("$API/favorites/{listingId}") {
            val userId = call.userId()
            val id = call.uuidParam("listingId")
            db.tx { listings.setFavorite(this, userId, id, false, clock.millis()) }
            call.respond(HttpStatusCode.NoContent)
        }

        get("$API/me/saved-searches") {
            val userId = call.userId()
            call.respond(
                db.read {
                    savedSearches.list(this, userId).map { row ->
                        val query = listingQueryOf(row.parameters).takeIf { q -> q.categoryId?.let { catalog.category(it) } != null || q.categoryId == null }
                        val newCount = query?.let { listings.countNewer(this, it, row.seenAt, userId, Rules.SAVED_SEARCH_NEW_CAP) } ?: 0
                        SavedSearchDto(row.id.toString(), row.parameters, row.createdAt, newCount)
                    }
                },
            )
        }

        post("$API/me/saved-searches") {
            val userId = call.userId()
            val raw = call.receive<SaveSearchRequest>().parameters
            // Parsed strictly and written back, so only well-formed, known parameters are stored.
            val query = parseQuery(raw.keys) { raw[it] }
            query.categoryId?.let { if (catalog.category(it) == null) throw ApiException.badRequest("Unknown category") }
            val parameters = query.toParameters()
            val now = clock.millis()
            val id = db.tx {
                if (savedSearches.count(this, userId) >= Rules.MAX_SAVED_SEARCHES) {
                    throw ApiException.conflict("too_many_saved_searches", "You can save up to ${Rules.MAX_SAVED_SEARCHES} searches")
                }
                savedSearches.save(this, userId, parameters, query.cacheKey, now)
            }
            call.respond(HttpStatusCode.Created, SavedSearchDto(id.toString(), parameters, now))
        }

        post("$API/me/saved-searches/{id}/seen") {
            val userId = call.userId()
            val id = call.uuidParam("id")
            if (!db.tx { savedSearches.markSeen(this, userId, id, clock.millis()) }) throw ApiException.notFound("Saved search")
            call.respond(HttpStatusCode.NoContent)
        }

        delete("$API/me/saved-searches/{id}") {
            val userId = call.userId()
            val id = call.uuidParam("id")
            if (!db.tx { savedSearches.delete(this, userId, id) }) throw ApiException.notFound("Saved search")
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

private fun parseQuery(p: Parameters): ListingQuery = parseQuery(p.names()) { p[it] }

/** Reads a listing query strictly: a malformed number or sort is a 400, not silently ignored. */
fun parseQuery(names: Set<String>, p: (String) -> String?): ListingQuery {
    fun long(name: String) = p(name)?.let { it.toLongOrNull()?.takeIf { v -> v >= 0 } ?: throw ApiException.badRequest("Invalid $name") }
    val sort = p("sort")?.let { value -> SortOrder.entries.firstOrNull { it.name == value } ?: throw ApiException.badRequest("Invalid sort") }
    return ListingQuery(
        text = p("q").orEmpty().take(100),
        categoryId = p("category")?.takeIf { it.isNotBlank() },
        city = p("city").orEmpty().take(40),
        district = p("district").orEmpty().take(40),
        minPriceKurus = long("minPrice"),
        maxPriceKurus = long("maxPrice"),
        sort = sort ?: SortOrder.NEWEST,
        attributes = names.filter { it.startsWith(ATTRIBUTE_PREFIX) }.take(10)
            .associate { it.removePrefix(ATTRIBUTE_PREFIX) to p(it).orEmpty() },
    )
}
