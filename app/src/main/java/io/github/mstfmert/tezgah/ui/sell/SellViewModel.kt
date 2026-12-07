package io.github.mstfmert.tezgah.ui.sell

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.Money
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.work.PhotoPreparer
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SellUiState(
    val photos: List<Uri> = emptyList(),
    val title: String = "",
    val description: String = "",
    val price: String = "",
    val category: Category = Category.OTHER,
    val condition: ItemCondition = ItemCondition.GOOD,
    val city: String = "",
    /** Errors appear only after the first publish attempt, then update as the user types. */
    val showErrors: Boolean = false,
    val serverErrors: List<FieldError> = emptyList(),
    val submitting: Boolean = false,
    @StringRes val error: Int? = null,
) {
    val priceKurus: Long? get() = Money.parseLira(price)

    fun toRequest() = CreateListingRequest(title, description, priceKurus ?: -1, category, condition, city)

    val fieldErrors: List<FieldError>
        get() = if (!showErrors) emptyList() else {
            val local = Rules.validate(toRequest()).map { if (it.field == "price" && price.isBlank()) it.copy(rule = FieldError.Rule.REQUIRED) else it }
            (local + serverErrors).distinctBy { it.field }
        }

    val remainingPhotos: Int get() = Rules.MAX_PHOTOS - photos.size
}

@HiltViewModel
class SellViewModel @Inject constructor(
    private val listings: ListingRepository,
    private val preparer: PhotoPreparer,
) : ViewModel() {
    private val _state = MutableStateFlow(SellUiState())
    val state: StateFlow<SellUiState> = _state.asStateFlow()
    private val _published = Channel<Long>(Channel.BUFFERED)
    /** Emits the new listing's id once it is created. */
    val published: Flow<Long> = _published.receiveAsFlow()

    fun addPhotos(uris: List<Uri>) = _state.update { s ->
        s.copy(photos = (s.photos + uris).distinct().take(Rules.MAX_PHOTOS))
    }

    fun removePhoto(uri: Uri) = _state.update { it.copy(photos = it.photos - uri) }
    fun setTitle(v: String) = _state.update { it.copy(title = v, serverErrors = it.serverErrors.filterNot { e -> e.field == "title" }) }
    fun setDescription(v: String) = _state.update { it.copy(description = v, serverErrors = it.serverErrors.filterNot { e -> e.field == "description" }) }
    fun setPrice(v: String) = _state.update { it.copy(price = v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(15)) }
    fun setCategory(v: Category) = _state.update { it.copy(category = v) }
    fun setCondition(v: ItemCondition) = _state.update { it.copy(condition = v) }
    fun setCity(v: String) = _state.update { it.copy(city = v) }

    fun publish() {
        val current = _state.value.copy(showErrors = true, serverErrors = emptyList(), error = null)
        _state.value = current
        if (current.submitting || current.fieldErrors.isNotEmpty()) return

        _state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            try {
                val files = preparer.prepare(current.photos)
                val listing = try {
                    listings.create(current.toRequest(), files)
                } catch (e: Exception) {
                    files.forEach { it.delete() } // nothing will upload them
                    throw e
                }
                _state.value = SellUiState()
                _published.send(listing.id)
            } catch (e: ApiError) {
                _state.update { it.copy(submitting = false, serverErrors = e.fields, error = if (e.fields.isEmpty()) e.messageRes() else null) }
            } catch (e: Exception) {
                _state.update { it.copy(submitting = false, error = e.messageRes()) }
            }
        }
    }
}
