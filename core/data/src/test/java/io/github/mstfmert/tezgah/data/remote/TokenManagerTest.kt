package io.github.mstfmert.tezgah.data.remote

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.NOW
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.refreshed
import io.github.mstfmert.tezgah.session
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test

class TokenManagerTest {
    private var refreshCalls = 0

    @Test
    fun `a token far from expiry is used as is`() = runTest {
        val manager = TokenManager(InMemorySessionStore(session()), refresher = {
            refreshCalls++
            refreshed("x")
        }, now = { NOW })
        assertThat(manager.accessToken()).isEqualTo("access-1")
        assertThat(refreshCalls).isEqualTo(0)
    }

    @Test
    fun `a token about to expire is refreshed first and the new pair is saved`() = runTest {
        val store = InMemorySessionStore(session(expiresAt = NOW + 30_000))
        val manager = TokenManager(store, refresher = {
            refreshCalls++
            refreshed("access-2")
        }, now = { NOW })

        assertThat(manager.accessToken()).isEqualTo("access-2")
        assertThat(store.current()?.refreshToken).isEqualTo("refresh-next")
        assertThat(store.current()?.displayName).isEqualTo("Ayşe")
    }

    @Test
    fun `parallel failures share one refresh, because a reused refresh token revokes the session`() = runTest {
        val store = InMemorySessionStore(session())
        val manager = TokenManager(store, refresher = {
            delay(10)
            refreshCalls++
            refreshed("access-2")
        }, now = { NOW })

        val tokens = List(5) { async { manager.refresh("access-1") } }.awaitAll()

        assertThat(tokens.toSet()).containsExactly("access-2")
        assertThat(refreshCalls).isEqualTo(1)
    }

    @Test
    fun `a refresh the server rejects clears the session`() = runTest {
        val store = InMemorySessionStore(session())
        val manager = TokenManager(store, refresher = { throw ApiError(401, "session_revoked", "No") }, now = { NOW })

        assertThat(manager.refresh("access-1")).isNull()
        assertThat(store.current()).isNull()
    }

    @Test
    fun `a network failure during refresh keeps the session for the next try`() = runTest {
        val store = InMemorySessionStore(session())
        val manager = TokenManager(store, refresher = { throw ApiError(503, "http_503", "Down") }, now = { NOW })

        assertThrows(ApiError::class.java) { runBlocking { manager.refresh("access-1") } }
        assertThat(store.current()).isNotNull()
    }

    @Test
    fun `signed out means no token and no refresh`() = runTest {
        val manager = TokenManager(InMemorySessionStore(), refresher = {
            refreshCalls++
            refreshed("x")
        }, now = { NOW })
        assertThat(manager.accessToken()).isNull()
        assertThat(refreshCalls).isEqualTo(0)
    }
}
