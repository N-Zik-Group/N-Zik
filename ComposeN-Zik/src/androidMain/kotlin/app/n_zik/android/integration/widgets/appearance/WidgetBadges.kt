package app.n_zik.android.integration.widgets.appearance

import kotlin.math.roundToInt
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.feature.home.screen.shortcuts.ShortcutBadges
import app.n_zik.android.feature.home.screen.shortcuts.shortcutBadgesFlow
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.iconLikeTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.theme.options.IconLikeType
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.player.components.controls.likedIconResource

internal fun Context.widgetLikedIcon(): Int =
    likedIconResource(preferences.getEnum(iconLikeTypeKey, IconLikeType.Essential))

private val HomeShortcut.isSong: Boolean
    get() = type == "track" || type == "episode" || type == "quickPick"

internal suspend fun widgetBadges(context: Context, shortcuts: List<HomeShortcut>): List<WidgetBadges> =
    withContext(NzikDispatchers.DATA) {
        if (shortcuts.isEmpty()) return@withContext emptyList()
        val state = shortcutBadgesFlow(shortcuts).first()
        val liked = context.widgetLikedIcon()
        val source = QuickPicksRepository.source(context)
        val stars: Set<String> = if (shortcuts.none { it.isSong } || source.type == PlayEventsType.CasualPlayed) {
            emptySet()
        } else {
            val history = QuickPicksRepository.previousHistory(source).ifEmpty {
                source.select(source.history(Database).first(), emptyList())
            }
            history.mapTo(HashSet()) { it.id }
        }
        shortcuts.map { state.widgetBadgesFor(it, liked, stars) }
    }

internal fun ShortcutBadges.widgetBadgesFor(
    shortcut: HomeShortcut,
    liked: Int,
    stars: Set<String>,
): WidgetBadges {
    val icon = when {
        shortcut.isSong -> when (likes[shortcut.id]) {
            true -> liked
            false -> R.drawable.heart_dislike.takeIf { shortcut.type == "quickPick" }
            null -> null
        }
        else -> when (bookmark(shortcut)) {
            true -> R.drawable.bookmark
            false -> R.drawable.bookmark_slash
            null -> null
        }
    }
    return WidgetBadges(icon, shortcut.isSong && shortcut.id in stars)
}

internal data class WidgetBadges(val icon: Int?, val starred: Boolean) {
    val empty: Boolean get() = icon == null && !starred

    /** Draws on the widget-owned rounded image, never on a bitmap borrowed from Coil. */
    fun draw(context: Context, artwork: Bitmap, palette: ColorPalette) {
        if (empty) return
        val canvas = Canvas(artwork)
        val edge = minOf(artwork.width, artwork.height)
        val rtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        fun badge(resource: Int, tint: Int, top: Boolean) {
            val drawable = context.getDrawable(resource)?.mutate() ?: return
            val radius = edge * if (top) 0.19f else 0.16f
            val x = if (top != rtl) artwork.width - radius else radius
            val y = if (top) radius else artwork.height - radius
            val half = radius * 0.75f
            drawable.setBounds(
                (x - half).roundToInt(), (y - half).roundToInt(),
                (x + half).roundToInt(), (y + half).roundToInt(),
            )
            drawable.setTint(tint)
            drawable.draw(canvas)
        }
        if (icon != null) {
            val negative = icon == R.drawable.heart_dislike || icon == R.drawable.bookmark_slash
            badge(icon, if (negative) palette.red.toArgb() else palette.accent.toArgb(), top = false)
        }
        if (starred) badge(R.drawable.star_brilliant, palette.accent.toArgb(), top = true)
    }
}
