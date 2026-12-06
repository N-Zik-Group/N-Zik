package app.n_zik.android.updater.services

import java.io.IOException
import java.net.UnknownHostException
import java.nio.file.NoSuchFileException

import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.Request
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.appTextResources
import app.n_zik.android.components.dialog.updater.CheckForUpdateDialog
import app.n_zik.android.components.dialog.updater.NewUpdateAvailableDialog
import app.n_zik.android.components.settings.common.EnumValueSelectorSettingsEntry
import app.n_zik.android.components.settings.common.SettingsDescription
import app.n_zik.android.components.settings.common.hasAutoUpdate
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.ui.components.themed.SecondaryTextButton
import app.n_zik.android.updater.models.CheckUpdateState
import app.n_zik.android.updater.models.GithubRelease
import app.n_zik.android.updater.models.UpdateEndpoints
import app.n_zik.android.updater.models.UpdaterConstants
import app.n_zik.android.utils.checkBetaUpdatesKey
import app.n_zik.android.utils.checkUpdateStateKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.lastUpdateCheckKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.updateCancelledKey

object Updater {
    var isCheckingForUpdate by mutableStateOf(false)
    var isFetchingChangelog by mutableStateOf(false)
    var latestChangelog: String? by mutableStateOf(null)
    var currentChangelog: String? by mutableStateOf(null)
    /** APK selected alongside [githubRelease]. */
    lateinit var build: GithubRelease.Build
    var githubRelease: GithubRelease? by mutableStateOf(null)
    internal var noCompatibleRelease by mutableStateOf(false)
        private set
    private var releaseChannel: Boolean? = null
    private var observedChannel: Boolean? = null
    private var observedCheckMode: CheckUpdateState? = null
    private var checkGeneration = 0L
    private var automaticFetchGeneration: Long? = null

    /** Returns the asset build type, defaulting to release64 for unknown suffixes. */
    fun extractBuildType(versionStr: String): String = UpdaterVersion.extractBuildType(versionStr)

    /** Reads the family and ABI suffix without the dev build date. */
    fun extractVersionSuffix(versionStr: String): String = UpdaterVersion.extractVersionSuffix(versionStr)

    /** Recognizes both installed dev versions and shared dev release tags. */
    fun isDevFamily(versionStr: String): Boolean = UpdaterVersion.isDevFamily(versionStr)

    /** Identifies an installed minified build. */
    fun isMinifiedFamily(versionStr: String): Boolean = UpdaterVersion.isMinifiedFamily(versionStr)

    internal fun supportsBetaUpdatePreference(version: String): Boolean =
        UpdaterVersion.supportsBetaUpdatePreference(version)

    /** Recognizes both installed beta versions and shared beta release tags. */
    fun isBetaFamily(versionStr: String): Boolean = UpdaterVersion.isBetaFamily(versionStr)

    /** Recognizes release and minified builds as well as plain stable tags. */
    fun isStableFamily(versionStr: String): Boolean = UpdaterVersion.isStableFamily(versionStr)

    internal fun isKnownFlavor(versionStr: String): Boolean = UpdaterVersion.isKnownFlavor(versionStr)

    /** Maps the installed version to its shared release tag. */
    fun releaseTag(versionStr: String): String = UpdaterVersion.releaseTag(versionStr)

    /** Returns the public filename for the version's APK. */
    fun assetName(appName: String, versionStr: String): String = UpdaterVersion.assetName(appName, versionStr)

    /** Localized badge label with an optional 32-bit marker or literal fallback. */
    data class FlavorLabel(
        val resId: Int = 0,
        val append32: Boolean = false,
        val literal: String? = null
    )

    /** Returns a localized badge label, or null for a version without a suffix. */
    fun flavorLabel(versionName: String, isFoss: Boolean = false): FlavorLabel? {
        if (isFoss) return FlavorLabel(literal = "FOSS")
        val suffix = extractVersionSuffix(versionName)
        if (suffix.isEmpty()) return null
        return when (suffix) {
            UpdaterConstants.SUFFIX_CHAR_RELEASE64 -> FlavorLabel(R.string.updates_build_release_label)
            UpdaterConstants.SUFFIX_CHAR_MINIFIED64 -> FlavorLabel(R.string.updates_build_minified_label)
            UpdaterConstants.SUFFIX_CHAR_DEV64 -> FlavorLabel(R.string.updates_build_dev_label)
            UpdaterConstants.SUFFIX_CHAR_BETA64 -> FlavorLabel(R.string.updates_build_beta_label)
            UpdaterConstants.SUFFIX_CHAR_RELEASE32 -> FlavorLabel(R.string.updates_build_release_label, append32 = true)
            UpdaterConstants.SUFFIX_CHAR_MINIFIED32 -> FlavorLabel(R.string.updates_build_minified_label, append32 = true)
            UpdaterConstants.SUFFIX_CHAR_BETA32 -> FlavorLabel(R.string.updates_build_beta_label, append32 = true)
            UpdaterConstants.SUFFIX_CHAR_DEV32 -> FlavorLabel(R.string.updates_build_dev_label, append32 = true)
            "debug" -> FlavorLabel(R.string.updates_build_debug_label)
            else -> FlavorLabel(literal = suffix.uppercase())
        }
    }

    /** Returns the public GitHub URL for the version's APK. */
    fun redownloadUrl(appName: String, versionStr: String): String {
        val tag = releaseTag(versionStr).removePrefix(UpdaterConstants.PREFIX_VERSION)
        return "${UpdateEndpoints.RELEASE_DOWNLOAD_URL}$tag/${assetName(appName, versionStr)}"
    }

    /** Uses one changelog for both dev ABIs and version codes for other builds. */
    fun currentChangelogUrl(versionCode: Int, versionStr: String): String {
        return if (isDevFamily(versionStr)) {
            "${UpdateEndpoints.CHANGELOGS_URL}/dev.txt"
        } else {
            "${UpdateEndpoints.CHANGELOGS_URL}/$versionCode.txt"
        }
    }

    /** Returns the selected APK suffix, defaulting to release64. */
    fun getBuildSuffix(): String =
        if (::build.isInitialized) UpdaterVersion.buildSuffix(build.name)
        else UpdaterConstants.SUFFIX_RELEASE64

    /** Returns the selected release's display version with its ABI suffix. */
    fun getDisplayVersion(): String {
        val tag = githubRelease?.tagName ?: return BuildConfig.VERSION_NAME
        return UpdaterVersion.displayVersion(tag, getBuildSuffix())
    }

    @Synchronized
    internal fun downloadForRelease(release: GithubRelease): Pair<String, String>? =
        if (githubRelease === release && ::build.isInitialized) build.downloadUrl to getDisplayVersion() else null

    internal fun targetBuildTypes(
        currentVersion: String,
        checkBetaUpdates: Boolean
    ): List<String> = eligibleUpdaterBuildTypes(currentVersion, checkBetaUpdates)

    internal fun extractBuild(
        assets: List<GithubRelease.Build>,
        checkBetaUpdates: Boolean = false,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): GithubRelease.Build {
        val selected = selectUpdaterBuild(assets, BuildConfig.APP_NAME, currentVersion, checkBetaUpdates)
        if (selected == null) {
            Timber.tag("Updater").w("No matching build found for $currentVersion")
            throw NoSuchFileException("")
        }
        if (selected.usedFallback) {
            Timber.tag("Updater").w("No targeted build found, falling back to ${selected.build.name}")
        }
        return selected.build
    }

    fun isVersionNewer(version1: String, version2: String): Boolean =
        isNewerUpdaterVersion(version1, version2)

    /** Fetches and publishes the selected release on a worker thread. */
    private fun fetchUpdate(checkBetaUpdates: Boolean, checkId: Long) {
        assert(Looper.myLooper() != Looper.getMainLooper()) {
            "Cannot run fetch update on main thread"
        }

        val url = UpdateEndpoints.RELEASES_API_URL
        val request = Request.Builder().url(url).build()
        val resBody = NetworkClientFactory.getClient().newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Release request failed: HTTP ${response.code}")
            }
            response.body?.string()
        }
        if (resBody.isNullOrBlank()) throw IOException("Empty release response")

        val json = Json {
            ignoreUnknownKeys = true
        }
        val releases = json.decodeFromString<List<GithubRelease>>(resBody)
        if (!withCurrentCheck(checkId) {
            appContext().preferences.edit()
                .putLong(lastUpdateCheckKey, System.currentTimeMillis())
                .apply()
        }) return

        val bestRelease = findBestRelease(releases, checkBetaUpdates)

        if (bestRelease != null) {
            // Only publish releases with an APK compatible with this device.
            val selectedBuild = extractBuild(bestRelease.builds, checkBetaUpdates)
            if (!withCurrentCheck(checkId) {
                build = selectedBuild
                releaseChannel = checkBetaUpdates
                githubRelease = bestRelease
            }) return

            try {
                val downloadUrl = if (isDevFamily(bestRelease.tagName)) {
                    currentChangelogUrl(BuildConfig.VERSION_CODE, bestRelease.tagName)
                } else {
                    // Stable/beta: find the exact version code linked in the release body
                    val regex = """${UpdateEndpoints.CHANGELOGS_PATH}/(\d+)\.txt""".toRegex()
                    regex.find(bestRelease.body)?.groupValues?.get(1)?.let {
                        "${UpdateEndpoints.CHANGELOGS_URL}/$it.txt"
                    }
                }
                if (downloadUrl == null || !withCurrentCheck(checkId) { isFetchingChangelog = true }) return
                val request = Request.Builder().url(downloadUrl).build()
                val changelog = NetworkClientFactory.getClient().newCall(request).execute().use { response ->
                    if (response.isSuccessful) response.body?.string() else null
                }
                withCurrentCheck(checkId) { latestChangelog = changelog }
            } catch (e: Exception) {
                Timber.tag("Updater").e(e, "Error fetching changelog")
            } finally {
                withCurrentCheck(checkId) { isFetchingChangelog = false }
            }
        } else {
            withCurrentCheck(checkId) { noCompatibleRelease = true }
            throw NoSuchFileException("")
        }
    }

    private const val CHANGELOG_CACHE_KEY = "cached_changelog"
    private const val CHANGELOG_VERSION_KEY = "cached_changelog_version"

    fun fetchCurrentChangelog() = NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        try {
            isFetchingChangelog = true
            val downloadUrl = currentChangelogUrl(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)

            val txtReq = Request.Builder().url(downloadUrl).build()
            val txtRes = NetworkClientFactory.getClient().newCall(txtReq).execute()
            if (txtRes.isSuccessful) {
                val fetchedChangelog = txtRes.body?.string()
                if (!fetchedChangelog.isNullOrBlank()) {
                    currentChangelog = fetchedChangelog
                    appContext().preferences.edit()
                        .putString(CHANGELOG_CACHE_KEY, fetchedChangelog)
                        .putInt(CHANGELOG_VERSION_KEY, BuildConfig.VERSION_CODE)
                        .apply()
                }
            }
        } catch (e: Exception) {
            Timber.tag("Updater").e(e, "Error fetching current changelog")
            if (currentChangelog.isNullOrBlank()) {
                loadCachedChangelog()
            }
        } finally {
            isFetchingChangelog = false
        }
    }

    /** Restores the cached changelog for the installed version. */
    fun loadCachedChangelog() {
        val prefs = appContext().preferences
        val cachedVersion = prefs.getInt(CHANGELOG_VERSION_KEY, -1)
        val cachedChangelog = prefs.getString(CHANGELOG_CACHE_KEY, null)

        if (cachedVersion == BuildConfig.VERSION_CODE && !cachedChangelog.isNullOrBlank()) {
            currentChangelog = cachedChangelog
        }
    }

    internal fun findBestRelease(
        releases: List<GithubRelease>,
        checkBetaUpdates: Boolean,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): GithubRelease? {
        if (!isKnownFlavor(currentVersion)) {
            val suffix = extractVersionSuffix(currentVersion)
            Timber.tag("Updater").d("Unknown version suffix '$suffix'. Targeting the unknown tag, no update is offered")
        }
        return selectUpdaterRelease(releases, checkBetaUpdates, currentVersion, BuildConfig.APP_NAME)
    }

    private inline fun withCurrentCheck(checkId: Long, action: () -> Unit): Boolean = synchronized(this) {
        if (checkGeneration != checkId) return@synchronized false
        action()
        true
    }

    @Synchronized
    fun checkForUpdate(
        isForced: Boolean = false,
        checkBetaUpdates: Boolean = false,
        showDialog: Boolean = true,
        automatic: Boolean = false,
    ): Job {
        val enabled = hasAutoUpdate()
        val shouldCheck = enabled && (!automatic || isForced || !NewUpdateAvailableDialog.isCancelled)
        val supersedesAutomatic = !automatic && automaticFetchGeneration == checkGeneration
        val shouldFetch = shouldCheck &&
            (isForced || supersedesAutomatic || githubRelease == null || releaseChannel != checkBetaUpdates)
        val checkId = if (shouldFetch) ++checkGeneration else checkGeneration
        if (shouldFetch) {
            automaticFetchGeneration = checkId.takeIf { automatic }
            clearRelease()
        }

        return NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            if (!shouldCheck) return@launch

            try {
                if (shouldFetch) fetchUpdate(checkBetaUpdates, checkId)
                withCurrentCheck(checkId) {
                    if (!automatic || observedCheckMode == CheckUpdateState.Enabled) showCheckResult(isForced, showDialog)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                withCurrentCheck(checkId) {
                    if (!automatic || observedCheckMode == CheckUpdateState.Enabled) showCheckError(e)
                }
            } finally {
                withCurrentCheck(checkId) {
                    if (shouldFetch && automatic) automaticFetchGeneration = null
                }
            }
        }
    }

    @Synchronized
    internal fun reconcileUpdatePreferences(mode: CheckUpdateState, checkBetaUpdates: Boolean): Job? {
        if (!hasAutoUpdate()) return null
        val previousChannel = observedChannel
        val previousMode = observedCheckMode
        val channelChanged = previousChannel != null && previousChannel != checkBetaUpdates
        val modeChanged = previousMode != mode
        if (!channelChanged && !modeChanged) return null
        observedChannel = checkBetaUpdates
        observedCheckMode = mode

        val wasShowingUpdate = NewUpdateAvailableDialog.isActive
        if (previousChannel == null || channelChanged) {
            UpdateDownloadManager.reconcileUpdateDownload(appContext(), checkBetaUpdates, channelChanged)
        }
        if (channelChanged) {
            ++checkGeneration
            automaticFetchGeneration = null
            clearRelease()
            NewUpdateAvailableDialog.isCancelled = false
        } else if (modeChanged && mode != CheckUpdateState.Enabled && automaticFetchGeneration == checkGeneration) {
            ++checkGeneration
            automaticFetchGeneration = null
            clearRelease()
        }
        if (modeChanged) {
            if (previousMode != null && mode == CheckUpdateState.Enabled) {
                NewUpdateAvailableDialog.isCancelled = false
            }
            CheckForUpdateDialog.isActive = mode == CheckUpdateState.Ask
        }
        return if (mode == CheckUpdateState.Enabled && !NewUpdateAvailableDialog.isCancelled) {
            checkForUpdate(
                isForced = channelChanged,
                checkBetaUpdates = checkBetaUpdates,
                showDialog = !channelChanged || wasShowingUpdate,
                automatic = true,
            )
        } else null
    }

    private fun clearRelease() {
        releaseChannel = null
        githubRelease = null
        noCompatibleRelease = false
        latestChangelog = null
        isFetchingChangelog = false
        NewUpdateAvailableDialog.isActive = false
    }

    /** The installable release available to the current build and selected channel. */
    internal val availableRelease: GithubRelease?
        get() = githubRelease?.takeIf {
            isUpdaterReleaseAvailable(it, BuildConfig.VERSION_NAME, releaseChannel != false, BuildConfig.APP_NAME)
        }

    private fun showCheckResult(isForced: Boolean, showDialog: Boolean) {
        val hasUpdate = availableRelease != null
        if (showDialog) {
            NewUpdateAvailableDialog.isActive = hasUpdate &&
                !UpdateDownloadManager.hasCompletedDownloadFor(getDisplayVersion())
        }
        if (isForced) {
            Toaster.i(if (hasUpdate) R.string.updates_available else R.string.updates_no_update_available)
        }
        NewUpdateAvailableDialog.isCancelled = !hasUpdate
        if (!hasUpdate) {
            appContext().preferences.edit()
                .putBoolean(updateCancelledKey, false)
                .apply()
        }
    }

    private fun showCheckError(error: Exception) {
        when (error) {
            is UnknownHostException -> Toaster.e(appTextResources().getString(R.string.common_error_no_internet))
            is NoSuchFileException -> Toaster.i(R.string.updates_no_update_available)
            else -> {
                Timber.tag("Updater").w(error, "Update check failed")
                Toaster.e(R.string.updates_check_failed)
            }
        }
        NewUpdateAvailableDialog.isCancelled = true
    }

    /** Disables update checks and beta selection on builds without auto-update. */
    internal fun effectiveUpdaterSettings(
        storedState: CheckUpdateState,
        storedBeta: Boolean,
        autoUpdateEnabled: Boolean
    ): Pair<CheckUpdateState, Boolean> =
        if (autoUpdateEnabled) storedState to storedBeta else CheckUpdateState.Disabled to false

    @Composable
    fun SettingEntry() {
        var checkUpdateState by rememberPreference(checkUpdateStateKey, CheckUpdateState.Enabled)
        var checkBetaUpdates by rememberPreference(checkBetaUpdatesKey, isBetaFamily(BuildConfig.VERSION_NAME))
        if (!BuildConfig.IS_AUTOUPDATE)
            checkUpdateState = CheckUpdateState.Disabled

        Row(Modifier.fillMaxWidth()) {
            EnumValueSelectorSettingsEntry(
                title = stringResource(R.string.updates_automatic_check_title),
                selectedValue = checkUpdateState,
                onValueSelected = { checkUpdateState = it },
                valueText = { it.text },
                isEnabled = BuildConfig.IS_AUTOUPDATE,
                modifier = Modifier.weight(1f)
            )

            AnimatedVisibility(
                visible = checkUpdateState != CheckUpdateState.Disabled && BuildConfig.IS_AUTOUPDATE,
                enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(initialAlpha = 0f),
                exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(targetAlpha = 0f)
            ) {
                SecondaryTextButton(
                    text = stringResource(R.string.updates_action_check_now),
                    onClick = { checkForUpdate(true, checkBetaUpdates) },
                    modifier = Modifier.padding(end = 24.dp)
                )
            }
        }

        SettingsDescription(
            stringResource(
                if (BuildConfig.IS_AUTOUPDATE)
                    R.string.updates_automatic_check_description
                else
                    R.string.updates_manual_update_install_source_message
            )
        )
    }
}

