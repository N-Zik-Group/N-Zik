package app.n_zik.android.core.rescue.process

import java.io.File

import timber.log.Timber

import app.n_zik.android.core.rescue.process.RescueProcess.ALIVE_MARKER_NAME
import app.n_zik.android.core.rescue.process.RescueProcess.ALIVE_MARKER_STALE_MS

internal object RescueAliveMarker {
    fun delete(filesDir: File, logTag: String) {
        val marker = File(filesDir, ALIVE_MARKER_NAME)
        if (marker.exists() && !marker.delete()) {
            Timber.tag(logTag).w("Could not delete the alive marker (%s)", marker.name)
        }
    }

    fun write(filesDir: File, payload: String, logTag: String) {
        val marker = File(filesDir, ALIVE_MARKER_NAME)
        marker.parentFile?.mkdirs()
        runCatching {
            val tmp = File(marker.path + ".tmp")
            tmp.writeText(payload + "\n")
            if (tmp.renameTo(marker)) return
            // Windows rename cannot replace an existing marker.
            if (marker.delete() && tmp.renameTo(marker)) return
            tmp.delete()
            Timber.tag(logTag).w("Atomic marker write failed; falling back to a direct (non-atomic) write")
            marker.writeText(payload + "\n")
        }.onFailure {
            Timber.tag(logTag).w(it, "Could not refresh the alive marker (%s)", marker.name)
        }
    }

    fun isFresh(filesDir: File, now: Long): Boolean {
        val marker = File(filesDir, ALIVE_MARKER_NAME)
        val mtime = marker.lastModified()
        // A clock rewind must not make an old marker appear fresh.
        return mtime > 0L && now - mtime in 0L..ALIVE_MARKER_STALE_MS
    }
}
