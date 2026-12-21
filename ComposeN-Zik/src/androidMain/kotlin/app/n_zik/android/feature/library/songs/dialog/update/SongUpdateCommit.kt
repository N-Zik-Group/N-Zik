package app.n_zik.android.feature.library.songs.dialog.update

import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import app.n_zik.android.data.database.Database

/** Waits for the queued update and its cleanup, or propagates the write failure. */
internal suspend fun <T> awaitSongUpdateCommit(block: suspend Database.() -> T): T {
    val requestContext = coroutineContext
    return Database.awaitWriteBatch {
        requestContext.ensureActive()
        block()
    }
}
