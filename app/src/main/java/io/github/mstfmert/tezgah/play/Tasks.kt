package io.github.mstfmert.tezgah.play

import android.util.Log
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** The task's result, or null when it failed or was cancelled (the reason is logged, not thrown). */
internal suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (!task.isSuccessful) Log.w("Tasks", "Google Play services task failed: ${task.exception?.message}")
        continuation.resume(if (task.isSuccessful) task.result else null)
    }
}
