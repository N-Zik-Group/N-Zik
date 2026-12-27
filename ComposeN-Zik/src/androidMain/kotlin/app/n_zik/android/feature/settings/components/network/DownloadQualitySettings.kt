package app.n_zik.android.feature.settings.components.network

import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmDialog
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.media.options.downloadQualityFormatKey
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.settings.rememberPreference

/** Download quality selector with the optional effective automatic quality supplied by its host. */
@Composable
fun DownloadQualityEntry(automaticQualityText: String? = null, onQualityChanged: () -> Unit = {}) {
    var dialogVisible by rememberSaveable { mutableStateOf(false) }
    var downloadQualityFormat by rememberPreference(downloadQualityFormatKey, DownloadQualityFormat.Auto)

    OtherSettingsEntry(
        modifier = Modifier.settingsSearchTarget("embedded.network.download_quality_format"),
        title = stringResource(R.string.downloads_quality_format),
        text = stringResource(R.string.downloads_audio_quality_description) + " " + stringResource(R.string.settings_download_audio_quality_hint),
        selectedValueText = when (downloadQualityFormat) {
            DownloadQualityFormat.Auto -> automaticQualityText ?: stringResource(R.string.audio_quality_automatic)
            DownloadQualityFormat.High -> stringResource(R.string.audio_quality_format_high)
            DownloadQualityFormat.Low -> stringResource(R.string.audio_quality_format_low)
        },
        icon = R.drawable.download,
        onClick = { dialogVisible = true }
    )

    DialogPresence(visible = dialogVisible) {
        ValueSelectorDialog(
            title = stringResource(R.string.downloads_quality_format),
            values = DownloadQualityFormat.values().toList(),
            selectedValue = downloadQualityFormat,
            onValueSelected = {
                downloadQualityFormat = it
                onQualityChanged()
                dialogVisible = false
            },
            onDismiss = { dialogVisible = false },
            valueText = {
                when (it) {
                    DownloadQualityFormat.Auto -> stringResource(R.string.audio_quality_automatic)
                    DownloadQualityFormat.High -> stringResource(R.string.audio_quality_format_high)
                    DownloadQualityFormat.Low -> stringResource(R.string.audio_quality_format_low)
                }
            }
        )
    }
}

/** Compare available formats before asking to replace any completed file. */
@UnstableApi
@Composable
fun UpdateDownloadsButton() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var pendingRefresh by remember { mutableStateOf<MyDownloadHelper.QualityRefresh?>(null) }
    var isChecking by remember { mutableStateOf(false) }

    OtherSettingsEntry(
        modifier = Modifier.settingsSearchTarget("embedded.network.update_downloads"),
        title = stringResource(R.string.downloads_action_improve_quality),
        text = stringResource(if (isChecking) R.string.downloads_improve_checking else R.string.downloads_improve_description),
        icon = R.drawable.download,
        isEnabled = !isChecking,
        onClick = {
            if (isChecking) return@OtherSettingsEntry
            if (!isNetworkConnected(context)) {
                Toaster.noInternet()
                return@OtherSettingsEntry
            }
            if (app.n_zik.android.data.downloads.network.downloadNetworkBlocked(context)) {
                Toaster.i(R.string.downloads_improve_wifi)
                return@OtherSettingsEntry
            }
            isChecking = true
            coroutineScope.launch {
                val refresh = try {
                    MyDownloadHelper.prepareQualityRefresh(context)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag("UpdateDownloads").e(error, "Unable to check the saved download quality")
                    Toaster.e(R.string.player_error_unknown)
                    return@launch
                } finally {
                    isChecking = false
                }
                when {
                    refresh == null -> Toaster.e(R.string.downloads_failed)
                    refresh.songIds.isEmpty() -> Toaster.i(R.string.downloads_improve_no_matches)
                    else -> pendingRefresh = refresh
                }
            }
        }
    )

    DialogPresence(target = pendingRefresh) { refresh ->
        val dialog = remember(refresh) {
            UpdateDownloadsDialog(
                isDialogOpen = { pendingRefresh == refresh },
                dismissDialog = { pendingRefresh = null },
                count = refresh.songIds.size,
                onConfirmAction = {
                    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                        try {
                            val submitted = MyDownloadHelper.updateDownloads(context, refresh)
                            if (submitted != null) showQualityRefreshFeedback(submitted, refresh.songIds.size)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Timber.tag("UpdateDownloads").e(error, "updateDownloads failed")
                            Toaster.e(R.string.player_error_unknown)
                        }
                    }
                }
            )
        }
        dialog.Render()
    }
}

internal fun showQualityRefreshFeedback(submitted: Int, requested: Int) {
    when {
        submitted == 0 -> Toaster.e(R.string.downloads_failed)
        submitted < requested -> Toaster.w(R.string.downloads_improve_partial, submitted, requested)
        else -> Toaster.s(R.string.downloads_improve_submitted, formatArgs = arrayOf(submitted))
    }
}

/** Confirm only verified upgrade candidates. The user’s default quality is unchanged. */
@UnstableApi
private class UpdateDownloadsDialog(
    private val isDialogOpen: () -> Boolean,
    private val dismissDialog: () -> Unit,
    private val count: Int,
    private val onConfirmAction: () -> Unit
) : ConfirmDialog {

    override var isActive: Boolean
        get() = isDialogOpen()
        set(value) {
            if (!value) dismissDialog()
        }

    override val dialogTitle: String
        @Composable
        get() = stringResource(R.string.downloads_action_improve_quality)

    override val confirmText: String
        @Composable get() = stringResource(R.string.downloads_action_improve_quality)

    override fun onConfirm() {
        if (!isActive) return
        hideDialog()
        onConfirmAction()
    }

    @Composable
    override fun DialogBody() {
        BasicText(
            text = stringResource(R.string.downloads_improve_confirmation, count) + "\n\n" + stringResource(R.string.downloads_improve_description),
            style = typography().xs.copy(color = colorPalette().text),
        )
    }
}
