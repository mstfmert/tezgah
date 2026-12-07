package io.github.mstfmert.tezgah.data.work

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.concurrent.TimeUnit

interface PhotoUploadScheduler {
    fun schedule(listingId: Long, photos: List<File>)

    /** Ids of listings whose photos are still waiting or uploading. */
    fun pendingListingIds(): Flow<Set<Long>>
}

class WorkManagerPhotoUploadScheduler(private val workManager: WorkManager) : PhotoUploadScheduler {
    override fun schedule(listingId: Long, photos: List<File>) {
        val request = OneTimeWorkRequestBuilder<PhotoUploadWorker>()
            .setInputData(
                workDataOf(
                    PhotoUploadWorker.KEY_LISTING_ID to listingId,
                    PhotoUploadWorker.KEY_FILES to photos.map { it.absolutePath }.toTypedArray(),
                ),
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag("$TAG_LISTING$listingId")
            .build()
        workManager.enqueueUniqueWork("photos-$listingId", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    override fun pendingListingIds(): Flow<Set<Long>> = workManager.getWorkInfosByTagFlow(TAG).map { infos ->
        infos.filter { !it.state.isFinished }
            .flatMap { info -> info.tags.filter { it.startsWith(TAG_LISTING) }.mapNotNull { it.removePrefix(TAG_LISTING).toLongOrNull() } }
            .toSet()
    }

    companion object {
        const val TAG = "photo-upload"
        private const val TAG_LISTING = "photo-upload-listing-"
    }
}
