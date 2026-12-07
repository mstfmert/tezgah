package io.github.mstfmert.tezgah.server.services

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.AppConfig
import io.github.mstfmert.tezgah.server.auth.Passwords
import io.github.mstfmert.tezgah.server.auth.Sessions
import io.github.mstfmert.tezgah.server.chat.ChatHub
import io.github.mstfmert.tezgah.server.db.Chats
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.db.Safety
import io.github.mstfmert.tezgah.server.db.Users
import io.github.mstfmert.tezgah.server.jobs.Outbox
import io.github.mstfmert.tezgah.server.throwIfAny
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SessionDto
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.github.mstfmert.tezgah.shared.UpdateMeRequest
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.util.UUID

class AccountService(
    private val db: Database,
    private val config: AppConfig,
    private val users: Users,
    private val sessions: Sessions,
    private val listings: Listings,
    private val listingService: ListingService,
    private val chats: Chats,
    private val chat: ChatService,
    private val safety: Safety,
    private val hub: ChatHub,
) {
    private val clock get() = config.clock

    suspend fun register(request: RegisterRequest, deviceName: String): AuthResponse {
        Rules.validate(request).throwIfAny()
        val hash = withContext(Dispatchers.Default) { Passwords.hash(request.password) }
        return db.tx {
            val now = clock.millis()
            val id = users.create(this, request.email, hash, request.displayName, request.marketingConsent, config.privacyVersion, now)
                ?: throw ApiException(HttpStatusCode.Conflict, "email_taken", "An account with this email already exists")
            AuthResponse(sessions.create(this, id, deviceName), users.publicUser(this, id)!!)
        }
    }

    suspend fun login(request: LoginRequest, deviceName: String): AuthResponse {
        val row = db.read { users.findForLogin(this, request.email) }
        // Always run bcrypt, so the response time doesn't tell whether the email has an account.
        val ok = withContext(Dispatchers.Default) { Passwords.verify(request.password, row?.passwordHash ?: Passwords.dummyHash) }
        if (row == null || !ok) throw ApiException(HttpStatusCode.Unauthorized, "invalid_credentials", "Email or password is wrong")
        // Told only after the password matched, so the answer never reveals that an account exists.
        if (row.suspended) throw ApiException.suspended()
        return db.tx { AuthResponse(sessions.create(this, row.id, deviceName), users.publicUser(this, row.id)!!) }
    }

    suspend fun me(userId: UUID): MeDto = db.read { users.me(this, userId) } ?: throw ApiException.unauthorized()

    suspend fun update(userId: UUID, request: UpdateMeRequest): MeDto {
        request.displayName?.let { name ->
            val trimmed = name.trim()
            when {
                trimmed.length < Rules.NAME_MIN -> listOf(FieldError("displayName", FieldError.Rule.TOO_SHORT))
                trimmed.length > Rules.NAME_MAX -> listOf(FieldError("displayName", FieldError.Rule.TOO_LONG))
                else -> emptyList()
            }.throwIfAny()
        }
        db.tx { users.update(this, userId, request.displayName, request.marketingConsent) }
        return me(userId)
    }

    /** Signs out every device: all sessions are revoked and open sockets are closed. */
    suspend fun logoutAll(userId: UUID) {
        sessions.revokeAll(userId)
        hub.disconnect(userId)
    }

    /**
     * Deletes an account (KVKK right to erasure). Listings are removed and their photos deleted,
     * favorites and sessions go, and personal data on the account row is erased. Messages the user
     * wrote stay readable to the other person for a limited time (fraud reports often come later),
     * then their text is erased by a scheduled job.
     */
    suspend fun delete(userId: UUID, password: String) {
        val hash = db.read { users.passwordHash(this, userId) } ?: throw ApiException.unauthorized()
        val ok = withContext(Dispatchers.Default) { Passwords.verify(password, hash) }
        if (!ok) throw ApiException(HttpStatusCode.Forbidden, "wrong_password", "Password is wrong")
        erase(userId)
    }

    private suspend fun erase(userId: UUID) {
        val outgoing = db.tx {
            val now = clock.millis()
            val announcements = listings.liveIdsBySeller(this, userId).flatMap { listingService.remove(this, it) }
            update("UPDATE listings SET favorite_count = favorite_count - 1 WHERE id IN (SELECT listing_id FROM favorites WHERE user_id = ?)", userId)
            update("DELETE FROM favorites WHERE user_id = ?", userId)
            update("DELETE FROM idempotency_keys WHERE user_id = ?", userId)
            update("DELETE FROM sessions WHERE user_id = ?", userId)
            users.anonymize(this, userId, now)
            Outbox.add(this, Outbox.PURGE_MESSAGES, buildJsonObject { put("userId", JsonPrimitive(userId.toString())) }, now, MESSAGE_RETENTION_MILLIS)
            announcements
        }
        chat.push(outgoing)
        hub.disconnect(userId)
    }

    /** Deletion from the web page linked in the store listing, for people who no longer have the app. */
    suspend fun deleteWithCredentials(email: String, password: String): Boolean {
        val row = db.read { users.findForLogin(this, email) }
        val ok = withContext(Dispatchers.Default) { Passwords.verify(password, row?.passwordHash ?: Passwords.dummyHash) }
        if (row == null || !ok) return false
        erase(row.id)
        return true
    }

    /** Everything stored about the user, in a readable JSON file (KVKK right of access, data portability). */
    suspend fun export(userId: UUID, currentSessionId: UUID): String {
        val me = me(userId)
        val sessionList = sessions.list(userId, currentSessionId)
        val data = db.read {
            val own = listings.bySeller(this, userId, userId, includeHidden = true)
            val favorites = listings.favorites(this, userId)
            val conversations = chats.exportFor(this, userId).map { (row, messages) ->
                ExportConversation(row.id.toString(), row.listingId.toString(), if (row.buyerId == userId) "buyer" else "seller", messages)
            }
            val blocked = safety.blockedIds(this, userId).map { it.toString() }
            Export(clock.millis(), me, sessionList, own, favorites.map { ExportFavorite(it.id, it.title) }, conversations, blocked)
        }
        return TezgahJson.encodeToString(Export.serializer(), data)
    }

    @Serializable
    class ExportConversation(val id: String, val listingId: String, val role: String, val messages: List<MessageDto>)

    @Serializable
    class ExportFavorite(val listingId: String, val title: String)

    @Serializable
    class Export(
        val generatedAt: Long,
        val account: MeDto,
        val sessions: List<SessionDto>,
        val listings: List<ListingDto>,
        val favorites: List<ExportFavorite>,
        val conversations: List<ExportConversation>,
        val blockedUserIds: List<String>,
    )

    companion object {
        const val MESSAGE_RETENTION_MILLIS = 180L * 24 * 60 * 60 * 1000
    }
}
