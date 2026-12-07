package io.github.mstfmert.tezgah.domain

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.FakeUploads
import io.github.mstfmert.tezgah.MockApi
import io.github.mstfmert.tezgah.data.local.TezgahDatabase
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.repository.RecentlyViewed
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.respondJson
import io.github.mstfmert.tezgah.respondJsonText
import io.github.mstfmert.tezgah.session
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class UseCasesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val uploads = FakeUploads()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TezgahDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private var handler: (RecordedRequest) -> MockResponse = { error("Unexpected ${it.method} ${it.url}") }
    private val mock = MockApi(InMemorySessionStore(session())) { handler(it) }
    private val listings = ListingRepository(mock.api, db, uploads)
    private val catalogs by lazy { CatalogRepository(mock.api, temp.newFolder("catalog"), versionCode = 1) }
    private val recent by lazy { RecentlyViewed(PreferenceDataStoreFactory.create { temp.newFile("recent.preferences_pb").also { it.delete() } }) }

    @After
    fun tearDown() {
        db.close()
        mock.close()
    }

    private fun page(vararg items: ListingDto) = respondJson(ListingPage.serializer(), ListingPage(items.toList(), null))

    private fun error(status: Int, json: String = """{"code":"boom","message":"No"}""") = respondJsonText(json, status)

    // ---------- Publishing ----------

    private val complete by lazy {
        ListingDraft(
            photos = listOf(temp.newFile("1.jpg").absolutePath),
            title = "Masa lambası",
            description = "Az kullanıldı, çalışıyor",
            categoryId = "home.lighting",
            condition = ItemCondition.GOOD,
            price = "1.250",
            city = "İzmir",
        )
    }

    @Test
    fun `an incomplete draft is not sent and points at its first unfinished step`() = runTest {
        val result = PublishListingUseCase(listings, catalogs)(complete.copy(title = "", price = ""))

        assertThat(result).isInstanceOf(PublishResult.Invalid::class.java)
        result as PublishResult.Invalid
        assertThat(result.step).isEqualTo(1)
        assertThat(result.errors.map { it.field }).containsAtLeast("title", "price")
        assertThat(mock.requests).isEmpty()
    }

    @Test
    fun `a published draft sends its id as the idempotency key and queues its photos`() = runTest {
        handler = { respondJson(ListingDto.serializer(), listing("new-1"), 201) }

        val result = PublishListingUseCase(listings, catalogs)(complete)

        assertThat(result).isEqualTo(PublishResult.Published("new-1"))
        assertThat(mock.requests.single().headers["Idempotency-Key"]).isEqualTo(complete.id)
        assertThat(uploads.scheduled.single().first).isEqualTo("new-1")
    }

    @Test
    fun `field errors from the server send the seller back to the earliest step involved`() = runTest {
        handler = {
            error(422, """{"code":"validation_failed","message":"Check","fields":[{"field":"city","rule":"REQUIRED"},{"field":"title","rule":"TOO_SHORT"}]}""")
        }

        val result = PublishListingUseCase(listings, catalogs)(complete)

        assertThat(result).isEqualTo(
            PublishResult.Invalid(listOf(FieldError("city", FieldError.Rule.REQUIRED), FieldError("title", FieldError.Rule.TOO_SHORT)), step = 1),
        )
    }

    @Test
    fun `a server failure without field errors is thrown for the screen to report`() = runTest {
        handler = { error(503) }

        val e = assertThrows(ApiError::class.java) { runBlocking { PublishListingUseCase(listings, catalogs)(complete) } }

        assertThat(e.status).isEqualTo(503)
        assertThat(uploads.scheduled).isEmpty()
    }

    // ---------- Similar listings ----------

    @Test
    fun `similar listings leave out the listing itself and borrow from the department when few`() = runTest {
        val self = listing("self") // home.lighting
        handler = { request ->
            when (request.url.queryParameter("category")) {
                "home.lighting" -> page(self, listing("a"))
                "home" -> page(listing("b"), listing("a"), self, listing("c"))
                else -> error(400)
            }
        }

        val similar = GetSimilarListingsUseCase(listings, catalogs)(self)

        assertThat(similar.map { it.id }).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `a busy category does not ask its department`() = runTest {
        handler = { page(listing("a"), listing("b"), listing("c")) }

        GetSimilarListingsUseCase(listings, catalogs)(listing("self"))

        assertThat(mock.requests.map { it.url.queryParameter("category") }).containsExactly("home.lighting")
    }

    @Test
    fun `the similar shelf is empty rather than failing`() = runTest {
        handler = { error(500) }
        assertThat(GetSimilarListingsUseCase(listings, catalogs)(listing("self"))).isEmpty()
    }

    // ---------- Home rails ----------

    @Test
    fun `rails are loaded for the city and thin or failing ones are left out`() = runTest {
        val three = arrayOf(listing("1"), listing("2"), listing("3"))
        handler = { request ->
            when (request.url.queryParameter("category")) {
                "electronics.phones", "electronics", "fashion" -> page(*three)
                "home" -> error(500)
                else -> page(listing("1"), listing("2")) // the budget rail: too thin to show
            }
        }

        val rails = GetHomeRailsUseCase(listings)("İzmir")

        assertThat(rails.map { it.kind }).containsExactly(RailKind.PHONES, RailKind.TECH, RailKind.FASHION).inOrder()
        assertThat(rails.all { it.query.city == "İzmir" }).isTrue()
        assertThat(mock.requests.map { it.url.queryParameter("city") }.toSet()).containsExactly("İzmir")
        assertThat(mock.requests.single { it.url.queryParameter("category") == null }.url.queryParameter("maxPrice")).isEqualTo("200000")
    }

    // ---------- One listing ----------

    @Test
    fun `a listing that is gone is also removed from recently viewed`() = runTest {
        recent.record(listing("gone"))
        handler = { error(404, """{"code":"not_found","message":"Gone"}""") }

        assertThrows(ApiError::class.java) { runBlocking { GetListingUseCase(listings, recent)("gone") } }

        assertThat(recent.items.first()).isEmpty()
    }

    @Test
    fun `a temporary failure keeps the listing in recently viewed`() = runTest {
        recent.record(listing("here"))
        handler = { error(500) }

        assertThrows(ApiError::class.java) { runBlocking { GetListingUseCase(listings, recent)("here") } }

        assertThat(recent.items.first().map { it.id }).containsExactly("here")
    }
}
