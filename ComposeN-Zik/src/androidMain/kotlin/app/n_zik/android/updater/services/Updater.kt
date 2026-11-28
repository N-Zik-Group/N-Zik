package app.n_zik.android.updater.services

import app.n_zik.android.appTextResources
import app.n_zik.android.updater.models.GithubRelease
import app.n_zik.android.updater.models.UpdaterConstants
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirstOrNull
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.components.settings.common.hasAutoUpdate
import app.n_zik.android.updater.models.CheckUpdateState
import app.n_zik.android.ui.components.themed.SecondaryTextButton
import app.n_zik.android.components.settings.common.EnumValueSelectorSettingsEntry
import app.n_zik.android.components.settings.common.SettingsDescription
import app.n_zik.android.utils.checkUpdateStateKey
import app.n_zik.android.utils.checkBetaUpdatesKey
import app.n_zik.android.utils.updateCancelledKey
import app.n_zik.android.utils.lastUpdateCheckKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import app.n_zik.android.updater.models.UpdateEndpoints
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.core.network.client.NetworkClientFactory
import okhttp3.Request
import timber.log.Timber
import java.net.UnknownHostException
import java.nio.file.NoSuchFileException
import kotlin.math.pow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.n_zik.android.components.dialog.updater.CheckForUpdateDialog
import app.n_zik.android.components.dialog.updater.NewUpdateAvailableDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

object Updater {
    var isCheckingForUpdate by mutableStateOf(false)
    var isFetchingChangelog by mutableStateOf(false)
    var latestChangelog: String? by mutableStateOf(null)
    var currentChangelog: String? by mutableStateOf(null)
    /**
     * The APK selected for the current user. Set together with [githubRelease]
     * in `fetchUpdate` (only after a successful asset extraction), so [build]
     * is only valid while [githubRelease] is non-null.
     */
    lateinit var build: GithubRelease.Build
    var githubRelease: GithubRelease? by mutableStateOf(null)
    internal var noCompatibleRelease by mutableStateOf(false)
        private set
    private var releaseChannel: Boolean? = null
    private var observedChannel: Boolean? = null
    private var observedCheckMode: CheckUpdateState? = null
    private var checkGeneration = 0L
    private var automaticFetchGeneration: Long? = null

    /** Extracts the APK build type name (asset-name base) from the version string: "8.4.5-r64" returns "release64", "8.4.5-beta32" returns "beta32", "8.4.5-m32" returns "minified32", "8.4.5-dev64-20261013" returns "dev64"; unknown suffixes default to "release64" */
    fun extractBuildType(versionStr: String): String {
        return when (extractVersionSuffix(versionStr)) {
            UpdaterConstants.SUFFIX_CHAR_RELEASE64 -> UpdaterConstants.TYPE_RELEASE64
            UpdaterConstants.SUFFIX_CHAR_RELEASE32 -> UpdaterConstants.TYPE_RELEASE32
            UpdaterConstants.SUFFIX_CHAR_MINIFIED64 -> UpdaterConstants.TYPE_MINIFIED64
            UpdaterConstants.SUFFIX_CHAR_MINIFIED32 -> UpdaterConstants.TYPE_MINIFIED32
            UpdaterConstants.SUFFIX_CHAR_BETA64 -> UpdaterConstants.TYPE_BETA64
            UpdaterConstants.SUFFIX_CHAR_BETA32 -> UpdaterConstants.TYPE_BETA32
            UpdaterConstants.SUFFIX_CHAR_DEV64 -> UpdaterConstants.TYPE_DEV64
            UpdaterConstants.SUFFIX_CHAR_DEV32 -> UpdaterConstants.TYPE_DEV32
            else -> UpdaterConstants.TYPE_RELEASE64
        }
    }

    /** Extracts the version suffix from the version string: "8.4.5-r64" returns "r64", "8.4.5-beta32" returns "beta32", "8.4.5-dev64-20261013" returns "dev64" */
    fun extractVersionSuffix(versionStr: String): String {
        val parts = versionStr.removePrefix(UpdaterConstants.PREFIX_VERSION).split("-")
        return if (parts.size > 1) parts[1] else ""
    }

    /** Returns true for the dev build family — the "dev64"/"dev32" version-name suffixes plus the shared dated release tag's "dev" suffix (tags keep the pre-rename form and are parsed through the same helpers). */
    fun isDevFamily(versionStr: String): Boolean {
        val suffix = extractVersionSuffix(versionStr)
        return suffix == UpdaterConstants.SUFFIX_CHAR_DEV64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_DEV32 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_DEV_TAG
    }

    /**
     * Returns true for the minified build family — "minified64" and "minified32".
     */
    fun isMinifiedFamily(versionStr: String): Boolean {
        val suffix = extractVersionSuffix(versionStr)
        return suffix == UpdaterConstants.SUFFIX_CHAR_MINIFIED64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_MINIFIED32
    }

    internal fun supportsBetaUpdatePreference(version: String): Boolean =
        !isMinifiedFamily(version) && !isDevFamily(version)

    /**
     * Returns true for the beta build family — the "beta64"/"beta32"
     * version-name suffixes plus the beta release tag's "beta" suffix.
     */
    fun isBetaFamily(versionStr: String): Boolean {
        val suffix = extractVersionSuffix(versionStr)
        return suffix == UpdaterConstants.SUFFIX_CHAR_BETA64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_BETA32 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_BETA_TAG
    }

    /**
     * Returns true for the stable build family — the "r64"/"r32"/"m64"/"m32"
     * version-name suffixes, plus a missing suffix (a plain stable version).
     */
    fun isStableFamily(versionStr: String): Boolean {
        val suffix = extractVersionSuffix(versionStr)
        return suffix.isEmpty() ||
            suffix == UpdaterConstants.SUFFIX_CHAR_RELEASE64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_RELEASE32 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_MINIFIED64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_MINIFIED32
    }

    /**
     * True when the updater knows how to serve the flavor (stable, dev or
     * beta family, or no suffix). Unrecognized suffixes are targeted at the
     * non-existent "-unknown" tag, so they end up with a clean "no update".
     */
    internal fun isKnownFlavor(versionStr: String): Boolean {
        return isStableFamily(versionStr) || isDevFamily(versionStr) || isBetaFamily(versionStr)
    }

    /**
     * Returns the GitHub release tag matching the given version string.
     *
     * Release tags are shared per channel and keep the pre-rename form:
     * stable "v8.4.5", beta "v8.4.5-beta", dev "v8.4.5-dev-<date>" — both the
     * 64-bit and the 32-bit APKs ride on the same release, so the per-ABI
     * suffix is mapped back to the shared channel tag.
     * e.g., "8.4.0-dev64-20261013" returns "v8.4.0-dev-20261013",
     * "8.4.0-dev32" (undated, not producible by the build) returns "v8.4.0-dev",
     * "8.4.0-beta64" / "8.4.0-beta32" return "v8.4.0-beta",
     * "8.4.0-r64" / "8.4.0-m32" return "v8.4.0",
     * "8.4.0-xyz" (unrecognized) returns the non-existent "v8.4.0-unknown"
     */
    fun releaseTag(versionStr: String): String {
        val clean = versionStr.removePrefix(UpdaterConstants.PREFIX_VERSION)
        return when {
            isDevFamily(clean) -> {
                // Both ABIs share the dated dev tag: the per-ABI suffix
                // ("dev64"/"dev32") maps back to the shared "dev" tag part
                val tag = clean.replaceFirst(
                    UpdaterConstants.SUFFIX_CHAR_DEV32,
                    UpdaterConstants.SUFFIX_CHAR_DEV_TAG
                ).replaceFirst(
                    UpdaterConstants.SUFFIX_CHAR_DEV64,
                    UpdaterConstants.SUFFIX_CHAR_DEV_TAG
                )
                UpdaterConstants.PREFIX_VERSION + tag
            }
            clean.endsWith(UpdaterConstants.SUFFIX_BETA64) ->
                UpdaterConstants.PREFIX_VERSION + clean.removeSuffix("64")
            clean.endsWith(UpdaterConstants.SUFFIX_BETA32) ->
                UpdaterConstants.PREFIX_VERSION + clean.removeSuffix("32")
            isStableFamily(clean) ->
                UpdaterConstants.PREFIX_VERSION + clean.substringBefore("-")
            // Unrecognized flavor: target a tag that does not exist, so the
            // updater reports a clean "no update" instead of offering a
            // stable APK to an unrecognized build
            else ->
                UpdaterConstants.PREFIX_VERSION +
                clean.substringBefore("-") +
                UpdaterConstants.SUFFIX_UNKNOWN
        }
    }

    /**
     * Returns the APK asset name hosted on the GitHub release matching the
     * given version, e.g. "N-Zik-release64.apk" for the release64 flavor or
     * "N-Zik-dev32.apk" for the dev32 flavor.
     */
    fun assetName(appName: String, versionStr: String): String {
        return "$appName-${extractBuildType(versionStr)}.apk"
    }

    /**
     * The flavor label shared by the header badge, the About badge, the
     * updater screen and the new-update popup — one source of truth so the
     * same build reads the same everywhere (RELEASE, RELEASE 32, MINIFIED,
     * MINIFIED 32, BETA, BETA 32, DEV, DEV 32, plus FOSS and DEBUG).
     *
     * [resId] carries the localized label (0 when [literal] is used),
     * [append32] asks the caller to append the " 32" marker, and [literal]
     * is a fixed text ("FOSS", or an unknown suffix uppercased).
     */
    data class FlavorLabel(
        val resId: Int = 0,
        val append32: Boolean = false,
        val literal: String? = null
    )

    /**
     * Returns the flavor label for the given version name, or null when the
     * version carries no suffix (badges stay hidden, label consumers fall
     * back to the release label).
     *
     * The foss build type always yields the fixed "FOSS" text. Both version
     * names ("8.4.0-r32") and display versions ("v8.4.0-r32", the input the
     * updater screen and popup derive) work.
     */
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

    /**
     * Returns the GitHub download URL of the APK matching the given version
     * (release tag + asset name).
     *
     * [UpdateEndpoints.RELEASE_DOWNLOAD_URL] already carries the "v" prefix, so the
     * tag is appended without it.
     */
    fun redownloadUrl(appName: String, versionStr: String): String {
        val tag = releaseTag(versionStr).removePrefix(UpdaterConstants.PREFIX_VERSION)
        return "${UpdateEndpoints.RELEASE_DOWNLOAD_URL}$tag/${assetName(appName, versionStr)}"
    }

    /** Returns the changelog URL for the given version: dev-family builds (dev64 + dev32) share a single "dev.txt", every other flavor uses its version code. */
    fun currentChangelogUrl(versionCode: Int, versionStr: String): String {
        return if (isDevFamily(versionStr)) {
            "${UpdateEndpoints.CHANGELOGS_URL}/dev.txt"
        } else {
            "${UpdateEndpoints.CHANGELOGS_URL}/$versionCode.txt"
        }
    }

    /**
     * Returns the version-name suffix ("-r64"/"-r32", "-m64"/"-m32",
     * "-beta64"/"-beta32", "-dev64"/"-dev32") for the selected build's APK
     * asset name.
     */
    fun getBuildSuffix(): String {
        if (!::build.isInitialized) return UpdaterConstants.SUFFIX_RELEASE64
        val name = build.name
        return when {
            name.contains(UpdaterConstants.TYPE_BETA64, ignoreCase = true) -> UpdaterConstants.SUFFIX_BETA64
            name.contains(UpdaterConstants.TYPE_BETA32, ignoreCase = true) -> UpdaterConstants.SUFFIX_BETA32
            name.contains(UpdaterConstants.TYPE_MINIFIED64, ignoreCase = true) -> UpdaterConstants.SUFFIX_MINIFIED64
            name.contains(UpdaterConstants.TYPE_MINIFIED32, ignoreCase = true) -> UpdaterConstants.SUFFIX_MINIFIED32
            name.contains(UpdaterConstants.TYPE_DEV64, ignoreCase = true) -> UpdaterConstants.SUFFIX_DEV64
            name.contains(UpdaterConstants.TYPE_DEV32, ignoreCase = true) -> UpdaterConstants.SUFFIX_DEV32
            name.contains(UpdaterConstants.TYPE_RELEASE64, ignoreCase = true) -> UpdaterConstants.SUFFIX_RELEASE64
            name.contains(UpdaterConstants.TYPE_RELEASE32, ignoreCase = true) -> UpdaterConstants.SUFFIX_RELEASE32
            else -> UpdaterConstants.SUFFIX_RELEASE64
        }
    }

    /**
     * Returns the display version with suffix, avoiding duplication.
     * Release tags are shared per channel ("v8.4.5", "v8.4.5-beta",
     * "v8.4.5-dev-<date>") and carry no per-ABI marker, so the ABI part of
     * the build's suffix is composed onto the tag.
     * e.g., tagName="v8.4.5-beta", build=N-Zik-beta32.apk returns "v8.4.5-beta32"
     * e.g., tagName="v8.4.5-dev-20261013", build=N-Zik-dev64.apk returns "v8.4.5-dev64-20261013"
     * e.g., tagName="v8.4.5", build=N-Zik-release32.apk returns "v8.4.5-r32"
     */
    fun getDisplayVersion(): String {
        val tag = githubRelease?.tagName ?: return BuildConfig.VERSION_NAME
        val suffix = getBuildSuffix()
        return when {
            // Beta tag: append only the ABI part ("v8.4.5-beta" + "-beta64" → "v8.4.5-beta64")
            tag.endsWith(UpdaterConstants.SUFFIX_BETA_TAG) ->
                tag + suffix.substringAfter(UpdaterConstants.SUFFIX_CHAR_BETA_TAG, "")
            // Dated dev tag: the ABI marker sits between "dev" and the date
            // ("v8.4.5-dev-20261013" + "-dev32" → "v8.4.5-dev32-20261013")
            tag.contains(UpdaterConstants.SUFFIX_DEV_TAG) ->
                tag.replaceFirst(UpdaterConstants.SUFFIX_DEV_TAG, "$suffix-")
            // Plain stable tag → append the full suffix
            else -> "$tag$suffix"
        }
    }

    @Synchronized
    internal fun downloadForRelease(release: GithubRelease): Pair<String, String>? =
        if (githubRelease === release && ::build.isInitialized) build.downloadUrl to getDisplayVersion() else null

    /**
     * The APK build types a user on [currentVersion] can install, in
     * priority order, given their beta preference.
     *
     * Shared by [extractBuild] (asset selection) and [findBestRelease]
     * (releases must ship at least one of these assets). Empty for unknown
     * flavors — they target the non-existent "-unknown" tag, so no release
     * is ever offered to them. Visible for testing (`UpdaterReleaseTagTest`).
     */
    internal fun targetBuildTypes(
        currentVersion: String,
        checkBetaUpdates: Boolean
    ): List<String> {
        return when (extractVersionSuffix(currentVersion)) {
            // Dev users: only their own ABI's dev asset (both ABIs share the releases)
            UpdaterConstants.SUFFIX_CHAR_DEV64 -> listOf(UpdaterConstants.TYPE_DEV64)
            UpdaterConstants.SUFFIX_CHAR_DEV32 -> listOf(UpdaterConstants.TYPE_DEV32)
            // Release users: the beta channel first when enabled, then their own release asset
            UpdaterConstants.SUFFIX_CHAR_RELEASE64 ->
                if (checkBetaUpdates) listOf(UpdaterConstants.TYPE_BETA64, UpdaterConstants.TYPE_RELEASE64)
                else listOf(UpdaterConstants.TYPE_RELEASE64)
            UpdaterConstants.SUFFIX_CHAR_RELEASE32 ->
                if (checkBetaUpdates) listOf(UpdaterConstants.TYPE_BETA32, UpdaterConstants.TYPE_RELEASE32)
                else listOf(UpdaterConstants.TYPE_RELEASE32)
            // Beta users: the beta channel first when enabled, otherwise the release channel
            UpdaterConstants.SUFFIX_CHAR_BETA64 ->
                if (checkBetaUpdates) listOf(UpdaterConstants.TYPE_BETA64, UpdaterConstants.TYPE_RELEASE64)
                else listOf(UpdaterConstants.TYPE_RELEASE64)
            UpdaterConstants.SUFFIX_CHAR_BETA32 ->
                if (checkBetaUpdates) listOf(UpdaterConstants.TYPE_BETA32, UpdaterConstants.TYPE_RELEASE32)
                else listOf(UpdaterConstants.TYPE_RELEASE32)
            // Minified users: only the minified assets
            UpdaterConstants.SUFFIX_CHAR_MINIFIED64 -> listOf(UpdaterConstants.TYPE_MINIFIED64)
            UpdaterConstants.SUFFIX_CHAR_MINIFIED32 -> listOf(UpdaterConstants.TYPE_MINIFIED32)
            // Unknown flavor — no targeted asset, and the "-unknown" tag
            // gate in findBestRelease keeps every release out
            else -> emptyList()
        }
    }

    /**
     * Visible for testing: selects the APK build matching the current flavor
     * from a release's assets (see `UpdaterReleaseTagTest`). The list stays
     * 32-aware, so a 32-bit user is never pointed at a 64-bit APK
     * (un-installable on a 32-bit-only device). Unknown flavors have no
     * matching asset and report "no update".
     */
    internal fun extractBuild(
        assets: List<GithubRelease.Build>,
        checkBetaUpdates: Boolean = false,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): GithubRelease.Build {
        val appName = BuildConfig.APP_NAME

        // Unknown flavors target the non-existent "-unknown" tag — there is no
        // base asset to fall back to, so a clean "no update" is the correct
        // outcome (a missing suffix, i.e. foss, still falls back below)
        if (!isKnownFlavor(currentVersion)) {
            Timber.tag("Updater").w("No matching build found for $currentVersion")
            throw NoSuchFileException("")
        }

        // Known flavors: their targeted asset names in priority order
        for (buildType in targetBuildTypes(currentVersion, checkBetaUpdates)) {
            val fileName = "$appName-$buildType.apk"
            val foundBuild = assets.fastFirstOrNull { it.name == fileName }
            if (foundBuild != null) {
                return foundBuild
            }
        }

        // Known flavors whose targeted assets are missing (e.g. a beta user
        // with beta disabled facing a beta-only release): fall back to the
        // asset of their own build type
        val base = extractBuildType(currentVersion)
        for (fileName in listOf("$appName-$base.apk")) {
            val fallbackBuild = assets.fastFirstOrNull { it.name == fileName }
            if (fallbackBuild != null) {
                Timber.tag("Updater").w("No targeted build found, falling back to $fileName")
                return fallbackBuild
            }
        }

        Timber.tag("Updater").w("No matching build found for $currentVersion")
        throw NoSuchFileException("")
    }

    /**
     * Compares two version strings and returns true if version1 is newer than version2
     */
    fun isVersionNewer(version1: String, version2: String): Boolean {
        val v1 = version1.removePrefix(UpdaterConstants.PREFIX_VERSION).substringBefore("-")
        val v2 = version2.removePrefix(UpdaterConstants.PREFIX_VERSION).substringBefore("-")
        
        val v1Parts = v1.split(".").map { it.toIntOrNull() ?: 0 }
        val v2Parts = v2.split(".").map { it.toIntOrNull() ?: 0 }
        
        val maxLength = maxOf(v1Parts.size, v2Parts.size)
        
        for (i in 0 until maxLength) {
            val v1Part = v1Parts.getOrNull(i) ?: 0
            val v2Part = v2Parts.getOrNull(i) ?: 0
            
            when {
                v1Part > v2Part -> return true
                v1Part < v2Part -> return false
            }
        }
        
        // Base versions are equal — compare date suffix for dev builds
        // Dev tag format: "v7.3.2-dev-20260806", dev versionName: "7.3.2-dev"
        val date1 = version1.removePrefix(UpdaterConstants.PREFIX_VERSION)
            .split("-").getOrNull(2)?.toIntOrNull() ?: 0
        val date2 = version2.removePrefix(UpdaterConstants.PREFIX_VERSION)
            .split("-").getOrNull(2)?.toIntOrNull() ?: 0
        
        return date1 > date2
    }

    /**
     * Sends out requests to Github for latest version.
     *
     * Results are downloaded, filtered, and saved to [build]
     *
     * > **NOTE**: This is a blocking process, it should never run on UI thread
     */
    private fun fetchUpdate(checkBetaUpdates: Boolean, checkId: Long) {
        assert(Looper.myLooper() != Looper.getMainLooper()) {
            "Cannot run fetch update on main thread"
        }

        // Get all releases to find the best one
        val url = UpdateEndpoints.RELEASES_API_URL
        val request = Request.Builder().url(url).build()
        val resBody = NetworkClientFactory.getClient().newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw java.io.IOException("Release request failed: HTTP ${response.code}")
            }
            response.body?.string()
        }
        if (resBody.isNullOrBlank()) throw java.io.IOException("Empty release response")

        val json = Json {
            ignoreUnknownKeys = true
        }
        val releases = json.decodeFromString<List<GithubRelease>>(resBody)
        if (!withCurrentCheck(checkId) {
            appContext().preferences.edit()
                .putLong(lastUpdateCheckKey, System.currentTimeMillis())
                .apply()
        }) return
        
        // Find the best release based on current version and beta preferences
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
                    // Dev builds use a single generic changelog file (the
                    // version code is irrelevant for the dev family)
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
                    // Cache the changelog locally
                    appContext().preferences.edit()
                        .putString(CHANGELOG_CACHE_KEY, fetchedChangelog)
                        .putInt(CHANGELOG_VERSION_KEY, BuildConfig.VERSION_CODE)
                        .apply()
                }
            }
        } catch (e: Exception) {
            Timber.tag("Updater").e(e, "Error fetching current changelog")
            // If network fails, try to load from cache
            if (currentChangelog.isNullOrBlank()) {
                loadCachedChangelog()
            }
        } finally {
            isFetchingChangelog = false
        }
    }

    /**
     * Loads changelog from local cache if available
     */
    fun loadCachedChangelog() {
        val prefs = appContext().preferences
        val cachedVersion = prefs.getInt(CHANGELOG_VERSION_KEY, -1)
        val cachedChangelog = prefs.getString(CHANGELOG_CACHE_KEY, null)
        
        if (cachedVersion == BuildConfig.VERSION_CODE && !cachedChangelog.isNullOrBlank()) {
            currentChangelog = cachedChangelog
        }
    }

    /**
     * Finds the best release based on current version and beta preferences
     */
    // Visible for testing (see `UpdaterReleaseTagTest`)
    internal fun findBestRelease(
        releases: List<GithubRelease>,
        checkBetaUpdates: Boolean,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): GithubRelease? {
        val currentSuffix = extractVersionSuffix(currentVersion)

        // Unrecognized flavors (e.g. debug) target the non-existent
        // "-unknown" tag in the channel check below, so the updater reports
        // a clean "no update" instead of silently defaulting to stable
        if (!isKnownFlavor(currentVersion)) {
            Timber.tag("Updater").d("Unknown version suffix '$currentSuffix' — targeting the unknown tag, no update is offered")
        }

        // Assets this user can actually install (empty for unknown flavors,
        // which the "-unknown" tag gate below keeps out anyway)
        val installableAssets = targetBuildTypes(currentVersion, checkBetaUpdates)
            .map { "${BuildConfig.APP_NAME}-$it.apk" }

        // Filter releases based on current build type and beta preferences
        val eligibleReleases = releases.filter { release ->
            val releaseSuffix = extractVersionSuffix(release.tagName)

            val channelOk = when {
                // Dev users (dev64 + dev32): only accept the dev channel
                isDevFamily(currentVersion) -> releaseSuffix.startsWith(UpdaterConstants.SUFFIX_CHAR_DEV_TAG)
                // Release users with beta enabled: accept both beta and stable tags
                currentSuffix in listOf(UpdaterConstants.SUFFIX_CHAR_RELEASE64, UpdaterConstants.SUFFIX_CHAR_RELEASE32) && checkBetaUpdates ->
                    releaseSuffix == "" || releaseSuffix == UpdaterConstants.SUFFIX_CHAR_BETA_TAG
                // Release users with beta disabled: only stable tags
                currentSuffix in listOf(UpdaterConstants.SUFFIX_CHAR_RELEASE64, UpdaterConstants.SUFFIX_CHAR_RELEASE32) && !checkBetaUpdates ->
                    releaseSuffix == ""
                // Beta users with beta enabled: accept both beta and stable tags
                isBetaFamily(currentVersion) && checkBetaUpdates ->
                    releaseSuffix == UpdaterConstants.SUFFIX_CHAR_BETA_TAG || releaseSuffix == ""
                // Beta users with beta disabled: only stable tags
                isBetaFamily(currentVersion) && !checkBetaUpdates -> releaseSuffix == ""
                // Stable users (minified and plain stable): only stable tags
                isStableFamily(currentVersion) -> releaseSuffix == ""
                // Unrecognized flavor: only the non-existent "-unknown" tag —
                // no release matches, so the updater reports a clean "no update"
                else -> releaseSuffix == UpdaterConstants.SUFFIX_CHAR_UNKNOWN
            }

            // Skip releases that ship none of the user's installable assets
            // (e.g. a 32-bit user facing a beta release published without the
//
            // matching 32-bit asset, or a docs-only release) — the user then
            // falls back to the best release that does ship one. Unknown
//
            // flavors have no installable list, so the asset filter passes
            // for them (the "-unknown" tag gate above already excludes every
            // real release).
            val shipsInstallableAsset = installableAssets.isEmpty() ||
                release.builds.any { it.name in installableAssets }

            channelOk && shipsInstallableAsset
        }

        if (eligibleReleases.isEmpty()) return null
        
        // Find the release with the highest version number
        // Find the maximum number of version parts to normalize all versions
        val maxParts = eligibleReleases.maxOf { release ->
            val version = release.tagName.removePrefix(UpdaterConstants.PREFIX_VERSION).substringBefore("-")
            version.split(".").size
        }
        
        val bestRelease = eligibleReleases.maxByOrNull { release ->
            val version = release.tagName.removePrefix(UpdaterConstants.PREFIX_VERSION).substringBefore("-")
            val parts = version.split(".").map { it.toIntOrNull() ?: 0 }
            
            // Pad the parts array to have the same length as maxParts
            val normalizedParts = parts.toMutableList()
            while (normalizedParts.size < maxParts) {
                normalizedParts.add(0)
            }
            
            // Base comparable version number (e.g., 1.2.3 -> 1002003)
            val baseScore = normalizedParts.foldIndexed(0L) { index, acc, part ->
                acc + (part * (1000.0.pow(maxParts - 1 - index)).toLong())
            }
            
            // For dev releases, add the date as a fractional bonus
            // Dev tag format: "v7.3.2-dev-20260806"
            val dateBonus = if (isDevFamily(currentVersion)) {
                val dateStr = release.tagName.split("-").lastOrNull()?.toLongOrNull() ?: 0L
                dateStr  // e.g., 20260806 — enough to sort by date
            } else {
                0L
            }
            
            baseScore * 100_000_000L + dateBonus
        }
        
        return bestRelease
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

    private fun showCheckResult(isForced: Boolean, showDialog: Boolean) {
        val availableRelease = githubRelease?.takeIf { isVersionNewer(it.tagName, BuildConfig.VERSION_NAME) }
        val hasUpdate = availableRelease != null
        if (showDialog) {
            NewUpdateAvailableDialog.isActive = availableRelease != null &&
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

    /**
     * Builds without auto-update (debug/foss) never run an update check and never fetch the
     * beta channel: the stored settings (possibly written by an updater build on the same
     * device) are forced off so they cannot leak into a manual check or the displayed state.
     */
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
                // Slide in from right + fade in effect.
                enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(initialAlpha = 0f),
                // Slide out from left + fade out effect.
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

