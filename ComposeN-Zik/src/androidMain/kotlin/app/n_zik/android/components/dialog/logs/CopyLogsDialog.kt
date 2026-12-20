package app.n_zik.android.components.dialog.logs

import app.n_zik.android.utils.debug.profileDiagnosticsDir
import androidx.compose.foundation.layout.PaddingValues
import java.io.File
import java.io.IOException
import java.io.Serializable
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.utils.logDebugEnabledKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.textCopyToClipboard
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.debug.debugLogFiles
import app.n_zik.android.R
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.ContentFramedDialog
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogFrame
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers

/**
 * Reads the log text for the given export [option] from [logsDir]: 0 = debug log, 1 = crash log,
 * 2 = both (each prefixed by a header, separated by a blank line). Returns null when no matching
 * file exists or the option is unknown. Blocking file IO: callers must run it off the Main thread.
 */
internal fun readLogContent(logsDir: File, option: Int): String? {
    val (debugFile, crashFile) = debugLogFiles(logsDir)

    return when (option) {
        0 -> {
            if (debugFile.exists()) debugFile.readText() else null
        }
        1 -> {
            if (crashFile.exists()) crashFile.readText() else null
        }
        2 -> listOf("DEBUG LOG" to debugFile, "CRASH LOG" to crashFile)
            .mapNotNull { (title, file) ->
                val text = file.takeIf(File::exists)?.readText()
                if (text.isNullOrBlank()) null else "=== $title ===\n$text"
            }
            .takeIf { it.isNotEmpty() }
            ?.joinToString("\n\n")
        else -> null
    }
}

/**
 * Runs [read] (blocking file IO) on [NzikDispatchers.DATA] so the log read never happens on the
 * Main thread that delivers the click / activity-result callbacks. [read] is injectable so a test
 * can observe the thread it runs on.
 */
internal suspend fun loadLogContent(
    logsDir: File,
    option: Int,
    read: (File, Int) -> String? = ::readLogContent
): String? = withContext(NzikDispatchers.DATA) { read(logsDir, option) }

/** The SAF export file name for a given export [option] (0 = debug, 1 = crash, anything else = both): pinned here so the dialog's launcher and the tests share one mapping. */
internal fun logExportFileName(option: Int): String = when (option) {
    0 -> "N-Zik_debug_log.txt"
    1 -> "N-Zik_crash_log.txt"
    else -> "N-Zik_logs.txt"
}

/** Whether an export [option] is greyed out (not selectable) for the given debug-log state: the "debug log" (0) and "both logs" (2) options are meaningless while debug logging is off (its file is purged on disable), so only the "crash log" (1) option stays selectable. */
internal fun isLogExportOptionDisabled(option: Int, debugLogEnabled: Boolean): Boolean =
    option != 1 && !debugLogEnabled

internal data class LogExportRequest(
    val profileId: String,
    val profileGeneration: String,
    val option: Int,
) : Serializable {
    val owner: ProfileStorageIdentity
        get() = ProfileStorageIdentity(profileId, profileGeneration)

    suspend fun readFrom(profileDirectory: (String) -> File): String? =
        loadLogContent(profileDirectory(profileId), option)
}

private suspend fun captureLogRequest(context: Context, profileId: String, option: Int): LogExportRequest =
    withContext(NzikDispatchers.DATA) {
        val owner = checkNotNull(ProfileWorkOwner.capture(context)?.takeIf { it.id == profileId })
        LogExportRequest(owner.id, owner.generation, option)
    }

private suspend fun readExportLog(context: Context, request: LogExportRequest): String? =
    withContext(NzikDispatchers.DATA) {
        check(ProfileWorkOwner.isBound(context, request.owner)) { "Log export profile changed" }
        request.readFrom { profileDiagnosticsDir(context, it) }
    }

object CopyLogsDialog : ContentFramedDialog {

    override val dialogTitle: String
        @Composable
        get() = stringResource(R.string.logs_action_export)

    override var isActive: Boolean by mutableStateOf(false)

    internal var selectedOption by mutableIntStateOf(0)
        private set

    override fun showDialog() = showDialogFor(0)

    /** Opens the dialog with a given option pre-selected (the sheet's crash row exports from the crash option; the sheet's debug row and the settings entry keep the default debug option). */
    fun showDialogFor(option: Int) {
        selectedOption = option
        isActive = true
    }

    @Composable
    override fun DialogBody() = LogExportDialogBody(dialogTitle, selectedOption, ::hideDialog) { selectedOption = it }
}

/** The file provider may return no stream or fail while writing or closing it. */
internal fun writeLogExport(text: String, open: () -> java.io.OutputStream?) {
    val output = open() ?: throw IOException("No log export stream")
    output.use { it.write(text.toByteArray()) }
}

/** A fixed log and the combined export picker share the same profile-bound document request. */
@Composable
internal fun LogExportDialogBody(
    title: String,
    selectedOption: Int,
    onDismiss: () -> Unit,
    onSelectOption: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val debugLogEnabled by rememberPreference(logDebugEnabledKey, false)
    val currentOption = selectedOption.takeUnless {
        onSelectOption != null && isLogExportOptionDisabled(it, debugLogEnabled)
    } ?: 1
    val currentProfile = getActiveProfile(context)
    val noLogAvailable = stringResource(R.string.common_log_unavailable)
    val appContext = context.applicationContext
    var pendingExport by rememberSaveable { mutableStateOf<LogExportRequest?>(null) }
    var checkingExport by remember { mutableStateOf(false) }
    var error by remember(currentOption, currentProfile) { mutableStateOf<Int?>(null) }
    var content by remember(currentOption, currentProfile) { mutableStateOf<String?>(null) }

    LaunchedEffect(currentOption, currentProfile) {
        try {
            content = loadLogContent(profileDiagnosticsDir(context, currentProfile), currentOption)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Timber.tag("CopyLogsDialog").w("Failed to read log preview (%s)", failure.javaClass.simpleName)
            error = R.string.common_load_failed
        }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val request = pendingExport
        pendingExport = null
        if (uri == null || request == null) return@rememberLauncherForActivityResult
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                withContext(NzikDispatchers.DATA) {
                    val text = readExportLog(appContext, request)?.takeUnless(String::isBlank)
                        ?: throw IOException("Log unavailable")
                    check(ProfileWorkOwner.isBound(appContext, request.owner)) { "Log export profile changed" }
                    writeLogExport(text) { appContext.contentResolver.openOutputStream(uri) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Timber.tag("CopyLogsDialog").w("Failed to write log export (%s)", failure.javaClass.simpleName)
                Toaster.e(R.string.logs_export_failed)
            }
        }
    }

    val options = listOf(
        R.string.logs_action_export_debug to R.string.logs_export_debug_description,
        R.string.logs_action_export_crash to R.string.logs_export_crash_description,
        R.string.logs_action_export_both to R.string.logs_export_both_description,
    )

    DialogFrame(
        onDismiss = { if (pendingExport == null) onDismiss() },
        title = title,
        bodyPadding = PaddingValues(0.dp),
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = stringResource(R.string.maintenance_copy),
                        primary = true,
                        textColor = colorPalette().textSecondary,
                        onClick = {
                            error = null
                            coroutineScope.launch {
                                try {
                                    val request = captureLogRequest(context, currentProfile, currentOption)
                                    val text = readExportLog(context, request)
                                    if (text.isNullOrBlank()) {
                                        Toaster.w(noLogAvailable)
                                    } else {
                                        val current = withContext(NzikDispatchers.DATA) {
                                            ProfileWorkOwner.isBound(context, request.owner)
                                        }
                                        if (current && getActiveProfile(context) == request.profileId) {
                                            textCopyToClipboard(text, context)
                                        } else {
                                            error = R.string.common_clipboard_copy_failed
                                        }
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    Timber.tag("CopyLogsDialog").w("Failed to read logs for clipboard (%s)", failure.javaClass.simpleName)
                                    error = R.string.common_clipboard_copy_failed
                                }
                            }
                        },
                    ),
                    DialogButton(
                        text = stringResource(R.string.common_action_export),
                        primary = true,
                        enabled = !checkingExport && pendingExport == null,
                        textColor = colorPalette().textSecondary,
                        onClick = export@{
                            if (checkingExport || pendingExport != null) return@export
                            error = null
                            checkingExport = true
                            coroutineScope.launch {
                                try {
                                    val request = captureLogRequest(context, currentProfile, currentOption)
                                    if (readExportLog(context, request).isNullOrBlank()) {
                                        Toaster.w(noLogAvailable)
                                        return@launch
                                    }
                                    pendingExport = request
                                    launcher.launch(logExportFileName(request.option))
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    pendingExport = null
                                    Timber.tag("CopyLogsDialog").w("Failed to open log export (%s)", failure.javaClass.simpleName)
                                    error = R.string.logs_export_failed
                                } finally {
                                    checkingExport = false
                                }
                            }
                        },
                    )
                )
            )
        }
    ) {
        if (onSelectOption != null) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .selectableGroup()
                    .verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp)
            ) {
                options.forEachIndexed { index, (title, description) ->
                    val optionDisabled = isLogExportOptionDisabled(index, debugLogEnabled)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(uiRoundnessShape())
                            .alpha(if (optionDisabled) 0.4f else 1f)
                            .selectable(
                                selected = currentOption == index,
                                enabled = !optionDisabled,
                                role = Role.RadioButton,
                            ) {
                                error = null
                                onSelectOption(index)
                            }
                            .padding(vertical = 8.dp, horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = currentOption == index,
                            onClick = null,
                            enabled = !optionDisabled,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = colorPalette().text,
                                unselectedColor = colorPalette().textSecondary
                            ),
                            modifier = Modifier.size(20.dp)
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(title),
                                style = typography().xs.semiBold,
                                color = colorPalette().text
                            )
                            Text(
                                text = stringResource(description),
                                style = typography().xxs,
                                color = colorPalette().textSecondary
                            )
                        }
                    }
                }
            }
        }

        // The selected option's log content, scrollable — the "complete" view
        // (empty file / no file answers the standard "Log unavailable" sentence)
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = if (onSelectOption == null) 24.dp else 12.dp, bottom = 24.dp)
        ) {
            error?.let { message ->
                Text(text = stringResource(message), style = typography().xs, color = colorPalette().red)
            }
            val text = content
            if (text.isNullOrBlank() && error == null) {
                Text(
                    text = noLogAvailable,
                    style = typography().xs,
                    color = colorPalette().textSecondary,
                )
            } else if (!text.isNullOrBlank()) {
                Text(
                    text = text,
                    style = typography().xxs,
                    color = colorPalette().text,
                )
            }
        }
    }
}
