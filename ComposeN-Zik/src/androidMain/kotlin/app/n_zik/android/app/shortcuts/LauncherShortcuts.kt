package app.n_zik.android.app.shortcuts

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import timber.log.Timber

import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.currentProfileEntries
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.readProfileEntriesOrThrow
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.feature.rescue.screen.RescueActivity

/** Retry a refused update on the next foreground refresh, even if the locale is unchanged. */
@Volatile
internal var launcherShortcutsNeedRetry = false
    private set

internal const val GOOGLE_LAUNCHER_PACKAGE = "com.google.android.apps.nexuslauncher"

/** Longer labels fail registration. This SDK does not expose the framework limit. */
internal const val MAX_SHORTCUT_SHORT_LABEL_LENGTH = 25

internal const val SHORTCUT_SEARCH_ID = "search"
internal const val SHORTCUT_ALBUMS_ID = "albums"
internal const val SHORTCUT_ARTISTS_ID = "artists"
internal const val SHORTCUT_LIBRARY_ID = "library"
internal const val SHORTCUT_RESCUE_ID = "rescue"
internal const val SHORTCUT_PROFILES_ID = "profiles"

/** Profile renames change only the label, keeping the shortcut ID stable. */
internal const val PROFILE_SHORTCUT_PREFIX = "profile_"

/** All fixed (non-profile) shortcut IDs. */
internal val ALL_SHORTCUT_IDS =
    listOf(SHORTCUT_SEARCH_ID, SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_LIBRARY_ID, SHORTCUT_PROFILES_ID, SHORTCUT_RESCUE_ID)

/** Returns the stable shortcut ID for [profileId]. */
internal fun profileShortcutId(profileId: String): String = PROFILE_SHORTCUT_PREFIX + profileId

/** True when [shortcutId] is a per-profile shortcut ID (and not a fixed shortcut). */
internal fun isProfileShortcut(shortcutId: String): Boolean = shortcutId.startsWith(PROFILE_SHORTCUT_PREFIX)

/** The stable profile ID carried by a per-profile shortcut ID, or null when it is not one. */
internal fun profileIdOfShortcut(shortcutId: String): String? =
    if (isProfileShortcut(shortcutId)) {
        shortcutId.removePrefix(PROFILE_SHORTCUT_PREFIX).takeIf { it.isNotEmpty() }
    } else {
        null
    }

/** Lists fixed IDs, then user profiles in registry order and the base only alongside user profiles. */
internal fun dynamicShortcutIds(profileEntries: List<Pair<String, String>>): Set<String> {
    val userProfiles = profileEntries.filter { (id, _) -> id != DEFAULT_PROFILE_ID }
    val userShortcuts = userProfiles.map { (id, _) -> profileShortcutId(id) }.toSet()
    val baseShortcut = if (userProfiles.isEmpty()) emptySet() else setOf(profileShortcutId(DEFAULT_PROFILE_ID))
    return ALL_SHORTCUT_IDS.toSet() + userShortcuts + baseShortcut
}

/** Reads the current valid IDs to filter stale profile shortcuts from preferences. */
internal fun dynamicShortcutIds(context: Context): Set<String> =
    dynamicShortcutIds(context.currentProfileEntries())

/** Maximum number of active shortcuts (launcher display limit). */
internal const val MAX_ACTIVE_SHORTCUTS = 4

/** Default active shortcuts when no preference has been set. */
internal val DEFAULT_ACTIVE_SHORTCUT_IDS =
    listOf(SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_LIBRARY_ID, SHORTCUT_RESCUE_ID)

/** Ordered shortcut IDs in the shared preferences file. */
const val appShortcutsOrderKey = "appShortcutsOrder"
/** Enabled shortcut IDs in the shared preferences file. */
const val appShortcutsEnabledKey = "appShortcutsEnabled"

/** Pixel Launcher caches adaptive icons as white and needs black icons in both themes. */
internal fun isGoogleLauncher(homePackage: String?): Boolean = homePackage == GOOGLE_LAUNCHER_PACKAGE

/** Resolves the home launcher using the manifest's MAIN/HOME package visibility query. */
internal fun homeLauncherPackage(packageManager: PackageManager): String? =
    runCatching {
        packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            0
        )
    }.getOrNull()?.activityInfo?.packageName

/** Every valid ID once in saved order, plus the enabled set including Rescue. */
internal data class ShortcutConfig(val order: List<String>, val enabled: Set<String>)

internal fun parseShortcutConfig(
    orderStr: String?,
    enabledStr: String?,
    validIds: Collection<String> = ALL_SHORTCUT_IDS,
): ShortcutConfig {
    val storedOrder = orderStr.orEmpty().split(",").filter { it in validIds }.distinct()
    val order = storedOrder + validIds.filter { it !in storedOrder }

    val storedEnabled = enabledStr.orEmpty().split(",").filter { it in validIds }
    val enabled = (storedEnabled.ifEmpty { DEFAULT_ACTIVE_SHORTCUT_IDS } + SHORTCUT_RESCUE_ID).toSet()

    return ShortcutConfig(order, enabled)
}

/** Limits enabled shortcuts in display order while reserving a place for Rescue. */
internal fun resolveActiveShortcutIds(
    orderStr: String?,
    enabledStr: String?,
    validIds: Collection<String> = ALL_SHORTCUT_IDS,
): List<String> {
    val (order, enabled) = parseShortcutConfig(orderStr, enabledStr, validIds)
    val active = order.filter { it in enabled }
    if (active.size <= MAX_ACTIVE_SHORTCUTS) return active

    val kept = active.filter { it != SHORTCUT_RESCUE_ID }.take(MAX_ACTIVE_SHORTCUTS - 1).toSet()
    return active.filter { it == SHORTCUT_RESCUE_ID || it in kept }
}

/** Resolves preferences against the current profile registry. */
internal fun resolveActiveShortcutIds(context: Context): List<String> =
    resolveActiveShortcutIds(context, dynamicShortcutIds(context))

private fun resolveActiveShortcutIds(context: Context, validIds: Collection<String>): List<String> {
    val prefs = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
    val orderStr = runCatching { prefs.getString(appShortcutsOrderKey, null) }.getOrNull()
    val enabledStr = runCatching { prefs.getString(appShortcutsEnabledKey, null) }.getOrNull()
    return resolveActiveShortcutIds(orderStr, enabledStr, validIds)
}

/** Registers current shortcuts, including Rescue before library startup. */
@Synchronized
internal fun registerAppShortcuts(context: Context): Boolean = registerAppShortcuts(context, null)

/** Profile deletion and confirmation must agree on membership until publication completes. */
internal fun saveAndRegisterAppShortcuts(context: Context, save: (Set<String>) -> Unit): Boolean =
    DatabaseRestoreJournal.withProfileStorageMutation(context) {
        publishAppShortcuts(context, save)
    }

@Synchronized
private fun publishAppShortcuts(context: Context, save: (Set<String>) -> Unit): Boolean {
    val validIds = dynamicShortcutIds(context.readProfileEntriesOrThrow())
    save(validIds)
    return registerAppShortcuts(context, validIds)
}

private fun registerAppShortcuts(context: Context, validIds: Collection<String>?): Boolean {
    return runCatching {
        val shortcutManager = context.getSystemService(ShortcutManager::class.java) ?: return@runCatching false
        val activeIds = if (validIds == null) resolveActiveShortcutIds(context) else resolveActiveShortcutIds(context, validIds)
        val blackIcons = isGoogleLauncher(homeLauncherPackage(context.packageManager))
        val registered = shortcutManager.setDynamicShortcuts(activeIds.map { buildShortcut(context, it, blackIcons) })
        if (registered) {
            Timber.tag("ShortcutIconSync").i(
                "Registered %d shortcuts (%s)%s",
                activeIds.size,
                activeIds.joinToString(","),
                if (blackIcons) " (Google launcher: black icons)" else ""
            )
        } else {
            // false = rate-limited: this runs on every main-process start, including background ones.
            Timber.tag("ShortcutIconSync").w("Shortcuts not registered (rate limited)")
        }
        registered
    }.onFailure {
        Timber.tag("ShortcutIconSync").e(it, "Failed to register shortcuts")
    }.getOrDefault(false).also { registered -> launcherShortcutsNeedRetry = !registered }
}

/** Label, drawable and intent action for a fixed shortcut. */
internal fun shortcutSpec(shortcutId: String): Triple<Int, Int, String> = when (shortcutId) {
    SHORTCUT_SEARCH_ID -> Triple(R.string.search_title, R.drawable.shortcut_search, MainActivity.action_search)
    SHORTCUT_ALBUMS_ID -> Triple(R.string.library_albums_title, R.drawable.shortcut_albums, MainActivity.action_albums)
    SHORTCUT_ARTISTS_ID -> Triple(R.string.library_artists_title, R.drawable.shortcut_artists, MainActivity.actions_artists)
    SHORTCUT_LIBRARY_ID -> Triple(R.string.library_playlists_title, R.drawable.shortcut_library, MainActivity.action_library)
    SHORTCUT_PROFILES_ID -> Triple(R.string.profile_title, R.drawable.shortcut_profiles, MainActivity.action_profiles)
    SHORTCUT_RESCUE_ID -> Triple(R.string.recovery_center, R.drawable.shortcut_rescue, ACTION_RESCUE)
    else -> error("Unknown shortcut id $shortcutId")
}

/** The intent action of a shortcut: the fixed action of the static shortcuts, [MainActivity.action_profile] for the per-profile ones. */
internal fun shortcutIntentAction(shortcutId: String): String =
    if (isProfileShortcut(shortcutId)) MainActivity.action_profile else shortcutSpec(shortcutId).third

/** Resolves profile names with the localized base name or stable ID as fallback. */
internal fun profileShortcutDisplayName(context: Context, profileId: String): String =
    resolveProfileDisplayName(profileId, context.profileDisplayName(profileId), ContextCompat.getString(context, R.string.profile_base_name))

/** Uses the fixed label or truncates the profile name to the launcher limit. */
internal fun shortcutShortLabel(context: Context, shortcutId: String): String =
    if (isProfileShortcut(shortcutId)) {
        profileShortcutDisplayName(context, profileIdOfShortcut(shortcutId).orEmpty())
            .take(MAX_SHORTCUT_SHORT_LABEL_LENGTH)
    } else {
        ContextCompat.getString(context, shortcutSpec(shortcutId).first)
    }

/** Intent action for the Rescue Center shortcut. Must match the manifest intent-filter. */
const val ACTION_RESCUE = "app.n_zik.android.action.rescue"

/** Rescue needs its own process to stay available after an app startup crash. */
internal fun shortcutTargetClass(shortcutId: String): Class<*> =
    if (shortcutId == SHORTCUT_RESCUE_ID) RescueActivity::class.java else MainActivity::class.java

private fun buildShortcut(context: Context, shortcutId: String, blackIcon: Boolean): ShortcutInfo {
    val drawableRes = if (isProfileShortcut(shortcutId)) {
        R.drawable.shortcut_profiles
    } else {
        shortcutSpec(shortcutId).second
    }
    val intent = Intent(context, shortcutTargetClass(shortcutId)).setAction(shortcutIntentAction(shortcutId))
    // MainActivity consumes the stable ID once on cold and warm launches.
    if (isProfileShortcut(shortcutId)) {
        intent.putExtra(MainActivity.EXTRA_PROFILE_ID, profileIdOfShortcut(shortcutId).orEmpty())
    }

    return ShortcutInfo.Builder(context, shortcutId)
        .setShortLabel(shortcutShortLabel(context, shortcutId))
        .setIcon(shortcutIcon(context, drawableRes, blackIcon))
        .setIntent(intent)
        .build()
}

/** Selects a black bitmap or an adaptive resource for the home launcher. */
internal fun shortcutIcon(context: Context, drawableRes: Int, blackIcon: Boolean): Icon =
    if (blackIcon) {
        Icon.createWithBitmap(blackShortcutIcon(context, drawableRes))
    } else {
        Icon.createWithResource(context, drawableRes)
    }

private fun blackShortcutIcon(context: Context, drawableRes: Int): Bitmap {
    val drawable = ContextCompat.getDrawable(context, drawableRes)
        ?: error("Missing shortcut drawable $drawableRes")
    val sizePx = (96 * context.resources.displayMetrics.density).toInt()
    return tintedBitmap(drawable, Color.BLACK, sizePx)
}

/** Draws the tinted icon in a square bitmap without resolving resources. */
internal fun tintedBitmap(drawable: Drawable, tint: Int, sizePx: Int): Bitmap {
    val mutable = drawable.mutate()
    DrawableCompat.setTint(mutable, tint)
    mutable.setBounds(0, 0, sizePx, sizePx)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    mutable.draw(Canvas(bitmap))
    return bitmap
}
