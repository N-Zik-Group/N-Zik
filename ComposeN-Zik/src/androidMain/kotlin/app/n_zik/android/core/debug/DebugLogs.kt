package app.n_zik.android.core.debug

import java.io.File

import android.content.Context

import app.n_zik.android.data.profiles.preferences.getActiveProfile

/** Serializes confirmed cleanup with the in-process diagnostic writers. */
internal val diagnosticFileMutationLock = Any()

internal const val DEBUG_LOG_FILE_NAME = "N-Zik_log.txt"

internal const val DEBUG_CRASH_LOG_FILE_NAME = "N-Zik_crash_log.txt"

internal fun profileDiagnosticsDir(context: Context, profileId: String = getActiveProfile(context)): File =
    context.filesDir.resolve("profiles/$profileId/diagnostics")

/** Lists debug and crash logs, including those not yet created. */
fun debugLogFiles(logsDir: File): List<File> =
    listOf(
        File(logsDir, DEBUG_LOG_FILE_NAME),
        File(logsDir, DEBUG_CRASH_LOG_FILE_NAME)
    )

/** Disabling debug logging leaves independent crash reports intact. */
fun purgeDebugLogs(logsDir: File): Int = synchronized(diagnosticFileMutationLock) {
    debugLogFiles(logsDir).count { it.name == DEBUG_LOG_FILE_NAME && it.isFile && it.delete() }
}
