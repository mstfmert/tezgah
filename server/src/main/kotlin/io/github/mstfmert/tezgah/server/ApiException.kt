package io.github.mstfmert.tezgah.server

import io.github.mstfmert.tezgah.shared.FieldError
import io.ktor.http.HttpStatusCode

/** An error that is safe to show to the client as-is. */
class ApiException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
    val fields: List<FieldError> = emptyList(),
) : RuntimeException(message) {
    companion object {
        fun notFound(what: String) = ApiException(HttpStatusCode.NotFound, "not_found", "$what not found")
        fun forbidden(message: String = "You can't do that") = ApiException(HttpStatusCode.Forbidden, "forbidden", message)
        fun unauthorized() = ApiException(HttpStatusCode.Unauthorized, "unauthorized", "Sign in first")
        fun tooLarge(message: String = "Photo is larger than 10 MB") = ApiException(HttpStatusCode.PayloadTooLarge, "too_large", message)
        fun suspended() = ApiException(HttpStatusCode.Forbidden, "account_suspended", "This account is suspended. Contact support if you think this is a mistake")
        fun badRequest(message: String) = ApiException(HttpStatusCode.BadRequest, "bad_request", message)
        fun conflict(code: String, message: String) = ApiException(HttpStatusCode.Conflict, code, message)
        fun unprocessable(code: String, message: String) = ApiException(HttpStatusCode.UnprocessableEntity, code, message)
        fun validation(fields: List<FieldError>) =
            ApiException(HttpStatusCode.UnprocessableEntity, "validation_failed", "Some fields are invalid", fields)
    }
}

fun List<FieldError>.throwIfAny() {
    if (isNotEmpty()) throw ApiException.validation(this)
}
