package io.github.mstfmert.tezgah.server.services

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.auth.Sessions
import io.github.mstfmert.tezgah.server.auth.SmsSender
import io.github.mstfmert.tezgah.server.crypto.Crypto
import io.github.mstfmert.tezgah.server.crypto.FieldCrypto
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.PhoneCodes
import io.github.mstfmert.tezgah.server.db.PhoneCodes.Purpose
import io.github.mstfmert.tezgah.server.db.Tx
import io.github.mstfmert.tezgah.server.db.Users
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.PhoneCodeSent
import io.github.mstfmert.tezgah.shared.PhoneNumbers
import io.github.mstfmert.tezgah.shared.Rules
import io.ktor.http.HttpStatusCode
import java.security.SecureRandom
import java.time.Clock
import java.util.UUID

/**
 * Confirms mobile numbers with one-time SMS codes, and signs people in with a confirmed number.
 *
 * Abuse limits, all per number: one code a minute, [Rules.PHONE_CODES_PER_HOUR] an hour, codes
 * expire after five minutes and lock after [Rules.PHONE_CODE_MAX_ATTEMPTS] wrong guesses. Sign-in
 * answers the same way whether or not the number has an account, so it can't be used to find out
 * who is on Tezgah.
 */
class PhoneService(
    private val db: Database,
    private val users: Users,
    private val codes: PhoneCodes,
    private val crypto: FieldCrypto,
    private val sessions: Sessions,
    private val accounts: AccountService,
    private val sms: SmsSender,
    private val clock: Clock,
) {
    private val random = SecureRandom()

    /** Sends a code to confirm [rawPhone] for the signed-in user's account. */
    suspend fun startVerification(userId: UUID, rawPhone: String): PhoneCodeSent {
        val phone = normalize(rawPhone)
        val owner = db.read { users.findByPhone(this, phone) }
        if (owner != null && owner != userId) throw phoneTaken()
        return send(Purpose.VERIFY, phone, userId, deliver = true)
    }

    /** Checks the code and puts the number on the account. */
    suspend fun confirm(userId: UUID, rawPhone: String, code: String): MeDto {
        val phone = normalize(rawPhone)
        db.tx {
            val pending = check(Purpose.VERIFY, phone, code)
            if (pending.userId != userId) throw wrongCode()
            if (!users.setPhone(this, userId, phone, clock.millis())) throw phoneTaken()
        }
        return accounts.me(userId)
    }

    suspend fun remove(userId: UUID): MeDto {
        db.tx { users.clearPhone(this, userId) }
        return accounts.me(userId)
    }

    /** Sends a sign-in code if the number belongs to an account; answers the same either way. */
    suspend fun startLogin(rawPhone: String): PhoneCodeSent {
        val phone = normalize(rawPhone)
        val owner = db.read { users.findByPhone(this, phone) }
        return send(Purpose.LOGIN, phone, owner, deliver = owner != null)
    }

    suspend fun login(rawPhone: String, code: String, deviceName: String): AuthResponse {
        val phone = normalize(rawPhone)
        return db.tx {
            val pending = check(Purpose.LOGIN, phone, code)
            // The number may have moved to another account, or been removed, since the code was sent.
            val owner = users.findByPhone(this, phone)
            if (pending.userId == null || owner != pending.userId) throw wrongCode()
            if (users.isSuspended(this, owner)) throw ApiException.suspended()
            AuthResponse(sessions.create(this, owner, deviceName), users.publicUser(this, owner)!!)
        }
    }

    private suspend fun send(purpose: Purpose, phone: String, userId: UUID?, deliver: Boolean): PhoneCodeSent {
        val now = clock.millis()
        val hash = users.phoneHash(phone)
        val code = (0 until Rules.PHONE_CODE_LENGTH).joinToString("") { random.nextInt(10).toString() }
        val id = PhoneCodes.newId(now)
        val expiresAt = now + Rules.PHONE_CODE_TTL_SECONDS * 1000
        db.tx {
            // Two requests for the same number at once must not both pass the limits below.
            queryOne("SELECT pg_advisory_xact_lock(hashtext(?))", "phone|" + hash.joinToString("") { "%02x".format(it) }) { }
            val recent = codes.sentSince(this, hash, now - HOUR)
            recent.firstOrNull()?.let { last ->
                if (now - last < Rules.PHONE_CODE_RESEND_SECONDS * 1000) throw tooSoon()
            }
            if (recent.size >= Rules.PHONE_CODES_PER_HOUR) throw tooMany()
            codes.create(this, id, purpose, hash, userId, codeHash(id, code), now, expiresAt)
        }
        if (deliver) sms.send(phone, message(code))
        return PhoneCodeSent(expiresAt = expiresAt, resendAt = now + Rules.PHONE_CODE_RESEND_SECONDS * 1000)
    }

    /** Validates [code] against the live code; a wrong guess is counted even though the call fails. */
    private fun Tx.check(purpose: Purpose, phone: String, code: String): PhoneCodes.Pending {
        val now = clock.millis()
        val pending = codes.pending(this, purpose, users.phoneHash(phone)) ?: throw expired()
        if (now >= pending.expiresAt || pending.attempts >= Rules.PHONE_CODE_MAX_ATTEMPTS) throw expired()
        val clean = code.filter { it.isDigit() }
        if (clean.length != Rules.PHONE_CODE_LENGTH || !Crypto.constantTimeEquals(codeHash(pending.id, clean), pending.codeHash)) {
            codes.recordFailure(this, pending.id)
            // The failure must be saved even though the request fails, so commit it before throwing.
            connection.commit()
            throw wrongCode()
        }
        codes.markUsed(this, pending.id, now)
        return pending
    }

    private fun codeHash(id: UUID, code: String): ByteArray = crypto.lookupHash("code|$id|$code")

    private fun normalize(raw: String): String =
        PhoneNumbers.normalize(raw) ?: throw ApiException.validation(listOf(FieldError("phone", FieldError.Rule.INVALID)))

    private fun message(code: String) =
        "Tezgah doğrulama kodun: $code. Bu kodu kimseyle paylaşma; Tezgah çalışanları bile senden istemez."

    private fun phoneTaken() = ApiException.conflict("phone_taken", "This number is on another account")
    private fun wrongCode() = ApiException.unprocessable("wrong_code", "The code is wrong")
    private fun expired() = ApiException(HttpStatusCode.Gone, "code_expired", "The code has expired, ask for a new one")
    private fun tooSoon() = ApiException(HttpStatusCode.TooManyRequests, "code_cooldown", "Wait a minute before asking for another code")
    private fun tooMany() = ApiException(HttpStatusCode.TooManyRequests, "too_many_codes", "Too many codes for this number, try again later")

    private companion object {
        const val HOUR = 60L * 60 * 1000
    }
}
