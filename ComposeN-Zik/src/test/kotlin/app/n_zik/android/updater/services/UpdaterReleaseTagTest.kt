package app.n_zik.android.updater.services

import app.n_zik.android.updater.models.UpdateEndpoints
import app.n_zik.android.BuildConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import app.n_zik.android.updater.services.UpdaterReleaseFixtures.build
import app.n_zik.android.updater.services.UpdaterReleaseFixtures.release

/** Pins channel and ABI routing and release asset eligibility. */
class UpdaterReleaseTagTest {

    @BeforeEach
    fun resetUpdaterState() {
        Updater.githubRelease = null
        Updater.latestChangelog = null
        Updater.currentChangelog = null
        // lateinit cannot be reset directly — clear the backing field so
        // `::build.isInitialized` goes back to false between tests
        val buildField = Updater::class.java.getDeclaredField("build")
        buildField.isAccessible = true
        buildField.set(Updater, null)
    }

    // region releaseTag

    @Test
    fun `releaseTag maps dev64 to the shared dated dev tag`() {
        assertEquals("v8.4.0-dev-20261013", Updater.releaseTag("8.4.0-dev64-20261013"))
    }

    @Test
    fun `releaseTag maps dev32 to the shared dated dev tag`() {
        assertEquals("v8.4.0-dev-20261013", Updater.releaseTag("8.4.0-dev32-20261013"))
    }

    @Test
    fun `releaseTag maps an undated dev64 version to the undated dev tag instead of a nonexistent tag`() {
        // Not producible by the build (the dev suffix always carries a date),
        // but must not yield the non-existent "v8.4.0-dev64" tag
        assertEquals("v8.4.0-dev", Updater.releaseTag("8.4.0-dev64"))
        assertEquals("v8.4.0-dev", Updater.releaseTag("8.4.0-dev32"))
    }

    @Test
    fun `releaseTag maps beta64 and beta32 to the shared beta tag`() {
        assertEquals("v8.4.0-beta", Updater.releaseTag("8.4.0-beta64"))
        assertEquals("v8.4.0-beta", Updater.releaseTag("8.4.0-beta32"))
    }

    @Test
    fun `releaseTag uses the base version for the stable flavors`() {
        assertEquals("v8.4.0", Updater.releaseTag("8.4.0-r64"))
        assertEquals("v8.4.0", Updater.releaseTag("8.4.0-r32"))
        assertEquals("v8.4.0", Updater.releaseTag("8.4.0-m64"))
        assertEquals("v8.4.0", Updater.releaseTag("8.4.0-m32"))
    }

    @Test
    fun `releaseTag uses the base version for plain builds`() {
        assertEquals("v8.4.0", Updater.releaseTag("8.4.0"))
    }

    @Test
    fun `releaseTag targets the non-existent unknown tag for an unrecognized flavor`() {
        // Unknown flavors must not fall back to the stable tag — they are
        // served a tag that does not exist, so the updater reports "no update"
        assertEquals("v8.4.0-unknown", Updater.releaseTag("8.4.0-xyz64"))
        assertEquals("v8.4.0-unknown", Updater.releaseTag("8.4.0-gamma"))
        assertEquals("v8.4.0-unknown", Updater.releaseTag("8.4.0-debug"))
    }

    // endregion

    // region assetName

    @Test
    fun `assetName resolves the per-ABI apks for the stable flavors`() {
        assertEquals("N-Zik-release64.apk", Updater.assetName("N-Zik", "8.4.0-r64"))
        assertEquals("N-Zik-release32.apk", Updater.assetName("N-Zik", "8.4.0-r32"))
        assertEquals("N-Zik-minified64.apk", Updater.assetName("N-Zik", "8.4.0-m64"))
        assertEquals("N-Zik-minified32.apk", Updater.assetName("N-Zik", "8.4.0-m32"))
    }

    @Test
    fun `assetName resolves the per-ABI apks for the beta and dev flavors`() {
        assertEquals("N-Zik-beta64.apk", Updater.assetName("N-Zik", "8.4.0-beta64"))
        assertEquals("N-Zik-beta32.apk", Updater.assetName("N-Zik", "8.4.0-beta32"))
        assertEquals("N-Zik-dev64.apk", Updater.assetName("N-Zik", "8.4.0-dev64-20261013"))
        assertEquals("N-Zik-dev32.apk", Updater.assetName("N-Zik", "8.4.0-dev32-20261013"))
    }

    @Test
    fun `assetName defaults an unknown flavor to the release64 apk`() {
        assertEquals("N-Zik-release64.apk", Updater.assetName("N-Zik", "8.4.0"))
    }

    // endregion

    // region redownloadUrl

    @Test
    fun `redownloadUrl points to the dev assets under the shared dated dev tag`() {
        assertEquals(
            "https://github.com/N-Zik-Group/N-Zik/releases/download/v8.4.0-dev-20261013/N-Zik-dev64.apk",
            Updater.redownloadUrl("N-Zik", "8.4.0-dev64-20261013")
        )
        assertEquals(
            "https://github.com/N-Zik-Group/N-Zik/releases/download/v8.4.0-dev-20261013/N-Zik-dev32.apk",
            Updater.redownloadUrl("N-Zik", "8.4.0-dev32-20261013")
        )
    }

    @Test
    fun `redownloadUrl points to the stable assets of their release`() {
        assertEquals(
            "https://github.com/N-Zik-Group/N-Zik/releases/download/v8.4.0/N-Zik-release64.apk",
            Updater.redownloadUrl("N-Zik", "8.4.0-r64")
        )
        assertEquals(
            "https://github.com/N-Zik-Group/N-Zik/releases/download/v8.4.0/N-Zik-release32.apk",
            Updater.redownloadUrl("N-Zik", "8.4.0-r32")
        )
        assertEquals(
            "https://github.com/N-Zik-Group/N-Zik/releases/download/v8.4.0/N-Zik-minified32.apk",
            Updater.redownloadUrl("N-Zik", "8.4.0-m32")
        )
    }

    @Test
    fun `redownloadUrl points to the beta asset under the shared beta tag`() {
        assertEquals(
            "https://github.com/N-Zik-Group/N-Zik/releases/download/v8.4.0-beta/N-Zik-beta32.apk",
            Updater.redownloadUrl("N-Zik", "8.4.0-beta32")
        )
    }

    @Test
    fun `redownloadUrl points under the non-existent unknown tag for an unrecognized flavor`() {
        assertEquals(
            "https://github.com/N-Zik-Group/N-Zik/releases/download/v8.4.0-unknown/N-Zik-release64.apk",
            Updater.redownloadUrl("N-Zik", "8.4.0-gamma")
        )
    }

    // endregion

    // region flavorLabel

    @Test
    fun `flavorLabel maps the 64-bit flavors to their labels without the 32 marker`() = UpdaterFlavorPresentationCases.`flavorLabel maps the 64-bit flavors to their labels without the 32 marker`()

    @Test
    fun `flavorLabel maps the 32-bit flavors to their label plus the 32 marker`() = UpdaterFlavorPresentationCases.`flavorLabel maps the 32-bit flavors to their label plus the 32 marker`()

    @Test
    fun `flavorLabel works on the display versions used by the updater screen and popup`() = UpdaterFlavorPresentationCases.`flavorLabel works on the display versions used by the updater screen and popup`()

    @Test
    fun `flavorLabel returns the FOSS literal for the foss build type regardless of the suffix`() = UpdaterFlavorPresentationCases.`flavorLabel returns the FOSS literal for the foss build type regardless of the suffix`()

    @Test
    fun `flavorLabel returns null for a version without suffix so badges stay hidden`() = UpdaterFlavorPresentationCases.`flavorLabel returns null for a version without suffix so badges stay hidden`()

    @Test
    fun `flavorLabel uppercases an unknown suffix instead of falling back silently`() = UpdaterFlavorPresentationCases.`flavorLabel uppercases an unknown suffix instead of falling back silently`()

    // endregion

    // region isDevFamily

    @Test
    fun `isDevFamily detects only the dev flavors`() = UpdaterFlavorPresentationCases.`isDevFamily detects only the dev flavors`()

    @Test
    fun `isDevFamily recognizes the shared dated release tag form used for tag parsing`() = UpdaterFlavorPresentationCases.`isDevFamily recognizes the shared dated release tag form used for tag parsing`()

    @Test
    fun `family helpers detect each channel`() = UpdaterFlavorPresentationCases.`family helpers detect each channel`()

    @Test
    fun `family helpers recognize the release tag forms used for tag parsing`() = UpdaterFlavorPresentationCases.`family helpers recognize the release tag forms used for tag parsing`()

    // endregion

    // region getBuildSuffix

    @Test
    fun `getBuildSuffix returns the per-ABI version suffix for the post-rename assets`() = UpdaterFlavorPresentationCases.`getBuildSuffix returns the per-ABI version suffix for the post-rename assets`()

    // endregion

    // region getDisplayVersion

    @Test
    fun `getDisplayVersion inserts the ABI marker into the shared dated dev tag`() = UpdaterFlavorPresentationCases.`getDisplayVersion inserts the ABI marker into the shared dated dev tag`()

    @Test
    fun `getDisplayVersion inserts the 32-bit marker into the shared dated dev tag`() = UpdaterFlavorPresentationCases.`getDisplayVersion inserts the 32-bit marker into the shared dated dev tag`()

    @Test
    fun `getDisplayVersion appends the ABI part to the shared beta tag`() = UpdaterFlavorPresentationCases.`getDisplayVersion appends the ABI part to the shared beta tag`()

    @Test
    fun `getDisplayVersion appends the full suffix to the stable tag`() = UpdaterFlavorPresentationCases.`getDisplayVersion appends the full suffix to the stable tag`()

    @Test
    fun `getDisplayVersion falls back to the current version without a release`() = UpdaterFlavorPresentationCases.`getDisplayVersion falls back to the current version without a release`()

    // endregion

    // region findBestRelease

    @Test
    fun `findBestRelease picks the newest dev release for a dev64 user`() = UpdaterReleaseSelectionCases.`findBestRelease picks the newest dev release for a dev64 user`()

    @Test
    fun `findBestRelease picks the newest dev release for a dev32 user`() = UpdaterReleaseSelectionCases.`findBestRelease picks the newest dev release for a dev32 user`()

    @Test
    fun `findBestRelease keeps the minified64 user on stable releases only`() = UpdaterReleaseSelectionCases.`findBestRelease keeps the minified64 user on stable releases only`()

    @Test
    fun `findBestRelease gives a release32 user the beta release when beta is enabled`() = UpdaterReleaseSelectionCases.`findBestRelease gives a release32 user the beta release when beta is enabled`()

    @Test
    fun `findBestRelease gives a beta32 user the beta release`() = UpdaterReleaseSelectionCases.`findBestRelease gives a beta32 user the beta release`()

    @Test
    fun `findBestRelease ignores the beta flag for dev family users`() = UpdaterReleaseSelectionCases.`findBestRelease ignores the beta flag for dev family users`()

    @Test
    fun `findBestRelease skips a beta release that ships no 32-bit asset for a 32-bit user`() = UpdaterReleaseSelectionCases.`findBestRelease skips a beta release that ships no 32-bit asset for a 32-bit user`()

    @Test
    fun `findBestRelease returns null when no release ships an installable asset for a 32-bit user`() = UpdaterReleaseSelectionCases.`findBestRelease returns null when no release ships an installable asset for a 32-bit user`()

    @Test
    fun `findBestRelease returns null when no dev release ships the dev32 asset`() = UpdaterReleaseSelectionCases.`findBestRelease returns null when no dev release ships the dev32 asset`()

    @Test
    fun `findBestRelease ignores stable and beta releases for a dev user`() = UpdaterReleaseSelectionCases.`findBestRelease ignores stable and beta releases for a dev user`()

    @Test
    fun `findBestRelease skips an asset-less release for a known flavor`() = UpdaterReleaseSelectionCases.`findBestRelease skips an asset-less release for a known flavor`()

    @Test
    fun `findBestRelease offers no update to an unknown flavor user`() = UpdaterReleaseSelectionCases.`findBestRelease offers no update to an unknown flavor user`()

    @Test
    fun `findBestRelease does not fall back to stable releases for an unknown flavor`() = UpdaterReleaseSelectionCases.`findBestRelease does not fall back to stable releases for an unknown flavor`()

    @Test
    fun `findBestRelease rejects releases shipping only full and full32 assets for both ABIs`() = UpdaterReleaseSelectionCases.`findBestRelease rejects releases shipping only full and full32 assets for both ABIs`()

    @Test
    fun `findBestRelease skips newer legacy-only releases for older compatible modern releases`() = UpdaterReleaseSelectionCases.`findBestRelease skips newer legacy-only releases for older compatible modern releases`()

    @Test
    fun `beta-disabled release and beta users cannot select legacy-only stable assets`() = UpdaterReleaseSelectionCases.`beta-disabled release and beta users cannot select legacy-only stable assets`()

    @Test
    fun `beta-enabled release and beta users select modern beta assets for their ABI`() = UpdaterReleaseSelectionCases.`beta-enabled release and beta users select modern beta assets for their ABI`()

    @Test
    fun `minified users ignore releases that ship only legacy minified assets`() = UpdaterReleaseSelectionCases.`minified users ignore releases that ship only legacy minified assets`()

    // endregion

    // region targetBuildTypes

    @Test
    fun `targetBuildTypes offers the beta and release assets for release users when beta is enabled`() {
        assertEquals(
            listOf("beta64", "release64"),
            Updater.targetBuildTypes("8.4.0-r64", checkBetaUpdates = true)
        )
        assertEquals(
            listOf("beta32", "release32"),
            Updater.targetBuildTypes("8.4.0-r32", checkBetaUpdates = true)
        )
    }

    @Test
    fun `targetBuildTypes keeps the single channel for non-beta users`() {
        assertEquals(listOf("release64"), Updater.targetBuildTypes("8.4.0-r64", checkBetaUpdates = false))
        assertEquals(listOf("release32"), Updater.targetBuildTypes("8.4.0-r32", checkBetaUpdates = false))
        // A beta user with beta disabled is served release assets only
        assertEquals(listOf("release64"), Updater.targetBuildTypes("8.4.0-beta64", checkBetaUpdates = false))
        assertEquals(listOf("release32"), Updater.targetBuildTypes("8.4.0-beta32", checkBetaUpdates = false))
        // Minified users never get beta, regardless of the flag
        assertEquals(listOf("minified64"), Updater.targetBuildTypes("8.4.0-m64", checkBetaUpdates = true))
        assertEquals(listOf("minified32"), Updater.targetBuildTypes("8.4.0-m32", checkBetaUpdates = true))
    }

    @Test
    fun `targetBuildTypes ignores the beta flag for dev family users`() {
        assertEquals(listOf("dev64"), Updater.targetBuildTypes("8.4.0-dev64-20261013", checkBetaUpdates = true))
        assertEquals(listOf("dev64"), Updater.targetBuildTypes("8.4.0-dev64-20261013", checkBetaUpdates = false))
        assertEquals(listOf("dev32"), Updater.targetBuildTypes("8.4.0-dev32-20261013", checkBetaUpdates = true))
    }

    @Test
    fun `targetBuildTypes returns empty for unknown flavors`() {
        assertTrue(Updater.targetBuildTypes("8.4.0-debug", checkBetaUpdates = true).isEmpty())
        assertTrue(Updater.targetBuildTypes("8.4.0", checkBetaUpdates = false).isEmpty())
    }

    // endregion

    // region extractBuild

    @Test
    fun `extractBuild gives the dev32 user the dev32 asset`() = UpdaterAssetSelectionCases.`extractBuild gives the dev32 user the dev32 asset`()

    @Test
    fun `extractBuild gives the dev64 user the dev64 asset`() = UpdaterAssetSelectionCases.`extractBuild gives the dev64 user the dev64 asset`()

    @Test
    fun `extractBuild keeps the stable flavor selection`() = UpdaterAssetSelectionCases.`extractBuild keeps the stable flavor selection`()

    @Test
    fun `extractBuild gives 32-bit users the 32-bit assets`() = UpdaterAssetSelectionCases.`extractBuild gives 32-bit users the 32-bit assets`()

    @Test
    fun `extractBuild gives the release32 user the beta32 asset when beta is enabled`() = UpdaterAssetSelectionCases.`extractBuild gives the release32 user the beta32 asset when beta is enabled`()

    @Test
    fun `extractBuild refuses a 64-bit fallback for 32-bit users`() = UpdaterAssetSelectionCases.`extractBuild refuses a 64-bit fallback for 32-bit users`()

    @Test
    fun `extractBuild refuses a 64-bit fallback for dev32 and minified32 users`() = UpdaterAssetSelectionCases.`extractBuild refuses a 64-bit fallback for dev32 and minified32 users`()

    @Test
    fun `extractBuild refuses any base-asset fallback for an unknown flavor`() = UpdaterAssetSelectionCases.`extractBuild refuses any base-asset fallback for an unknown flavor`()

    @Test
    fun `modern assets win over full and full32 assets in mixed releases for both ABIs`() = UpdaterAssetSelectionCases.`modern assets win over full and full32 assets in mixed releases for both ABIs`()

    @Test
    fun `extractBuild rejects full and full32 assets for both release ABIs`() = UpdaterAssetSelectionCases.`extractBuild rejects full and full32 assets for both release ABIs`()

    // endregion

    // region currentChangelogUrl

    @Test
    fun `currentChangelogUrl serves the dev changelog file for the dev64 and dev32 flavors`() {
        assertEquals(
            "${UpdateEndpoints.CHANGELOGS_URL}/dev.txt",
            Updater.currentChangelogUrl(123, "8.4.0-dev64-20261013")
        )
        assertEquals(
            "${UpdateEndpoints.CHANGELOGS_URL}/dev.txt",
            Updater.currentChangelogUrl(123, "8.4.0-dev32-20261013")
        )
    }

    @Test
    fun `currentChangelogUrl serves the version-code file for the other flavors`() {
        assertEquals("${UpdateEndpoints.CHANGELOGS_URL}/123.txt", Updater.currentChangelogUrl(123, "8.4.0-r64"))
        assertEquals("${UpdateEndpoints.CHANGELOGS_URL}/123.txt", Updater.currentChangelogUrl(123, "8.4.0-r32"))
        assertEquals("${UpdateEndpoints.CHANGELOGS_URL}/123.txt", Updater.currentChangelogUrl(123, "8.4.0-beta64"))
        assertEquals("${UpdateEndpoints.CHANGELOGS_URL}/123.txt", Updater.currentChangelogUrl(123, "8.4.0-m32"))
    }

    // endregion

    // region isVersionNewer

    @Test
    fun `isVersionNewer compares dev dates when the base version matches`() {
        assertTrue(Updater.isVersionNewer("v8.4.0-dev-20261013", "8.4.0-dev64-20261012"))
        assertFalse(Updater.isVersionNewer("v8.4.0-dev-20261012", "8.4.0-dev64-20261013"))
    }

    @Test
    fun `isVersionNewer prefers the higher base version`() {
        assertTrue(Updater.isVersionNewer("v8.4.0", "8.3.9-r64"))
        assertFalse(Updater.isVersionNewer("v8.3.9", "8.4.0-r64"))
    }

    @Test
    fun `isVersionNewer compares a dev release tag against a dev32 current version`() {
        // Shared dev releases: a dev32 user's current version is compared
        // against the dated dev release tag on its date
        assertTrue(Updater.isVersionNewer("v8.4.0-dev-20261013", "8.4.0-dev32-20261012"))
        assertFalse(Updater.isVersionNewer("v8.4.0-dev-20261012", "8.4.0-dev32-20261012"))
    }

    // endregion

    @Test
    fun `ranking compares mixed length numeric components without carrying or overflow`() {
        val asset = build("N-Zik-release64.apk")
        val versions = listOf(
            release("v8.4.0.0.0.0.0.0.0.1", asset),
            release("v8.4.0.0.0.0.0.0.0.0.99999999999999999999", asset),
            release("v8.4", asset),
            release("v7.999999999999999999999999.0", asset),
        )

        val best = Updater.findBestRelease(versions.reversed(), false, "8.3-r64")

        assertEquals(versions.first(), best)
        assertTrue(Updater.isVersionNewer(versions[0].tagName, versions[1].tagName))
        assertTrue(Updater.isVersionNewer("v8.2147483648", "v8.2147483647"))
    }

    @Test
    fun `ranking keeps feed order for numeric and dev date ties`() {
        val stable = release("v8.4", build("N-Zik-release32.apk"))
        val stableTie = stable.copy(tagName = "v8.04.0")
        assertEquals(stable, Updater.findBestRelease(listOf(stable, stableTie), false, "8.3-r32"))
        assertEquals(stableTie, Updater.findBestRelease(listOf(stableTie, stable), false, "8.3-r32"))

        val asset = build("N-Zik-dev32.apk")
        val older = release("v8.4-dev-20261205", asset)
        val newer = release("v8.4.0-dev-20261206", asset)
        val newerTie = newer.copy(tagName = "v8.04-dev-20261206")
        assertEquals(newer, Updater.findBestRelease(listOf(older, newer, newerTie), true, "8.3-dev32"))
        assertEquals(newerTie, Updater.findBestRelease(listOf(older, newerTie, newer), true, "8.3-dev32"))
    }

    @Test
    fun `same version stable release is available to beta opt outs with a matching ABI`() {
        val stable64 = release("v8.4.0", build("N-Zik-release64.apk"))
        val stable32 = release("v8.4.0", build("N-Zik-release32.apk"))
        val beta = release("v8.4.0-beta", build("N-Zik-beta32.apk"))
        val feed = listOf(beta, stable64, stable32)
        val current = "8.4-beta32"

        assertEquals(stable32, Updater.findBestRelease(feed, false, current))
        assertEquals(beta, Updater.findBestRelease(feed, true, current))
        assertTrue(isUpdaterReleaseAvailable(stable32, current, false, BuildConfig.APP_NAME))
        assertFalse(isUpdaterReleaseAvailable(stable64, current, false, BuildConfig.APP_NAME))
        assertFalse(isUpdaterReleaseAvailable(stable32, current, true, BuildConfig.APP_NAME))
        assertFalse(isUpdaterReleaseAvailable(beta, current, true, BuildConfig.APP_NAME))
        assertFalse(isUpdaterReleaseAvailable(stable32, "8.4.0-r32", false, BuildConfig.APP_NAME))
        assertFalse(isUpdaterReleaseAvailable(stable32, "8.5-beta32", false, BuildConfig.APP_NAME))
    }

}
