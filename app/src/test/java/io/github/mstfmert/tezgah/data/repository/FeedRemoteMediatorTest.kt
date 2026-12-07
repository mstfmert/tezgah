package io.github.mstfmert.tezgah.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingConfig
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.MockApi
import io.github.mstfmert.tezgah.data.local.FeedItemEntity
import io.github.mstfmert.tezgah.data.local.FeedRemoteKey
import io.github.mstfmert.tezgah.data.local.TezgahDatabase
import io.github.mstfmert.tezgah.data.local.toEntity
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.respondJson
import io.github.mstfmert.tezgah.respondJsonText
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalPagingApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class FeedRemoteMediatorTest {
    private lateinit var db: TezgahDatabase
    private val emptyState = PagingState<Int, FeedItemEntity>(emptyList(), null, PagingConfig(pageSize = 2), 0)
    private var clock = 1_000_000L

    /** Pages served by the fake server, keyed by cursor (null = first page). */
    private val pages = mutableMapOf<String?, ListingPage>()
    private var failWith: HttpStatusCode? = null
    private val mock = MockApi(InMemorySessionStore()) { request ->
        failWith?.let { return@MockApi respondJsonText("""{"code":"boom","message":"Server error"}""", it) }
        respondJson(ListingPage.serializer(), pages.getValue(request.url.parameters["cursor"]))
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TezgahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    private fun mediator(query: ListingQuery = ListingQuery()) =
        FeedRemoteMediator(query, mock.api, db, now = { clock }, cacheTtlMs = TimeUnit.MINUTES.toMillis(10))

    private suspend fun cached(query: ListingQuery = ListingQuery()): List<Long> =
        db.query("SELECT listingId FROM feed_items WHERE queryKey = ? ORDER BY position", arrayOf(query.cacheKey)).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }

    @Test
    fun `refresh then append writes pages in order and follows the cursor`() = runTest {
        pages[null] = ListingPage(listOf(listing(9), listing(8)), "8_8")
        pages["8_8"] = ListingPage(listOf(listing(7)), null)
        val mediator = mediator()

        val first = mediator.load(LoadType.REFRESH, emptyState)
        val second = mediator.load(LoadType.APPEND, emptyState)

        assertThat((first as RemoteMediator.MediatorResult.Success).endOfPaginationReached).isFalse()
        assertThat((second as RemoteMediator.MediatorResult.Success).endOfPaginationReached).isTrue()
        assertThat(cached()).containsExactly(9L, 8L, 7L).inOrder()
        assertThat(mock.requests.map { it.url.parameters["cursor"] }).containsExactly(null, "8_8").inOrder()
    }

    @Test
    fun `append after the last page does not call the server`() = runTest {
        pages[null] = ListingPage(listOf(listing(1)), null)
        val mediator = mediator()
        mediator.load(LoadType.REFRESH, emptyState)

        val result = mediator.load(LoadType.APPEND, emptyState)

        assertThat((result as RemoteMediator.MediatorResult.Success).endOfPaginationReached).isTrue()
        assertThat(mock.requests).hasSize(1)
    }

    @Test
    fun `refresh replaces stale rows and drops other searches but keeps the default feed`() = runTest {
        val search = ListingQuery(text = "lamba")
        val other = ListingQuery(category = Category.BOOKS)
        db.feedDao().insertAll(listOf(listing(50).toEntity(search.cacheKey, 0), listing(60).toEntity(other.cacheKey, 0), listing(70).toEntity(ListingQuery().cacheKey, 0)))
        pages[null] = ListingPage(listOf(listing(51)), null)

        mediator(search).load(LoadType.REFRESH, emptyState)

        assertThat(cached(search)).containsExactly(51L)
        assertThat(cached(other)).isEmpty()
        assertThat(cached(ListingQuery())).containsExactly(70L)
    }

    @Test
    fun `a fresh cache skips the first network refresh, an old one does not`() = runTest {
        val key = ListingQuery().cacheKey
        db.feedDao().upsertKey(FeedRemoteKey(key, null, refreshedAt = clock))
        assertThat(mediator().initialize()).isEqualTo(RemoteMediator.InitializeAction.SKIP_INITIAL_REFRESH)

        clock += TimeUnit.MINUTES.toMillis(11)
        assertThat(mediator().initialize()).isEqualTo(RemoteMediator.InitializeAction.LAUNCH_INITIAL_REFRESH)
    }

    @Test
    fun `server errors are reported and the cache is left alone`() = runTest {
        db.feedDao().insertAll(listOf(listing(5).toEntity(ListingQuery().cacheKey, 0)))
        failWith = HttpStatusCode.InternalServerError

        val result = mediator().load(LoadType.REFRESH, emptyState)

        assertThat(result).isInstanceOf(RemoteMediator.MediatorResult.Error::class.java)
        assertThat(cached()).containsExactly(5L)
    }
}
