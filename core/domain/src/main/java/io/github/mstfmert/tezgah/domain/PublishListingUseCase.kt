package io.github.mstfmert.tezgah.domain

import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.shared.FieldError
import java.io.File
import javax.inject.Inject

sealed interface PublishResult {
    data class Published(val listingId: String) : PublishResult

    /** The draft, or the server, found problems; [step] is the first step that holds one. */
    data class Invalid(val errors: List<FieldError>, val step: Int) : PublishResult
}

/**
 * Publishes a finished draft: checks it with the same rules the server uses, creates the listing and
 * queues its photos for upload. Field errors come back as [PublishResult.Invalid] so the form can
 * show them; anything else (no network, server down) is thrown.
 */
class PublishListingUseCase @Inject constructor(
    private val listings: ListingRepository,
    private val catalogs: CatalogRepository,
) {
    suspend operator fun invoke(draft: ListingDraft): PublishResult {
        // Normally caught step by step already; this guards against a catalog that changed meanwhile.
        val problems = draft.allErrors(catalogs.catalog.value)
        if (problems.isNotEmpty()) return invalid(problems)
        return try {
            val listing = listings.create(draft.toRequest(), draft.photos.map(::File), draft.id)
            PublishResult.Published(listing.id)
        } catch (e: ApiError) {
            if (e.fields.isEmpty()) throw e
            invalid(e.fields)
        }
    }

    private fun invalid(errors: List<FieldError>) = PublishResult.Invalid(errors, errors.minOf { ListingDraft.stepOf(it.field) })
}
