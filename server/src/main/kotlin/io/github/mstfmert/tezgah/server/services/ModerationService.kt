package io.github.mstfmert.tezgah.server.services

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.auth.Sessions
import io.github.mstfmert.tezgah.server.db.Chats
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.db.Moderation
import io.github.mstfmert.tezgah.server.db.Tx
import io.github.mstfmert.tezgah.server.db.Users
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.ReportTarget
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.UUID

@Serializable
enum class CaseAction {
    /** Nothing wrong: close the reports and put a hidden listing back. */
    DISMISS,

    /** Take the listing down for good (listing reports only). */
    REMOVE_LISTING,

    /** Suspend the account behind the listing, profile or message: signs it out and hides its listings. */
    SUSPEND_USER,
}

@Serializable
enum class TakedownAction { REMOVE_LISTING, HANDLED, REJECT }

/** Why someone asks for content to be removed (Law 5651 notice-and-takedown). */
@Serializable
enum class TakedownReason { PERSONAL_RIGHTS, PRIVACY, COPYRIGHT, ILLEGAL_ITEM, FRAUD, OTHER }

@Serializable
data class ModeratorDto(val id: String, val displayName: String)

/** What a report or notice is about, as much as a moderator needs to decide. */
@Serializable
data class SubjectDto(
    val kind: ReportTarget,
    val id: String,
    val title: String,
    val text: String = "",
    val imageUrl: String? = null,
    val status: ListingStatus? = null,
    val priceKurus: Long? = null,
    val ownerId: String? = null,
    val ownerName: String? = null,
    val ownerSuspended: Boolean = false,
    /** Already deleted (by its owner or a moderator). */
    val gone: Boolean = false,
)

@Serializable
data class ReportCaseDto(
    val target: ReportTarget,
    val targetId: String,
    val reporters: Int,
    val reasons: Map<ReportReason, Int>,
    val notes: List<String>,
    val firstReportedAt: Long,
    val lastReportedAt: Long,
    val subject: SubjectDto,
)

@Serializable
data class ResolveCaseRequest(val action: CaseAction, val note: String = "")

@Serializable
data class TakedownDto(
    val id: String,
    val name: String,
    val contact: String,
    val contentRef: String,
    val reason: TakedownReason,
    val details: String,
    val createdAt: Long,
    val listing: SubjectDto? = null,
)

@Serializable
data class ResolveTakedownRequest(val action: TakedownAction, val note: String = "")

@Serializable
data class SuspendedUserDto(val id: String, val displayName: String, val suspendedAt: Long, val reason: String)

@Serializable
data class ModerationLogDto(
    val id: String,
    val moderator: String,
    val action: String,
    val targetType: String,
    val targetId: String,
    val note: String,
    val createdAt: Long,
)

/** A notice filled in on the public takedown form. */
class TakedownForm(
    val name: String,
    val contact: String,
    val contentRef: String,
    val reason: String,
    val details: String,
    val declared: Boolean,
)

/**
 * The moderator's side of trust and safety: the report queue, suspensions and takedown notices.
 * Every decision is written to the moderation log with who made it, so it can be reviewed later.
 */
class ModerationService(
    private val db: Database,
    private val moderation: Moderation,
    private val listings: Listings,
    private val listingService: ListingService,
    private val chats: Chats,
    private val chat: ChatService,
    private val users: Users,
    private val sessions: Sessions,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(ModerationService::class.java)

    suspend fun requireModerator(userId: UUID): ModeratorDto = db.read {
        if (!moderation.isModerator(this, userId)) throw ApiException.forbidden("Moderators only")
        ModeratorDto(userId.toString(), users.publicUser(this, userId)!!.displayName)
    }

    /** Gives the moderator role to these accounts (from configuration); unknown emails are skipped. */
    suspend fun grantModerators(emails: Collection<String>) = db.tx {
        for (email in emails) {
            if (!moderation.grantModerator(this, users.emailHash(email))) log.warn("No account for moderator email {}", mask(email))
        }
    }

    // ---------- Reports ----------

    suspend fun cases(): List<ReportCaseDto> = db.read {
        moderation.openCases(this, QUEUE_LIMIT).map {
            ReportCaseDto(
                target = it.target,
                targetId = it.targetId.toString(),
                reporters = it.reporters,
                reasons = it.reasons,
                notes = it.notes,
                firstReportedAt = it.firstAt,
                lastReportedAt = it.lastAt,
                subject = subject(this, it.target, it.targetId),
            )
        }
    }

    suspend fun resolveCase(moderatorId: UUID, target: ReportTarget, targetId: UUID, request: ResolveCaseRequest) {
        val note = checkNote(request.note, required = request.action == CaseAction.SUSPEND_USER)
        val outgoing = db.tx {
            val now = clock.millis()
            val resolution = when (request.action) {
                CaseAction.DISMISS -> "dismissed"
                CaseAction.REMOVE_LISTING -> "removed"
                CaseAction.SUSPEND_USER -> "suspended"
            }
            // Closing the reports first locks them, so two moderators can't act on the same case at once.
            if (moderation.resolveReports(this, target, targetId, resolution, moderatorId, now) == 0) {
                throw ApiException.conflict("already_resolved", "Another moderator already closed this case")
            }
            val outgoing = when (request.action) {
                CaseAction.DISMISS -> {
                    if (target == ReportTarget.LISTING) restoreIfHidden(this, targetId, now)
                    emptyList()
                }

                CaseAction.REMOVE_LISTING -> {
                    if (target != ReportTarget.LISTING) throw ApiException.badRequest("Only listings can be removed")
                    removeListing(this, targetId)
                }

                CaseAction.SUSPEND_USER -> {
                    suspendUser(this, ownerOf(this, target, targetId), note, now)
                    emptyList()
                }
            }
            moderation.log(this, moderatorId, "case_$resolution", target.name, targetId, note, now)
            outgoing
        }
        chat.push(outgoing)
    }

    // ---------- Suspensions ----------

    suspend fun suspended(): List<SuspendedUserDto> = db.read { moderation.suspendedUsers(this, QUEUE_LIMIT) }

    /** Lifts a suspension and puts back the listings it hid, unless they have open reports of their own. */
    suspend fun unsuspend(moderatorId: UUID, userId: UUID, rawNote: String) {
        val note = checkNote(rawNote, required = false)
        db.tx {
            val now = clock.millis()
            if (!moderation.unsuspend(this, userId)) throw ApiException.notFound("Suspended account")
            for (id in listings.liveIdsBySeller(this, userId)) {
                if (!moderation.hasOpenReports(this, ReportTarget.LISTING, id)) restoreIfHidden(this, id, now)
            }
            moderation.log(this, moderatorId, "unsuspend", ReportTarget.USER.name, userId, note, now)
        }
    }

    // ---------- Takedown notices ----------

    /** Stores a notice from the public form; returns its reference number. Throws with the fields that are wrong. */
    suspend fun submitTakedown(form: TakedownForm): String {
        val name = form.name.trim()
        val contact = form.contact.trim()
        val contentRef = form.contentRef.trim()
        val details = form.details.trim()
        val reason = TakedownReason.entries.firstOrNull { it.name == form.reason }
        val errors = buildList {
            if (name.length !in 2..100) add(FieldError("name", FieldError.Rule.REQUIRED))
            if (contact.length !in 5..200) add(FieldError("contact", FieldError.Rule.REQUIRED))
            if (contentRef.isEmpty() || contentRef.length > 500) add(FieldError("contentRef", FieldError.Rule.REQUIRED))
            if (reason == null) add(FieldError("reason", FieldError.Rule.REQUIRED))
            if (details.length !in 20..4000) add(FieldError("details", FieldError.Rule.TOO_SHORT))
            if (!form.declared) add(FieldError("declared", FieldError.Rule.REQUIRED))
        }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        return db.tx {
            // A link or id that names a real listing lets the moderator act on it with one click.
            val listingId = UUID_PATTERN.findAll(contentRef).mapNotNull { Ids.parse(it.value) }.firstOrNull { listings.row(this, it) != null }
            val id = moderation.createTakedown(this, name, contact, contentRef, listingId, reason!!.name, details, clock.millis())
            reference(id)
        }
    }

    suspend fun takedowns(): List<TakedownDto> = db.read {
        moderation.openTakedowns(this, QUEUE_LIMIT).map { t ->
            TakedownDto(
                id = t.id.toString(),
                name = t.name,
                contact = t.contact,
                contentRef = t.contentRef,
                reason = TakedownReason.valueOf(t.reason),
                details = t.details,
                createdAt = t.createdAt,
                listing = t.listingId?.let { listingSubject(this, it) },
            )
        }
    }

    suspend fun resolveTakedown(moderatorId: UUID, id: UUID, request: ResolveTakedownRequest) {
        val note = checkNote(request.note, required = request.action == TakedownAction.REJECT)
        val outgoing = db.tx {
            val now = clock.millis()
            val notice = moderation.takedown(this, id, forUpdate = true) ?: throw ApiException.notFound("Notice")
            if (notice.resolvedAt != null) throw ApiException.conflict("already_resolved", "Another moderator already closed this notice")
            val outgoing = if (request.action == TakedownAction.REMOVE_LISTING) {
                val listingId = notice.listingId ?: throw ApiException.badRequest("This notice doesn't name a listing")
                moderation.resolveReports(this, ReportTarget.LISTING, listingId, "removed", moderatorId, now)
                removeListing(this, listingId)
            } else {
                emptyList()
            }
            moderation.resolveTakedown(this, id, request.action.name.lowercase(), moderatorId, note, now)
            moderation.log(this, moderatorId, "takedown_${request.action.name.lowercase()}", "TAKEDOWN", id, note, now)
            outgoing
        }
        chat.push(outgoing)
    }

    suspend fun recentLog(): List<ModerationLogDto> = db.read { moderation.recentLog(this, LOG_LIMIT) }

    // ---------- Helpers ----------

    private fun subject(tx: Tx, target: ReportTarget, id: UUID): SubjectDto = when (target) {
        ReportTarget.LISTING -> listingSubject(tx, id)

        ReportTarget.USER -> {
            val user = users.publicUser(tx, id)
            SubjectDto(
                kind = target,
                id = id.toString(),
                title = user?.displayName ?: "?",
                text = "${listings.liveIdsBySeller(tx, id).size} ilan",
                ownerId = id.toString(),
                ownerName = user?.displayName,
                ownerSuspended = users.isSuspended(tx, id),
                gone = user == null || user.displayName == Users.DELETED_NAME,
            )
        }

        ReportTarget.MESSAGE -> {
            val found = chats.reportedMessage(tx, id)
            val sender = found?.second?.senderId?.let { Ids.parse(it) }
            SubjectDto(
                kind = target,
                id = id.toString(),
                title = found?.let { listings.row(tx, it.first.listingId)?.title } ?: "?",
                text = found?.second?.text.orEmpty(),
                ownerId = sender?.toString(),
                ownerName = sender?.let { users.publicUser(tx, it)?.displayName },
                ownerSuspended = sender?.let { users.isSuspended(tx, it) } ?: false,
                gone = found == null || found.second.text.isEmpty(),
            )
        }
    }

    private fun listingSubject(tx: Tx, id: UUID): SubjectDto {
        val row = listings.row(tx, id) ?: return SubjectDto(ReportTarget.LISTING, id.toString(), "?", gone = true)
        // The seller's view, so a listing hidden for review still shows its photos.
        val dto = if (row.deleted) null else listings.get(tx, id, row.sellerId)
        return SubjectDto(
            kind = ReportTarget.LISTING,
            id = id.toString(),
            title = row.title,
            text = row.description,
            imageUrl = dto?.photos?.firstOrNull()?.thumbUrl,
            status = row.status,
            priceKurus = row.priceKurus,
            ownerId = row.sellerId.toString(),
            ownerName = users.publicUser(tx, row.sellerId)?.displayName,
            ownerSuspended = users.isSuspended(tx, row.sellerId),
            gone = row.deleted,
        )
    }

    private fun ownerOf(tx: Tx, target: ReportTarget, id: UUID): UUID = when (target) {
        ReportTarget.LISTING -> listings.row(tx, id)?.sellerId
        ReportTarget.USER -> id
        ReportTarget.MESSAGE -> chats.reportedMessage(tx, id)?.second?.senderId?.let { Ids.parse(it) }
    } ?: throw ApiException.notFound("Account")

    private fun suspendUser(tx: Tx, userId: UUID, reason: String, now: Long) {
        if (moderation.isModerator(tx, userId)) throw ApiException.forbidden("Moderators can't be suspended here")
        if (!moderation.suspend(tx, userId, reason, now)) return // already suspended
        sessions.revokeAll(tx, userId)
        for (id in listings.liveIdsBySeller(tx, userId)) {
            val row = listings.row(tx, id, forUpdate = true) ?: continue
            if (row.status == ListingStatus.ACTIVE || row.status == ListingStatus.RESERVED) {
                listings.setStatus(tx, id, ListingStatus.UNDER_REVIEW, now)
            }
        }
    }

    private fun removeListing(tx: Tx, id: UUID): List<Outgoing> {
        val row = listings.row(tx, id, forUpdate = true) ?: throw ApiException.notFound("Listing")
        return if (row.deleted) emptyList() else listingService.remove(tx, id)
    }

    /** Puts a listing hidden for review back in the feed, unless its seller is suspended. */
    private fun restoreIfHidden(tx: Tx, id: UUID, now: Long) {
        val row = listings.row(tx, id, forUpdate = true) ?: return
        if (!row.deleted && row.status == ListingStatus.UNDER_REVIEW && !users.isSuspended(tx, row.sellerId)) {
            listings.setStatus(tx, id, ListingStatus.ACTIVE, now)
        }
    }

    private fun checkNote(raw: String, required: Boolean): String {
        val note = raw.trim()
        if (note.length > NOTE_MAX) throw ApiException.validation(listOf(FieldError("note", FieldError.Rule.TOO_LONG)))
        if (required && note.length < 3) throw ApiException.validation(listOf(FieldError("note", FieldError.Rule.REQUIRED)))
        return note
    }

    private fun mask(email: String) = email.substringBefore('@').take(2) + "***@" + email.substringAfter('@')

    companion object {
        private const val QUEUE_LIMIT = 100
        private const val LOG_LIMIT = 100
        const val NOTE_MAX = 500
        private val UUID_PATTERN = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

        /** A short number people can quote when they follow up on a notice. */
        fun reference(id: UUID): String = "TD-" + id.toString().takeLast(8).uppercase()
    }
}
