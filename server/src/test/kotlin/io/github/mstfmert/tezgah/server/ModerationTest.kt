package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.server.routes.UnsuspendRequest
import io.github.mstfmert.tezgah.server.services.CaseAction
import io.github.mstfmert.tezgah.server.services.ModerationLogDto
import io.github.mstfmert.tezgah.server.services.ReportCaseDto
import io.github.mstfmert.tezgah.server.services.ResolveCaseRequest
import io.github.mstfmert.tezgah.server.services.ResolveTakedownRequest
import io.github.mstfmert.tezgah.server.services.SuspendedUserDto
import io.github.mstfmert.tezgah.server.services.TakedownAction
import io.github.mstfmert.tezgah.server.services.TakedownDto
import io.github.mstfmert.tezgah.server.services.TakedownReason
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.RefreshRequest
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.ReportRequest
import io.github.mstfmert.tezgah.shared.ReportTarget
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.parameters
import io.ktor.server.application.Application
import io.ktor.server.application.plugin
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.RoutingNode
import io.ktor.server.routing.RoutingRoot
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.testing.testApplication
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ModerationTest {
    private val counter = AtomicInteger()

    private suspend fun TestEnv.moderator(): AuthResponse {
        val email = "mod${counter.incrementAndGet()}@example.com"
        val auth = register("Moderatör", email)
        services.moderation.grantModerators(listOf(email))
        return auth
    }

    private suspend fun TestEnv.report(token: String, target: ReportTarget, id: String, details: String = "") =
        client.post("/api/v1/reports") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(ReportRequest(target, id, ReportReason.SCAM, details))
        }

    private suspend fun TestEnv.resolve(token: String, target: ReportTarget, id: String, action: CaseAction, note: String = "") =
        client.post("/api/v1/admin/reports/${target.name.lowercase()}/$id/resolve") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(ResolveCaseRequest(action, note))
        }

    private suspend fun TestEnv.cases(token: String) = client.get("/api/v1/admin/reports") { bearerAuth(token) }.body<List<ReportCaseDto>>()

    private suspend fun TestEnv.login(email: String): HttpResponse = client.post("/api/v1/auth/login") {
        contentType(ContentType.Application.Json)
        setBody(LoginRequest(email, "password123"))
    }

    private suspend fun TestEnv.takedown(vararg fields: Pair<String, String>) =
        client.submitForm("/legal/takedown", parameters { fields.forEach { (k, v) -> append(k, v) } })

    @Test
    fun `only moderators reach the admin api`() = serverTest { env ->
        val user = env.register()
        assertThat(env.client.get("/api/v1/admin/reports").status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(env.client.get("/api/v1/admin/reports") { bearerAuth(user.token) }.status).isEqualTo(HttpStatusCode.Forbidden)
        assertThat(env.client.get("/api/v1/admin/me") { bearerAuth(user.token) }.status).isEqualTo(HttpStatusCode.Forbidden)

        val moderator = env.moderator()
        val response = env.client.get("/api/v1/admin/reports") { bearerAuth(moderator.token) }
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        assertThat(response.headers["Cache-Control"]).isEqualTo("no-store")
    }

    @Test
    fun `the queue groups reports, and dismissing puts a hidden listing back`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        val reporters = List(3) { env.register() }
        reporters.forEachIndexed { i, r -> env.report(r.token, ReportTarget.LISTING, listing.id, if (i == 0) "Kapora istedi" else "") }
        assertThat(env.client.get("/api/v1/listings").body<ListingPage>().items).isEmpty()

        val moderator = env.moderator()
        val case = env.cases(moderator.token).single()
        assertThat(case.reporters).isEqualTo(3)
        assertThat(case.reasons).containsExactly(ReportReason.SCAM, 3)
        assertThat(case.notes).containsExactly("Kapora istedi")
        assertThat(case.subject.title).isEqualTo(listing.title)
        assertThat(case.subject.status).isEqualTo(ListingStatus.UNDER_REVIEW)
        assertThat(case.subject.ownerName).isEqualTo(seller.user.displayName)

        assertThat(env.resolve(moderator.token, ReportTarget.LISTING, listing.id, CaseAction.DISMISS).status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.client.get("/api/v1/listings").body<ListingPage>().items.map { it.id }).containsExactly(listing.id)
        assertThat(env.cases(moderator.token)).isEmpty()

        // A second moderator acting on the same case learns it is already closed.
        val again = env.resolve(moderator.token, ReportTarget.LISTING, listing.id, CaseAction.DISMISS)
        assertThat(again.status).isEqualTo(HttpStatusCode.Conflict)
        assertThat(again.body<ErrorResponse>().code).isEqualTo("already_resolved")

        val log = env.client.get("/api/v1/admin/log") { bearerAuth(moderator.token) }.body<List<ModerationLogDto>>()
        assertThat(log.single().action).isEqualTo("case_dismissed")
        assertThat(log.single().moderator).isEqualTo("Moderatör")
    }

    @Test
    fun `removing a listing takes it down for good`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        env.report(env.register().token, ReportTarget.LISTING, listing.id)
        val moderator = env.moderator()

        assertThat(env.resolve(moderator.token, ReportTarget.LISTING, listing.id, CaseAction.REMOVE_LISTING).status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.client.get("/api/v1/listings/${listing.id}").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.get("/api/v1/me/listings") { bearerAuth(seller.token) }.body<List<ListingDto>>()).isEmpty()
    }

    @Test
    fun `suspending signs the account out, hides its listings and blocks sign-in until lifted`() = serverTest { env ->
        val email = "seller${counter.incrementAndGet()}@example.com"
        val seller = env.register("Satıcı", email)
        val listing = env.createListing(seller.token)
        env.createListing(seller.token, listingRequest(title = "İkinci ilan burada"))
        env.report(env.register().token, ReportTarget.USER, seller.user.id)
        val moderator = env.moderator()

        // A suspension needs a reason on record.
        assertThat(env.resolve(moderator.token, ReportTarget.USER, seller.user.id, CaseAction.SUSPEND_USER).status)
            .isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(env.resolve(moderator.token, ReportTarget.USER, seller.user.id, CaseAction.SUSPEND_USER, "Dolandırıcılık").status)
            .isEqualTo(HttpStatusCode.NoContent)

        assertThat(env.client.get("/api/v1/listings").body<ListingPage>().items).isEmpty()
        val refresh = env.client.post("/api/v1/auth/refresh") {
            contentType(ContentType.Application.Json)
            setBody(RefreshRequest(seller.tokens.refreshToken))
        }
        assertThat(refresh.status).isEqualTo(HttpStatusCode.Unauthorized)
        val login = env.login(email)
        assertThat(login.status).isEqualTo(HttpStatusCode.Forbidden)
        assertThat(login.body<ErrorResponse>().code).isEqualTo("account_suspended")
        // A wrong password still says only "wrong password", so the suspension isn't revealed to others.
        val wrong = env.client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest(email, "not-the-password"))
        }
        assertThat(wrong.body<ErrorResponse>().code).isEqualTo("invalid_credentials")

        val suspended = env.client.get("/api/v1/admin/suspended") { bearerAuth(moderator.token) }.body<List<SuspendedUserDto>>()
        assertThat(suspended.single().reason).isEqualTo("Dolandırıcılık")

        // Moderators can't be suspended from the panel.
        val other = env.moderator()
        env.report(env.register().token, ReportTarget.USER, other.user.id)
        assertThat(env.resolve(moderator.token, ReportTarget.USER, other.user.id, CaseAction.SUSPEND_USER, "Deneme").status)
            .isEqualTo(HttpStatusCode.Forbidden)

        val lift = env.client.post("/api/v1/admin/users/${seller.user.id}/unsuspend") {
            bearerAuth(moderator.token)
            contentType(ContentType.Application.Json)
            setBody(UnsuspendRequest())
        }
        assertThat(lift.status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.login(email).status).isEqualTo(HttpStatusCode.OK)
        assertThat(env.client.get("/api/v1/listings").body<ListingPage>().items.map { it.id }).contains(listing.id)
    }

    @Test
    fun `a reported message is shown to moderators on its own`() = serverTest { env ->
        val seller = env.register("Satıcı")
        val buyer = env.register()
        val listing = env.createListing(seller.token)
        val conversation = env.client.post("/api/v1/conversations") {
            bearerAuth(buyer.token)
            contentType(ContentType.Application.Json)
            setBody(StartConversationRequest(listing.id))
        }.body<ConversationDto>()
        suspend fun send(token: String, text: String, id: String) = env.client.post("/api/v1/conversations/${conversation.id}/messages") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest(text, id))
        }.body<MessageDto>()
        send(buyer.token, "Merhaba, kargo olur mu?", "m1")
        val scam = send(seller.token, "Kaporayı şu linkten yatır: odeme-tezgah.xyz", "m2")
        env.report(buyer.token, ReportTarget.MESSAGE, scam.id)

        val moderator = env.moderator()
        val subject = env.cases(moderator.token).single().subject
        assertThat(subject.text).isEqualTo(scam.text)
        assertThat(subject.title).isEqualTo(listing.title)
        assertThat(subject.ownerId).isEqualTo(seller.user.id)
        assertThat(env.resolve(moderator.token, ReportTarget.MESSAGE, scam.id, CaseAction.REMOVE_LISTING).status)
            .isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun `takedown notices reach moderators, who can remove the listing`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)

        val form = env.takedown(
            "name" to "Ali Veli",
            "contact" to "ali@example.com",
            "contentRef" to "https://tezgah.app/ilan/${listing.id}",
            "reason" to TakedownReason.PERSONAL_RIGHTS.name,
            "details" to "İlandaki fotoğrafta benim evimin içi izinsiz görünüyor.",
            "declared" to "yes",
        )
        assertThat(form.status).isEqualTo(HttpStatusCode.OK)
        assertThat(form.bodyAsText()).contains("TD-")

        val moderator = env.moderator()
        val notice = env.client.get("/api/v1/admin/takedowns") { bearerAuth(moderator.token) }.body<List<TakedownDto>>().single()
        assertThat(notice.name).isEqualTo("Ali Veli")
        assertThat(notice.contact).isEqualTo("ali@example.com")
        assertThat(notice.listing?.id).isEqualTo(listing.id)
        // Name and contact are stored encrypted.
        val raw = env.services.db.read { queryOne("SELECT name_enc FROM takedown_requests") { it.getBytes(1) } }!!
        assertThat(String(raw, Charsets.ISO_8859_1)).doesNotContain("Ali Veli")

        suspend fun resolve(action: TakedownAction, note: String = "") = env.client.post("/api/v1/admin/takedowns/${notice.id}/resolve") {
            bearerAuth(moderator.token)
            contentType(ContentType.Application.Json)
            setBody(ResolveTakedownRequest(action, note))
        }
        // Turning a notice down needs a reason the person can be given.
        assertThat(resolve(TakedownAction.REJECT).status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(resolve(TakedownAction.REMOVE_LISTING).status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.client.get("/api/v1/listings/${listing.id}").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(resolve(TakedownAction.HANDLED).status).isEqualTo(HttpStatusCode.Conflict)
    }

    @Test
    fun `the takedown form explains what is missing and quietly drops bots`() = serverTest { env ->
        val page = env.client.get("/legal/takedown")
        assertThat(page.status).isEqualTo(HttpStatusCode.OK)
        assertThat(page.bodyAsText()).contains("İçerik kaldırma başvurusu")

        val invalid = env.takedown("name" to "Ali <b>Veli</b>", "details" to "kısa")
        assertThat(invalid.status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        val html = invalid.bodyAsText()
        assertThat(html).contains("Beyanı onaylamanız gerekiyor.")
        assertThat(html).contains("Ali &lt;b&gt;Veli&lt;/b&gt;") // kept, escaped
        assertThat(html).doesNotContain("<b>Veli</b>")

        val bot = env.takedown(
            "name" to "Bot",
            "contact" to "bot@example.com",
            "contentRef" to "x",
            "reason" to "OTHER",
            "details" to "a".repeat(40),
            "declared" to "yes",
            "website" to "http://spam.example",
        )
        assertThat(bot.status).isEqualTo(HttpStatusCode.OK)
        assertThat(env.services.db.read { queryOne("SELECT count(*) FROM takedown_requests") { it.getLong(1) } }).isEqualTo(0)
    }

    @Test
    fun `the admin page is served with a strict content policy`() = serverTest { env ->
        val page = env.client.get("/admin/")
        assertThat(page.status).isEqualTo(HttpStatusCode.OK)
        assertThat(page.bodyAsText()).contains("Moderatör girişi")
        assertThat(page.headers["Content-Security-Policy"]).contains("script-src 'self'")
        assertThat(page.headers["X-Frame-Options"]).isEqualTo("DENY")
        assertThat(env.client.get("/admin/admin.js").status).isEqualTo(HttpStatusCode.OK)
    }

    @Test
    fun `the OpenAPI document lists exactly the API's routes`() = testApplication {
        val config = testConfig()
        val services = Services(config)
        lateinit var app: Application
        application {
            module(config, services)
            app = this
        }
        startApplication()

        val routes = app.plugin(RoutingRoot).getAllRoutes().mapNotNull { it.endpoint() }
            .filter { it.second.startsWith("/api/") && it.second != "/api/openapi.yaml" }.toSet()
        val spec = client.get("/api/openapi.yaml").bodyAsText()
        assertThat(spec).startsWith("openapi: 3.1.0")
        assertThat(documented(spec)).containsExactlyElementsIn(routes)
    }

    /** "GET /api/v1/listings/{id}" for a route that answers requests, ignoring auth and rate-limit wrappers. */
    private fun RoutingNode.endpoint(): Pair<String, String>? {
        val chain = generateSequence(this) { it.parent }.toList()
        // A WebSocket endpoint ends in header checks below its GET, so look up the chain for the method.
        val method = chain.firstNotNullOfOrNull { (it.selector as? HttpMethodRouteSelector)?.method } ?: return null
        val segments = chain.reversed()
            .flatMap { node -> node.selector.toString().split('/') }
            .filter { it.isNotEmpty() && !it.startsWith("(") }
        return method.value to "/" + segments.joinToString("/")
    }

    /** Method and path of every operation in the spec, read without a YAML library: paths sit at two spaces, methods at four. */
    private fun documented(spec: String): Set<Pair<String, String>> {
        val result = mutableSetOf<Pair<String, String>>()
        var path: String? = null
        var inPaths = false
        for (line in spec.lines()) {
            when {
                line == "paths:" -> inPaths = true

                line.isNotEmpty() && !line.startsWith(" ") -> inPaths = false

                inPaths && line.startsWith("  /") -> path = line.trim().removeSuffix(":")

                inPaths && path != null && Regex("""^    (get|post|put|patch|delete):""").containsMatchIn(line) ->
                    result += HttpMethod.parse(line.trim().removeSuffix(":").uppercase()).value to path
            }
        }
        return result
    }
}
