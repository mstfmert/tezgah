package io.github.mstfmert.tezgah.server.auth

import at.favre.lib.crypto.bcrypt.BCrypt
import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import io.github.mstfmert.tezgah.server.AppConfig
import java.time.Duration
import java.util.Date

object PasswordHasher {
    private const val COST = 12

    fun hash(password: String): String = BCrypt.withDefaults().hashToString(COST, password.toCharArray())

    fun verify(password: String, hash: String): Boolean =
        BCrypt.verifyer().verify(password.toCharArray(), hash.toCharArray()).verified

    /** A real hash to compare against when the email is unknown, so timing doesn't reveal accounts. */
    val dummyHash: String by lazy { hash("not-a-real-password") }
}

class JwtService(private val config: AppConfig) {
    private val algorithm = Algorithm.HMAC256(config.jwtSecret)

    val verifier: JWTVerifier = JWT.require(algorithm)
        .withIssuer(config.jwtIssuer)
        .withAudience(config.jwtAudience)
        .build()

    fun issue(userId: Long, now: Long = System.currentTimeMillis()): String = JWT.create()
        .withIssuer(config.jwtIssuer)
        .withAudience(config.jwtAudience)
        .withClaim(USER_ID, userId)
        .withIssuedAt(Date(now))
        .withExpiresAt(Date(now + Duration.ofDays(config.tokenLifetimeDays).toMillis()))
        .sign(algorithm)

    companion object {
        const val USER_ID = "uid"
    }
}
