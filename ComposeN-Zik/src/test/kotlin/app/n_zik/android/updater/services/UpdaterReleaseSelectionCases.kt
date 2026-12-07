package app.n_zik.android.updater.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import java.nio.file.NoSuchFileException
import app.n_zik.android.updater.services.UpdaterReleaseFixtures.build
import app.n_zik.android.updater.services.UpdaterReleaseFixtures.release

internal object UpdaterReleaseSelectionCases {
    fun `findBestRelease picks the newest dev release for a dev64 user`() {
        // Dev releases ship both dev assets under the shared dated tag
        val older = release("v8.4.0-dev-20261012", build("N-Zik-dev64.apk"), build("N-Zik-dev32.apk"))
        val newest = release("v8.4.0-dev-20261013", build("N-Zik-dev64.apk"), build("N-Zik-dev32.apk"))
        val stable = release("v8.4.0", build("N-Zik-release64.apk"), build("N-Zik-release32.apk"))

        val best = Updater.findBestRelease(
            listOf(stable, newest, older),
            checkBetaUpdates = false,
            currentVersion = "8.4.0-dev64-20261012"
        )

        assertEquals("v8.4.0-dev-20261013", best?.tagName)
    }

    fun `findBestRelease picks the newest dev release for a dev32 user`() {
        val older = release("v8.4.0-dev-20261012", build("N-Zik-dev64.apk"), build("N-Zik-dev32.apk"))
        val newest = release("v8.4.0-dev-20261013", build("N-Zik-dev64.apk"), build("N-Zik-dev32.apk"))
        val stable = release("v8.4.0", build("N-Zik-release64.apk"), build("N-Zik-release32.apk"))

        val best = Updater.findBestRelease(
            listOf(stable, older, newest),
            checkBetaUpdates = false,
            currentVersion = "8.4.0-dev32-20261012"
        )

        assertEquals("v8.4.0-dev-20261013", best?.tagName)
    }

    fun `findBestRelease keeps the minified64 user on stable releases only`() {
        // Stable releases ship the minified64 asset
        val stable = release("v8.4.0", build("N-Zik-minified64.apk"))
        val beta = release("v8.4.0-beta", build("N-Zik-beta64.apk"), build("N-Zik-beta32.apk"))
        val olderStable = release("v8.3.5", build("N-Zik-minified64.apk"))

        val best = Updater.findBestRelease(
            listOf(beta, stable, olderStable),
            checkBetaUpdates = true,
            currentVersion = "8.4.0-m64"
        )

        assertEquals("v8.4.0", best?.tagName)
    }

    fun `findBestRelease gives a release32 user the beta release when beta is enabled`() {
        // Ground truth: the beta release ships the beta32 asset, the stable one the release32 asset
        val stable = release("v8.4.0", build("N-Zik-release32.apk"))
        val beta = release("v8.4.1-beta", build("N-Zik-beta32.apk"))

        assertEquals(
            "v8.4.1-beta",
            Updater.findBestRelease(listOf(stable, beta), checkBetaUpdates = true, currentVersion = "8.4.0-r32")?.tagName
        )
        assertEquals(
            "v8.4.0",
            Updater.findBestRelease(listOf(stable, beta), checkBetaUpdates = false, currentVersion = "8.4.0-r32")?.tagName
        )
    }

    fun `findBestRelease gives a beta32 user the beta release`() {
        val stable = release("v8.4.0", build("N-Zik-release32.apk"))
        val beta = release("v8.4.1-beta", build("N-Zik-beta32.apk"))

        val best = Updater.findBestRelease(
            listOf(stable, beta),
            checkBetaUpdates = true,
            currentVersion = "8.4.0-beta32"
        )

        assertEquals("v8.4.1-beta", best?.tagName)
    }

    fun `findBestRelease ignores the beta flag for dev family users`() {
        val beta = release("v8.5.0-beta", build("N-Zik-beta64.apk"))
        val dev = release("v8.5.0-dev-20261013", build("N-Zik-dev64.apk"), build("N-Zik-dev32.apk"))

        val best = Updater.findBestRelease(
            listOf(beta, dev),
            checkBetaUpdates = true,
            currentVersion = "8.4.0-dev64-20261012"
        )

        assertEquals("v8.5.0-dev-20261013", best?.tagName)
    }

    fun `findBestRelease skips a beta release that ships no 32-bit asset for a 32-bit user`() {
        // A beta release published without the 32-bit asset must be skipped -
        // the user falls back to the best stable release that ships release32
        val betaOnly64 = release("v8.5.0-beta", build("N-Zik-beta64.apk"))
        val stable = release("v8.5.0", build("N-Zik-release64.apk"), build("N-Zik-release32.apk"))

        val best = Updater.findBestRelease(
            listOf(betaOnly64, stable),
            checkBetaUpdates = true,
            currentVersion = "8.4.0-r32"
        )

        assertEquals("v8.5.0", best?.tagName)
    }

    fun `findBestRelease returns null when no release ships an installable asset for a 32-bit user`() {
        val only64 = release("v8.5.0", build("N-Zik-release64.apk"))

        val best = Updater.findBestRelease(
            listOf(only64),
            checkBetaUpdates = false,
            currentVersion = "8.4.0-r32"
        )

        assertNull(best)
    }

    fun `findBestRelease returns null when no dev release ships the dev32 asset`() {
        val devOnly64 = release("v8.5.0-dev-20261013", build("N-Zik-dev64.apk"))

        val best = Updater.findBestRelease(
            listOf(devOnly64),
            checkBetaUpdates = false,
            currentVersion = "8.4.0-dev32-20261012"
        )

        assertNull(best)
    }

    fun `findBestRelease ignores stable and beta releases for a dev user`() {
        val stable = release("v8.4.0", build("N-Zik-release64.apk"), build("N-Zik-release32.apk"))
        val beta = release("v8.4.0-beta", build("N-Zik-beta64.apk"), build("N-Zik-beta32.apk"))
        val dev = release("v8.3.9-dev-20260101", build("N-Zik-dev64.apk"), build("N-Zik-dev32.apk"))

        val best = Updater.findBestRelease(
            listOf(stable, beta, dev),
            checkBetaUpdates = false,
            currentVersion = "8.4.0-dev64-20260102"
        )

        assertEquals("v8.3.9-dev-20260101", best?.tagName)
    }

    fun `findBestRelease skips an asset-less release for a known flavor`() {
        // A docs-only (asset-less) release must not win for a user with a
        // known flavor - the best release that actually ships an installable
        // APK is selected instead
        val assetlessNewest = release("v8.5.0")
        val stable = release("v8.4.0", build("N-Zik-release64.apk"))

        val best = Updater.findBestRelease(
            listOf(assetlessNewest, stable),
            checkBetaUpdates = false,
            currentVersion = "8.4.0-r64"
        )

        assertEquals("v8.4.0", best?.tagName)
    }

    fun `findBestRelease offers no update to an unknown flavor user`() {
        // Unknown flavors target the non-existent "-unknown" tag, so no
        // release matches - a clean "no update" instead of a stable fallback
        val assetless = release("v8.5.0")
        val stable = release("v8.4.0", build("N-Zik-release64.apk"))

        assertNull(
            Updater.findBestRelease(
                listOf(assetless, stable),
                checkBetaUpdates = false,
                currentVersion = "8.4.0-debug"
            )
        )
    }

    fun `findBestRelease does not fall back to stable releases for an unknown flavor`() {
        val beta = release("v8.5.0-beta", build("N-Zik-beta64.apk"), build("N-Zik-beta32.apk"))
        val stable = release("v8.5.0", build("N-Zik-release64.apk"), build("N-Zik-release32.apk"))

        assertNull(
            Updater.findBestRelease(
                listOf(beta, stable),
                checkBetaUpdates = false,
                currentVersion = "8.4.0-gamma64"
            )
        )
    }

    fun `findBestRelease rejects releases shipping only full and full32 assets for both ABIs`() {
        val legacy = release("v8.5.0", build("N-Zik-full.apk"), build("N-Zik-full32.apk"))

        for (abi in listOf("64", "32")) {
            for (checkBeta in listOf(false, true)) {
                assertNull(Updater.findBestRelease(listOf(legacy), checkBetaUpdates = checkBeta, currentVersion = "8.4.0-r$abi"))
            }
        }
    }

    fun `findBestRelease skips newer legacy-only releases for older compatible modern releases`() {
        val legacy = release("v8.6.0", build("N-Zik-full.apk"), build("N-Zik-full32.apk"))
        val modern = release("v8.5.0", build("N-Zik-release64.apk"), build("N-Zik-release32.apk"))

        for (abi in listOf("64", "32")) {
            val best = Updater.findBestRelease(listOf(legacy, modern), checkBetaUpdates = false, currentVersion = "8.4.0-r$abi")
            assertEquals(modern, best)
            assertEquals("N-Zik-release$abi.apk", Updater.extractBuild(requireNotNull(best).builds, currentVersion = "8.4.0-r$abi").name)
        }
    }

    fun `beta-disabled release and beta users cannot select legacy-only stable assets`() {
        val legacy = release("v8.6.0", build("N-Zik-full.apk"), build("N-Zik-full32.apk"))
        val beta = release("v8.7.0-beta", build("N-Zik-beta64.apk"), build("N-Zik-beta32.apk"))
        val modern = release("v8.5.0", build("N-Zik-release64.apk"), build("N-Zik-release32.apk"))

        for (abi in listOf("64", "32")) {
            for (flavor in listOf("r$abi", "beta$abi")) {
                val version = "8.4.0-$flavor"
                assertNull(Updater.findBestRelease(listOf(legacy, beta), checkBetaUpdates = false, currentVersion = version))
                assertThrows(NoSuchFileException::class.java) {
                    Updater.extractBuild(legacy.builds, checkBetaUpdates = false, currentVersion = version)
                }
                val best = Updater.findBestRelease(listOf(legacy, beta, modern), checkBetaUpdates = false, currentVersion = version)
                assertEquals(modern, best)
                assertEquals("N-Zik-release$abi.apk", Updater.extractBuild(requireNotNull(best).builds, checkBetaUpdates = false, currentVersion = version).name)
            }
        }
    }

    fun `beta-enabled release and beta users select modern beta assets for their ABI`() {
        val legacy = release("v8.7.0", build("N-Zik-full.apk"), build("N-Zik-full32.apk"))
        val beta = release("v8.6.0-beta", build("N-Zik-beta64.apk"), build("N-Zik-beta32.apk"))
        val modern = release("v8.5.0", build("N-Zik-release64.apk"), build("N-Zik-release32.apk"))

        for (abi in listOf("64", "32")) {
            for (flavor in listOf("r$abi", "beta$abi")) {
                val version = "8.4.0-$flavor"
                val best = Updater.findBestRelease(listOf(legacy, modern, beta), checkBetaUpdates = true, currentVersion = version)
                assertEquals(beta, best)
                assertEquals("N-Zik-beta$abi.apk", Updater.extractBuild(requireNotNull(best).builds, checkBetaUpdates = true, currentVersion = version).name)
            }
        }
    }

    fun `minified users ignore releases that ship only legacy minified assets`() {
        val legacy = release("v8.5.0", build("N-Zik-minified.apk"))

        for (checkBeta in listOf(false, true)) {
            assertNull(Updater.findBestRelease(listOf(legacy), checkBetaUpdates = checkBeta, currentVersion = "8.4.0-m64"))
        }
        assertNull(Updater.findBestRelease(listOf(legacy), checkBetaUpdates = false, currentVersion = "8.4.0-m32"))
        assertThrows(NoSuchFileException::class.java) {
            Updater.extractBuild(legacy.builds, currentVersion = "8.4.0-m64")
        }
        assertThrows(NoSuchFileException::class.java) {
            Updater.extractBuild(legacy.builds, currentVersion = "8.4.0-m32")
        }
    }
}
