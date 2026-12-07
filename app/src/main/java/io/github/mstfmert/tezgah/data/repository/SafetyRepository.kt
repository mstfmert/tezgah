package io.github.mstfmert.tezgah.data.repository

import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.ReportRequest
import io.github.mstfmert.tezgah.shared.ReportTarget
import io.github.mstfmert.tezgah.shared.UserDto

class SafetyRepository(private val api: TezgahApi) {
    suspend fun report(target: ReportTarget, targetId: String, reason: ReportReason, details: String) =
        api.report(ReportRequest(target, targetId, reason, details.trim()))

    suspend fun block(userId: String) = api.block(userId)
    suspend fun unblock(userId: String) = api.unblock(userId)
    suspend fun blocked(): List<UserDto> = api.blockedUsers()
}
