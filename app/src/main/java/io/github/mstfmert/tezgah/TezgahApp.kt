package io.github.mstfmert.tezgah

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import io.github.mstfmert.tezgah.firebase.Diagnostics
import io.github.mstfmert.tezgah.firebase.RemoteFlags
import io.github.mstfmert.tezgah.notify.Notifications
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class TezgahApp :
    Application(),
    Configuration.Provider,
    SingletonImageLoader.Factory {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var okHttpClient: Lazy<OkHttpClient>

    @Inject
    lateinit var diagnostics: Diagnostics

    @Inject
    lateinit var flags: RemoteFlags

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        diagnostics.start()
        flags.start()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    // Photos load through the app's OkHttp client, sharing its connection pool with the API.
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient.get() })) }
        .crossfade(true)
        .build()
}
