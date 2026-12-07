package io.github.mstfmert.tezgah.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.room.withTransaction
import io.github.mstfmert.tezgah.data.local.FeedItemEntity
import io.github.mstfmert.tezgah.data.local.FeedRemoteKey
import io.github.mstfmert.tezgah.data.local.TezgahDatabase
import io.github.mstfmert.tezgah.data.local.toEntity
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.shared.ListingQuery
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Network + Room paging for the feed: pages are written to Room and the UI reads only from Room,
 * so the last results stay visible offline and after process death.
 */
@OptIn(ExperimentalPagingApi::class)
class FeedRemoteMediator(
    private val query: ListingQuery,
    private val api: TezgahApi,
    private val db: TezgahDatabase,
    private val now: () -> Long = System::currentTimeMillis,
    private val cacheTtlMs: Long = TimeUnit.MINUTES.toMillis(10),
) : RemoteMediator<Int, FeedItemEntity>() {

    private val dao = db.feedDao()
    private val key = query.cacheKey

    override suspend fun initialize(): InitializeAction {
        val remoteKey = dao.remoteKey(key)
        val fresh = remoteKey != null && now() - remoteKey.refreshedAt < cacheTtlMs
        return if (fresh) InitializeAction.SKIP_INITIAL_REFRESH else InitializeAction.LAUNCH_INITIAL_REFRESH
    }

    override suspend fun load(loadType: LoadType, state: PagingState<Int, FeedItemEntity>): MediatorResult {
        val cursor = when (loadType) {
            LoadType.REFRESH -> null

            LoadType.PREPEND -> return MediatorResult.Success(endOfPaginationReached = true)

            LoadType.APPEND -> {
                val remoteKey = dao.remoteKey(key) ?: return MediatorResult.Success(endOfPaginationReached = true)
                remoteKey.nextCursor ?: return MediatorResult.Success(endOfPaginationReached = true)
            }
        }

        return try {
            val page = api.listings(query, cursor, state.config.pageSize)
            db.withTransaction {
                val refreshedAt = if (loadType == LoadType.REFRESH) {
                    val keep = listOf(key, DEFAULT_KEY)
                    dao.clear(key)
                    dao.clearAllExcept(keep)
                    dao.clearKeysExcept(keep)
                    now()
                } else {
                    dao.remoteKey(key)?.refreshedAt ?: now()
                }
                val start = dao.maxPosition(key) + 1
                dao.insertAll(page.items.mapIndexed { i, item -> item.toEntity(key, start + i) })
                dao.upsertKey(FeedRemoteKey(key, page.nextCursor, refreshedAt))
            }
            MediatorResult.Success(endOfPaginationReached = page.nextCursor == null)
        } catch (e: IOException) {
            MediatorResult.Error(e)
        } catch (e: ApiError) {
            MediatorResult.Error(e)
        }
    }

    companion object {
        val DEFAULT_KEY = ListingQuery().cacheKey
    }
}
