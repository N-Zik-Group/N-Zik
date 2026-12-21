package app.n_zik.android.core.rescue.snapshot

import app.n_zik.android.data.profiles.preferences.isProfileIdSafe

internal fun parseBackupProfileTag(fileName: String, appName: String): String? {
    val match = BACKUP_TAG_SUFFIX.find(fileName) ?: return null
    val prefix = fileName.substring(0, match.range.first)
    val appPrefix = "${appName}_"
    if (!prefix.startsWith(appPrefix)) return null
    val tag = prefix.substring(appPrefix.length)
    return tag.takeIf { it.isNotEmpty() && isProfileIdSafe(it) }
}

private val BACKUP_TAG_SUFFIX = Regex(
    """_(\d{4}-\d{2}-\d{2}_\d{6})(?:_(?:Settings|Profiles|Face))?(?:_AutoBackup(?: \(\d+\))?\.(?i:sqlite|db|zip|csv|txt|jpg)|_(?:Profiles|Face)_Export\.(?:txt|jpg))$"""
)
