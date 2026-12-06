package app.n_zik.android.updater.services

import java.math.BigInteger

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
private fun compareUpdaterVersions(first: String, second: String): Int {
    val firstParts = first.removePrefix(UpdaterConstants.PREFIX_VERSION).substringBefore("-").split(".")
    val secondParts = second.removePrefix(UpdaterConstants.PREFIX_VERSION).substringBefore("-").split(".")
    for (index in 0 until maxOf(firstParts.size, secondParts.size)) {
        val firstPart = firstParts.getOrNull(index)?.toBigIntegerOrNull() ?: BigInteger.ZERO
        val secondPart = secondParts.getOrNull(index)?.toBigIntegerOrNull() ?: BigInteger.ZERO
        val order = firstPart.compareTo(secondPart)
        if (order != 0) return order
    }
    return updaterDevDate(first).compareTo(updaterDevDate(second))
}

private fun updaterDevDate(version: String): Int =
    if (UpdaterVersion.extractVersionSuffix(version).startsWith(UpdaterConstants.SUFFIX_CHAR_DEV_TAG)) {
        version.split("-").getOrNull(2)?.toIntOrNull() ?: 0
    } else {
        0
    }

internal fun isNewerUpdaterVersion(first: String, second: String): Boolean =
    compareUpdaterVersions(first, second) > 0

/** Allows opting out of beta when the compatible stable APK has the same version. */
internal fun isUpdaterReleaseAvailable(
    release: GithubRelease,
    currentVersion: String,
    checkBetaUpdates: Boolean,
    appName: String,
): Boolean {
    val order = compareUpdaterVersions(release.tagName, currentVersion)
    return order > 0 || (order == 0 &&
        !checkBetaUpdates &&
        UpdaterVersion.isBetaFamily(currentVersion) &&
        UpdaterVersion.extractVersionSuffix(release.tagName).isEmpty() &&
        eligibleUpdaterBuildTypes(currentVersion, checkBetaUpdates = false).any { type ->
            release.builds.any { it.name == "$appName-$type.apk" }
        })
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

    return eligibleReleases.maxWithOrNull { first, second ->
        compareUpdaterVersions(first.tagName, second.tagName)
    }
}
