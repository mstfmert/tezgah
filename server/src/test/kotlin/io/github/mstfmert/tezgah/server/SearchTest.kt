package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.SaveSearchRequest
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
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
        createListing(
            seller.token,
            listingRequest(
                "Çamaşır makinesi 9 kg",
                categoryId = "appliances.large",
                city = "İzmir",
                district = "Bornova",
                attributes = mapOf("appliance_type" to "washer", "appliance_brand" to "arcelik"),
                priceKurus = 800_000,
            ),
        )
        clock.advance(1.seconds)
        createListing(
            seller.token,
            listingRequest(
                "iPhone 13 telefon",
                categoryId = "electronics.phones",
                city = "İstanbul",
                attributes = mapOf("phone_brand" to "apple", "model" to "iPhone 13", "storage_gb" to "128 GB", "battery_health" to "88"),
                priceKurus = 2_000_000,
            ),
        )
        clock.advance(1.seconds)
        createListing(
            seller.token,
            listingRequest(
                "Galaxy S22 telefonlar",
                categoryId = "electronics.phones",
                city = "ISPARTA",
                attributes = mapOf("phone_brand" to "samsung", "model" to "S22", "storage_gb" to "256 GB", "battery_health" to "95"),
                priceKurus = 1_500_000,
            ),
        )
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
        assertThat(env.titles("q=telefonlar")).containsExactly("Galaxy S22 telefonlar", "iPhone 13 telefon").inOrder()
        assertThat(env.titles("q=bisikletler")).containsExactly("Dağ bisikleti")
        assertThat(env.titles("q=iph")).containsExactly("iPhone 13 telefon")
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
        // Not filterable for phones (body condition) or no category: ignored instead of erroring.
        assertThat(env.titles("category=electronics.phones&a.body_condition=damaged")).hasSize(2)
        assertThat(env.titles("a.phone_brand=apple")).hasSize(4)
    }

    @Test
    fun `attribute filters take several values and number ranges`() = serverTest { env ->
        env.seed()
        val both = "128 GB|256 GB".encodeURLParameter()
        assertThat(env.titles("category=electronics.phones&a.storage_gb=$both")).hasSize(2)
        assertThat(env.titles("category=electronics.phones&a.battery_health=90..")).containsExactly("Galaxy S22 telefonlar")
        assertThat(env.titles("category=electronics.phones&a.battery_health=..90")).containsExactly("iPhone 13 telefon")
        assertThat(env.titles("category=electronics.phones&a.battery_health=80..100")).hasSize(2)
        // A malformed range is ignored rather than failing the query.
        assertThat(env.titles("category=electronics.phones&a.battery_health=${"x..'".encodeURLParameter()}")).hasSize(2)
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

    @Test
    fun `saved searches count what arrived since they were last opened`() = serverTest { env ->
        val seller = env.register()
        val buyer = env.register()
        suspend fun save(parameters: Map<String, String>) = env.client.post("/api/v1/me/saved-searches") {
            bearerAuth(buyer.token)
            contentType(ContentType.Application.Json)
            setBody(SaveSearchRequest(parameters))
        }
        suspend fun list() = env.client.get("/api/v1/me/saved-searches") { bearerAuth(buyer.token) }.body<List<SavedSearchDto>>()

        env.createListing(seller.token, listingRequest("Eski bisiklet"))
        val saved = save(mapOf("category" to "sports.bikes", "unknown" to "x")).body<SavedSearchDto>()
        assertThat(saved.parameters).containsExactly("category", "sports.bikes", "sort", "NEWEST")
        assertThat(save(mapOf("category" to "sports.bikes")).body<SavedSearchDto>().id).isEqualTo(saved.id)
        assertThat(save(mapOf("minPrice" to "-1")).status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(save(mapOf("category" to "nope")).status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(list().single().newCount).isEqualTo(0)

        env.clock.advance(1.seconds)
        env.createListing(seller.token, listingRequest("Yeni bisiklet"))
        env.createListing(
            seller.token,
            listingRequest(
                "Telefon",
                categoryId = "electronics.phones",
                attributes = mapOf("phone_brand" to "apple", "model" to "iPhone 13", "storage_gb" to "128 GB"),
            ),
        )
        assertThat(list().single().newCount).isEqualTo(1)

        env.clock.advance(1.seconds)
        assertThat(env.client.post("/api/v1/me/saved-searches/${saved.id}/seen") { bearerAuth(buyer.token) }.status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(list().single().newCount).isEqualTo(0)

        // Another user can't touch it.
        assertThat(env.client.delete("/api/v1/me/saved-searches/${saved.id}") { bearerAuth(seller.token) }.status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.delete("/api/v1/me/saved-searches/${saved.id}") { bearerAuth(buyer.token) }.status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(list()).isEmpty()
    }

    @Test
    fun `a short stem doesn't reach unrelated words`() = serverTest { env ->
        val seller = env.register()
        env.createListing(
            seller.token,
            listingRequest(
                "El dokuma kilim",
                description = "Yün, yıkanmış ve temiz.",
                categoryId = "home.decor",
                attributes = mapOf("decor_type" to "carpet"),
            ),
        )
        env.createListing(seller.token, listingRequest("Telefon kılıfı", description = "Kılıfla birlikte kullanıldı."))
        assertThat(env.titles("q=kilim")).containsExactly("El dokuma kilim")
        assertThat(env.titles("q=kil")).containsExactly("El dokuma kilim", "Telefon kılıfı")
    }

    @Test
    fun `stale search vectors are rebuilt once at startup`() = serverTest { env ->
        val seller = env.register()
        env.createListing(seller.token, listingRequest("Dağ bisikleti"))
        val db = env.services.db
        // Pretend the vectors came from an older recipe that indexed nothing useful.
        db.tx {
            update("UPDATE listings SET search = to_tsvector('simple', 'eski')")
            update("UPDATE app_state SET value = '1' WHERE key = 'search_version'")
        }
        assertThat(env.titles("q=bisiklet")).isEmpty()
        assertThat(env.services.listings.rebuildSearchIfStale(db)).isEqualTo(1)
        assertThat(env.titles("q=bisiklet")).containsExactly("Dağ bisikleti")
        assertThat(env.services.listings.rebuildSearchIfStale(db)).isEqualTo(0)
    }
}
