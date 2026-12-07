package io.github.mstfmert.tezgah.data

import io.github.mstfmert.tezgah.core.data.BuildConfig

/**
 * Links that leave the app. The server answers them with a preview page, and Android opens them in
 * the app when it is installed (the app's manifest claims the same host with App Links).
 */
object WebLinks {
    val base: String = BuildConfig.API_BASE_URL.trimEnd('/')

    fun listing(id: String): String = "$base/listing/$id"
}
