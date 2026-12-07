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
        fun forbidden() = ApiException(HttpStatusCode.Forbidden, "forbidden", "You can't do that")
        fun tooLarge() = ApiException(HttpStatusCode.PayloadTooLarge, "too_large", "Photo is larger than 5 MB")
        fun badRequest(message: String) = ApiException(HttpStatusCode.BadRequest, "bad_request", message)
        fun validation(fields: List<FieldError>) =
            ApiException(HttpStatusCode.UnprocessableEntity, "validation_failed", "Some fields are invalid", fields)
    }
}

fun List<FieldError>.throwIfAny() {
    if (isNotEmpty()) throw ApiException.validation(this)
}
