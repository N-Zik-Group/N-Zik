package app.n_zik.android.listentogether.transport

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.runtime.appTextResources
import app.n_zik.android.listentogether.LISTEN_TOGETHER_BLOCKED_REASON
import app.n_zik.android.listentogether.LISTEN_TOGETHER_JOIN_BLOCKED_REASON
import app.n_zik.android.listentogether.LogDetail
import app.n_zik.android.listentogether.LogEntry
import app.n_zik.android.listentogether.LogLevel

private const val MAX_LOG_ENTRIES = 500
private const val TAG = "ListenTogether"

internal class ListenTogetherLog {
    private val entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = entries.asStateFlow()

    fun logReason(reason: String?): LogDetail? = when (reason) {
        LISTEN_TOGETHER_JOIN_BLOCKED_REASON, LISTEN_TOGETHER_BLOCKED_REASON ->
            logDetail(R.string.listen_together_user_blocked_by_host)
        "Rejected by host", "Removed by host" -> null
        else -> reason?.let { raw -> LogDetail { raw } }
    }

    fun logDetail(@StringRes resource: Int, vararg args: Any?): LogDetail =
        LogDetail { resources -> resources.getString(resource, *args) }

    fun log(
        level: LogLevel,
        @StringRes messageRes: Int,
        details: String? = null,
    ) = log(level, messageRes, details?.let { raw -> LogDetail { raw } })

    fun log(
        level: LogLevel,
        @StringRes messageRes: Int,
        detail: LogDetail?,
    ) {
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss.SSS"))
        val entry = LogEntry(timestamp, level, messageRes, detail)

        entries.update { (it + entry).takeLast(MAX_LOG_ENTRIES) }

        val resources = appTextResources()
        val message = resources.getString(messageRes)
        val details = detail?.resolve(resources)
        when (level) {
            LogLevel.ERROR -> Timber.tag(TAG).e("$message ${details ?: ""}")
            LogLevel.WARNING -> Timber.tag(TAG).w("$message ${details ?: ""}")
            LogLevel.DEBUG -> Timber.tag(TAG).d("$message ${details ?: ""}")
            LogLevel.INFO -> Timber.tag(TAG).i("$message ${details ?: ""}")
        }
    }

    fun clearLogs() {
        entries.value = emptyList()
    }
}
