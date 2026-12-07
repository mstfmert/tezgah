package io.github.mstfmert.tezgah.server.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import io.github.mstfmert.tezgah.server.AppConfig
import io.github.mstfmert.tezgah.server.Ids
import java.util.Date
import java.util.UUID

/** Who is calling: the user and the device session the access token belongs to. */
data class UserPrincipal(val userId: UUID, val sessionId: UUID)

/**
 * Short-lived access tokens (15 minutes). The algorithm is pinned to HMAC-SHA256 and the token type
 * is checked, so a refresh token or a token signed another way is never accepted as an access token.
 */
class AccessTokens(private val config: AppConfig) {
    private val algorithm = Algorithm.HMAC256(config.jwtSecret)

    val verifier: JWTVerifier = (
        JWT.require(algorithm)
            .withIssuer(config.jwtIssuer)
            .withAudience(config.jwtAudience)
            .withClaim(TYPE, ACCESS)
            .acceptLeeway(5) as JWTVerifier.BaseVerification
        )
        .build(config.clock)

    fun issue(userId: UUID, sessionId: UUID, now: Long): Pair<String, Long> {
        val expiresAt = now + config.accessTokenMinutes * 60_000
        val token = JWT.create()
            .withIssuer(config.jwtIssuer)
            .withAudience(config.jwtAudience)
            .withSubject(userId.toString())
            .withClaim(SESSION, sessionId.toString())
            .withClaim(TYPE, ACCESS)
            .withIssuedAt(Date(now))
            .withExpiresAt(Date(expiresAt))
            .sign(algorithm)
        return token to expiresAt
    }

    companion object {
        const val SESSION = "sid"
        const val TYPE = "typ"
        const val ACCESS = "access"

        fun principal(subject: String?, session: String?): UserPrincipal? {
            val userId = Ids.parse(subject) ?: return null
            val sessionId = Ids.parse(session) ?: return null
            return UserPrincipal(userId, sessionId)
        }
    }
}
