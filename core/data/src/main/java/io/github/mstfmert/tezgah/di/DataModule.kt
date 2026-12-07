package io.github.mstfmert.tezgah.di

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.work.WorkManager
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mstfmert.tezgah.core.data.BuildConfig
import io.github.mstfmert.tezgah.data.local.TezgahDatabase
import io.github.mstfmert.tezgah.data.remote.HttpClientFactory
import io.github.mstfmert.tezgah.data.remote.IntegrityTokens
import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.data.remote.TokenManager
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.data.repository.ChatRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.repository.RecentlyViewed
import io.github.mstfmert.tezgah.data.repository.SafetyRepository
import io.github.mstfmert.tezgah.data.session.DataStoreSessionStore
import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.data.session.TinkSecretCipher
import io.github.mstfmert.tezgah.data.work.ImageDecoderPhotoPreparer
import io.github.mstfmert.tezgah.data.work.PhotoPreparer
import io.github.mstfmert.tezgah.data.work.PhotoUploadScheduler
import io.github.mstfmert.tezgah.data.work.WorkManagerPhotoUploadScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("session") }

    @Provides
    @Singleton
    fun sessionStore(@ApplicationContext context: Context, dataStore: DataStore<Preferences>): SessionStore =
        DataStoreSessionStore(dataStore, TinkSecretCipher(context))

    // The HTTP client needs the token manager (to authorize calls) and the token manager needs the
    // API (to refresh); Lazy breaks the cycle. Image loading shares this client and its connections.
    @Provides
    @Singleton
    fun okHttpClient(tokens: Lazy<TokenManager>): OkHttpClient = HttpClientFactory.okHttp(
        tokens = { tokens.get() },
        deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        logging = BuildConfig.DEBUG,
        pinner = HttpClientFactory.pinnerFor(BuildConfig.API_BASE_URL, BuildConfig.CERT_PINS.split(",").filter { it.isNotBlank() }),
    )

    @Provides
    @Singleton
    fun tokenManager(session: SessionStore, api: Lazy<TezgahApi>): TokenManager =
        TokenManager(session, refresher = { api.get().refresh(it) })

    @Provides
    @Singleton
    fun api(client: OkHttpClient, integrity: IntegrityTokens): TezgahApi =
        HttpClientFactory.api(client, BuildConfig.API_BASE_URL, integrity = integrity)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): TezgahDatabase =
        Room.databaseBuilder(context, TezgahDatabase::class.java, "tezgah.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    @Singleton
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)

    @Provides
    @Singleton
    fun uploadScheduler(workManager: WorkManager): PhotoUploadScheduler = WorkManagerPhotoUploadScheduler(workManager)

    @Provides
    fun photoPreparer(@ApplicationContext context: Context): PhotoPreparer = ImageDecoderPhotoPreparer(context)

    @Provides
    @Singleton
    fun catalogRepository(@ApplicationContext context: Context, api: TezgahApi) =
        CatalogRepository(api, File(context.filesDir, "catalog"), appVersionCode(context))

    @Provides
    @Singleton
    fun listingRepository(api: TezgahApi, db: TezgahDatabase, uploads: PhotoUploadScheduler) =
        ListingRepository(api, db, uploads)

    @Provides
    @Singleton
    fun recentlyViewed(@ApplicationContext context: Context): RecentlyViewed =
        RecentlyViewed(PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("recent") })

    @Provides
    @Singleton
    fun authRepository(api: TezgahApi, session: SessionStore, listings: ListingRepository, recent: RecentlyViewed) =
        AuthRepository(api, session, onUserChange = {
            listings.clearCache()
            recent.clear()
        })

    @Provides
    @Singleton
    fun chatRepository(api: TezgahApi, session: SessionStore, scope: CoroutineScope) = ChatRepository(api, session, scope)

    @Provides
    @Singleton
    fun safetyRepository(api: TezgahApi) = SafetyRepository(api)
}

/** The installed app's version code (this library's BuildConfig would only know the library's). */
private fun appVersionCode(context: Context): Int =
    PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)).toInt()
