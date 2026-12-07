package io.github.mstfmert.tezgah.server.services

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.db.Chats
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.db.Safety
import io.github.mstfmert.tezgah.server.db.Users
import io.github.mstfmert.tezgah.server.throwIfAny
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.ReportRequest
import io.github.mstfmert.tezgah.shared.ReportTarget
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.UserDto
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.UUID

class SafetyService(
    private val db: Database,
    private val safety: Safety,
    private val listings: Listings,
    private val chats: Chats,
    private val users: Users,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(SafetyService::class.java)

    /**
     * Files a report. A listing reported by [HIDE_AFTER_REPORTS] different people is hidden from
     * the feed until a moderator looks at it, so a scam stops reaching new buyers within minutes.
     */
    suspend fun report(reporterId: UUID, request: ReportRequest) {
        Rules.validate(request).throwIfAny()
        val targetId = Ids.parse(request.targetId) ?: throw ApiException.badRequest("Invalid targetId")
        db.tx {
            when (request.target) {
                ReportTarget.LISTING -> {
                    val listing = listings.row(this, targetId)?.takeIf { !it.deleted } ?: throw ApiException.notFound("Listing")
                    if (listing.sellerId == reporterId) throw ApiException.badRequest("You can't report your own listing")
                }

                ReportTarget.USER -> {
                    if (targetId == reporterId) throw ApiException.badRequest("You can't report yourself")
                    users.publicUser(this, targetId) ?: throw ApiException.notFound("User")
                }

                ReportTarget.MESSAGE -> {
                    // Only someone in the conversation can report a message in it.
                    val conversationId = safety.messageConversation(this, targetId) ?: throw ApiException.notFound("Message")
                    val conversation = chats.find(this, conversationId)
                    if (conversation == null || reporterId !in conversation.participants) throw ApiException.notFound("Message")
                }
            }
            val reporters = safety.report(this, reporterId, request.target, targetId, request.reason, request.details, clock.millis())
            if (request.target == ReportTarget.LISTING && reporters >= HIDE_AFTER_REPORTS) {
                val listing = listings.row(this, targetId, forUpdate = true)
                if (listing != null && listing.status in LISTED) {
                    listings.setStatus(this, targetId, ListingStatus.UNDER_REVIEW, clock.millis())
                    log.info("Listing {} hidden for review after {} reports", targetId, reporters)
                }
            }
        }
    }

    suspend fun block(blockerId: UUID, blockedId: UUID) {
        if (blockerId == blockedId) throw ApiException.badRequest("You can't block yourself")
        db.tx {
            users.publicUser(this, blockedId) ?: throw ApiException.notFound("User")
            safety.block(this, blockerId, blockedId, clock.millis())
        }
    }

    suspend fun unblock(blockerId: UUID, blockedId: UUID) = db.tx { safety.unblock(this, blockerId, blockedId) }

    suspend fun blocked(userId: UUID): List<UserDto> = db.read {
        safety.blockedIds(this, userId).mapNotNull { users.publicUser(this, it) }
    }

    companion object {
        const val HIDE_AFTER_REPORTS = 3
        private val LISTED = setOf(ListingStatus.ACTIVE, ListingStatus.RESERVED)
    }
}
