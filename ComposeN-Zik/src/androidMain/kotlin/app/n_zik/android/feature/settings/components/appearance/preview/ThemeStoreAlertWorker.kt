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
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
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

        if (!mayCheck(context, owner)) return@withLock Result.success()
        val preferences = profileDataPrefs(context, owner.id)
        val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()

        val id = if (notificationsEnabled && mayCheckCreator(context, owner)) GitHubAccount.userId(context) else null
        val library = ThemeStoreLibrary(preferences)
        val needsCatalog = library.needsCatalog(notificationsEnabled)
        val now = System.currentTimeMillis()
        val pending = id?.let { dueCreatorDecisions(context, it, now) }.orEmpty()
        val lastCheck = preferences.getLong(lastCheckKey, 0L)
        val catalogDue = needsCatalog && now - lastCheck !in 0 until minimumCheckSpacingMs
        if (!catalogDue && pending.isEmpty()) {
            return@withLock Result.success()
        }

        val success = checkDueAlerts(context, owner, id, pending, catalogDue, library, notificationsEnabled)
        if (!success) return@withLock Result.retry()
        if (catalogDue && mayCheck(context, owner)) preferences.edit { putLong(lastCheckKey, now) }
        Result.success()
    }

    private fun ThemeStoreLibrary.needsCatalog(notificationsEnabled: Boolean): Boolean =
        hasAutomaticDownloads() || hasRestoredStoreUpdates(notificationsEnabled) ||
            (notificationsEnabled && hasNotificationSubscriptions())

    private fun mayCheck(context: Context, owner: ProfileStorageIdentity): Boolean {
        return ProfileWorkOwner.isBound(context, owner) && !OfflineMode.enabled(context)
    }

    private fun mayCheckCreator(context: Context, owner: ProfileStorageIdentity): Boolean {
        return mayCheck(context, owner) && GitHubAccount.backgroundChecksEnabled(context)
    }

    private suspend fun checkCatalog(
        context: Context,
        owner: ProfileStorageIdentity,
        library: ThemeStoreLibrary,
        notificationsEnabled: Boolean,
    ): Boolean {
        expireThemeStoreIndex()
        val themes = catalog.refresh()
        if (!mayCheck(context, owner)) return true
        val allowed = { mayCheck(context, owner) }
        val restored = catalog.bindRestoredDownloads(library, themes, allowed)
        val updated = catalog.downloadAutomaticUpdates(context, library, themes, owner.id, allowed)
        if (notificationsEnabled && allowed()) notifyThemeStoreAlerts(context, library, themes, owner.id)
        return restored && updated
    }

    private suspend fun checkCreator(
        context: Context,
        owner: ProfileStorageIdentity,
        id: Long,
        pending: Set<Int>,
    ): Boolean {
        pendingCreatorSubmissions(
            id, pending, GitHubAccount.tokenFor(context, id),
            onChecked = { number, result ->
                if (result != null) notifyCreatorDecisions(context, id, listOf(result), owner.id)
                recordCreatorCheck(context, id, number, result, System.currentTimeMillis())
            },
            mayCheck = { mayCheckCreator(context, owner) && GitHubAccount.userId(context) == id },
        )
        return true
    }

    private suspend fun attempt(name: String, check: suspend () -> Boolean): Boolean {
        return try {
            check()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not check %s for notifications", name)
            false
        }
    }

    private suspend fun checkDueAlerts(
        context: Context,
        owner: ProfileStorageIdentity,
        id: Long?,
        pending: Set<Int>,
        catalogDue: Boolean,
        library: ThemeStoreLibrary,
        notificationsEnabled: Boolean,
    ): Boolean {
        val catalogOk = !catalogDue || attempt("catalog") {
            checkCatalog(context, owner, library, notificationsEnabled)
        }
        val creatorOk = if (id != null && pending.isNotEmpty() && mayCheckCreator(context, owner)) {
            attempt("creator submissions") { checkCreator(context, owner, id, pending) }
        } else true
        return catalogOk && creatorOk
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
