package app.n_zik.android.data.backup.automatic

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.github.doyaaaaaken.kotlincsv.dsl.csvWriter
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.data.backup.AutoBackupKind
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.data.backup.archive.SettingsArchiveCredentials
import app.n_zik.android.data.backup.archive.SettingsPreferencesBridge
import app.n_zik.android.data.backup.autoBackupFileName
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.preferences.profileSecurePrefs
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.proxyPasswordKey

internal fun recordBackupOutputs(
    context: Context,
    owner: ProfileStorageIdentity,
    treeUri: Uri,
    outputs: List<OwnedAutoBackupRetention.Output>,
    maximum: Int,
) {
    runCatching { OwnedAutoBackupRetention.recordAndPrune(context, owner, treeUri, outputs, maximum) }
        .onFailure { Timber.tag("AutoBackup").w(it, "Verified backup retention could not finish") }
}

internal suspend fun writeBackupDocument(
    context: Context,
    tree: Uri,
    mimeType: String,
    name: String,
    write: suspend (Uri) -> Unit,
): Uri? {
    val resolver = context.contentResolver
    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val uri = DocumentsContract.createDocument(resolver, parent, mimeType, name) ?: return null
    var complete = false
    try {
        write(uri)
        complete = true
        return uri
    } finally {
        if (!complete) {
            runCatching { check(DocumentsContract.deleteDocument(resolver, uri)) }
                .onFailure { Timber.tag("AutoBackup").w(it, "Could not remove an incomplete backup document") }
        }
    }
}

internal suspend fun exportSettings(
    context: Context,
    uri: Uri,
    owner: ProfileStorageIdentity,
    includeYtb: Boolean,
    includeDiscord: Boolean,
    includeLastfm: Boolean,
    includeProxy: Boolean,
    includeGitHub: Boolean,
) {
    val (entries, credentials) = DatabaseRestoreJournal.withProfileStorageMutation(context) {
        check(ProfileWorkOwner.exists(context, owner))
        val preferences = profileDataPrefs(context, owner.id)
        val settings = SettingsPreferencesBridge.export(context, preferences, owner.id)
        val secrets = if (includeYtb || includeDiscord || includeLastfm || includeProxy || includeGitHub) {
            SettingsArchiveCredentials.buildCredentialExport(
                profileSecurePrefs(context, owner.id).all,
                includeYtb,
                includeDiscord,
                includeLastfm,
                includeProxy,
                includeGitHub,
                legacyProxyPassword = if (includeProxy) preferences.all[proxyPasswordKey] as? String else null,
            )
        } else emptyList()
        settings to secrets
    }

    Timber.tag("AutoBackup").d("exportSettings: Base settings count: ${entries.size}")

    entries.addAll(credentials)

    Timber.tag("AutoBackup").d("exportSettings: Final settings count to write: ${entries.size} (Include Ytb: $includeYtb, Include Discord: $includeDiscord, Include Lastfm: $includeLastfm, Include Proxy: $includeProxy)")

    checkNotNull(context.contentResolver.openOutputStream(uri)) { "Cannot open the settings backup destination" }.use { outStream ->
        csvWriter().open(outStream) {
            writeRow("Type", "Key", "Value")
            flush()
            entries.forEach { writeRow(it.first, it.second, it.third) }
            close()
        }
    }
}

/** Writes the installed profile registry and faces as a single document. */
internal suspend fun backupProfileState(context: Context, treeUri: Uri, profile: String, date: String): Uri? {
    val fileName = autoBackupFileName(BuildConfig.APP_NAME, profile, date, AutoBackupKind.PROFILE_STATE)
    return writeBackupDocument(context, treeUri, "text/plain", fileName) { uri ->
        checkNotNull(context.contentResolver.openOutputStream(uri)).use { ProfileStateArchive.writeArchive(context, it) }
    }
}
