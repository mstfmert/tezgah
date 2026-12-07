package io.github.mstfmert.tezgah.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.remote.TezgahApi
import java.io.File
import java.io.IOException

/**
 * Uploads a listing's prepared photos one by one, in order. Each file is deleted once the server
 * has it, so a retry after a dropped connection continues where it stopped instead of duplicating.
 */
@HiltWorker
class PhotoUploadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val api: TezgahApi,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val listingId = inputData.getLong(KEY_LISTING_ID, -1)
        val files = inputData.getNullableStringArray(KEY_FILES).orEmpty().filterNotNull().map(::File)
        if (listingId < 0) return Result.failure()

        for (file in files) {
            if (!file.exists()) continue // uploaded on an earlier attempt
            try {
                api.uploadPhoto(listingId, file.readBytes(), "image/jpeg")
                file.delete()
            } catch (e: IOException) {
                return if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else giveUp(files)
            } catch (e: ApiError) {
                // 5xx may be temporary; 4xx (listing deleted, limit reached, signed out) will not get better.
                return if (e.status >= 500 && runAttemptCount < MAX_ATTEMPTS) Result.retry() else giveUp(files)
            }
        }
        return Result.success()
    }

    private fun giveUp(files: List<File>): Result {
        files.forEach { it.delete() }
        return Result.failure()
    }

    companion object {
        const val KEY_LISTING_ID = "listing_id"
        const val KEY_FILES = "files"
        const val MAX_ATTEMPTS = 8
    }
}
