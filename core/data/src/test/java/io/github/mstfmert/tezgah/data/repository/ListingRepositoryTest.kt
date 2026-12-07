package io.github.mstfmert.tezgah.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.FakeUploads
import io.github.mstfmert.tezgah.MockApi
import io.github.mstfmert.tezgah.data.local.TezgahDatabase
import io.github.mstfmert.tezgah.data.local.toEntity
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.respondJson
import io.github.mstfmert.tezgah.respondJsonText
import io.github.mstfmert.tezgah.session
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class ListingRepositoryTest {
    private lateinit var db: TezgahDatabase
    private val uploads = FakeUploads()
    private var favoriteFails = false
    private val mock = MockApi(InMemorySessionStore(session())) { request ->
        when {
            request.url.encodedPath.startsWith("/api/v1/favorites") ->
                if (favoriteFails) {
                    respondJsonText("""{"code":"boom","message":"No"}""", HttpStatusCode.InternalServerError)
                } else {
                    respond("", HttpStatusCode.NoContent)
                }

            request.method == HttpMethod.Post && request.url.encodedPath == "/api/v1/listings" ->
                respondJson(ListingDto.serializer(), listing("l42"), HttpStatusCode.Created)

            else -> error("Unexpected ${request.method.value} ${request.url}")
        }
    }
    private lateinit var repository: ListingRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TezgahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ListingRepository(mock.api, db, uploads)
        kotlinx.coroutines.runBlocking { db.feedDao().insertAll(listOf(listing("l3").toEntity(ListingQuery().cacheKey, 0))) }
    }

    @After
    fun tearDown() = db.close()

    private fun cachedFavorite(id: String): Boolean =
        db.query("SELECT isFavorite FROM feed_items WHERE listingId = ?", arrayOf(id)).use {
            it.moveToFirst()
            it.getInt(0) == 1
        }

    @Test
    fun `favorite shows instantly and stays when the server agrees`() = runTest {
        repository.setFavorite("l3", true)
        assertThat(cachedFavorite("l3")).isTrue()
    }

    @Test
    fun `favorite rolls back when the server refuses`() = runTest {
        favoriteFails = true

        assertThrows(ApiError::class.java) { kotlinx.coroutines.runBlocking { repository.setFavorite("l3", true) } }

        assertThat(cachedFavorite("l3")).isFalse()
    }

    @Test
    fun `publishing schedules the photos and tells the feed to reload`() = runTest {
        val photo = File.createTempFile("photo", ".jpg")
        repository.feedChanges.test {
            val created = repository.create(CreateListingRequest("Masa lambası", "Az kullanıldı, temiz", 250_00, "home.lighting", ItemCondition.GOOD, "İzmir"), listOf(photo), draftId = "draft-1")

            assertThat(created.id).isEqualTo("l42")
            assertThat(uploads.scheduled.single()).isEqualTo("l42" to listOf(photo))
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        photo.delete()
    }

    @Test
    fun `feed reloads when a listing's photos finish uploading`() = runTest {
        uploads.pending.value = setOf("l42")
        repository.feedChanges.test {
            expectNoEvents()
            uploads.pending.value = emptySet()
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
