package io.github.mstfmert.tezgah.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.work.WorkManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mstfmert.tezgah.BuildConfig
import io.github.mstfmert.tezgah.data.local.TezgahDatabase
import io.github.mstfmert.tezgah.data.remote.HttpClientFactory
import io.github.mstfmert.tezgah.data.remote.KtorTezgahApi
import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.data.repository.ChatRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.session.DataStoreSessionStore
import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.data.work.ImageDecoderPhotoPreparer
import io.github.mstfmert.tezgah.data.work.PhotoPreparer
import io.github.mstfmert.tezgah.data.work.PhotoUploadScheduler
import io.github.mstfmert.tezgah.data.work.WorkManagerPhotoUploadScheduler
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("session") }

    @Provides
    @Singleton
    fun sessionStore(dataStore: DataStore<Preferences>): SessionStore = DataStoreSessionStore(dataStore)

    @Provides
    @Singleton
    fun httpClient(session: SessionStore): HttpClient = HttpClientFactory.create(OkHttp.create(), session)

    @Provides
    @Singleton
    fun api(client: HttpClient, session: SessionStore): TezgahApi = KtorTezgahApi(client, BuildConfig.API_BASE_URL, session)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): TezgahDatabase =
        Room.databaseBuilder(context, TezgahDatabase::class.java, "tezgah.db").build()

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
    fun listingRepository(api: TezgahApi, db: TezgahDatabase, uploads: PhotoUploadScheduler) =
        ListingRepository(api, db, uploads)

    @Provides
    @Singleton
    fun authRepository(api: TezgahApi, session: SessionStore, listings: ListingRepository) =
        AuthRepository(api, session, onUserChange = { listings.clearCache() })

    @Provides
    @Singleton
    fun chatRepository(api: TezgahApi, session: SessionStore, scope: CoroutineScope) = ChatRepository(api, session, scope)
}
