package app.n_zik.android.updater.services

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import app.n_zik.android.updater.services.UpdaterReleaseFixtures.build
import app.n_zik.android.updater.services.UpdaterReleaseFixtures.release

internal object UpdaterFlavorPresentationCases {
    fun `flavorLabel maps the 64-bit flavors to their labels without the 32 marker`() {
        val r64 = Updater.flavorLabel("8.4.0-r64")
        assertEquals(R.string.updates_build_release_label, r64?.resId)
        assertFalse(r64?.append32 == true)
        assertNull(r64?.literal)
        assertEquals(R.string.updates_build_minified_label, Updater.flavorLabel("8.4.0-m64")?.resId)
        assertEquals(R.string.updates_build_beta_label, Updater.flavorLabel("8.4.0-beta64")?.resId)
        assertEquals(R.string.updates_build_dev_label, Updater.flavorLabel("8.4.0-dev64-20261013")?.resId)
        assertEquals(R.string.updates_build_debug_label, Updater.flavorLabel("8.4.0-debug")?.resId)
    }

    fun `flavorLabel maps the 32-bit flavors to their label plus the 32 marker`() {
        val r32 = Updater.flavorLabel("8.4.0-r32")
        assertEquals(R.string.updates_build_release_label, r32?.resId)
        assertTrue(r32?.append32 == true)
        assertEquals(R.string.updates_build_minified_label, Updater.flavorLabel("8.4.0-m32")?.resId)
        assertTrue(Updater.flavorLabel("8.4.0-m32")?.append32 == true)
        assertEquals(R.string.updates_build_beta_label, Updater.flavorLabel("8.4.0-beta32")?.resId)
        assertTrue(Updater.flavorLabel("8.4.0-beta32")?.append32 == true)
        assertEquals(R.string.updates_build_dev_label, Updater.flavorLabel("8.4.0-dev32-20261013")?.resId)
        assertTrue(Updater.flavorLabel("8.4.0-dev32-20261013")?.append32 == true)
    }

    fun `flavorLabel works on the display versions used by the updater screen and popup`() {
        assertEquals(R.string.updates_build_release_label, Updater.flavorLabel("v8.5.0-r64")?.resId)
        assertTrue(Updater.flavorLabel("v8.5.0-r32")?.append32 == true)
        assertTrue(Updater.flavorLabel("v8.5.0-beta32")?.append32 == true)
        assertEquals(R.string.updates_build_dev_label, Updater.flavorLabel("v8.5.0-dev32-20261013")?.resId)
        assertEquals(R.string.updates_build_beta_label, Updater.flavorLabel("v8.5.0-beta64")?.resId)
    }

    fun `flavorLabel returns the FOSS literal for the foss build type regardless of the suffix`() {
        assertEquals("FOSS", Updater.flavorLabel("8.4.0-r64", isFoss = true)?.literal)
        assertEquals("FOSS", Updater.flavorLabel("8.4.0", isFoss = true)?.literal)
        assertNull(Updater.flavorLabel("8.4.0-r64")?.literal)
    }

    fun `flavorLabel returns null for a version without suffix so badges stay hidden`() {
        assertNull(Updater.flavorLabel("8.4.0"))
    }

    fun `flavorLabel uppercases an unknown suffix instead of falling back silently`() {
        assertEquals("GAMMA", Updater.flavorLabel("8.4.0-gamma")?.literal)
    }

    fun `isDevFamily detects only the dev flavors`() {
        assertTrue(Updater.isDevFamily("8.4.0-dev64-20261013"))
        assertTrue(Updater.isDevFamily("8.4.0-dev32-20261013"))
        assertFalse(Updater.isDevFamily("8.4.0-beta64"))
        assertFalse(Updater.isDevFamily("8.4.0-r64"))
        assertFalse(Updater.isDevFamily("8.4.0-m64"))
        assertFalse(Updater.isDevFamily("8.4.0"))
    }

    fun `isDevFamily recognizes the shared dated release tag form used for tag parsing`() {
        assertTrue(Updater.isDevFamily("v8.4.0-dev-20261013"))
        assertFalse(Updater.isDevFamily("v8.4.0-beta"))
        assertFalse(Updater.isDevFamily("v8.4.0"))
    }

    fun `family helpers detect each channel`() {
        assertTrue(Updater.isMinifiedFamily("8.4.0-m64"))
        assertTrue(Updater.isMinifiedFamily("8.4.0-m32"))
        assertFalse(Updater.isMinifiedFamily("8.4.0-r32"))

        assertTrue(Updater.isBetaFamily("8.4.0-beta64"))
        assertTrue(Updater.isBetaFamily("8.4.0-beta32"))
        assertFalse(Updater.isBetaFamily("8.4.0-dev64-20261013"))
        assertFalse(Updater.isBetaFamily("8.4.0-r64"))
    }

    fun `family helpers recognize the release tag forms used for tag parsing`() {
        assertTrue(Updater.isBetaFamily("v8.4.0-beta"))
        assertFalse(Updater.isBetaFamily("v8.4.0-dev-20261013"))
    }

    fun `getBuildSuffix returns the per-ABI version suffix for the post-rename assets`() {
        Updater.build = build("N-Zik-release64.apk")
        assertEquals("-r64", Updater.getBuildSuffix())

        Updater.build = build("N-Zik-release32.apk")
        assertEquals("-r32", Updater.getBuildSuffix())

        Updater.build = build("N-Zik-minified64.apk")
        assertEquals("-m64", Updater.getBuildSuffix())

        Updater.build = build("N-Zik-minified32.apk")
        assertEquals("-m32", Updater.getBuildSuffix())

        Updater.build = build("N-Zik-beta64.apk")
        assertEquals("-beta64", Updater.getBuildSuffix())

        Updater.build = build("N-Zik-beta32.apk")
        assertEquals("-beta32", Updater.getBuildSuffix())

        Updater.build = build("N-Zik-dev64.apk")
        assertEquals("-dev64", Updater.getBuildSuffix())

        Updater.build = build("N-Zik-dev32.apk")
        assertEquals("-dev32", Updater.getBuildSuffix())
    }

    fun `getDisplayVersion inserts the ABI marker into the shared dated dev tag`() {
        val build = build("N-Zik-dev64.apk")
        Updater.build = build
        Updater.githubRelease = release("v8.4.0-dev-20261013", build)

        assertEquals("v8.4.0-dev64-20261013", Updater.getDisplayVersion())
    }

    fun `getDisplayVersion inserts the 32-bit marker into the shared dated dev tag`() {
        val build = build("N-Zik-dev32.apk")
        Updater.build = build
        Updater.githubRelease = release("v8.4.0-dev-20261013", build)

        assertEquals("v8.4.0-dev32-20261013", Updater.getDisplayVersion())
    }

    fun `getDisplayVersion appends the ABI part to the shared beta tag`() {
        val build = build("N-Zik-beta64.apk")
        Updater.build = build
        Updater.githubRelease = release("v8.4.0-beta", build)

        assertEquals("v8.4.0-beta64", Updater.getDisplayVersion())

        val build32 = build("N-Zik-beta32.apk")
        Updater.build = build32
        assertEquals("v8.4.0-beta32", Updater.getDisplayVersion())
    }

    fun `getDisplayVersion appends the full suffix to the stable tag`() {
        val build = build("N-Zik-release64.apk")
        Updater.build = build
        Updater.githubRelease = release("v8.4.0", build)

        assertEquals("v8.4.0-r64", Updater.getDisplayVersion())

        val build32 = build("N-Zik-release32.apk")
        Updater.build = build32
        assertEquals("v8.4.0-r32", Updater.getDisplayVersion())

        val minified32 = build("N-Zik-minified32.apk")
        Updater.build = minified32
        assertEquals("v8.4.0-m32", Updater.getDisplayVersion())
    }

    fun `getDisplayVersion falls back to the current version without a release`() {
        assertNull(Updater.githubRelease)

        assertEquals(BuildConfig.VERSION_NAME, Updater.getDisplayVersion())
    }
}
