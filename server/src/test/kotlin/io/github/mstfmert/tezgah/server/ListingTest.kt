package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.PriceHintDto
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.Test

class ListingTest {
    @Test
    fun `create a listing with attributes and read it back signed out`() = serverTest { env ->
        val seller = env.register("Ayşe")
        val created = env.createListing(seller.token, listingRequest(attributes = mapOf("bike_type" to "mountain", "wheel_size" to "26\"")))
        assertThat(created.id).hasLength(36)
        assertThat(created.seller.displayName).isEqualTo("Ayşe")
        assertThat(created.status).isEqualTo(ListingStatus.ACTIVE)

        val fetched = env.client.get("/api/v1/listings/${created.id}").body<ListingDto>()
        assertThat(fetched.attributes).containsExactly("bike_type", "mountain", "wheel_size", "26\"")
        assertThat(fetched.district).isEqualTo("Kadıköy")
        assertThat(fetched.isFavorite).isFalse()
    }

    @Test
    fun `invalid category and attributes are rejected field by field`() = serverTest { env ->
        val seller = env.register()
        val response = env.client.post("/api/v1/listings") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(listingRequest(categoryId = "electronics.phones", attributes = mapOf("phone_brand" to "nokia-x", "screen_inch" to "6")))
        }
        assertThat(response.status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(response.body<ErrorResponse>().fields.map { it.field }).containsExactly(
            "attributes.phone_brand",
            "attributes.screen_inch",
            "attributes.model",
            "attributes.storage_gb",
        )
        val regulated = env.client.post("/api/v1/listings") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(listingRequest(categoryId = "vehicles.cars", attributes = emptyMap()))
        }
        assertThat(regulated.body<ErrorResponse>().fields.map { it.field }).containsExactly("categoryId")
    }

    @Test
    fun `a retried create with the same idempotency key returns the first listing`() = serverTest { env ->
        val seller = env.register()
        suspend fun post() = env.client.post("/api/v1/listings") {
            bearerAuth(seller.token)
            header("Idempotency-Key", "draft-123")
            contentType(ContentType.Application.Json)
            setBody(listingRequest())
        }
        val first = post()
        val retry = post()
        assertThat(first.status).isEqualTo(HttpStatusCode.Created)
        assertThat(retry.status).isEqualTo(HttpStatusCode.OK)
        assertThat(retry.body<ListingDto>().id).isEqualTo(first.body<ListingDto>().id)
        assertThat(env.services.db.read { queryOne("SELECT count(*) FROM listings") { it.getInt(1) } }).isEqualTo(1)
    }

    @Test
    fun `only the owner can edit or delete`() = serverTest { env ->
        val seller = env.register()
        val other = env.register()
        val listing = env.createListing(seller.token)
        val patch = env.client.patch("/api/v1/listings/${listing.id}") {
            bearerAuth(other.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateListingRequest(priceKurus = 1))
        }
        assertThat(patch.status).isEqualTo(HttpStatusCode.Forbidden)
        assertThat(env.client.delete("/api/v1/listings/${listing.id}") { bearerAuth(other.token) }.status).isEqualTo(HttpStatusCode.Forbidden)
        assertThat(env.client.delete("/api/v1/listings/${listing.id}").status).isEqualTo(HttpStatusCode.Unauthorized)
    }

    @Test
    fun `owner edits price and marks as sold, but can't set other statuses`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        suspend fun patch(body: UpdateListingRequest) = env.client.patch("/api/v1/listings/${listing.id}") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        val updated = patch(UpdateListingRequest(priceKurus = 90_000, status = ListingStatus.SOLD)).body<ListingDto>()
        assertThat(updated.priceKurus).isEqualTo(90_000)
        assertThat(updated.status).isEqualTo(ListingStatus.SOLD)
        assertThat(patch(UpdateListingRequest(status = ListingStatus.UNDER_REVIEW)).status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(patch(UpdateListingRequest(status = ListingStatus.REMOVED)).status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(patch(UpdateListingRequest(attributes = mapOf("wheel_size" to "26\""))).status).isEqualTo(HttpStatusCode.UnprocessableEntity)
    }

    @Test
    fun `a reserved listing stays in the feed and can be released`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        suspend fun setStatus(status: ListingStatus) = env.client.patch("/api/v1/listings/${listing.id}") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateListingRequest(status = status))
        }.body<ListingDto>()
        assertThat(setStatus(ListingStatus.RESERVED).status).isEqualTo(ListingStatus.RESERVED)
        val feed = env.client.get("/api/v1/listings").body<ListingPage>().items
        assertThat(feed.single { it.id == listing.id }.status).isEqualTo(ListingStatus.RESERVED)
        assertThat(setStatus(ListingStatus.ACTIVE).status).isEqualTo(ListingStatus.ACTIVE)
    }

    @Test
    fun `deleted listings disappear for everyone`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        assertThat(env.client.delete("/api/v1/listings/${listing.id}") { bearerAuth(seller.token) }.status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.client.get("/api/v1/listings/${listing.id}").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.get("/api/v1/me/listings") { bearerAuth(seller.token) }.body<List<ListingDto>>()).isEmpty()
        assertThat(env.client.delete("/api/v1/listings/${listing.id}") { bearerAuth(seller.token) }.status).isEqualTo(HttpStatusCode.NotFound)
    }

    @Test
    fun `favorites toggle, count and show on the listing`() = serverTest { env ->
        val seller = env.register()
        val buyer = env.register()
        val listing = env.createListing(seller.token)
        repeat(2) { assertThat(env.client.put("/api/v1/favorites/${listing.id}") { bearerAuth(buyer.token) }.status).isEqualTo(HttpStatusCode.NoContent) }

        val seen = env.client.get("/api/v1/listings/${listing.id}") { bearerAuth(buyer.token) }.body<ListingDto>()
        assertThat(seen.isFavorite).isTrue()
        assertThat(seen.favoriteCount).isEqualTo(1)
        assertThat(env.client.get("/api/v1/me/favorites") { bearerAuth(buyer.token) }.body<List<ListingDto>>().map { it.id }).containsExactly(listing.id)

        env.client.delete("/api/v1/favorites/${listing.id}") { bearerAuth(buyer.token) }
        assertThat(env.client.get("/api/v1/listings/${listing.id}").body<ListingDto>().favoriteCount).isEqualTo(0)
        assertThat(env.client.put("/api/v1/favorites/00000000-0000-7000-8000-000000000000") { bearerAuth(buyer.token) }.status).isEqualTo(HttpStatusCode.NotFound)
    }

    @Test
    fun `price hint needs at least three similar listings`() = serverTest { env ->
        val seller = env.register()
        suspend fun hint() = env.client.get("/api/v1/price-hint?category=sports.bikes").body<PriceHintDto>()
        env.createListing(seller.token, listingRequest(priceKurus = 100_000))
        assertThat(hint().medianKurus).isNull()
        env.createListing(seller.token, listingRequest(priceKurus = 200_000))
        env.createListing(seller.token, listingRequest(priceKurus = 300_000))
        env.createListing(seller.token, listingRequest(priceKurus = 900_000))
        val hint = hint()
        assertThat(hint.sampleSize).isEqualTo(4)
        assertThat(hint.lowKurus).isEqualTo(100_000)
        assertThat(hint.medianKurus).isEqualTo(200_000)
        assertThat(hint.highKurus).isEqualTo(300_000)
        assertThat(env.client.get("/api/v1/price-hint?category=nope").status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun `malformed ids are not found, not server errors`() = serverTest { env ->
        assertThat(env.client.get("/api/v1/listings/123").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.get("/api/v1/listings/not-a-uuid-at-all-not-a-uuid-at-all1").status).isEqualTo(HttpStatusCode.NotFound)
    }
}
