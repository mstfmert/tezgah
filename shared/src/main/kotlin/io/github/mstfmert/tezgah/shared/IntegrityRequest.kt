package io.github.mstfmert.tezgah.shared

import java.security.MessageDigest

/**
 * What a Play Integrity token is bound to. The app puts this hash in its token request and the
 * server recomputes it from the request body, so a token captured for one number can't be
 * replayed to send codes to another. Both sides use this one function.
 */
object IntegrityRequest {
    const val HEADER = "X-Integrity-Token"

    /** Sending a verification code to [phone], written in any form people type it. */
    fun phoneCode(phone: String): String = sha256Hex("phone-code:" + (PhoneNumbers.normalize(phone) ?: phone.trim()))

    private fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
