package app.n_zik.android.core.backup

import app.n_zik.android.core.backup.archive.SettingsPreferencesBridge
import app.n_zik.android.core.backup.automatic.exportSettings

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassContextArea
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassStore
import app.n_zik.android.components.glass.policy.contextMode
import app.n_zik.android.components.glass.policy.glassAmountKey
import app.n_zik.android.components.glass.policy.glassBlurKey
import app.n_zik.android.components.glass.policy.glassCustomColorKey
import app.n_zik.android.components.glass.policy.glassDepthEffectKey
import app.n_zik.android.components.glass.policy.glassDepthKey
import app.n_zik.android.components.glass.policy.glassDialogDimmingKey
import app.n_zik.android.components.glass.policy.glassDispersionKey
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.glass.policy.glassFilmKey
import app.n_zik.android.components.glass.policy.glassIndicatorOpacityKey
import app.n_zik.android.components.glass.policy.glassMenuDimmingKey
import app.n_zik.android.components.glass.policy.glassQualityKey
import app.n_zik.android.components.glass.policy.glassRimKey
import app.n_zik.android.components.glass.policy.glassRippleEnabledKey
import app.n_zik.android.components.glass.policy.glassTintSourceKey
import app.n_zik.android.components.glass.policy.glassTintStrengthKey
import app.n_zik.android.components.glass.policy.glassVibrancyKey
import app.n_zik.android.components.navigation.dock.DockToolbarPreferences
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.settings.ytCookieKey
import app.n_zik.android.enums.preferences.ExoPlayerCacheLocation
import app.n_zik.android.core.profiles.DEFAULT_PROFILE_ID
import app.n_zik.android.core.settings.exoPlayerCacheLocationKey
import app.n_zik.android.core.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.core.settings.proxyPasswordEncryptedKey
import app.n_zik.android.core.settings.proxyPasswordKey
import app.n_zik.android.core.profiles.writeProfileEntries
import app.n_zik.android.core.settings.showButtonPlayerDownloadKey
import app.n_zik.android.core.profiles.ProfileCacheLocationMigration
import app.n_zik.android.core.profiles.profileStorageIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import org.json.JSONArray

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class GlassSettingsBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val plain get() = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
    private val glass get() = context.getSharedPreferences(SettingsPreferencesBridge.GLASS_PREFERENCES, Context.MODE_PRIVATE)
    private val credentials get() = context.getSharedPreferences("backup_test_secure", Context.MODE_PRIVATE)
    private fun uri(name: String) = Uri.fromFile(File(context.cacheDir, name))

    @Before fun reset() {
        plain.edit().clear().commit()
        glass.edit().clear().commit()
        credentials.edit().clear().commit()
        RescueFiles.initialize(context)
        RescueFiles.setRescueProfile("default")
    }

    @Test fun `legacy theme download rows stay outside settings export and restore`() {
        val key = "themeStore.download.theme:1"
        val mode = "themeStore.updateMode.theme"
        plain.edit().putString(key, "local download").putString(mode, "Notify").commit()

        val exportedKeys = SettingsPreferencesBridge.export(context, plain).map { it.second }
        assertFalse(key in exportedKeys)
        assertTrue(mode in exportedKeys)

        val editor = plain.edit()
        RescueFiles.applySettingRows(
            listOf(Triple("String", key, "legacy download"), Triple("String", mode, "Off")),
            editor,
            encryptedEditor = null,
        )
        assertTrue(editor.commit())
        assertEquals("local download", plain.getString(key, null))
        assertEquals("Off", plain.getString(mode, null))
    }

    @Test fun `restoring an exported default clears tracked toolbar and Glass overrides`() {
        val orderKey = DockToolbarPreferences.orderKey
        val queue = ToolbarSurface.QUEUE
        val visibilityKey = queue.visibilityKey(queue.actions.first())
        val destination = uri("toolbar-defaults.csv")
        RescueFiles.exportSettings(context, destination).getOrThrow()
        plain.edit().putString(orderKey, "[\"library\"]").putBoolean(visibilityKey, false)
            .putBoolean(showButtonPlayerDownloadKey, false).putBoolean(glassEnabledKey, true)
            .putString("localOnly", "preserved").commit()
        credentials.edit().putString(ytCookieKey, "local cookie").commit()

        RescueFiles.importSettings(context, destination, Result.success(credentials)).getOrThrow()

        assertFalse(plain.contains(orderKey))
        assertFalse(plain.contains(visibilityKey))
        assertFalse(plain.contains(showButtonPlayerDownloadKey))
        assertFalse(plain.contains(glassEnabledKey))
        assertEquals("preserved", plain.getString("localOnly", null))
        assertEquals("local cookie", credentials.getString(ytCookieKey, null))
    }

    @Test fun `explicit toolbar choices round trip and legacy CSV only merges its own fields`() {
        val orderKey = DockToolbarPreferences.orderKey
        val order = DockToolbarPreferences.serializeOrder(listOf("library", "globe"))
        plain.edit().putString(orderKey, order).putBoolean(showButtonPlayerDownloadKey, false)
            .putBoolean(glassEnabledKey, true).commit()
        val current = uri("toolbar-custom.csv")
        RescueFiles.exportSettings(context, current).getOrThrow()
        plain.edit().remove(orderKey).remove(showButtonPlayerDownloadKey).remove(glassEnabledKey).commit()
        RescueFiles.importSettings(context, current).getOrThrow()
        assertEquals(order, plain.getString(orderKey, null))
        assertFalse(plain.getBoolean(showButtonPlayerDownloadKey, true))
        assertTrue(plain.getBoolean(glassEnabledKey, false))

        val legacy = File(context.cacheDir, "toolbar-legacy.csv")
        legacy.writeText("Type,Key,Value\nString,legacySetting,restored\n")
        RescueFiles.importSettings(context, Uri.fromFile(legacy)).getOrThrow()
        assertEquals(order, plain.getString(orderKey, null))
        assertFalse(plain.getBoolean(showButtonPlayerDownloadKey, true))
        assertTrue(plain.getBoolean(glassEnabledKey, false))
        assertEquals("restored", plain.getString("legacySetting", null))
    }

    @Test fun `master backup switch keeps legacy schedules and explicit pauses`() {
        assertFalse(BackupManager.isEnabled(plain))
        plain.edit().putInt(BackupManager.PREF_INTERVAL, BackupManager.INTERVAL_DAILY).commit()
        assertFalse(BackupManager.isEnabled(plain))

        plain.edit().putString(BackupManager.PREF_URI, "content://backups").commit()
        assertTrue(BackupManager.isEnabled(plain))
        plain.edit().putBoolean(BackupManager.PREF_ENABLED, false).commit()
        assertFalse(BackupManager.isEnabled(plain))
        plain.edit().remove(BackupManager.PREF_ENABLED)
            .putInt(BackupManager.PREF_INTERVAL, BackupManager.INTERVAL_NONE)
            .putBoolean(BackupManager.PREF_PRE_INSTALL, true)
            .commit()
        assertTrue(BackupManager.isEnabled(plain))
    }

    @Test fun `imported storage location is staged without switching the effective root`() {
        val file = File(context.cacheDir, "location.csv")
        file.writeText("Type,Key,Value\nString,$exoPlayerCacheLocationKey,Private\n")

        RescueFiles.importSettings(context, Uri.fromFile(file)).getOrThrow()

        val target = checkNotNull(profileStorageIdentity(context, DEFAULT_PROFILE_ID))
        assertEquals(ExoPlayerCacheLocation.Private, ProfileCacheLocationMigration.requested(context, target))
        assertFalse(plain.contains(exoPlayerCacheLocationKey))
    }

    @Test fun `settings-only reset and restore preserve the live storage location and quota`() {
        plain.edit().putString(exoPlayerCacheLocationKey, "Private")
            .putString(exoPlayerDiskDownloadCacheMaxSizeKey, "Unlimited")
            .putString("preferenceToRestore", "previous value").commit()

        RescueFiles.resetSettings(context).getOrThrow()
        assertEquals("Private", plain.getString(exoPlayerCacheLocationKey, null))
        assertEquals("Unlimited", plain.getString(exoPlayerDiskDownloadCacheMaxSizeKey, null))
        assertFalse(plain.contains("preferenceToRestore"))

        plain.edit().putString(exoPlayerCacheLocationKey, "System")
            .putString(exoPlayerDiskDownloadCacheMaxSizeKey, "2GB").commit()
        RescueFiles.restoreSettings(context).getOrThrow()

        // Rescue swaps the durable XML and then exits, so its old preferences instance remains stale.
        val restored = File(context.applicationInfo.dataDir, "shared_prefs/preferences.xml").readText()
        assertTrue(restored.contains("name=\"$exoPlayerCacheLocationKey\">System</string>"))
        assertTrue(restored.contains("name=\"$exoPlayerDiskDownloadCacheMaxSizeKey\">2GB</string>"))
        assertTrue(restored.contains("name=\"preferenceToRestore\">previous value</string>"))
    }

    @Test fun `mistyped known Glass records fail before replacing a readable store`() {
        val store = GlassStore(context)
        glass.edit().putFloat(glassBlurKey, 9f).commit()
        val original = glass.all.toMap()
        val recordType = SettingsPreferencesBridge.export(context, plain)
            .single { SettingsPreferencesBridge.isGlassRecord(it.first) }.first
        val malformed = listOf(
            Triple("String", glassBlurKey, "wrong"),
            Triple("Boolean", glassQualityKey, "true"),
            Triple("Float", glassCustomColorKey, "0.5"),
            Triple("Int", glassRippleEnabledKey, "1"),
            Triple("Boolean", GlassArea.Nav.preferenceKey, "true"),
            Triple("Int", GlassContextArea(GlassScope.Queue, GlassArea.Menus).preferenceKey, "1"),
        )
        malformed.forEach { (type, key, value) ->
            val snapshot = JSONArray().put(JSONArray().put(type).put(key).put(value)).toString()
            val result = runCatching {
                SettingsPreferencesBridge.stageGlass(context,
                    listOf(Triple(recordType, SettingsPreferencesBridge.GLASS_PREFERENCES, snapshot)))?.commit()
            }
            assertTrue("Mistyped $key must be rejected", result.isFailure)
            assertEquals(original, glass.all)
            assertEquals(9f, store.read().blur, 0f)
        }
    }

    @Test fun `real CSV export import restores complete independent Glass store without key collisions`() {
        plain.edit().putBoolean(glassEnabledKey, false).putString("profile", "plain profile")
            .putString(SettingsPreferencesBridge.GLASS_PREFERENCES, "ordinary setting").commit()
        glass.edit().putString(glassQualityKey, "Quality").putString(glassTintSourceKey, "Custom")
            .putInt(glassCustomColorKey, 0xffaabbcc.toInt()).putFloat(glassBlurKey, 13.25f)
            .putFloat(glassTintStrengthKey, .42f).putFloat(glassVibrancyKey, 1.7f)
            .putFloat(glassFilmKey, .71f).putFloat(glassIndicatorOpacityKey, .27f)
            .putFloat(glassRimKey, .82f).putFloat(glassDepthKey, .31f).putFloat(glassAmountKey, .61f)
            .putBoolean(glassDispersionKey, true).putFloat(glassDialogDimmingKey, .38f)
            .putFloat(glassMenuDimmingKey, .63f).putString(GlassArea.Menus.preferenceKey, "GlassOnly")
            .putString(GlassArea.Nav.preferenceKey, "ContourOnly").putBoolean(glassDepthEffectKey, true).commit()
        glass.edit().putString(GlassContextArea(GlassScope.PlayerFavorite, GlassArea.ActionButtons).preferenceKey, "ContourOnly").commit()
        val expected = glass.all.toMap()
        credentials.edit().putString(ytCookieKey, "secret value").commit()
        val destination = uri("roundtrip.csv")
        assertTrue(RescueFiles.exportSettings(context, destination, Result.success(credentials)).isSuccess)
        val csv = File(requireNotNull(destination.path)).readText()
        assertFalse(csv.contains("secret value"))
        plain.edit().clear().commit()
        glass.edit().clear().putString("stale", "override").commit()
        assertTrue(RescueFiles.importSettings(context, destination).isSuccess)
        assertEquals(expected, glass.all)
        assertEquals(GlassAreaMode.ContourOnly, GlassStore(context).read().contextMode(GlassScope.PlayerFavorite, GlassArea.ActionButtons))
        assertFalse(plain.getBoolean(glassEnabledKey, true))
        assertEquals("plain profile", plain.getString("profile", null))
        assertEquals("ordinary setting", plain.getString(SettingsPreferencesBridge.GLASS_PREFERENCES, null))
        assertFalse(plain.contains(glassBlurKey))
    }

    @Test fun `credential flags and encrypted routing remain independent from Glass snapshot`() {
        credentials.edit().putString(ytCookieKey, "selected credential").commit()
        glass.edit().putString("profile", "Quality").commit()
        val file = uri("selected-credential.csv")
        assertTrue(RescueFiles.exportSettings(context, file, Result.success(credentials), includeYtb = true).isSuccess)
        credentials.edit().clear().commit()
        assertTrue(RescueFiles.importSettings(context, file, Result.success(credentials)).isSuccess)
        assertEquals("selected credential", credentials.getString(ytCookieKey, null))
        assertFalse(plain.contains(ytCookieKey))
        assertEquals("Quality", glass.getString("profile", null))
    }

    @Test fun `older CSV preserves Glass overrides and empty snapshot restores defaults`() {
        glass.edit().putFloat(glassBlurKey, 9f).commit()
        val older = uri("older.csv")
        File(requireNotNull(older.path)).writeText("Type,Key,Value\nBoolean,liquidGlassEnabled,true\n")
        assertTrue(RescueFiles.importSettings(context, older).isSuccess)
        assertEquals(9f, glass.getFloat(glassBlurKey, 0f), 0f)
        glass.edit().clear().commit()
        val empty = uri("empty-glass.csv")
        assertTrue(RescueFiles.exportSettings(context, empty).isSuccess)
        glass.edit().putFloat(glassBlurKey, 21f).commit()
        assertTrue(RescueFiles.importSettings(context, empty).isSuccess)
        assertTrue(glass.all.isEmpty())
    }

    @Test fun `legacy proxy password is exported only when selected and restores to the encrypted store`() {
        plain.edit().putString(proxyPasswordKey, "legacy value").commit()
        val excluded = uri("excluded-proxy.csv")
        val included = uri("included-proxy.csv")

        assertTrue(RescueFiles.exportSettings(context, excluded, Result.success(credentials)).isSuccess)
        assertFalse(File(requireNotNull(excluded.path)).readText().contains("legacy value"))
        assertTrue(RescueFiles.exportSettings(context, included, Result.success(credentials), includeProxy = true).isSuccess)

        plain.edit().remove(proxyPasswordKey).commit()
        assertTrue(RescueFiles.importSettings(context, included, Result.success(credentials)).isSuccess)
        assertEquals("legacy value", credentials.getString(proxyPasswordEncryptedKey, null))
        assertFalse(plain.contains(proxyPasswordKey))
    }

    @Test fun `cleared encrypted proxy password takes precedence over a legacy value`() {
        plain.edit().putString(proxyPasswordKey, "legacy value").commit()
        credentials.edit().putString(proxyPasswordEncryptedKey, "").commit()
        val file = uri("cleared-proxy.csv")

        assertTrue(RescueFiles.exportSettings(context, file, Result.success(credentials), includeProxy = true).isSuccess)
        val csv = File(requireNotNull(file.path)).readText()
        assertFalse(csv.contains("legacy value"))
        assertTrue(csv.contains(proxyPasswordEncryptedKey))
    }

    @Test fun `malformed Glass snapshot never commits plain or Glass edits`() {
        plain.edit().putString("before", "kept").commit()
        glass.edit().putFloat(glassBlurKey, 9f).commit()
        val file = uri("invalid.csv")
        File(requireNotNull(file.path)).outputStream().use {
            RescueFiles.writeSettingsCsv(it, listOf(Triple("String", "before", "changed"),
                Triple("NzikGlassPreferencesV2", "nzik_square_glass_v2", "not JSON")))
        }
        assertTrue(RescueFiles.importSettings(context, file).isFailure)
        assertEquals("kept", plain.getString("before", null))
        assertEquals(9f, glass.getFloat(glassBlurKey, 0f), 0f)
    }

    @Test fun `shared export excludes retired selectors while preserving player and Glass choices`() {
        plain.edit().putString("UiType", "ViMusic").putString("messageType", "Essential")
            .putString("playerType", "Essential").putBoolean("showSearchTab", false).commit()
        glass.edit().putFloat(glassBlurKey, 12f).commit()

        val entries = SettingsPreferencesBridge.export(context, plain)

        assertFalse(entries.any { it.second == "UiType" || it.second == "messageType" })
        assertTrue(entries.contains(Triple("String", "playerType", "Essential")))
        assertTrue(entries.contains(Triple("Boolean", "showSearchTab", false)))
        assertTrue(entries.any { SettingsPreferencesBridge.isGlassRecord(it.first) })
        assertEquals(12f, glass.getFloat(glassBlurKey, 0f), 0f)
        // Export is a snapshot; cleaning the source store belongs to profile access/import.
        assertEquals("ViMusic", plain.getString("UiType", null))
    }

    @Test fun `old profile CSV cannot restore selectors and preserves unrelated values and credentials`() {
        check(context.writeProfileEntries(listOf("retired_profile" to "Retired")))
        RescueFiles.setRescueProfile("retired_profile")
        val profile = context.getSharedPreferences("preferences_retired_profile", Context.MODE_PRIVATE)
        profile.edit().clear().putString("UiType", "ViMusic").putString("messageType", "Essential")
            .putString("untouched", "kept").commit()
        glass.edit().putFloat(glassBlurKey, 12f).commit()
        val file = uri("retired-profile.csv")
        File(requireNotNull(file.path)).writeText(
            "Type,Key,Value\nString,UiType,ViMusic\nString,messageType,invalid\n" +
                "String,playerType,Essential\nBoolean,showSearchTab,false\nString,ytCookie,credential\n"
        )

        assertTrue(RescueFiles.importSettings(context, file, Result.success(credentials)).isSuccess)

        assertFalse(profile.contains("UiType"))
        assertFalse(profile.contains("messageType"))
        assertEquals("Essential", profile.getString("playerType", null))
        assertFalse(profile.getBoolean("showSearchTab", true))
        assertEquals("kept", profile.getString("untouched", null))
        assertEquals("credential", credentials.getString(ytCookieKey, null))
        assertFalse(profile.contains(ytCookieKey))
        assertEquals(12f, glass.getFloat(glassBlurKey, 0f), 0f)
        assertFalse(SettingsPreferencesBridge.export(context, profile).any {
            it.second == "UiType" || it.second == "messageType"
        })
    }

    @Test fun `CSV containing only retired selectors succeeds as cleanup without resetting settings`() {
        plain.edit().putString("UiType", "ViMusic").putString("messageType", "Modern")
            .putBoolean("persistentQueue", true).commit()
        val file = uri("retired-only.csv")
        File(requireNotNull(file.path)).writeText("Type,Key,Value\nString,UiType,invalid\nString,messageType,Essential\n")

        assertTrue(RescueFiles.importSettings(context, file).isSuccess)
        assertEquals(mapOf("persistentQueue" to true), plain.all)
    }

    @Test fun `retired selectors are cleaned when remaining credentials cannot be restored`() {
        plain.edit().putString("UiType", "ViMusic").putBoolean("persistentQueue", true).commit()
        val file = uri("retired-with-unavailable-credentials.csv")
        File(requireNotNull(file.path)).writeText("Type,Key,Value\nString,UiType,invalid\nString,ytCookie,credential\n")

        val outcome = RescueFiles.importSettings(context, file).getOrThrow()

        assertTrue(outcome.encryptedSkipped)
        assertEquals(mapOf("persistentQueue" to true), plain.all)
    }
}
