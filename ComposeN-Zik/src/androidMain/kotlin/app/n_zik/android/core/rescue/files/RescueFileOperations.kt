@file:JvmName("RescueFilesKt")
@file:JvmMultifileClass

package app.n_zik.android.core.rescue.files

import java.io.File
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot

/**
 * Renames [source] to [target], replacing it. Falls back to copy + delete when the rename is
 * refused (existing target on some filesystems, or a different filesystem).
 */
internal fun moveRescueFileReplacing(source: File, target: File) {
    if (source.renameTo(target)) return
    if (target.exists()) check(target.delete()) { "Cannot replace ${target.name}" }
    if (source.renameTo(target)) return
    source.copyTo(target, overwrite = true)
    check(source.delete()) { "Cannot remove ${source.name} after copying it" }
}

internal fun deleteRescueDirectory(dir: File): Int {
    val parent = checkNotNull(dir.parentFile).canonicalFile
    return ProfileResetSnapshot.deleteVerifiedTree(parent.resolve(dir.name))
}
