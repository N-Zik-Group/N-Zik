package app.n_zik.android.data.backup.archive

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import java.util.UUID

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.notifications.ensureProfileChannels
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.profiles.preferences.archiveProfileEntries
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.isProfileIdSafe
import app.n_zik.android.data.profiles.preferences.notifyProfileFaceChanged
import app.n_zik.android.data.profiles.preferences.parseProfileEntries
import app.n_zik.android.data.profiles.preferences.profileAvatarFile
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.profileDisplayNameKey
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.profiles.preferences.profileShareKey
import app.n_zik.android.data.profiles.preferences.readProfileIds
import app.n_zik.android.data.profiles.preferences.uniqueArchiveName
import app.n_zik.android.data.profiles.storage.ProfileDataItem

/** Combined profile list, custom faces and optional base name. Legacy lists remain readable. */
object ProfileStateArchive {

    private const val TAG = "ProfileStateArchive"
    internal const val PENDING_NAMES_FILE = "profile-state-names.pending"
    private const val MAX_ARCHIVE_BYTES = 32 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
    private const val MAX_IMAGE_SIDE = 4096
    private const val MAX_ENTRIES = 256
    private const val MAX_FIELD_LENGTH = 1024

    /** Face line prefix: `__face__<id><TAB><base64 JPEG>`. */
    const val FACE_LINE_PREFIX = "__face__"

    /** Name line prefix: `__name__<id><TAB><display name>` (only the base is ever exported). */
    const val NAME_LINE_PREFIX = "__name__"

    /** Parsed profile state, including optional name overrides. */
    data class Archive(
        val entries: List<Pair<String, String>>,
        val faces: Map<String, ByteArray>,
        val names: Map<String, String> = emptyMap()
    )

    /** The outcome of [apply]: the restored list size, the faces written and the names restored. */
    data class ApplyResult(
        val profiles: Int,
        val faces: Int,
        val names: Int = 0
    )

    /** Checks whether a profile list, custom name or avatar exists. */
    fun hasState(context: Context): Boolean {
        if (File(context.filesDir, PROFILE_NAMES_FILE_NAME).length() > 0L) return true
        if (context.profileDisplayName(DEFAULT_PROFILE_ID)?.isNotBlank() == true) return true
        return faceCandidateIds(context).any { profileAvatarFile(context, it).exists() }
    }

    internal fun writeDocument(context: Context, uri: Uri) {
        val bytes = exportBytes(context)
        context.contentResolver.openOutputStream(uri)?.use { bytes.writeTo(it) }
            ?: error("Failed to open output stream for profile state export")
    }

    internal fun readDocument(context: Context, uri: Uri): Archive? =
        context.contentResolver.openInputStream(uri)?.use(::readArchive)

    internal fun readDocumentEntries(context: Context, uri: Uri): List<Pair<String, String>> =
        context.contentResolver.openInputStream(uri)?.use { inStream ->
            val archive = readArchive(inStream)
            archive.names[DEFAULT_PROFILE_ID]?.let { baseName ->
                archive.entries + (DEFAULT_PROFILE_ID to baseName)
            } ?: archive.entries
        } ?: emptyList()

    /** Writes a complete, validated archive. */
    fun writeArchive(context: Context, out: OutputStream) {
        exportBytes(context).writeTo(out)
    }

    private fun exportBytes(context: Context): ByteArrayOutputStream {
        val entries = context.archiveProfileEntries()
        val base = context.profileDisplayName(DEFAULT_PROFILE_ID)
        val output = ByteArrayOutputStream()
        checkExport(context, entries, base, emptyMap(), output)
        return output
    }

    // Use the same byte accounting before staging a merge and before publishing a backup.
    private fun checkExport(
        context: Context,
        entries: Map<String, String>,
        base: String?,
        replacements: Map<String, ByteArray>,
        output: OutputStream? = null,
    ) {
        require(entries.size <= MAX_ENTRIES)
        var remaining = MAX_ARCHIVE_BYTES
        fun emit(line: String) {
            val bytes = line.encodeToByteArray()
            require(bytes.size <= remaining) { "Profile state archive is too large" }
            remaining -= bytes.size
            output?.write(bytes)
        }
        entries.forEach { (id, name) ->
            require(validId(id) && id != DEFAULT_PROFILE_ID && validName(name))
            emit(if (name.isEmpty()) "$id\n" else "$id\t$name\n")
        }
        var count = 0
        for (id in entries.keys + DEFAULT_PROFILE_ID) {
            val replacement = replacements[id]
            val bytes = if (replacement != null) replacement else {
                val file = profileAvatarFile(context, id)
                if (!file.exists()) continue
                require(file.isFile && file.length() <= MAX_IMAGE_BYTES)
                file.readBytes().also { require(isValidAvatar(it)) }
            }
            count++
            require(count <= MAX_ENTRIES)
            val prefix = "$FACE_LINE_PREFIX$id\t"
            if (output == null) {
                remaining -= prefix.encodeToByteArray().size + (bytes.size + 2) / 3 * 4 + 1
                require(remaining >= 0) { "Profile state archive is too large" }
            } else {
                emit(prefix + Base64.getEncoder().encodeToString(bytes) + "\n")
            }
        }
        if (base != null) {
            require(validName(base))
            emit("$NAME_LINE_PREFIX$DEFAULT_PROFILE_ID\t$base\n")
        }
        require(remaining < MAX_ARCHIVE_BYTES) { "No profile state to export" }
    }

    private fun validName(name: String): Boolean =
        name.length <= MAX_FIELD_LENGTH && name.none { it == '\n' || it == '\r' }

    /** Reads bounded list-only and combined archives, ignoring malformed optional records. */
    fun readArchive(inStream: InputStream): Archive {
        val text = readBoundedText(inStream)
        val faces = LinkedHashMap<String, ByteArray>()
        val names = LinkedHashMap<String, String>()
        val listLines = mutableListOf<String>()
        text.lineSequence().forEachIndexed { index, line ->
            require(index < MAX_ENTRIES * 3) { "Too many entries in the profile state archive" }
            if (line.startsWith(NAME_LINE_PREFIX)) {
                val rest = line.removePrefix(NAME_LINE_PREFIX)
                val tab = rest.indexOf('\t')
                if (tab <= 0) {
                    Timber.tag(TAG).w("Dropping malformed profile name line")
                    return@forEachIndexed
                }
                val id = rest.substring(0, tab).trim()
                val name = rest.substring(tab + 1).trim()
                if (validId(id) && name.isNotEmpty() && name.length <= MAX_FIELD_LENGTH) {
                    names[id] = name
                } else {
                    Timber.tag(TAG).w("Dropping name line for %s (unsafe id or blank name)", id)
                }
            } else if (line.startsWith(FACE_LINE_PREFIX)) {
                val rest = line.removePrefix(FACE_LINE_PREFIX)
                val tab = rest.indexOf('\t')
                if (tab <= 0) {
                    Timber.tag(TAG).w("Dropping malformed profile face line")
                    return@forEachIndexed
                }
                val id = rest.substring(0, tab)
                val payload = rest.substring(tab + 1)
                require(payload.length <= (MAX_IMAGE_BYTES + 2) / 3 * 4) { "Profile avatar data is too large" }
                val bytes = try {
                    Base64.getDecoder().decode(payload)
                } catch (e: IllegalArgumentException) {
                    Timber.tag(TAG).w("Dropping face line for %s (payload is not base64)", id)
                    return@forEachIndexed
                }
                if (validId(id) && isValidAvatar(bytes)) {
                    faces[id] = bytes
                } else {
                    Timber.tag(TAG).w("Dropping face line for %s (unsafe id or not a recognized image)", id)
                }
            } else {
                require(line.length <= MAX_FIELD_LENGTH * 2 + 1) { "Profile state field is too long" }
                listLines.add(line)
            }
        }
        val entries = parseProfileEntries(listLines.joinToString("\n"))
        require(entries.size <= MAX_ENTRIES && faces.size <= MAX_ENTRIES && names.size <= MAX_ENTRIES)
        return Archive(entries, faces, names)
    }

    /** Checks the incoming state independently of the destination registry. */
    fun validate(archive: Archive) {
        val restorable = archive.entries.mapTo(mutableSetOf(DEFAULT_PROFILE_ID)) { it.first }
        require(archive.entries.isNotEmpty() || archive.faces.keys.any(restorable::contains) ||
            archive.names.keys.any(restorable::contains)) { "Profile state archive contains no valid profile" }
        require(archive.entries.size <= MAX_ENTRIES && archive.faces.size <= MAX_ENTRIES && archive.names.size <= MAX_ENTRIES)
        require(archive.entries.all { (id, name) ->
            validId(id) && id != DEFAULT_PROFILE_ID && validName(name)
        } && archive.entries.mapTo(mutableSetOf()) { it.first }.size == archive.entries.size)
        require(archive.names.filterKeys { it in restorable }.all { (id, name) -> validId(id) && validName(name) && name.isNotBlank() })
        require(archive.faces.filterKeys { it in restorable }.values.all(::isValidAvatar))
    }

    private data class Merge(
        val published: Map<String, String>,
        val names: Map<String, String>,
        val faces: Map<String, ByteArray>,
        val newIds: Set<String>,
        val resetActive: Boolean,
        val restoredNames: Int,
    )

    internal fun preflight(context: Context, archive: Archive?, newTarget: String?) {
        if (archive != null) {
            merge(context, archive, newTarget)
        } else {
            val target = requireNotNull(newTarget)
            val entries = context.archiveProfileEntries()
            check(target !in entries)
            val published = entries + (target to context.profileDisplayName(target).orEmpty())
            checkExport(context, published, context.profileDisplayName(DEFAULT_PROFILE_ID), emptyMap())
        }
    }

    private fun merge(context: Context, archive: Archive, newTarget: String? = null): Merge {
        validate(archive)
        val existing = context.archiveProfileEntries().toMutableMap()
        if (newTarget != null) {
            check(newTarget !in existing)
            RescueFiles.requireUnoccupiedProfileId(context, newTarget)
            existing[newTarget] = context.profileDisplayName(newTarget).orEmpty()
        }
        val active = getActiveProfile(context)
        val archiveIds = archive.entries.map { it.first }.toSet()
        val restorable = archiveIds + DEFAULT_PROFILE_ID
        val taken = sortedSetOf(String.CASE_INSENSITIVE_ORDER, DEFAULT_PROFILE_ID)
        existing.forEach { (id, name) ->
            if (id !in archiveIds) {
                taken.add(name.ifBlank { id })
                // Profile cards fall back to the ID even when a legacy registry name exists.
                if (context.profileDisplayName(id) == null) taken.add(id)
            }
        }
        val names = linkedMapOf<String, String>()
        val incomingBase = archive.names[DEFAULT_PROFILE_ID]
        val base = if (incomingBase == null) {
            context.profileDisplayName(DEFAULT_PROFILE_ID)
        } else {
            uniqueArchiveName(DEFAULT_PROFILE_ID, incomingBase.trim(), taken).also { names[DEFAULT_PROFILE_ID] = it }
        }
        taken.add(base ?: context.getString(R.string.profile_base_name))
        val published = existing.toMutableMap()
        archive.entries.forEach { (id, name) ->
            val resolved = uniqueArchiveName(id, (archive.names[id] ?: name).trim(), taken)
            published[id] = resolved
            names[id] = resolved
        }
        val faces = archive.faces.filterKeys { it in restorable }
        val newIds = archiveIds - existing.keys
        val updateCount = faces.size + newIds.size + 1 + (if (archiveIds.isEmpty()) 0 else 1)
        require(DatabaseRestoreJournal.isSupportedEntryCount(updateCount))
        checkExport(context, published, base, faces)
        newIds.forEach { RescueFiles.requireUnoccupiedProfileId(context, it) }
        val resetActive = active != DEFAULT_PROFILE_ID && active !in existing && active !in archiveIds
        return Merge(published, names, faces, newIds, resetActive, archive.names.keys.count { it in restorable })
    }

    /** Merges by stable ID and publishes files and preferences through the restore journal. */
    fun apply(context: Context, archive: Archive, onInstalled: () -> Unit = {}): ApplyResult =
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            val files = context.filesDir.canonicalFile
            preflight(context, archive, newTarget = null)
            recover(context)
            RescueFiles.resumeProfileDeletions(context)
            val (published, names, faces, newIds, resetActive, restoredNames) = merge(context, archive)
            val stage = files.resolve(".profile-state-prepare-${UUID.randomUUID()}")
            check(stage.mkdir())
            try {
                val updates = linkedMapOf<File, File?>()
                fun stageFile(target: File, write: (FileOutputStream) -> Unit) {
                    check(target == target.canonicalFile)
                    val staged = stage.resolve(updates.size.toString())
                    FileOutputStream(staged).use { stream ->
                        write(stream)
                        stream.fd.sync()
                    }
                    updates[target] = staged
                }
                for ((id, bytes) in faces) {
                    stageFile(files.resolve("profiles/$id/avatar.jpg")) { it.write(bytes) }
                }
                for (id in newIds) {
                    stageFile(files.resolve("profile-storage-generations/$id")) {
                        it.write(UUID.randomUUID().toString().encodeToByteArray())
                    }
                }
                stageFile(files.resolve(PENDING_NAMES_FILE)) { stream ->
                    val data = DataOutputStream(stream)
                    data.writeBoolean(resetActive)
                    data.writeInt(names.size)
                    names.forEach { (id, name) ->
                        data.writeUTF(id)
                        data.writeUTF(name)
                    }
                    data.writeInt(newIds.size)
                    newIds.forEach(data::writeUTF)
                    data.flush()
                }
                if (archive.entries.isNotEmpty()) {
                    stageFile(files.resolve(PROFILE_NAMES_FILE_NAME)) {
                        val text = published.entries.joinToString("\n") { (id, name) -> if (name.isEmpty()) id else "$id\t$name" }
                        it.write(text.encodeToByteArray())
                    }
                }
                DatabaseRestoreJournal.installProfileState(files, updates)
                onInstalled()
                resumePendingNames(context)
                newIds.forEach { ensureProfileChannels(context, it) }
                notifyProfileFaceChanged()
                ApplyResult(archive.entries.size, faces.size, restoredNames)
            } finally {
                ProfileResetSnapshot.deleteVerifiedTree(stage)
            }
        }

    /** Recovers the archive files and their preference updates under the profile storage lock. */
    internal fun recover(context: Context) {
        val files = context.filesDir.canonicalFile
        DatabaseRestoreJournal.Transaction(files, files, profileState = true).recover()
        resumePendingNames(context)
    }

    private fun resumePendingNames(context: Context) {
        val marker = context.filesDir.canonicalFile.resolve(PENDING_NAMES_FILE)
        if (ProfileResetSnapshot.fingerprint(marker) == "-") return
        check(marker.isFile && marker.length() <= MAX_ARCHIVE_BYTES)
        val editor = context.profilePreferences.edit()
        DataInputStream(marker.inputStream().buffered()).use { input ->
            if (input.readBoolean()) editor.putString(activeProfileKey, DEFAULT_PROFILE_ID)
            val names = input.readInt()
            check(names in 0..MAX_ENTRIES * 2)
            repeat(names) {
                val id = input.readUTF()
                val name = input.readUTF()
                check(validId(id) && name.length <= MAX_FIELD_LENGTH)
                if (name.isBlank()) editor.remove(profileDisplayNameKey(id))
                else editor.putString(profileDisplayNameKey(id), name)
            }
            val newIds = input.readInt()
            check(newIds in 0..MAX_ENTRIES)
            repeat(newIds) {
                val id = input.readUTF()
                check(validId(id))
                ProfileDataItem.ALL.forEach { editor.remove(profileShareKey(it, id)) }
            }
            check(input.read() == -1)
        }
        check(editor.commit()) { "Could not publish profile names" }
        check(marker.delete()) { "Could not complete profile state restoration" }
    }

    private fun readBoundedText(input: InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            require(read <= MAX_ARCHIVE_BYTES - output.size()) { "Profile state archive is too large" }
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private fun validId(id: String): Boolean =
        id.isNotBlank() && id == id.trim() && id.length <= MAX_FIELD_LENGTH && isProfileIdSafe(id) &&
            id.none { it == '\r' || it == '\n' || it == '\t' }

    internal fun isValidAvatar(bytes: ByteArray): Boolean {
        if (bytes.size > MAX_IMAGE_BYTES || !isValidImageHeader(bytes)) return false
        if (Build.VERSION.SDK_INT == 0) return true
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..MAX_IMAGE_SIDE || bounds.outHeight !in 1..MAX_IMAGE_SIDE) return false
        val sample = BitmapFactory.Options().apply { inSampleSize = 4 }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, sample) ?: return false
        decoded.recycle()
        return true
    }

    private fun faceCandidateIds(context: Context): List<String> =
        (listOf(DEFAULT_PROFILE_ID) + context.readProfileIds()).distinct()

    private fun isValidImageHeader(bytes: ByteArray): Boolean =
        isJpegHeader(bytes) || isPngHeader(bytes) || isWebPHeader(bytes) || isGifHeader(bytes)

    /** JPEG: SOI marker `FF D8 FF`. */
    private fun isJpegHeader(bytes: ByteArray): Boolean =
        bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()

    /** PNG: signature `89 50 4E 47`. */
    private fun isPngHeader(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()

    /** WebP: `RIFF....WEBP` (the `WEBP` payload tag at offset 8). */
    private fun isWebPHeader(bytes: ByteArray): Boolean =
        bytes.size >= 12 &&
            bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()

    /** GIF: `GIF`. */
    private fun isGifHeader(bytes: ByteArray): Boolean =
        bytes.size >= 3 && bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte()
}
