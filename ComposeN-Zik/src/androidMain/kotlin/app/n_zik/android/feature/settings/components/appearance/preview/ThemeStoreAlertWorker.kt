package app.n_zik.android.feature.settings.components.appearance.preview

import java.util.concurrent.TimeUnit

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.appearance.preview.catalog.expireThemeStoreIndex
import app.n_zik.android.feature.settings.components.appearance.preview.creators.dueCreatorDecisions
import app.n_zik.android.feature.settings.components.appearance.preview.creators.notifyCreatorDecisions
import app.n_zik.android.feature.settings.components.appearance.preview.creators.pendingCreatorSubmissions
import app.n_zik.android.feature.settings.components.appearance.preview.creators.recordCreatorCheck
import app.n_zik.android.feature.settings.components.appearance.preview.downloads.bindRestoredDownloads
import app.n_zik.android.feature.settings.components.appearance.preview.downloads.downloadAutomaticUpdates
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.notifyThemeStoreAlerts

internal class ThemeStoreAlertWorker internal constructor(
    context: Context,
    parameters: WorkerParameters,
    private val catalog: ThemeStoreCatalog,
) :
    CoroutineWorker(context, parameters) {

    constructor(context: Context, parameters: WorkerParameters) :
        this(context, parameters, themeStoreCatalog(context, false))

    override suspend fun doWork(): Result = checkLock.withLock {
        val context = applicationContext
        val owner = ProfileWorkOwner.capture(context) ?: return@withLock Result.success()
        fun mayCheck() = ProfileWorkOwner.isBound(context, owner) && !OfflineMode.enabled(context)
        if (!mayCheck()) return@withLock Result.success()
        val preferences = profileDataPrefs(context, owner.id)
        val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        fun mayCheckCreator() = mayCheck() && GitHubAccount.backgroundChecksEnabled(context)
        val id = if (notificationsEnabled && mayCheckCreator()) GitHubAccount.userId(context) else null
        val library = ThemeStoreLibrary(preferences)
        val needsCatalog = library.hasAutomaticDownloads() || library.hasRestoredStoreUpdates(notificationsEnabled) ||
            (notificationsEnabled && library.hasNotificationSubscriptions())
        val now = System.currentTimeMillis()
        val pending = id?.let { dueCreatorDecisions(context, it, now) }.orEmpty()
        val lastCheck = preferences.getLong(lastCheckKey, 0L)
        val catalogDue = needsCatalog && now - lastCheck !in 0 until minimumCheckSpacingMs
        if (!catalogDue && pending.isEmpty()) {
            return@withLock Result.success()
        }

        var failed = false
        suspend fun attempt(name: String, check: suspend () -> Unit) {
            try {
                check()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not check %s for notifications", name)
                failed = true
            }
        }
        if (catalogDue) attempt("catalog") {
            expireThemeStoreIndex()
            val themes = catalog.refresh()
            if (mayCheck()) {
                if (!catalog.bindRestoredDownloads(library, themes, ::mayCheck)) failed = true
                if (!catalog.downloadAutomaticUpdates(context, library, themes, owner.id, ::mayCheck)) failed = true
                if (notificationsEnabled && mayCheck()) notifyThemeStoreAlerts(context, library, themes, owner.id)
            }
        }
        if (id != null && pending.isNotEmpty() && mayCheckCreator()) attempt("creator submissions") {
            pendingCreatorSubmissions(
                id, pending, GitHubAccount.tokenFor(context, id),
                onChecked = { number, result ->
                    if (result != null) notifyCreatorDecisions(context, id, listOf(result), owner.id)
                    recordCreatorCheck(context, id, number, result, System.currentTimeMillis())
                },
                mayCheck = { mayCheckCreator() && GitHubAccount.userId(context) == id },
            )
        }
        if (failed) Result.retry() else {
            if (catalogDue && mayCheck()) preferences.edit { putLong(lastCheckKey, now) }
            Result.success()
        }
    }

    companion object {
        private const val lastCheckKey = "themeStore.alerts.lastCheck"
        private const val minimumCheckSpacingMs = 2 * 60 * 1000L
        private val checkLock = Mutex()
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val work = try {
                WorkManager.getInstance(context)
            } catch (error: IllegalStateException) {
                Timber.tag("ThemeStore").w(error, "Theme Store notification scheduler is unavailable")
                return
            }
            work.enqueueUniqueWork(
                "ThemeStoreAlertCheck",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ThemeStoreAlertWorker>().setConstraints(network).build(),
            )
            work.enqueueUniquePeriodicWork(
                "ThemeStoreAlertPeriodicCheck",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<ThemeStoreAlertWorker>(15, TimeUnit.MINUTES).setConstraints(network).build(),
            )
        }
    }
}
