package app.n_zik.android.core.rescue.snapshot

import app.n_zik.android.core.rescue.files.RescueFiles

import android.content.Context
import android.net.Uri
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.data.backup.archive.ProfileStateArchive

internal object RescueProfileStateDocuments {
    private const val TAG = "RescueFiles"

    fun export(context: Context, uri: Uri): Result<Unit> = runCatching {
        if (!ProfileStateArchive.hasState(context)) {
            throw RescueFiles.ActionUnavailableException(R.string.recovery_no_profile_state)
        }
        ProfileStateArchive.writeDocument(context, uri)
        Timber.tag(TAG).i("Profile state exported")
    }

    /**
     * Imports the combined profile state archive from the document at [uri]: the list is
     * validated and written atomically, the display names are restored and every face is
     * materialized after a JPEG check. A legacy list-only .txt (no face lines) is still
     * accepted - the faces are then simply absent. Returns the restored list size plus the
     * number of faces and names actually written (a base-only archive restores 0 profiles,
     * its face and/or name); errors when the file carries no valid profile at all.
     */
    fun importArchive(
        context: Context,
        uri: Uri,
        applyWithLock: (() -> ProfileStateArchive.ApplyResult) -> Result<ProfileStateArchive.ApplyResult>,
    ): Result<ProfileStateArchive.ApplyResult> = runCatching {
        val archive = readProfileState(context, uri)
        val applied = applyWithLock { ProfileStateArchive.apply(context, archive) }.getOrThrow()
        Timber.tag(TAG).i(
            "Profile state imported: %d profiles, %d faces, %d names",
            applied.profiles, applied.faces, applied.names
        )
        applied
    }

    internal fun readProfileState(context: Context, uri: Uri): ProfileStateArchive.Archive =
        ProfileStateArchive.readDocument(context, uri)
            ?: error("Failed to open input stream for profile state import")

    /** Previews the archive's import targets, including the base profile only if it was renamed. */
    internal fun readProfileStateEntries(context: Context, uri: Uri): List<Pair<String, String>> =
        runCatching { ProfileStateArchive.readDocumentEntries(context, uri) }.getOrDefault(emptyList())
}
