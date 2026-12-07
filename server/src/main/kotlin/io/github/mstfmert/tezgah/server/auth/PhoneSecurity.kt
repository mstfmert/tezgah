package io.github.mstfmert.tezgah.server.auth

import io.github.mstfmert.tezgah.shared.PhoneNumbers
import org.slf4j.LoggerFactory

/** Sends a text message. The real provider (Netgsm, İleti Merkezi, ...) plugs in here. */
fun interface SmsSender {
    suspend fun send(phone: String, text: String)
}

/**
 * Development sender: writes the message to the server log instead of sending it, so codes can
 * be tried without an SMS account. The number is masked; the code is not, since that's the point.
 */
class LogSmsSender : SmsSender {
    private val log = LoggerFactory.getLogger(LogSmsSender::class.java)
    override suspend fun send(phone: String, text: String) {
        log.warn("SMS to {} (not sent, development sender): {}", PhoneNumbers.mask(phone), text)
    }
}

/**
 * Checks that a request comes from the genuine app on a real device before an SMS is paid for.
 * [PlayIntegrityCheck] decodes the token from the `X-Integrity-Token` header with Google's API and
 * checks it was made for this request ([requestHash], see `IntegrityRequest`). Until it is
 * configured, [Off] lets every request through and rate limits alone protect the SMS budget.
 */
fun interface IntegrityCheck {
    suspend fun allows(token: String?, requestHash: String): Boolean

    companion object {
        val Off = IntegrityCheck { _, _ -> true }
    }
}
