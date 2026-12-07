package io.github.mstfmert.tezgah.ui.sell

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.Money
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.work.PhotoPreparer
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CategoryDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.PriceHintDto
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.util.UUID
import javax.inject.Inject

/** Everything the seller has entered. Saved across process death, so a half-written listing survives. */
@Serializable
data class SellDraft(
    /** Sent as the idempotency key: retrying "publish" can never post the listing twice. */
    val id: String = UUID.randomUUID().toString(),
    val step: Int = 0,
    /** Upload-ready JPEGs in app storage, already resized and stripped of EXIF location. */
    val photos: List<String> = emptyList(),
    val title: String = "",
    val description: String = "",
    val categoryId: String? = null,
    val condition: ItemCondition? = null,
    val attributes: Map<String, String> = emptyMap(),
    val price: String = "",
    val negotiable: Boolean = true,
    val city: String = "",
    val district: String = "",
) {
    val priceKurus: Long? get() = Money.parseLira(price)
    val isEmpty: Boolean get() = photos.isEmpty() && title.isBlank() && description.isBlank() && price.isBlank()

    fun toRequest() = CreateListingRequest(
        title = title.trim(),
        description = description.trim(),
        priceKurus = priceKurus ?: -1,
        categoryId = categoryId.orEmpty(),
        condition = condition ?: ItemCondition.GOOD,
        city = city.trim(),
        district = district.trim(),
        negotiable = negotiable,
        attributes = attributes.filterValues { it.isNotBlank() }.mapValues { it.value.trim() },
    )
}

data class SellUiState(
    val draft: SellDraft = SellDraft(),
    val preparingPhotos: Int = 0,
    /** Errors appear only after the seller tries to continue, then update as they type. */
    val showErrors: Boolean = false,
    val serverErrors: List<FieldError> = emptyList(),
    val priceHint: PriceHintDto? = null,
    val submitting: Boolean = false,
    @StringRes val error: Int? = null,
) {
    val remainingPhotos: Int get() = Rules.MAX_PHOTOS - draft.photos.size - preparingPhotos
}

/** Which step a field lives on, so a server error can send the seller back to it. */
internal fun stepOf(field: String): Int = when {
    field == "photos" -> 0
    field in setOf("title", "description", "categoryId", "condition", "attributes") || field.startsWith("attributes.") -> 1
    else -> 2
}

/** Validation errors for one step; the shared rules are the same ones the server applies. */
internal fun SellDraft.errors(step: Int, catalog: CatalogDto): List<FieldError> {
    val all = buildList {
        if (photos.isEmpty()) add(FieldError("photos", FieldError.Rule.REQUIRED))
        if (condition == null) add(FieldError("condition", FieldError.Rule.REQUIRED))
        addAll(
            Rules.validate(toRequest(), catalog).map {
                if (it.field == "price" && price.isBlank()) it.copy(rule = FieldError.Rule.REQUIRED) else it
            },
        )
        if (categoryId == null) {
            removeAll { it.field == "categoryId" }
            add(FieldError("categoryId", FieldError.Rule.REQUIRED))
        }
    }
    return all.filter { stepOf(it.field) == step }.distinctBy { it.field }
}

@HiltViewModel
class SellViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val listings: ListingRepository,
    private val catalogs: CatalogRepository,
    private val preparer: PhotoPreparer,
) : ViewModel() {
    val catalog: StateFlow<CatalogDto> = catalogs.catalog

    private val _state = MutableStateFlow(
        SellUiState(draft = savedState.get<String>(KEY)?.let { runCatching { TezgahJson.decodeFromString(SellDraft.serializer(), it) }.getOrNull() } ?: SellDraft()),
    )
    val state: StateFlow<SellUiState> = _state.asStateFlow()

    private val _published = Channel<String>(Channel.BUFFERED)

    /** Emits the new listing's id once it is created. */
    val published: Flow<String> = _published.receiveAsFlow()

    private var hintJob: Job? = null

    init {
        _state.value.draft.categoryId?.let { loadPriceHint(it) }
    }

    /** Category suggestions for the title as typed: one tap instead of walking the tree. */
    fun suggestions(title: String): List<CategoryDto> =
        if (title.trim().length < 3) emptyList() else catalogs.suggester().suggest(title, limit = 3)

    private fun edit(block: (SellDraft) -> SellDraft) {
        _state.update { s ->
            val draft = block(s.draft)
            savedState[KEY] = TezgahJson.encodeToString(SellDraft.serializer(), draft)
            s.copy(draft = draft, error = null)
        }
    }

    fun addPhotos(uris: List<Uri>) {
        val take = uris.take(_state.value.remainingPhotos)
        if (take.isEmpty()) return
        _state.update { it.copy(preparingPhotos = it.preparingPhotos + take.size) }
        viewModelScope.launch {
            val files = runCatching { preparer.prepare(take) }.getOrElse { e ->
                _state.update { it.copy(error = e.messageRes()) }
                emptyList()
            }
            _state.update { it.copy(preparingPhotos = (it.preparingPhotos - take.size).coerceAtLeast(0)) }
            if (files.isNotEmpty()) edit { d -> d.copy(photos = (d.photos + files.map { it.absolutePath }).take(Rules.MAX_PHOTOS)) }
        }
    }

    fun removePhoto(path: String) {
        File(path).delete()
        edit { it.copy(photos = it.photos - path) }
    }

    fun makeCover(path: String) = edit { it.copy(photos = listOf(path) + (it.photos - path)) }

    fun setTitle(v: String) = edit { it.copy(title = v.take(Rules.TITLE_MAX)) }
    fun setDescription(v: String) = edit { it.copy(description = v.take(Rules.DESCRIPTION_MAX)) }
    fun setCondition(v: ItemCondition) = edit { it.copy(condition = v) }
    fun setPrice(v: String) = edit { it.copy(price = v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(13)) }
    fun setNegotiable(v: Boolean) = edit { it.copy(negotiable = v) }
    fun setCity(v: String) = edit { it.copy(city = v.take(Rules.CITY_MAX)) }
    fun setDistrict(v: String) = edit { it.copy(district = v.take(Rules.DISTRICT_MAX)) }

    fun setAttribute(key: String, value: String?) = edit {
        it.copy(attributes = if (value.isNullOrEmpty()) it.attributes - key else it.attributes + (key to value))
    }

    fun setCategory(id: String) {
        if (id == _state.value.draft.categoryId) return
        // Attributes belong to a category; keep only those the new one also has.
        val allowed = catalog.value.category(id)?.attributes?.map { it.key }?.toSet().orEmpty()
        edit { it.copy(categoryId = id, attributes = it.attributes.filterKeys { key -> key in allowed }) }
        loadPriceHint(id)
    }

    private fun loadPriceHint(categoryId: String) {
        hintJob?.cancel()
        _state.update { it.copy(priceHint = null) }
        hintJob = viewModelScope.launch {
            val hint = listings.priceHint(categoryId)
            _state.update { if (it.draft.categoryId == categoryId) it.copy(priceHint = hint) else it }
        }
    }

    /** Moves on if this step is complete; otherwise shows what is missing. */
    fun next() {
        val s = _state.value
        val errors = s.draft.errors(s.draft.step, catalog.value)
        if (errors.isNotEmpty()) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        if (s.draft.step < LAST_STEP) {
            _state.update { it.copy(showErrors = false) }
            edit { it.copy(step = it.step + 1) }
        } else {
            publish()
        }
    }

    fun back(): Boolean {
        if (_state.value.draft.step == 0) return false
        _state.update { it.copy(showErrors = false, serverErrors = emptyList()) }
        edit { it.copy(step = it.step - 1) }
        return true
    }

    /** Throws the draft away, including its prepared photos. */
    fun discard() {
        _state.value.draft.photos.forEach { File(it).delete() }
        _state.value = SellUiState()
        savedState.remove<String>(KEY)
    }

    private fun publish() {
        val s = _state.value
        if (s.submitting) return
        _state.update { it.copy(submitting = true, serverErrors = emptyList(), error = null) }
        viewModelScope.launch {
            try {
                val listing = listings.create(s.draft.toRequest(), s.draft.photos.map(::File), s.draft.id)
                // The upload worker owns the photo files now; start a fresh draft without deleting them.
                _state.value = SellUiState()
                savedState.remove<String>(KEY)
                _published.send(listing.id)
            } catch (e: ApiError) {
                val firstStep = e.fields.minOfOrNull { stepOf(it.field) }
                _state.update {
                    it.copy(
                        submitting = false,
                        serverErrors = e.fields,
                        showErrors = e.fields.isNotEmpty(),
                        error = if (e.fields.isEmpty()) e.messageRes() else null,
                    )
                }
                if (firstStep != null) edit { it.copy(step = firstStep) }
            } catch (e: Exception) {
                _state.update { it.copy(submitting = false, error = e.messageRes()) }
            }
        }
    }

    companion object {
        const val LAST_STEP = 2
        private const val KEY = "draft"
    }
}
