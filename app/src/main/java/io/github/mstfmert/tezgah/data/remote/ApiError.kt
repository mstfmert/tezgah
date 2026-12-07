package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.shared.FieldError

/** A failed API call the server explained. Network failures stay as IOException. */
class ApiError(
    val status: Int,
    val code: String,
    override val message: String,
    val fields: List<FieldError> = emptyList(),
) : Exception(message) {
    val isUnauthorized get() = status == 401
}
