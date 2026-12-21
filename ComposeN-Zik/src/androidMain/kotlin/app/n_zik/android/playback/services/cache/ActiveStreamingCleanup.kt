package app.n_zik.android.playback.services.cache

import android.content.Context
import android.system.Os
import android.system.OsConstants
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.storage.mediaCacheDir
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes

/** Only a bound, private streaming cache can delete keys through its live Media3 index. */
@UnstableApi
internal object ActiveStreamingCleanup {
    data class BoundCache(
        val owner: ProfileStorageIdentity,
        val root: File,
        val cache: SimpleCache,
        val originOf: (CacheSpan) -> CacheSpan? = { it },
    )
    data class Span(val file: File, val identity: String, val origin: CacheSpan)
    data class Target(
        val bound: BoundCache,
        val rootIdentity: String,
        val spans: Map<String, List<Span>>,
    ) {
        val displayedFiles get() = spans.flatMap { (key, files) ->
            listOf(key) + files.map { it.file.relativeTo(bound.root).invariantSeparatorsPath }
        }
    }

    enum class Outcome { COMPLETED, BUSY, TARGET_CHANGED, FAILED }

    fun cacheRoot(configured: File): File? {
        val root = checkNotNull(configured.parentFile).canonicalFile.resolve(configured.name)
        return root.takeIf { it.canonicalFile == it && it.isDirectory }
    }

    fun hasData(context: Context, expected: ProfileStorageIdentity, bound: BoundCache?): Boolean =
        bound != null && valid(context, expected, bound) &&
            bound.cache.keys.any { bound.cache.getCachedSpans(it).isNotEmpty() }

    fun capture(
        context: Context,
        expected: ProfileStorageIdentity,
        bound: BoundCache?,
        playing: String?,
        includeReading: Boolean = false,
    ): Target? = DatabaseRestoreJournal.withProfileStorageMutation(context) {
        if (bound == null || !valid(context, expected, bound)) return@withProfileStorageMutation null
        val rootIdentity = physicalIdentity(bound.root, directory = true)
        val spans = if (includeReading) {
            synchronized(bound.cache) {
                bound.cache.keys.sorted().associateWith { snapshot(bound, it) }.filterValues { it.isNotEmpty() }
            }
        } else bound.cache.keys.sorted().mapNotNull { key ->
            if (key == playing) return@mapNotNull null
            StreamingCacheReaders.ifIdle(bound.cache, setOf(key)) {
                synchronized(bound.cache) { snapshot(bound, key) }
            }?.takeIf { it.isNotEmpty() }?.let { key to it }
        }.toMap()
        Target(bound, rootIdentity, spans)
    }

    fun execute(context: Context, confirmed: Target, bound: BoundCache?, playing: String?): Boolean =
        removeConfirmed(context, confirmed, bound, playing) == Outcome.COMPLETED

    fun removeConfirmed(context: Context, confirmed: Target, bound: BoundCache?, playing: String?): Outcome =
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            if (bound != confirmed.bound || !valid(context, confirmed.bound.owner, confirmed.bound) ||
                physicalIdentity(confirmed.bound.root, directory = true) != confirmed.rootIdentity
            ) return@withProfileStorageMutation Outcome.TARGET_CHANGED
            if (playing != null && playing in confirmed.spans) return@withProfileStorageMutation Outcome.BUSY
            val cache = confirmed.bound.cache
            StreamingCacheReaders.ifIdle(cache, confirmed.spans.keys) {
                synchronized(cache) {
                    val replacements = mutableSetOf<File>()
                    val targets = confirmed.spans.flatMap { (key, spans) ->
                        val confirmedFiles = spans.associateBy { it.file }
                        cache.getCachedSpans(key).mapNotNull { current ->
                            val file = normalizeSpanFile(confirmed.bound.root, checkNotNull(current.file))
                            val captured = confirmedFiles[file] ?: return@mapNotNull null
                            val origin = confirmed.bound.originOf(current)
                            if (origin != null && origin !== captured.origin) {
                                replacements.add(file)
                                return@mapNotNull null
                            }
                            check(origin === captured.origin && physicalIdentity(file, directory = false) == captured.identity)
                            current to file
                        }
                    }
                    targets.forEach { (span, _) -> cache.removeSpan(span) }
                    if (targets.none { (_, file) -> file.exists() } &&
                        confirmed.spans.values.flatten().none { span ->
                            span.file !in replacements && span.file.exists() &&
                                physicalIdentity(span.file, directory = false) == span.identity
                        }
                    ) Outcome.COMPLETED else Outcome.FAILED
                }
            } ?: Outcome.BUSY
        }

    private fun valid(context: Context, expected: ProfileStorageIdentity, bound: BoundCache): Boolean =
        expected == bound.owner && isCurrentProcessStorageProfile(context, expected) &&
            !LegacyMediaAccess.isProtected(context, expected.id, ProfileDataItem.MEDIA_CACHE) &&
            mediaCacheDir(context, expected.id)?.let(::cacheRoot) == bound.root

    private fun snapshot(bound: BoundCache, key: String): List<Span> = bound.cache.getCachedSpans(key).map { span ->
        val file = normalizeSpanFile(bound.root, checkNotNull(span.file))
        Span(file, physicalIdentity(file, directory = false), checkNotNull(bound.originOf(span)))
    }

    internal fun normalizeSpanFile(
        root: File,
        file: File,
        identityOf: (File, Boolean) -> String = ::physicalIdentity,
    ): File {
        check(root.canonicalFile == root.absoluteFile)
        check(file.toPath().normalize() == file.toPath())
        val parent = checkNotNull(file.parentFile)
        val rootIdentity = identityOf(root, true)
        val underRoot = parent == root || identityOf(parent, true) == rootIdentity
        val relative = if (underRoot) file.name else {
            val candidateRoot = checkNotNull(parent.parentFile)
            check(parent.name.toIntOrNull() != null && identityOf(candidateRoot, true) == rootIdentity)
            val expectedParent = root.resolve(parent.name)
            check(identityOf(parent, true) == identityOf(expectedParent, true))
            "${parent.name}/${file.name}"
        }
        val normalized = root.resolve(relative)
        check(identityOf(file, false) == identityOf(normalized, false))
        return normalized
    }

    private fun physicalIdentity(file: File, directory: Boolean): String {
        if (android.os.Build.VERSION.SDK_INT == 0 || File.separatorChar == '\\') {
            val attributes = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            check(if (directory) attributes.isDirectory else attributes.isRegularFile)
            val key = attributes.fileKey()?.toString() ?: file.canonicalPath
            return if (directory) key else "$key:${attributes.size()}:${attributes.lastModifiedTime()}"
        }
        val stat = Os.lstat(file.path)
        val parent = Os.lstat(checkNotNull(file.parentFile).path)
        check(stat.st_dev == parent.st_dev)
        check(if (directory) OsConstants.S_ISDIR(stat.st_mode) else OsConstants.S_ISREG(stat.st_mode) && stat.st_nlink == 1L)
        val key = "${stat.st_dev}:${stat.st_ino}"
        return if (directory) key else "$key:${stat.st_size}:${stat.st_mtime}"
    }
}
