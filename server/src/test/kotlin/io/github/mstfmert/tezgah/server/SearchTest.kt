package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.ListingPage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLParameter
import org.junit.Test

class SearchTest {
    private suspend fun HttpClient.titles(query: String): List<String> =
        get("/api/listings?$query").body<ListingPage>().items.map { it.title }

    @Test
    fun textSearchIgnoresCaseAndTurkishAccents() = serverTest { env ->
        val s = env.client.register()
        env.client.createListing(s.token, listingRequest(title = "Buharlı ütü, az kullanılmış"))
        env.client.createListing(s.token, listingRequest(title = "IŞIKLI AYNA modeli", description = "Banyo için şık bir ayna."))
        env.client.createListing(s.token, listingRequest(title = "Çalışma masası"))

        assertThat(env.client.titles("q=utu")).containsExactly("Buharlı ütü, az kullanılmış")
        assertThat(env.client.titles("q=${"ışıklı".encodeURLParameter()}")).containsExactly("IŞIKLI AYNA modeli")
        assertThat(env.client.titles("q=isikli")).containsExactly("IŞIKLI AYNA modeli")
        // Every term must match, in title or description.
        assertThat(env.client.titles("q=ayna%20banyo")).containsExactly("IŞIKLI AYNA modeli")
        assertThat(env.client.titles("q=ayna%20masa")).isEmpty()
    }

    @Test
    fun wildcardsInTheQueryAreLiteral() = serverTest { env ->
        val s = env.client.register()
        env.client.createListing(s.token, listingRequest(title = "Herhangi bir ilan"))
        assertThat(env.client.titles("q=%25")).hasSize(1) // "%" is stripped, so the query is empty
        assertThat(env.client.titles("q=a%25z")).isEmpty() // and never acts as a wildcard
    }

    @Test
    fun filtersByCategoryCityAndPrice() = serverTest { env ->
        val s = env.client.register()
        env.client.createListing(s.token, listingRequest(title = "Ucuz kitap seti", category = Category.BOOKS, priceKurus = 5_000, city = "İzmir"))
        env.client.createListing(s.token, listingRequest(title = "Pahalı kitap seti", category = Category.BOOKS, priceKurus = 90_000, city = "Ankara"))
        env.client.createListing(s.token, listingRequest(title = "Telefon kılıfı", category = Category.ELECTRONICS, priceKurus = 5_000, city = "İzmir"))

        assertThat(env.client.titles("category=BOOKS")).containsExactly("Ucuz kitap seti", "Pahalı kitap seti")
        assertThat(env.client.titles("city=IZMIR")).containsExactly("Ucuz kitap seti", "Telefon kılıfı")
        assertThat(env.client.titles("category=BOOKS&maxPrice=10000")).containsExactly("Ucuz kitap seti")
        assertThat(env.client.titles("minPrice=10000")).containsExactly("Pahalı kitap seti")
    }

    @Test
    fun sortsByPriceBothWays() = serverTest { env ->
        val s = env.client.register()
        listOf(300L, 100L, 200L).forEach { env.client.createListing(s.token, listingRequest(title = "Ürün fiyatı $it", priceKurus = it * 100)) }
        assertThat(env.client.titles("sort=PRICE_ASC")).containsExactly("Ürün fiyatı 100", "Ürün fiyatı 200", "Ürün fiyatı 300").inOrder()
        assertThat(env.client.titles("sort=PRICE_DESC")).containsExactly("Ürün fiyatı 300", "Ürün fiyatı 200", "Ürün fiyatı 100").inOrder()
    }

    @Test
    fun cursorPagingVisitsEveryListingOnceEvenWithTies() = serverTest { env ->
        val s = env.client.register()
        // 11 listings, many sharing a price, so the id tiebreaker matters.
        val created = (1..11).map { env.client.createListing(s.token, listingRequest(title = "İlan numarası $it", priceKurus = (it % 3) * 1000L)).id }

        for (sort in listOf("NEWEST", "PRICE_ASC", "PRICE_DESC")) {
            val seen = mutableListOf<Long>()
            var cursor: String? = null
            var pages = 0
            do {
                val url = "/api/listings?sort=$sort&limit=4" + (cursor?.let { "&cursor=$it" } ?: "")
                val page = env.client.get(url).body<ListingPage>()
                seen += page.items.map { it.id }
                cursor = page.nextCursor
                pages++
            } while (cursor != null)
            assertThat(pages).isEqualTo(3)
            assertThat(seen).containsExactlyElementsIn(created)
            assertThat(seen.toSet()).hasSize(seen.size)
        }
    }

    @Test
    fun badParametersAreRejected() = serverTest { env ->
        assertThat(env.client.get("/api/listings?cursor=nonsense").status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.client.get("/api/listings?sort=RANDOM").status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.client.get("/api/listings?category=CARS").status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.client.get("/api/listings?minPrice=ten").status).isEqualTo(HttpStatusCode.BadRequest)
    }
}
