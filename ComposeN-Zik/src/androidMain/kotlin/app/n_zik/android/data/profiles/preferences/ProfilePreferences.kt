package app.n_zik.android.data.profiles.preferences

import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.system.Os
import androidx.core.content.edit
import timber.log.Timber

const val activeProfileKey = "activeProfile"

/** ID of the base profile: implicit, never listed in the names file. */
const val DEFAULT_PROFILE_ID = "default"

/** File holding one stable profile ID per line (the base profile is never listed). */
const val PROFILE_NAMES_FILE_NAME = "Profiles_names.txt"

val Context.profilePreferences: SharedPreferences
    get() = getSharedPreferences("profile_preferences", Context.MODE_PRIVATE)

fun getActiveProfile(context: Context): String {
    val prefs = context.profilePreferences
    return prefs.getString(activeProfileKey, DEFAULT_PROFILE_ID) ?: DEFAULT_PROFILE_ID
}

fun setActiveProfile(profileName: String, context: Context): Boolean {
    val prefs = context.profilePreferences
    val previous = prefs.getString(activeProfileKey, null)
    if (prefs.edit().putString(activeProfileKey, profileName).commit()) return true

    // SharedPreferences can publish the new value in memory before the disk write fails.
    val rollback = prefs.edit()
    if (previous == null) rollback.remove(activeProfileKey) else rollback.putString(activeProfileKey, previous)
    if (!rollback.commit()) {
        Timber.tag("ProfilePreferences").w("Could not persist the previous active profile after a failed switch")
    }
    return false
}

/** Key of the display name of [profileId] in `profile_preferences`. */
fun profileDisplayNameKey(profileId: String): String = "displayName_$profileId"

/** Key of the last use timestamp (epoch millis) of [profileId] in `profile_preferences`. */
fun profileLastUsedKey(profileId: String): String = "lastUsed_$profileId"

/** Reads legacy bare IDs and current `id<TAB>name` entries, keeping the first valid row per ID. */
fun parseProfileEntries(raw: String): List<Pair<String, String>> {
    val entries = mutableListOf<Pair<String, String>>()
    val seen = mutableSetOf<String>()
    for (line in raw.lineSequence()) {
        val parts = line.trim().split("\t", limit = 2)
        val id = parts.first().trim()
        val name = parts.getOrNull(1)?.trim().orEmpty()
        if (id.isEmpty() || id == DEFAULT_PROFILE_ID || id in seen) continue
        if (!isProfileIdSafe(id)) continue
        seen += id
        entries += id to name
    }
    return entries
}

/** Parses the profile IDs, excluding the implicit base profile. */
fun parseProfileIds(raw: String): List<String> = parseProfileEntries(raw).map { it.first }

/** Falls back to the localized base name or the stable ID for other profiles. */
fun resolveProfileDisplayName(id: String, storedName: String?, defaultName: String): String {
    val trimmed = storedName?.trim().orEmpty()
    return when {
        trimmed.isNotEmpty() -> trimmed
        id == DEFAULT_PROFILE_ID -> defaultName
        else -> id
    }
}

/** Protects profile paths from traversal and reserves the archive's `__` directive prefix. */
fun isProfileIdSafe(name: String): Boolean =
    name.none { it == '/' || it == '\\' || it == ':' } && name != ".." && name != "." &&
        !name.startsWith("__")

internal const val MAX_PROFILE_NAME_LENGTH = 1_024

/** Validates uniqueness case-insensitively and protects the registry's line-based format. */
fun isProfileNameValid(name: String, takenNames: Collection<String>): Boolean {
    val candidate = name.trim()
    return candidate.isNotBlank() && candidate.length <= MAX_PROFILE_NAME_LENGTH && isProfileIdSafe(candidate) &&
        candidate.none { it == '\n' || it == '\r' } &&
        takenNames.none { it.trim().equals(candidate, ignoreCase = true) }
}

/** Resolves taken names while keeping [DEFAULT_PROFILE_ID] reserved during renames. */
fun takenProfileNames(
    ids: Collection<String>,
    displayNameOf: (String) -> String?,
    defaultName: String,
    excludedId: String? = null,
): Set<String> =
    (listOf(DEFAULT_PROFILE_ID) + ids)
        .filterNot { it == excludedId }
        .mapTo(mutableSetOf(DEFAULT_PROFILE_ID)) { resolveProfileDisplayName(it, displayNameOf(it), defaultName) }

/** Display name stored for [profileId], null when the profile was never renamed. */
fun Context.profileDisplayName(profileId: String): String? =
    profilePreferences.getString(profileDisplayNameKey(profileId), null)?.trim()?.ifEmpty { null }

/** Stores a display name independently of the stable profile ID. */
fun Context.saveProfileDisplayName(profileId: String, name: String) {
    profileDisplayNameEdit(profileId, name).apply()
}

internal fun Context.commitProfileDisplayName(profileId: String, name: String?): Boolean =
    profileDisplayNameEdit(profileId, name).commit()

private fun Context.profileDisplayNameEdit(profileId: String, name: String?): SharedPreferences.Editor {
    val key = profileDisplayNameKey(profileId)
    return profilePreferences.edit().also { editor ->
        if (name.isNullOrBlank()) editor.remove(key) else editor.putString(key, name.trim())
    }
}

/** The display names already taken (for the create/rename validation). */
fun Context.takenProfileNames(ids: Collection<String>, defaultName: String): Set<String> =
    takenProfileNames(ids, { profileDisplayName(it) }, defaultName)

/** Last use of [profileId] in epoch millis; null when it was never recorded. */
fun Context.profileLastUsed(profileId: String): Long? =
    profilePreferences.getLong(profileLastUsedKey(profileId), 0L).takeIf { it > 0L }

/** Records the last use of [profileId] (epoch millis). */
fun Context.saveProfileLastUsed(profileId: String, millis: Long, commit: Boolean = false) {
    profilePreferences.edit(commit = commit) { putLong(profileLastUsedKey(profileId), millis) }
}

/** Forgets the per-profile face entries of [profileId] (profile deletion). */
fun Context.clearProfileFaceEntries(profileId: String) {
    profilePreferences.edit {
        remove(profileDisplayNameKey(profileId))
        remove(profileLastUsedKey(profileId))
    }
}

/** The profile entries (stable ID + stored display name) read from [PROFILE_NAMES_FILE_NAME] (empty when the file is missing or unreadable). */
fun Context.readProfileEntries(): List<Pair<String, String>> =
    runCatching { readProfileEntriesOrThrow() }.onFailure {
        Timber.tag("ProfilePreferences").w(it, "Could not read %s; falling back to no profiles", PROFILE_NAMES_FILE_NAME)
    }.getOrDefault(emptyList())

internal fun Context.readProfileEntriesOrThrow(): List<Pair<String, String>> {
    val file = filesDir.resolve(PROFILE_NAMES_FILE_NAME)
    val missing = if (Build.VERSION.SDK_INT == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    } else {
        !file.exists() && filesDir.list()?.contains(PROFILE_NAMES_FILE_NAME) == false
    }
    return if (missing) emptyList() else parseProfileEntries(file.readText())
}

/** Archive operations must distinguish a missing registry from an unreadable one. */
internal fun Context.archiveProfileEntries(): Map<String, String> =
    readProfileEntriesOrThrow().associate { (id, name) -> id to (profileDisplayName(id) ?: name) }

internal fun uniqueArchiveName(id: String, name: String, taken: MutableSet<String>): String {
    val display = name.ifBlank { id }
    if (taken.add(display)) return name
    var number = 2
    while (true) {
        val suffix = " (${number++})"
        val stem = display.take(MAX_PROFILE_NAME_LENGTH - suffix.length).trimEnd { it.isHighSurrogate() }
        val candidate = stem + suffix
        if (taken.add(candidate)) return candidate
    }
}

/** The user profile IDs read from [PROFILE_NAMES_FILE_NAME] (empty when the file is missing or unreadable). */
fun Context.readProfileIds(): List<String> = readProfileEntries().map { it.first }

/** Rebuilds backup entries with the current name from preferences for each registered ID. */
fun Context.currentProfileEntries(): List<Pair<String, String>> =
    readProfileEntries().map { (id, _) -> id to (profileDisplayName(id).orEmpty()) }

/** Replaces the registry without risking truncation of the existing file. */
fun Context.writeProfileEntries(entries: List<Pair<String, String>>): Boolean =
    runCatching { writeProfileEntriesOrThrow(entries) }.onFailure {
        Timber.tag("ProfilePreferences").e(it, "Could not write %s", PROFILE_NAMES_FILE_NAME)
    }.isSuccess

internal fun Context.writeProfileEntriesOrThrow(entries: List<Pair<String, String>>) {
    val file = filesDir.resolve(PROFILE_NAMES_FILE_NAME)
    val temp = file.resolveSibling(file.name + ".tmp")
    val contents = entries.joinToString("\n") { (id, name) -> if (name.isEmpty()) id else "$id\t$name" }
    try {
        FileOutputStream(temp).use { output ->
            output.write(contents.toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
        if (Build.VERSION.SDK_INT == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } else {
            Os.rename(temp.path, file.path)
        }
    } finally {
        if (temp.isFile) temp.delete()
    }
}
