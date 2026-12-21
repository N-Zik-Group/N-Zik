package app.n_zik.android.core.rescue.files

import java.io.File
import android.content.Context
import android.net.Uri
import timber.log.Timber
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.core.debug.profileDiagnosticsDir

internal object RescueDiagnosticLogs {
    private const val TAG = "RescueFiles"
    private const val CRASH_LOG_FILE = "N-Zik_crash_log.txt"
    private const val DEBUG_LOG_FILE = "N-Zik_log.txt"
    private const val LOGS_DIR = "logs"

    fun export(context: Context, uri: Uri, profile: String): Boolean {
        val logsDir = readDirectory(context, profile, includeHistorical = true)
        val crashLog = File(logsDir, CRASH_LOG_FILE)
        val debugLog = File(logsDir, DEBUG_LOG_FILE)

        if (!crashLog.exists() && !debugLog.exists()) {
            Timber.tag(TAG).i("No log files found")
            return false
        }

        context.contentResolver.openOutputStream(uri)?.use { outStream ->
            outStream.bufferedWriter().use { writer ->
                if (crashLog.exists()) {
                    writer.write("=== CRASH LOG ===\n")
                    writer.write(crashLog.readText())
                    writer.write("\n\n")
                }
                if (debugLog.exists()) {
                    writer.write("=== DEBUG LOG ===\n")
                    writer.write(debugLog.readText())
                }
            }
            Timber.tag(TAG).i("Logs exported successfully")
        } ?: error("Failed to open output stream for log export")

        return true
    }

    fun hasLogs(context: Context, profile: String, includeHistorical: Boolean): Boolean {
        val directory = readDirectory(context, profile, includeHistorical)
        return directory.resolve(CRASH_LOG_FILE).isFile || directory.resolve(DEBUG_LOG_FILE).isFile
    }

    private fun readDirectory(context: Context, profile: String, includeHistorical: Boolean): File {
        val profileLogs = profileDiagnosticsDir(context, profile)
        return if (includeHistorical && !profileLogs.isDirectory) File(context.filesDir, LOGS_DIR) else profileLogs
    }

    fun delete(context: Context, profile: String) {
        val target = checkNotNull(profileStorageIdentity(context, profile))
        val logsDir = context.filesDir.canonicalFile.resolve("profiles/${target.id}/diagnostics")
        val crashLog = File(logsDir, CRASH_LOG_FILE)
        val debugLog = File(logsDir, DEBUG_LOG_FILE)

        listOf(crashLog, debugLog).forEach { file ->
            check(!file.exists() || file.isFile) { "Unexpected diagnostic log file" }
            ProfileResetSnapshot.deleteVerifiedTree(file)
        }
        Timber.tag(TAG).i("Logs deleted successfully")
    }
}
