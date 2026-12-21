package app.n_zik.android.data.downloads.services

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.profiles.storage.settingsProfileFor
import app.n_zik.android.core.media.options.DownloadQualityFormat

internal const val DOWNLOAD_REMOVE_TOKEN_EXTRA = "app.n_zik.android.download.REMOVE_TOKEN"
internal const val DOWNLOAD_REPLACEMENT_QUALITY_EXTRA = "app.n_zik.android.download.REPLACEMENT_QUALITY"

@UnstableApi
internal data class ProfileDownloadCommands(
    val consumer: ProfileStorageIdentity,
    val owner: ProfileStorageIdentity,
) {
    private val pauseKey get() = "downloads_paused_${owner.generation}"

    fun isPaused(context: Context): Boolean =
        profileDataPrefs(context, owner.id).getBoolean(pauseKey, false)

    fun setPaused(context: Context, paused: Boolean) {
        profileDataPrefs(context, owner.id).edit { putBoolean(pauseKey, paused) }
    }

    fun intent(context: Context, action: String): Intent =
        Intent(context, MyDownloadService::class.java).setAction(action).setData(identityUri())

    fun matches(intent: Intent): Boolean = intent.data == identityUri()

    fun stamp(intent: Intent): Intent = Intent(intent).setData(identityUri())

    fun sendAdd(context: Context, request: DownloadRequest): Result<Unit> =
        sendAdd(context, request, replacementQuality = null)

    fun sendReplacement(
        context: Context,
        request: DownloadRequest,
        quality: DownloadQualityFormat,
    ): Result<Unit> = sendAdd(context, request, replacementQuality = quality.name)

    private fun sendAdd(context: Context, request: DownloadRequest, replacementQuality: String?): Result<Unit> = runCatching {
        check(this == capture(context)) { "The download profile changed" }
        val intent = DownloadService.buildAddDownloadIntent(context, MyDownloadService::class.java, request, true)
            .setData(identityUri())
        if (replacementQuality != null) intent.putExtra(DOWNLOAD_REPLACEMENT_QUALITY_EXTRA, replacementQuality)
        val service = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        } catch (_: IllegalStateException) {
            context.startService(intent.putExtra(DownloadService.KEY_FOREGROUND, false))
        }
        checkNotNull(service) { "The download service could not be started" }
        Unit
    }

    fun sendRestore(context: Context): Result<Unit> = runCatching {
        check(this == capture(context) && !isPaused(context)) { "The download queue cannot start" }
        val intent = intent(context, MyDownloadService.ACTION_RESTORE_QUEUE)
            .putExtra(DownloadService.KEY_FOREGROUND, true)
        val service = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
        else context.startService(intent)
        checkNotNull(service) { "The download service could not be started" }
        Unit
    }

    fun sendRemove(context: Context, mediaId: String, commandToken: String? = null): Result<Unit> = runCatching {
        check(this == capture(context)) { "The download profile changed" }
        val intent = DownloadService.buildRemoveDownloadIntent(context, MyDownloadService::class.java, mediaId, false)
            .setData(identityUri())
        if (commandToken != null) intent.putExtra(DOWNLOAD_REMOVE_TOKEN_EXTRA, commandToken)
        checkNotNull(context.startService(intent)) { "The download service could not be started" }
        Unit
    }

    private fun identityUri(): Uri = Uri.Builder().scheme("nzik-download")
        .authority("profile")
        .appendPath(consumer.id)
        .appendPath(consumer.generation)
        .appendPath(owner.id)
        .appendPath(owner.generation)
        .build()

    companion object {
        fun capture(context: Context): ProfileDownloadCommands? {
            val active = getActiveProfile(context)
            val consumer = profileStorageIdentity(context, active) ?: return null
            if (!isCurrentProcessStorageProfile(context, consumer)) return null
            val ownerId = settingsProfileFor(context, active, ProfileDataItem.DOWNLOADS)
            val owner = profileStorageIdentity(context, ownerId) ?: return null
            return ProfileDownloadCommands(consumer, owner)
        }
    }
}

/** Tags Media3 item commands from old UI callers before Android can queue them across profiles. */
@UnstableApi
internal fun Context.withProfileDownloadCommandOwner(intent: Intent): Intent {
    val component = intent.component ?: return intent
    if (component.packageName != packageName || component.className != MyDownloadService::class.java.name ||
        intent.data != null ||
        (intent.action != DownloadService.ACTION_ADD_DOWNLOAD && intent.action != DownloadService.ACTION_REMOVE_DOWNLOAD)
    ) return intent
    return ProfileDownloadCommands.capture(this)?.stamp(intent) ?: intent
}
