package app.n_zik.android.updater.services

import kotlin.math.pow

import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.updater.models.GithubRelease
import app.n_zik.android.updater.models.UpdaterConstants

/** Installable APK build types in preference order. */
internal fun eligibleUpdaterBuildTypes(
    currentVersion: String,
    checkBetaUpdates: Boolean
): List<String> {
    return when (Updater.extractVersionSuffix(currentVersion)) {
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
        // Unknown flavors have no installable assets or matching release tag.
        else -> emptyList()
    }
}

/** Compares base versions before considering the dev build date. */
internal fun isNewerUpdaterVersion(version1: String, version2: String): Boolean {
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

    // Compare the dev build dates only after the base versions tie.
    // Dev tag format: "v7.3.2-dev-20260806", dev versionName: "7.3.2-dev"
    val date1 = version1.removePrefix(UpdaterConstants.PREFIX_VERSION)
        .split("-").getOrNull(2)?.toIntOrNull() ?: 0
    val date2 = version2.removePrefix(UpdaterConstants.PREFIX_VERSION)
        .split("-").getOrNull(2)?.toIntOrNull() ?: 0

    return date1 > date2
}

/** Selects the newest release in the enabled channels with a usable APK. */
internal fun selectUpdaterRelease(
    releases: List<GithubRelease>,
    checkBetaUpdates: Boolean,
    currentVersion: String
): GithubRelease? {
    val currentSuffix = Updater.extractVersionSuffix(currentVersion)

    // Unknown flavors target a tag that cannot match a real release.
    if (!Updater.isKnownFlavor(currentVersion)) {
        Timber.tag("Updater").d("Unknown version suffix '$currentSuffix' \u2014 targeting the unknown tag, no update is offered")
    }

    // Assets this user can actually install (empty for unknown flavors,
    // which the "-unknown" tag gate below keeps out anyway)
    val installableAssets = eligibleUpdaterBuildTypes(currentVersion, checkBetaUpdates)
        .map { "${BuildConfig.APP_NAME}-$it.apk" }

    // Filter releases based on current build type and beta preferences
    val eligibleReleases = releases.filter { release ->
        val releaseSuffix = Updater.extractVersionSuffix(release.tagName)

        val channelOk = when {
            // Dev users (dev64 + dev32): only accept the dev channel
            Updater.isDevFamily(currentVersion) -> releaseSuffix.startsWith(UpdaterConstants.SUFFIX_CHAR_DEV_TAG)
            // Release users with beta enabled: accept both beta and stable tags
            currentSuffix in listOf(UpdaterConstants.SUFFIX_CHAR_RELEASE64, UpdaterConstants.SUFFIX_CHAR_RELEASE32) && checkBetaUpdates ->
                releaseSuffix == "" || releaseSuffix == UpdaterConstants.SUFFIX_CHAR_BETA_TAG
            // Release users with beta disabled: only stable tags
            currentSuffix in listOf(UpdaterConstants.SUFFIX_CHAR_RELEASE64, UpdaterConstants.SUFFIX_CHAR_RELEASE32) && !checkBetaUpdates ->
                releaseSuffix == ""
            // Beta users with beta enabled: accept both beta and stable tags
            Updater.isBetaFamily(currentVersion) && checkBetaUpdates ->
                releaseSuffix == UpdaterConstants.SUFFIX_CHAR_BETA_TAG || releaseSuffix == ""
            // Beta users with beta disabled: only stable tags
            Updater.isBetaFamily(currentVersion) && !checkBetaUpdates -> releaseSuffix == ""
            // Stable users (minified and plain stable): only stable tags
            Updater.isStableFamily(currentVersion) -> releaseSuffix == ""
            // Unrecognized flavors cannot match a real release.
            else -> releaseSuffix == UpdaterConstants.SUFFIX_CHAR_UNKNOWN
        }

        // Skip releases without an installable APK, including beta releases missing this ABI.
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
        val dateBonus = if (Updater.isDevFamily(currentVersion)) {
            val dateStr = release.tagName.split("-").lastOrNull()?.toLongOrNull() ?: 0L
            dateStr
        } else {
            0L
        }

        baseScore * 100_000_000L + dateBonus
    }

    return bestRelease
}
