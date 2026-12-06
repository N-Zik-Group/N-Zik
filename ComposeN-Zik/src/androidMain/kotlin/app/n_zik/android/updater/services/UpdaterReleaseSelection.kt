package app.n_zik.android.updater.services

import kotlin.math.pow

import app.n_zik.android.updater.models.GithubRelease
import app.n_zik.android.updater.models.UpdaterConstants

internal object UpdaterVersion {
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

    fun extractVersionSuffix(versionStr: String): String {
        val parts = versionStr.removePrefix(UpdaterConstants.PREFIX_VERSION).split("-")
        return if (parts.size > 1) parts[1] else ""
    }

    fun isDevFamily(versionStr: String): Boolean {
        val suffix = extractVersionSuffix(versionStr)
        return suffix == UpdaterConstants.SUFFIX_CHAR_DEV64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_DEV32 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_DEV_TAG
    }

    fun isMinifiedFamily(versionStr: String): Boolean {
        val suffix = extractVersionSuffix(versionStr)
        return suffix == UpdaterConstants.SUFFIX_CHAR_MINIFIED64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_MINIFIED32
    }

    fun supportsBetaUpdatePreference(version: String): Boolean =
        !isMinifiedFamily(version) && !isDevFamily(version)

    fun isBetaFamily(versionStr: String): Boolean {
        val suffix = extractVersionSuffix(versionStr)
        return suffix == UpdaterConstants.SUFFIX_CHAR_BETA64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_BETA32 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_BETA_TAG
    }

    fun isStableFamily(versionStr: String): Boolean {
        val suffix = extractVersionSuffix(versionStr)
        return suffix.isEmpty() ||
            suffix == UpdaterConstants.SUFFIX_CHAR_RELEASE64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_RELEASE32 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_MINIFIED64 ||
            suffix == UpdaterConstants.SUFFIX_CHAR_MINIFIED32
    }

    fun isKnownFlavor(versionStr: String): Boolean {
        return isStableFamily(versionStr) || isDevFamily(versionStr) || isBetaFamily(versionStr)
    }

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
            // Keep unknown builds off the stable release tag.
            else ->
                UpdaterConstants.PREFIX_VERSION +
                clean.substringBefore("-") +
                UpdaterConstants.SUFFIX_UNKNOWN
        }
    }

    fun assetName(appName: String, versionStr: String): String {
        return "$appName-${extractBuildType(versionStr)}.apk"
    }

    fun buildSuffix(name: String): String {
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

    fun displayVersion(tag: String, suffix: String): String {
        return when {
            // The tag already contains the beta marker.
            tag.endsWith(UpdaterConstants.SUFFIX_BETA_TAG) ->
                tag + suffix.substringAfter(UpdaterConstants.SUFFIX_CHAR_BETA_TAG, "")
            // Insert the ABI marker before the date.
            tag.contains(UpdaterConstants.SUFFIX_DEV_TAG) ->
                tag.replaceFirst(UpdaterConstants.SUFFIX_DEV_TAG, "$suffix-")
            else -> "$tag$suffix"
        }
    }
}

internal class UpdaterBuildSelection(val build: GithubRelease.Build, val usedFallback: Boolean)

/** Chooses an APK directly from assets, with an own-flavor fallback for known builds. */
internal fun selectUpdaterBuild(
    assets: List<GithubRelease.Build>,
    appName: String,
    currentVersion: String,
    checkBetaUpdates: Boolean,
): UpdaterBuildSelection? {
    if (!UpdaterVersion.isKnownFlavor(currentVersion)) return null

    for (buildType in eligibleUpdaterBuildTypes(currentVersion, checkBetaUpdates)) {
        val fileName = "$appName-$buildType.apk"
        val matchingBuild = assets.firstOrNull { it.name == fileName }
        if (matchingBuild != null) return UpdaterBuildSelection(matchingBuild, usedFallback = false)
    }

    val fallbackName = UpdaterVersion.assetName(appName, currentVersion)
    return assets.firstOrNull { it.name == fallbackName }
        ?.let { UpdaterBuildSelection(it, usedFallback = true) }
}

/** Installable APK build types in preference order. */
internal fun eligibleUpdaterBuildTypes(
    currentVersion: String,
    checkBetaUpdates: Boolean
): List<String> {
    return when (UpdaterVersion.extractVersionSuffix(currentVersion)) {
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
    currentVersion: String,
    appName: String,
): GithubRelease? {
    val currentSuffix = UpdaterVersion.extractVersionSuffix(currentVersion)

    val installableAssets = eligibleUpdaterBuildTypes(currentVersion, checkBetaUpdates)
        .map { "$appName-$it.apk" }

    val eligibleReleases = releases.filter { release ->
        val releaseSuffix = UpdaterVersion.extractVersionSuffix(release.tagName)

        val channelOk = when {
            // Dev users (dev64 + dev32): only accept the dev channel
            UpdaterVersion.isDevFamily(currentVersion) -> releaseSuffix.startsWith(UpdaterConstants.SUFFIX_CHAR_DEV_TAG)
            // Release users with beta enabled: accept both beta and stable tags
            currentSuffix in listOf(UpdaterConstants.SUFFIX_CHAR_RELEASE64, UpdaterConstants.SUFFIX_CHAR_RELEASE32) && checkBetaUpdates ->
                releaseSuffix == "" || releaseSuffix == UpdaterConstants.SUFFIX_CHAR_BETA_TAG
            // Release users with beta disabled: only stable tags
            currentSuffix in listOf(UpdaterConstants.SUFFIX_CHAR_RELEASE64, UpdaterConstants.SUFFIX_CHAR_RELEASE32) && !checkBetaUpdates ->
                releaseSuffix == ""
            // Beta users with beta enabled: accept both beta and stable tags
            UpdaterVersion.isBetaFamily(currentVersion) && checkBetaUpdates ->
                releaseSuffix == UpdaterConstants.SUFFIX_CHAR_BETA_TAG || releaseSuffix == ""
            // Beta users with beta disabled: only stable tags
            UpdaterVersion.isBetaFamily(currentVersion) && !checkBetaUpdates -> releaseSuffix == ""
            // Stable users (minified and plain stable): only stable tags
            UpdaterVersion.isStableFamily(currentVersion) -> releaseSuffix == ""
            // Unrecognized flavors cannot match a real release.
            else -> releaseSuffix == UpdaterConstants.SUFFIX_CHAR_UNKNOWN
        }

        // Skip releases without an installable APK, including beta releases missing this ABI.
        val shipsInstallableAsset = installableAssets.isEmpty() ||
            release.builds.any { it.name in installableAssets }

        channelOk && shipsInstallableAsset
    }

    if (eligibleReleases.isEmpty()) return null

    // Right-pad versions to the same length before scoring them.
    val maxParts = eligibleReleases.maxOf { release ->
        val version = release.tagName.removePrefix(UpdaterConstants.PREFIX_VERSION).substringBefore("-")
        version.split(".").size
    }

    val bestRelease = eligibleReleases.maxByOrNull { release ->
        val version = release.tagName.removePrefix(UpdaterConstants.PREFIX_VERSION).substringBefore("-")
        val parts = version.split(".").map { it.toIntOrNull() ?: 0 }

        val normalizedParts = parts.toMutableList()
        while (normalizedParts.size < maxParts) {
            normalizedParts.add(0)
        }

        // Base comparable version number (e.g., 1.2.3 -> 1002003)
        val baseScore = normalizedParts.foldIndexed(0L) { index, acc, part ->
            acc + (part * (1000.0.pow(maxParts - 1 - index)).toLong())
        }

        // Date only breaks ties between dev releases with the same base version.
        val dateBonus = if (UpdaterVersion.isDevFamily(currentVersion)) {
            val dateStr = release.tagName.split("-").lastOrNull()?.toLongOrNull() ?: 0L
            dateStr
        } else {
            0L
        }

        baseScore * 100_000_000L + dateBonus
    }

    return bestRelease
}
