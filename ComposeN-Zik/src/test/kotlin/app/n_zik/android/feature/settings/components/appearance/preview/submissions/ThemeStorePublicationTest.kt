package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorSubmission
import app.n_zik.android.feature.settings.components.appearance.preview.creators.dueCreatorDecisions
import app.n_zik.android.feature.settings.components.appearance.preview.creators.notifyCreatorDecisions
import app.n_zik.android.feature.settings.components.appearance.preview.creators.pendingCreatorDecisions
import app.n_zik.android.feature.settings.components.appearance.preview.creators.recordCreatorCheck
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeUpdateMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class ThemeStorePublicationTest {
    @Test
    fun `automatic polls back off independently up to one day and recover on reopening`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE)
        prefs.edit().putString("42:1", "closed").putString("42:2", "open")
            .putString("43:1", "open").apply()
        var now = 100L
        for (minutes in listOf(15, 30, 60, 120, 240, 480, 960, 1440, 1440)) {
            recordCreatorCheck(context, 42, 1, CreatorSubmission(1, "Late", "closed"), now)
            recordCreatorCheck(context, 42, 2, null, now)
            now += minutes * 60_000L
            assertEquals(emptySet<Int>(), dueCreatorDecisions(context, 42, now - 1))
            assertEquals(setOf(1), dueCreatorDecisions(context, 43, now - 1))
            assertEquals(setOf(1, 2), dueCreatorDecisions(context, 42, now))
        }
        recordCreatorCheck(context, 42, 1, null, now)
        recordCreatorCheck(context, 42, 2, CreatorSubmission(2, "Ready", "open"), now)
        assertEquals(setOf(2), dueCreatorDecisions(context, 42, now + 120_000L))
        assertEquals(setOf(1, 2), pendingCreatorDecisions(context, 42))
    }

    @Test
    fun alertsOnlyOnceForNewThemesFromSubscribedCreators() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val library = ThemeStoreLibrary(context.getSharedPreferences("publication-test", Context.MODE_PRIVATE))
        val existing = StoreTheme(
            schemaVersion = 1,
            themeId = "99edc843-6a9b-5753-8e76-cc11fe9b3295",
            revision = 1,
            title = "Existing",
            description = "Existing theme",
            author = StoreAuthor(1, "creator"),
            tags = emptyList(),
            compatibility = StoreCompatibility(null),
            appearance = StoreFile("appearance.json", "a".repeat(64)),
            previews = emptyList(),
        )
        val new = existing.copy(themeId = "8f13dfe9-5dc9-5dc3-b563-aa9f11cf67b7")
        val other = new.copy(themeId = "8d06299d-a4c1-5dc7-bf21-8694af77ae36", author = StoreAuthor(2, "other"))
        library.setPublicationsEnabled(1, true, listOf(existing))
        val catalog = listOf(existing.copy(revision = 2), new, other)
        assertEquals(listOf(new), library.newPublications(catalog))
        // A failed or blocked notification leaves the publication eligible for retry.
        assertEquals(listOf(new), library.newPublications(catalog))
        library.markPublicationNotified(new)
        assertEquals(emptyList<StoreTheme>(), library.newPublications(catalog))

        library.setPublicationsEnabled(1, false, catalog)
        assertEquals(emptyList<StoreTheme>(), library.newPublications(listOf(other.copy(author = existing.author))))
    }

    @Test
    fun `closed submissions remain pending until a late decision is posted once`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("github_account_profile_default", Context.MODE_PRIVATE).edit()
            .putString("identity", """{"id":42,"login":"creator"}""").apply()
        val preferences = context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE)
        preferences.edit().putString("42:1", "closed").putString("42:2", "open")
            .putString("42:3", "accepted").putString("43:4", "closed").apply()
        assertEquals(setOf(1, 2), pendingCreatorDecisions(context, 42))
        val notifications = checkNotNull(context.getSystemService(NotificationManager::class.java))
        val decision = CreatorSubmission(1, "Late label", "refused")
        notifyCreatorDecisions(context, 42, listOf(decision))
        assertEquals(1, notifications.activeNotifications.size)
        notifications.cancelAll()
        notifyCreatorDecisions(context, 42, listOf(decision.copy(state = "closed"), decision))
        assertEquals(0, notifications.activeNotifications.size)
        assertEquals(setOf(2), pendingCreatorDecisions(context, 42))
        assertEquals("refused", preferences.getString("42:1", null))
    }

    @Test
    fun staleOpenSnapshotCannotRearmAnAcceptedSubmission() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("github_account_profile_default", Context.MODE_PRIVATE).edit()
            .putString("identity", """{"id":42,"login":"creator"}""").apply()
        val preferences = context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE)
        preferences.edit().putString("42:123", "open").apply()
        val accepted = CreatorSubmission(123, "A theme", "accepted", stateDate = "2026-11-15T15:20:00Z")
        val staleOpen = accepted.copy(state = "open", stateDate = "2026-11-15T15:10:00Z")
        val notifications = checkNotNull(context.getSystemService(NotificationManager::class.java))

        notifyCreatorDecisions(context, 42, listOf(accepted))
        assertEquals("accepted", preferences.getString("42:123", null))
        assertEquals(1, notifications.activeNotifications.size)
        notifications.cancelAll()
        notifyCreatorDecisions(context, 42, listOf(staleOpen))
        notifyCreatorDecisions(context, 42, listOf(accepted))

        assertEquals("accepted", preferences.getString("42:123", null))
        assertEquals(0, notifications.activeNotifications.size)
    }

    @Test
    fun downloadedRevisionsRespectUpdateModeAndNotificationHistory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("theme-update-test", Context.MODE_PRIVATE)
        val library = ThemeStoreLibrary(prefs)
        val original = StoreTheme(
            schemaVersion = 1,
            themeId = "99edc843-6a9b-5753-8e76-cc11fe9b3295",
            revision = 1,
            title = "Downloaded theme",
            description = "",
            publishedOn = "2026-11-15",
            author = StoreAuthor(1, "creator"),
            tags = emptyList(),
            compatibility = StoreCompatibility(null),
            appearance = StoreFile("appearance.json", "a".repeat(64)),
            previews = emptyList(),
        )
        val update = original.copy(revision = 2, compatibility = StoreCompatibility(99))
        val catalog = listOf(update)
        library.save(SavedTheme(original.title, "{}", original, imported = true))
        assertEquals(emptyList<StoreTheme>(), library.downloadedThemeUpdates(catalog, ThemeUpdateMode.Notify))

        library.save(SavedTheme(original.title, "{}", original))
        assertEquals(emptyList<StoreTheme>(), library.downloadedThemeUpdates(catalog, ThemeUpdateMode.Notify, 98))
        assertEquals(emptyList<StoreTheme>(), library.downloadedThemeUpdates(
            listOf(update.copy(compatibility = StoreCompatibility(null))), ThemeUpdateMode.Notify, 99,
        ))
        assertEquals(catalog, library.downloadedThemeUpdates(catalog, ThemeUpdateMode.Notify, 99))
        library.markThemeUpdateNotified(update)
        assertEquals(emptyList<StoreTheme>(), library.downloadedThemeUpdates(catalog, ThemeUpdateMode.Notify))

        library.setUpdateMode(original.themeId, ThemeUpdateMode.Off)
        assertEquals(ThemeUpdateMode.Off, ThemeStoreLibrary(prefs).updateMode(original.themeId))
        assertEquals(emptyList<StoreTheme>(), library.downloadedThemeUpdates(catalog, ThemeUpdateMode.AutoDownload))
        assertEquals(emptyList<StoreTheme>(), library.downloadedThemeUpdates(catalog, ThemeUpdateMode.Notify))

        library.setUpdateMode(original.themeId, ThemeUpdateMode.AutoDownload)
        assertEquals(emptyList<StoreTheme>(), library.downloadedThemeUpdates(catalog, ThemeUpdateMode.AutoDownload, 98))
        assertEquals(catalog, library.downloadedThemeUpdates(catalog, ThemeUpdateMode.AutoDownload, 99))
        library.save(SavedTheme(update.title, "{}", update))
        assertEquals(emptyList<StoreTheme>(), library.downloadedThemeUpdates(catalog, ThemeUpdateMode.AutoDownload))
        val downloaded = library.downloads().filterNot(SavedTheme::imported)
        assertEquals(listOf(2, 1), library.recentlySavedFirst(downloaded, catalog).map { it.theme?.revision })
    }
}
