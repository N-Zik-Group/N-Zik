package app.n_zik.android.design.image

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

import app.n_zik.android.core.coroutines.NzikDispatchers

/** Orders avatar replacement and removal, including blocking IO finishing after cancellation. */
internal class ProfilePhotoWriteQueue {
    private companion object {
        val mutex = Mutex()
    }

    suspend fun save(isCurrent: () -> Boolean, write: suspend () -> Boolean): Boolean = mutex.withLock {
        if (isCurrent()) write() else false
    }

    /** Invalidate the picker on the caller thread before waiting for a blocking save. */
    fun remove(
        scope: CoroutineScope,
        previous: Job?,
        invalidate: () -> Unit,
        delete: () -> Unit,
        onRemoved: () -> Unit,
    ): Job {
        previous?.cancel()
        invalidate()
        return scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                mutex.withLock {
                    previous?.cancelAndJoin()
                    withContext(NzikDispatchers.DATA) { delete() }
                }
            }
            onRemoved()
        }
    }
}
