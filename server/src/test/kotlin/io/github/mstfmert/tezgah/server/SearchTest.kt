package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ListingPage
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLParameter
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class SearchTest {
    private suspend fun TestEnv.titles(query: String, token: String? = null): List<String> {
        val response = client.get("/api/v1/listings?$query") { token?.let { bearerAuth(it) } }
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        return response.body<ListingPage>().items.map { it.title }
    }

    private suspend fun TestEnv.seed(): String {
        val seller = register()
        createListing(seller.token, listingRequest("Çamaşır makinesi 9 kg", categoryId = "appliances.large", city = "İzmir", district = "Bornova",
            attributes = mapOf("appliance_type" to "washer", "appliance_brand" to "arcelik"), priceKurus = 800_000))
        clock.advance(1.seconds)
        createListing(seller.token, listingRequest("iPhone 13 telefon", categoryId = "electronics.phones", city = "İstanbul",
            attributes = mapOf("phone_brand" to "apple", "model" to "iPhone 13", "storage_gb" to "128 GB"), priceKurus = 2_000_000))
        clock.advance(1.seconds)
        createListing(seller.token, listingRequest("Galaxy S22 telefonlar", categoryId = "electronics.phones", city = "ISPARTA",
            attributes = mapOf("phone_brand" to "samsung", "model" to "S22", "storage_gb" to "256 GB"), priceKurus = 1_500_000))
        clock.advance(1.seconds)
        createListing(seller.token, listingRequest("Dağ bisikleti", city = "İstanbul"))
        return seller.token
    }

    @Test
    fun `turkish words match with or without turkish letters and with suffixes`() = serverTest { env ->
        env.seed()
        assertThat(env.titles("q=camasir")).containsExactly("Çamaşır makinesi 9 kg")
        assertThat(env.titles("q=ÇAMAŞIR")).containsExactly("Çamaşır makinesi 9 kg")
        assertThat(env.titles("q=telefon")).containsExactly("Galaxy S22 telefonlar", "iPhone 13 telefon").inOrder()
        assertThat(env.titles("q=bisiklet")).containsExactly("Dağ bisikleti")
        assertThat(env.titles("q=makine 9")).containsExactly("Çamaşır makinesi 9 kg")
    }

    @Test
    fun `attribute labels are searchable`() = serverTest { env ->
        env.seed()
        assertThat(env.titles("q=arcelik")).containsExactly("Çamaşır makinesi 9 kg")
        assertThat(env.titles("q=apple")).containsExactly("iPhone 13 telefon")
    }

    @Test
    fun `query operators can't break or widen the search`() = serverTest { env ->
        env.seed()
        for (q in listOf("a:* | !b", "' OR 1=1 --", "&&&", "(telefon", "telefon:*&!", "ve")) {
            assertThat(env.client.get("/api/v1/listings?q=${q.encodeURLParameter()}").status).isEqualTo(HttpStatusCode.OK)
        }
        assertThat(env.titles("q=${"' OR 1=1 --".encodeURLParameter()}")).isEmpty()
    }

    @Test
    fun `city filter ignores case and turkish letters, category includes subcategories`() = serverTest { env ->
        env.seed()
        assertThat(env.titles("city=istanbul")).containsExactly("Dağ bisikleti", "iPhone 13 telefon").inOrder()
        assertThat(env.titles("city=Isparta")).containsExactly("Galaxy S22 telefonlar")
        assertThat(env.titles("city=izmir&district=BORNOVA")).containsExactly("Çamaşır makinesi 9 kg")
        assertThat(env.titles("category=electronics")).containsExactly("Galaxy S22 telefonlar", "iPhone 13 telefon").inOrder()
        assertThat(env.client.get("/api/v1/listings?category=nope").status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun `attribute filters apply only to the category's filterable attributes`() = serverTest { env ->
        env.seed()
        assertThat(env.titles("category=electronics.phones&a.phone_brand=apple")).containsExactly("iPhone 13 telefon")
        assertThat(env.titles("category=electronics&a.storage_gb=${"256 GB".encodeURLParameter()}")).containsExactly("Galaxy S22 telefonlar")
        // Not filterable for phones (color) or no category: ignored instead of erroring.
        assertThat(env.titles("category=electronics.phones&a.color=red")).hasSize(2)
        assertThat(env.titles("a.phone_brand=apple")).hasSize(4)
    }

    @Test
    fun `price range and sorting`() = serverTest { env ->
        env.seed()
        assertThat(env.titles("minPrice=1000000&maxPrice=2000000&sort=PRICE_ASC")).containsExactly("Galaxy S22 telefonlar", "iPhone 13 telefon").inOrder()
        assertThat(env.titles("sort=PRICE_DESC").first()).isEqualTo("iPhone 13 telefon")
        assertThat(env.client.get("/api/v1/listings?sort=RANDOM").status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.client.get("/api/v1/listings?minPrice=-5").status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun `keyset paging returns every listing exactly once in every sort order`() = serverTest { env ->
        val seller = env.register()
        repeat(25) { i ->
            env.createListing(seller.token, listingRequest("Bisiklet numara $i", priceKurus = ((i % 5) * 10_000).toLong()))
            if (i % 3 == 0) env.clock.advance(1.seconds) // some listings share a timestamp: the id breaks ties
        }
        for (sort in listOf("NEWEST", "PRICE_ASC", "PRICE_DESC")) {
            val seen = mutableListOf<String>()
            var cursor: String? = null
            do {
                val page = env.client.get("/api/v1/listings?sort=$sort&limit=7${cursor?.let { "&cursor=$it" }.orEmpty()}").body<ListingPage>()
                seen += page.items.map { it.id }
                cursor = page.nextCursor
            } while (cursor != null)
            assertThat(seen).hasSize(25)
            assertThat(seen).containsNoDuplicates()
        }
        assertThat(env.client.get("/api/v1/listings?cursor=garbage").status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun `listings from a seller you blocked are hidden from your feed`() = serverTest { env ->
        env.seed()
        val viewer = env.register()
        val sellerId = env.client.get("/api/v1/listings").body<ListingPage>().items.first().seller.id
        env.client.put("/api/v1/blocks/$sellerId") { bearerAuth(viewer.token) }
        assertThat(env.titles("", viewer.token)).isEmpty()
        assertThat(env.titles("")).hasSize(4)
    }
}
