package app.n_zik.android.design.dialog.common.confirmation

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.feature.maintenance.components.formatBytes
import app.n_zik.android.data.profiles.storage.ProfileCacheLocationMigration
import app.n_zik.android.data.profiles.storage.downloadsDir
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.mediaCacheDir
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.profiles.storage.totalDirectorySize
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.exoPlayerCacheLocationKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.options.ExoPlayerCacheLocation
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.coroutines.NzikDispatchers

private const val TAG = "SamsungStorageAdviceDialog"

/** Samsung detection: [Build.MANUFACTURER] equals this value case-insensitively (the frozen rule, the Discord.kt idiom). */
private const val SAMSUNG_MANUFACTURER = "samsung"

/** Frozen summary threshold (review loop 1): the storage summary line is hidden below 512 KB of scanned storage. */
private const val SUMMARY_MIN_BYTES = 512L * 1024L

/** Offers private storage once per device, using the active profile's own location setting. */
object SamsungStorageAdviceDialog : ConfirmDialog {

    override val dialogTitle: String
        @Composable
        get() = stringResource(R.string.storage_samsung_advice_title)

    override var isActive: Boolean by mutableStateOf(false)

    /** Scanned active-profile storage size; summaries below [SUMMARY_MIN_BYTES] stay hidden. */
    internal var storageBytes: Long by mutableStateOf(0L)

    /** Shows only for Samsung devices still using system storage that have never seen the advice. */
    fun shouldShow(isSamsung: Boolean, alreadyShown: Boolean, cacheLocation: ExoPlayerCacheLocation): Boolean =
        isSamsung && !alreadyShown && cacheLocation == ExoPlayerCacheLocation.System

    /** Compares [Build.MANUFACTURER] case-insensitively. */
    fun isSamsungDevice(): Boolean =
        Build.MANUFACTURER.equals(SAMSUNG_MANUFACTURER, ignoreCase = true)

    /** Reads the active profile's own setting; shared items still follow the base profile's location. */
    internal fun activeProfileCacheLocation(context: Context): ExoPlayerCacheLocation =
        profileDataPrefs(context, getActiveProfile(context))
            .getEnum(exoPlayerCacheLocationKey, ExoPlayerCacheLocation.System)

    /** Totals the active profile's physical downloads and cache directories, including shared data. */
    internal fun activeProfileStorageSize(context: Context): Long {
        val profileId = getActiveProfile(context)
        val downloads = downloadsDir(context, profileId)?.let { totalDirectorySize(it) } ?: 0L
        val mediaCache = mediaCacheDir(context, profileId)?.let { totalDirectorySize(it) } ?: 0L
        return downloads + mediaCache
    }

    /** Requests a verified move at the next process start. */
    override fun onConfirm() {
        val context = appContext()
        val target = profileStorageIdentity(context, getActiveProfile(context)) ?: return
        if (!ProfileCacheLocationMigration.request(context, target, ExoPlayerCacheLocation.Private)) return
        hideDialog()
        RestartAppDialog.showDialog()
    }

    @Composable
    override fun Buttons() {
        return ButtonRow(
            buttons = listOf(
                DialogButton(
                    text = stringResource(R.string.storage_samsung_action_keep_system),
                    onClick = ::hideDialog,
                    wrapLabel = true,
                ),
                DialogButton(
                    text = stringResource(R.string.storage_samsung_action_use_private),
                    onClick = ::onConfirm,
                    primary = true,
                    wrapLabel = true,
                )
            )
        )
    }

    @Composable
    override fun DialogBody() {
        val palette = colorPalette()
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            BasicText(
                text = stringResource(R.string.storage_samsung_advice_message),
                style = typography().xs.copy(color = palette.text)
            )
            if (storageBytes >= SUMMARY_MIN_BYTES) {
                BasicText(
                    text = stringResource(R.string.storage_samsung_system_usage_message, formatBytes(storageBytes)),
                    style = typography().xs.copy(color = palette.textSecondary)
                )
            }
        }
    }
}

/** Checks Samsung before any I/O, scans eligible storage off-main, then persists the shown flag. */
internal suspend fun triggerSamsungStorageAdvice(
    context: Context,
    samsungDetector: () -> Boolean = SamsungStorageAdviceDialog::isSamsungDevice,
) {
    val isSamsung = samsungDetector()
    if (!isSamsung) return

    val alreadyShown = DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_SAMSUNG_STORAGE_ADVICE_SHOWN)
    val cacheLocation = SamsungStorageAdviceDialog.activeProfileCacheLocation(context)
    if (!SamsungStorageAdviceDialog.shouldShow(isSamsung, alreadyShown, cacheLocation)) return

    // A scan failure or a zero total just hides the summary line, it never blocks showing.
    val storageBytes = withContext(NzikDispatchers.DATA) {
        runCatching { SamsungStorageAdviceDialog.activeProfileStorageSize(context) }
            .onFailure { e -> Timber.tag(TAG).w(e, "Storage scan failed, hiding the summary line") }
            .getOrDefault(0L)
    }
    SamsungStorageAdviceDialog.storageBytes = storageBytes
    SamsungStorageAdviceDialog.showDialog()
    // Persisted when the dialog is SHOWN: the "shown once" contract survives a
    // back-dismiss and a crash with the dialog open.
    DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_SAMSUNG_STORAGE_ADVICE_SHOWN, true)
    Timber.tag(TAG).i("Samsung storage advice shown")
}
