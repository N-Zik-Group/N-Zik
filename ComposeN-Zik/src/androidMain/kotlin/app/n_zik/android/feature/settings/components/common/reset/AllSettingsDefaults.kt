package app.n_zik.android.feature.settings.components.common.reset

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.defaultGlassQuality
import app.n_zik.android.design.glass.policy.glassEnabledDefault
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.feature.settings.components.accounts.applyAccountsDefaults
import app.n_zik.android.feature.settings.components.ai.applyAiDefaults
import app.n_zik.android.feature.settings.components.appearance.defaults.applyAppearanceDefaults
import app.n_zik.android.feature.settings.components.data.applyDataDefaults
import app.n_zik.android.feature.settings.components.general.applyGeneralDefaults
import app.n_zik.android.feature.settings.components.general.applyPlaybackDefaults
import app.n_zik.android.feature.settings.components.general.resetGeneralApplicationLocales
import app.n_zik.android.feature.settings.components.network.applyNetworkDefaults
import app.n_zik.android.feature.settings.components.network.applyDownloadDefaults
import app.n_zik.android.feature.settings.components.other.applyOtherDefaults
import app.n_zik.android.feature.settings.components.ui.applyUiDefaults
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Explicit settings writes preserve credentials, profile records and user content. */
internal suspend fun applyAllSettingsDefaults(
    context: Context,
    profileId: String = getActiveProfile(context),
    onDownloadLimitRetained: () -> Unit = {},
    onSettingsApplied: () -> Unit = {},
): Boolean =
    withContext(NonCancellable) {
        val applied = withContext(NzikDispatchers.DATA) {
            DatabaseRestoreJournal.withProfileStorageMutation(context) {
                // Validate inside the profile-switch lock before any reset resolves a preference store.
                if (getActiveProfile(context) != profileId) return@withProfileStorageMutation false
                if (!applyDataDefaults(context, profileId, onDownloadLimitRetained)) return@withProfileStorageMutation false
                applyPrivacyDefaults(profileDataPrefs(context, profileId))
                applyRemainingSettingsDefaults(context)
                true
            }
        }
        if (applied) withContext(NzikDispatchers.UI.immediate) {
            if (getActiveProfile(context) == profileId) {
                resetGeneralApplicationLocales()
                onSettingsApplied()
            }
        }
        applied
    }

private fun applyRemainingSettingsDefaults(context: Context) {
    applyGeneralDefaults(context, resetLocales = false)
    applyPlaybackDefaults(context)
    applyUiDefaults(context)
    applyAppearanceDefaults(context)
    applyAiDefaults(context)
    applyAccountsDefaults(context)
    resetPlaylistRefreshDefaults(context.preferences)
    applyNetworkDefaults(context)
    applyDownloadDefaults(context)
    applyOtherDefaults(context)
    context.preferences.edit { putBoolean(glassEnabledKey, glassEnabledDefault) }
    val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    GlassStore(context).apply {
        reset()
        setProfile(defaultGlassQuality(Build.VERSION.SDK_INT, lowRam))
    }
    resetAdditionalSettingsDefaults(context)
}
