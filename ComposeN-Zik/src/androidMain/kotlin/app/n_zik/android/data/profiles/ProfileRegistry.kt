package app.n_zik.android.data.profiles

import java.io.IOException
import java.util.UUID
import android.content.Context
import kotlinx.coroutines.withContext
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.commitProfileDisplayName
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.isProfileNameValid
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.readProfileEntriesOrThrow
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.data.profiles.preferences.takenProfileNames
import app.n_zik.android.data.profiles.preferences.writeProfileEntriesOrThrow
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageGeneration

internal sealed interface ProfileNameChange {
    data class Saved(val id: String) : ProfileNameChange
    data object InvalidName : ProfileNameChange
    data object Unchanged : ProfileNameChange
    data object MissingProfile : ProfileNameChange
}

/** Edits profile names and registration under the same lock as profile deletion. */
internal object ProfileRegistry {
    suspend fun add(context: Context, name: String, defaultName: String): ProfileNameChange =
        withContext(NzikDispatchers.DATA) {
            withRecoveredRegistry(context) {
                val entries = context.readCurrentEntries()
                val ids = entries.map { it.first }
                if (!isProfileNameValid(name, context.takenProfileNames(ids, defaultName))) {
                    return@withRecoveredRegistry ProfileNameChange.InvalidName
                }
                val id = generateSequence { "profile-${UUID.randomUUID()}" }.first { it !in ids }
                context.persistName(id, name.trim(), entries + (id to name.trim()))
                ProfileNameChange.Saved(id)
            }
        }

    suspend fun rename(
        context: Context,
        owner: ProfileStorageIdentity,
        name: String,
        defaultName: String,
        requireSelected: Boolean = false,
    ): ProfileNameChange = withContext(NzikDispatchers.DATA) {
        withRecoveredRegistry(context) {
            val entries = context.readCurrentEntries()
            val ids = entries.map { it.first }
            val id = owner.id
            if (!context.matchesOwner(owner, ids) || (requireSelected && getActiveProfile(context) != id)) {
                return@withRecoveredRegistry ProfileNameChange.MissingProfile
            }

            val candidate = name.trim()
            val storedName = context.profileDisplayName(id)
            if (candidate == resolveProfileDisplayName(id, storedName, defaultName)) {
                return@withRecoveredRegistry ProfileNameChange.Unchanged
            }
            val taken = takenProfileNames(ids, context::profileDisplayName, defaultName, excludedId = id)
            if (!isProfileNameValid(candidate, taken)) return@withRecoveredRegistry ProfileNameChange.InvalidName

            val updated = entries.map { (entryId, entryName) -> entryId to if (entryId == id) candidate else entryName }
            context.persistName(id, candidate, updated)
            ProfileNameChange.Saved(id)
        }
    }

    suspend fun delete(context: Context, owner: ProfileStorageIdentity): Boolean =
        withContext(NzikDispatchers.DATA) {
            withRecoveredRegistry(context) {
                val ids = context.readProfileEntriesOrThrow().map { it.first }
                context.matchesOwner(owner, ids) && RescueFiles.deleteRegisteredProfile(context, owner.id)
            }
        }

    private fun <T> withRecoveredRegistry(context: Context, action: () -> T): T =
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            ProfileStateArchive.recover(context)
            action()
        }

    private fun Context.readCurrentEntries(): List<Pair<String, String>> =
        readProfileEntriesOrThrow().map { (id, _) -> id to profileDisplayName(id).orEmpty() }

    private fun Context.matchesOwner(owner: ProfileStorageIdentity, ids: Collection<String>): Boolean =
        (owner.id == DEFAULT_PROFILE_ID || owner.id in ids) && profileStorageGeneration(this, owner.id) == owner.generation

    private fun Context.persistName(id: String, name: String, entries: List<Pair<String, String>>) {
        val previousName = profileDisplayName(id)
        try {
            if (!commitProfileDisplayName(id, name)) throw IOException("Could not persist the profile name")
            if (id != DEFAULT_PROFILE_ID) writeProfileEntriesOrThrow(entries)
        } catch (error: Exception) {
            val rollback = runCatching { check(commitProfileDisplayName(id, previousName)) }
            rollback.exceptionOrNull()?.let(error::addSuppressed)
            throw error
        }
    }
}
