package app.n_zik.android.data.profiles.cleanup

import java.io.File

internal const val RewindCaptureMaxAgeMs = 24L * 60L * 60L * 1000L
private val rewindCaptureName = Regex(
    """NZik_Rewind_(?:GLOBAL|[0-9]{4}(?:_(?:0[1-9]|1[0-2]))?)_(?:0[0-9]|1[0-6]|[0-9]{13})[.]png"""
)

internal fun isExpiredRewindCapture(file: File, now: Long = System.currentTimeMillis()): Boolean =
    rewindCaptureName.matches(file.name) && file.lastModified() in 1L until now - RewindCaptureMaxAgeMs
