package app.n_zik.android.updater.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import java.nio.file.NoSuchFileException
import app.n_zik.android.updater.services.UpdaterReleaseFixtures.build
import app.n_zik.android.updater.services.UpdaterReleaseFixtures.release

internal object UpdaterAssetSelectionCases {
    fun `extractBuild gives the dev32 user the dev32 asset`() {
        val assets = listOf(build("N-Zik-dev64.apk"), build("N-Zik-dev32.apk"))

        val chosen = Updater.extractBuild(assets, currentVersion = "8.4.0-dev32-20261012")

        assertEquals("N-Zik-dev32.apk", chosen.name)
    }

    fun `extractBuild gives the dev64 user the dev64 asset`() {
        val assets = listOf(build("N-Zik-dev64.apk"), build("N-Zik-dev32.apk"))

        val chosen = Updater.extractBuild(assets, currentVersion = "8.4.0-dev64-20261012")

        assertEquals("N-Zik-dev64.apk", chosen.name)
    }

    fun `extractBuild keeps the stable flavor selection`() {
        val assets = listOf(build("N-Zik-beta64.apk"), build("N-Zik-release64.apk"), build("N-Zik-minified64.apk"))

        assertEquals("N-Zik-release64.apk", Updater.extractBuild(assets, currentVersion = "8.4.0-r64").name)
        // beta user with the beta channel enabled gets the beta asset; disabled they get release
        assertEquals("N-Zik-beta64.apk", Updater.extractBuild(assets, checkBetaUpdates = true, currentVersion = "8.4.0-beta64").name)
        assertEquals("N-Zik-release64.apk", Updater.extractBuild(assets, checkBetaUpdates = false, currentVersion = "8.4.0-beta64").name)
        assertEquals("N-Zik-minified64.apk", Updater.extractBuild(assets, currentVersion = "8.4.0-m64").name)
    }

    fun `extractBuild gives 32-bit users the 32-bit assets`() {
        val assets = listOf(
            build("N-Zik-release64.apk"), build("N-Zik-release32.apk"),
            build("N-Zik-minified64.apk"), build("N-Zik-minified32.apk"),
            build("N-Zik-beta64.apk"), build("N-Zik-beta32.apk")
        )

        assertEquals("N-Zik-release32.apk", Updater.extractBuild(assets, currentVersion = "8.4.0-r32").name)
        assertEquals("N-Zik-minified32.apk", Updater.extractBuild(assets, currentVersion = "8.4.0-m32").name)
        assertEquals("N-Zik-beta32.apk", Updater.extractBuild(assets, checkBetaUpdates = true, currentVersion = "8.4.0-beta32").name)
        // beta32 with beta disabled falls back to the 32-bit release asset
        assertEquals("N-Zik-release32.apk", Updater.extractBuild(assets, checkBetaUpdates = false, currentVersion = "8.4.0-beta32").name)
    }

    fun `extractBuild gives the release32 user the beta32 asset when beta is enabled`() {
        val assets = listOf(
            build("N-Zik-release64.apk"), build("N-Zik-release32.apk"),
            build("N-Zik-beta64.apk"), build("N-Zik-beta32.apk")
        )

        assertEquals("N-Zik-beta32.apk", Updater.extractBuild(assets, checkBetaUpdates = true, currentVersion = "8.4.0-r32").name)
        assertEquals("N-Zik-release32.apk", Updater.extractBuild(assets, checkBetaUpdates = false, currentVersion = "8.4.0-r32").name)
    }

    fun `extractBuild refuses a 64-bit fallback for 32-bit users`() {
        // A release without any 32-bit asset: a 64-bit APK must never be
        // offered to a 32-bit-only device - "no update" is the correct outcome
        val assets = listOf(build("N-Zik-release64.apk"), build("N-Zik-beta64.apk"))

        assertThrows(NoSuchFileException::class.java) {
            Updater.extractBuild(assets, currentVersion = "8.4.0-r32")
        }
        assertThrows(NoSuchFileException::class.java) {
            Updater.extractBuild(assets, checkBetaUpdates = true, currentVersion = "8.4.0-beta32")
        }
    }

    fun `extractBuild refuses a 64-bit fallback for dev32 and minified32 users`() {
        val devOnly64 = listOf(build("N-Zik-dev64.apk"))
        val minifiedOnly64 = listOf(build("N-Zik-minified64.apk"))

        assertThrows(NoSuchFileException::class.java) {
            Updater.extractBuild(devOnly64, currentVersion = "8.4.0-dev32-20261012")
        }
        assertThrows(NoSuchFileException::class.java) {
            Updater.extractBuild(minifiedOnly64, currentVersion = "8.4.0-m32")
        }
    }

    fun `extractBuild refuses any base-asset fallback for an unknown flavor`() {
        // Unknown flavors target the non-existent "-unknown" tag - even a
        // release carrying the base asset must not be offered to them
        val assets = listOf(build("N-Zik-release64.apk"), build("N-Zik-beta64.apk"))

        assertThrows(NoSuchFileException::class.java) {
            Updater.extractBuild(assets, currentVersion = "8.4.0-debug")
        }
    }

    fun `modern assets win over full and full32 assets in mixed releases for both ABIs`() {
        val mixed = release(
            "v8.5.0",
            build("N-Zik-full.apk"), build("N-Zik-full32.apk"),
            build("N-Zik-release64.apk"), build("N-Zik-release32.apk")
        )

        for (abi in listOf("64", "32")) {
            val version = "8.4.0-r$abi"
            assertEquals(mixed, Updater.findBestRelease(listOf(mixed), checkBetaUpdates = false, currentVersion = version))
            assertEquals("N-Zik-release$abi.apk", Updater.extractBuild(mixed.builds, currentVersion = version).name)
        }
    }

    fun `extractBuild rejects full and full32 assets for both release ABIs`() {
        val assets = listOf(build("N-Zik-full.apk"), build("N-Zik-full32.apk"))

        for (abi in listOf("64", "32")) {
            for (checkBeta in listOf(false, true)) {
                assertThrows(NoSuchFileException::class.java) {
                    Updater.extractBuild(assets, checkBetaUpdates = checkBeta, currentVersion = "8.4.0-r$abi")
                }
            }
        }
    }
}
