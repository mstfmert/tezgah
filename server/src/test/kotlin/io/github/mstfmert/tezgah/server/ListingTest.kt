package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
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
    fun creatingAListingNeedsAnAccount() = serverTest { env ->
        val response = env.client.post("/api/listings") {
            contentType(ContentType.Application.Json)
            setBody(listingRequest())
        }
        assertThat(response.status).isEqualTo(HttpStatusCode.Unauthorized)
    }

    @Test
    fun createAndReadBackWithoutSignIn() = serverTest { env ->
        val seller = env.client.register("Mehmet")
        val created = env.client.createListing(seller.token, listingRequest(title = "  Kamp sandalyesi  "))
        assertThat(created.title).isEqualTo("Kamp sandalyesi")
        assertThat(created.sellerName).isEqualTo("Mehmet")
        assertThat(created.status).isEqualTo(ListingStatus.ACTIVE)

        val fetched = env.client.get("/api/listings/${created.id}").body<ListingDto>()
        assertThat(fetched).isEqualTo(created)
    }

    @Test
    fun invalidListingIsRejectedWithFieldErrors() = serverTest { env ->
        val seller = env.client.register()
        val response = env.client.post("/api/listings") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(listingRequest(title = "abc", priceKurus = -5))
        }
        assertThat(response.status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(response.body<ErrorResponse>().fields.map { it.field }).containsExactly("title", "price")
    }

    @Test
    fun unknownListingIs404() = serverTest { env ->
        assertThat(env.client.get("/api/listings/999").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.get("/api/listings/abc").status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun onlyTheOwnerCanEditOrDelete() = serverTest { env ->
        val owner = env.client.register()
        val stranger = env.client.register()
        val listing = env.client.createListing(owner.token)

        val edit = env.client.patch("/api/listings/${listing.id}") {
            bearerAuth(stranger.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateListingRequest(priceKurus = 1))
        }
        assertThat(edit.status).isEqualTo(HttpStatusCode.Forbidden)
        assertThat(env.client.delete("/api/listings/${listing.id}") { bearerAuth(stranger.token) }.status)
            .isEqualTo(HttpStatusCode.Forbidden)
    }

    @Test
    fun markingSoldHidesFromFeedButKeepsInMyListings() = serverTest { env ->
        val owner = env.client.register()
        val listing = env.client.createListing(owner.token)

        val updated = env.client.patch("/api/listings/${listing.id}") {
            bearerAuth(owner.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateListingRequest(priceKurus = 90_000, status = ListingStatus.SOLD))
        }.body<ListingDto>()
        assertThat(updated.priceKurus).isEqualTo(90_000)
        assertThat(updated.status).isEqualTo(ListingStatus.SOLD)

        assertThat(env.client.get("/api/listings").body<ListingPage>().items).isEmpty()
        val mine = env.client.get("/api/me/listings") { bearerAuth(owner.token) }.body<List<ListingDto>>()
        assertThat(mine.map { it.id }).containsExactly(listing.id)
    }

    @Test
    fun editingTheTitleUpdatesSearch() = serverTest { env ->
        val owner = env.client.register()
        val listing = env.client.createListing(owner.token, listingRequest(title = "Eski başlık burada"))
        env.client.patch("/api/listings/${listing.id}") {
            bearerAuth(owner.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateListingRequest(title = "Yepyeni gitar"))
        }
        assertThat(env.client.get("/api/listings?q=gitar").body<ListingPage>().items).hasSize(1)
        assertThat(env.client.get("/api/listings?q=eski").body<ListingPage>().items).isEmpty()
    }

    @Test
    fun deleteRemovesListingAndItsPhotoFiles() = serverTest { env ->
        val owner = env.client.register()
        val listing = env.client.createListing(owner.token)
        val withPhoto = env.client.uploadPhoto(owner.token, listing.id, FAKE_JPEG).body<ListingDto>()
        val photoUrl = withPhoto.photoUrls.single()
        assertThat(env.client.get(photoUrl).status).isEqualTo(HttpStatusCode.OK)

        assertThat(env.client.delete("/api/listings/${listing.id}") { bearerAuth(owner.token) }.status)
            .isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.client.get("/api/listings/${listing.id}").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.get(photoUrl).status).isEqualTo(HttpStatusCode.NotFound)
    }

    @Test
    fun favoritesAreIdempotentAndShowInTheFeed() = serverTest { env ->
        val seller = env.client.register()
        val buyer = env.client.register()
        val listing = env.client.createListing(seller.token)

        repeat(2) {
            assertThat(env.client.put("/api/favorites/${listing.id}") { bearerAuth(buyer.token) }.status)
                .isEqualTo(HttpStatusCode.NoContent)
        }
        val favorites = env.client.get("/api/me/favorites") { bearerAuth(buyer.token) }.body<List<ListingDto>>()
        assertThat(favorites.map { it.id }).containsExactly(listing.id)
        assertThat(favorites.single().isFavorite).isTrue()

        val buyerFeed = env.client.get("/api/listings") { bearerAuth(buyer.token) }.body<ListingPage>()
        assertThat(buyerFeed.items.single().isFavorite).isTrue()
        val anonymousFeed = env.client.get("/api/listings").body<ListingPage>()
        assertThat(anonymousFeed.items.single().isFavorite).isFalse()

        repeat(2) { env.client.delete("/api/favorites/${listing.id}") { bearerAuth(buyer.token) } }
        assertThat(env.client.get("/api/me/favorites") { bearerAuth(buyer.token) }.body<List<ListingDto>>()).isEmpty()
    }

    @Test
    fun favoritingUnknownListingIs404() = serverTest { env ->
        val user = env.client.register()
        assertThat(env.client.put("/api/favorites/12345") { bearerAuth(user.token) }.status).isEqualTo(HttpStatusCode.NotFound)
    }
}
