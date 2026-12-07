package io.github.mstfmert.tezgah.data.repository

import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.shared.AppConfigDto
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CategorySuggester
import io.github.mstfmert.tezgah.shared.DefaultCatalog
import io.github.mstfmert.tezgah.shared.TezgahJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** What the app knows about the server's requirements. */
sealed interface AppStatus {
    data object Unknown : AppStatus
    data object Ok : AppStatus

    /** This build is too old for the server and must be updated from the store. */
    data object UpdateRequired : AppStatus
}

/**
 * Categories and their attributes. The app ships with a copy so the first launch and offline use
 * work; a newer copy from the server replaces it when /config reports a different version.
 */
class CatalogRepository(
    private val api: TezgahApi,
    private val cacheDir: File,
    private val versionCode: Int,
) {
    private val file get() = File(cacheDir, "catalog.json")
    private val etagFile get() = File(cacheDir, "catalog.etag")

    private val _catalog = MutableStateFlow(DefaultCatalog.catalog)
    val catalog: StateFlow<CatalogDto> = _catalog.asStateFlow()

    private val _status = MutableStateFlow<AppStatus>(AppStatus.Unknown)
    val status: StateFlow<AppStatus> = _status.asStateFlow()

    @Volatile private var suggester: Pair<CatalogDto, CategorySuggester>? = null

    fun suggester(): CategorySuggester {
        val current = catalog.value
        suggester?.let { (c, s) -> if (c === current) return s }
        return CategorySuggester(current).also { suggester = current to it }
    }

    /** Loads the cached copy, then checks the server. Network failures keep what we have. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        loadCached()?.let { if (it.version > _catalog.value.version) _catalog.value = it }
        val config: AppConfigDto = runCatching { api.config() }.getOrNull() ?: return@withContext
        _status.value = if (versionCode < config.minVersionCode) AppStatus.UpdateRequired else AppStatus.Ok
        if (config.catalogVersion == _catalog.value.version) return@withContext
        val response = runCatching { api.catalog(etagFile.takeIf { it.exists() }?.readText()) }.getOrNull() ?: return@withContext
        val fresh = response.catalog ?: return@withContext
        _catalog.value = fresh
        runCatching {
            cacheDir.mkdirs()
            file.writeText(TezgahJson.encodeToString(CatalogDto.serializer(), fresh))
            response.etag?.let { etagFile.writeText(it) }
        }
    }

    private fun loadCached(): CatalogDto? = runCatching {
        if (!file.exists()) null else TezgahJson.decodeFromString(CatalogDto.serializer(), file.readText())
    }.getOrNull()
}
