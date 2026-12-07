package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.ImageStore
import io.github.mstfmert.tezgah.server.db.ListingRepository
import io.github.mstfmert.tezgah.server.throwIfAny
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.ktor.http.CacheControl
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.cacheControl
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray

private const val DEFAULT_PAGE = 20
private const val MAX_PAGE = 50

fun Route.listingRoutes(listings: ListingRepository, images: ImageStore) {
    get("/images/{name}") {
        val file = images.resolve(call.parameters["name"].orEmpty()) ?: throw ApiException.notFound("Image")
        call.response.cacheControl(CacheControl.MaxAge(maxAgeSeconds = 31_536_000, visibility = CacheControl.Visibility.Public))
        call.respondFile(file.toFile())
    }

    // Browsing works without an account; a token only adds the favorite flags.
    authenticate(AUTH_JWT, optional = true) {
        get("/api/listings") {
            val limit = (call.optionalLong("limit")?.toInt() ?: DEFAULT_PAGE).coerceIn(1, MAX_PAGE)
            val page = listings.search(call.listingQuery(), call.request.queryParameters["cursor"], limit, call.userIdOrNull())
            call.respond(page)
        }

        get("/api/listings/{id}") {
            call.respond(listings.get(call.longParam("id"), call.userIdOrNull()))
        }
    }

    authenticate(AUTH_JWT) {
        post("/api/listings") {
            val body = call.receive<CreateListingRequest>()
            Rules.validate(body).throwIfAny()
            call.respond(HttpStatusCode.Created, listings.create(call.userId(), body))
        }

        patch("/api/listings/{id}") {
            val id = call.longParam("id")
            requireOwner(listings, id)
            val body = call.receive<UpdateListingRequest>()
            Rules.validate(body).throwIfAny()
            call.respond(listings.update(id, body, call.userId()))
        }

        delete("/api/listings/{id}") {
            val id = call.longParam("id")
            requireOwner(listings, id)
            listings.delete(id).forEach(images::delete)
            call.respond(HttpStatusCode.NoContent)
        }

        post("/api/listings/{id}/photos") {
            val id = call.longParam("id")
            requireOwner(listings, id)
            if (listings.photoCount(id) >= Rules.MAX_PHOTOS) {
                throw ApiException.badRequest("A listing can have at most ${Rules.MAX_PHOTOS} photos")
            }
            var bytes: ByteArray? = null
            // Oversized bodies fail inside the multipart parser; StatusPages maps that to 413.
            call.receiveMultipart(formFieldLimit = ImageStore.MAX_BYTES.toLong() + 1).forEachPart { part ->
                if (part is PartData.FileItem && part.name == "photo" && bytes == null) {
                    bytes = part.provider().readRemaining(ImageStore.MAX_BYTES.toLong() + 1).readByteArray()
                }
                part.dispose()
            }
            val data = bytes ?: throw ApiException.badRequest("Missing 'photo' file part")
            if (data.size > ImageStore.MAX_BYTES) throw ApiException.tooLarge()
            val name = images.save(data)
            call.respond(HttpStatusCode.Created, listings.addPhoto(id, name, call.userId()))
        }

        get("/api/me/listings") {
            call.respond(listings.bySeller(call.userId()))
        }

        get("/api/me/favorites") {
            call.respond(listings.favorites(call.userId()))
        }

        put("/api/favorites/{listingId}") {
            val id = call.longParam("listingId")
            listings.get(id, null) // 404 for unknown listings
            listings.setFavorite(call.userId(), id, favorite = true)
            call.respond(HttpStatusCode.NoContent)
        }

        delete("/api/favorites/{listingId}") {
            listings.setFavorite(call.userId(), call.longParam("listingId"), favorite = false)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

private suspend fun io.ktor.server.routing.RoutingContext.requireOwner(listings: ListingRepository, id: Long) {
    if (listings.ownerOf(id) != call.userId()) throw ApiException.forbidden()
}

private fun ApplicationCall.listingQuery(): ListingQuery {
    val q = request.queryParameters
    fun <T : Enum<T>> enumOrNull(name: String, parse: (String) -> T): T? =
        q[name]?.let { runCatching { parse(it) }.getOrElse { throw ApiException.badRequest("Invalid $name") } }
    return ListingQuery(
        text = q["q"].orEmpty().take(100),
        category = enumOrNull("category") { Category.valueOf(it) },
        city = q["city"].orEmpty().take(40),
        minPriceKurus = optionalLong("minPrice"),
        maxPriceKurus = optionalLong("maxPrice"),
        sort = enumOrNull("sort") { SortOrder.valueOf(it) } ?: SortOrder.NEWEST,
    )
}
