package app.n_zik.android.app.intents.widgets

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.n_zik.android.MainActivity
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.intents.entry.intent

internal fun homeWidgetIntent(context: Context, shortcut: HomeShortcut): PendingIntent {
    val owner = ProfileWorkOwner.capture(context)
    val uri = Uri.Builder().scheme("nzik-widget").authority("home")
        .appendPath(owner?.generation.orEmpty()).appendPath(shortcut.type)
        .appendQueryParameter("id", shortcut.id).build()
    val intent = Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
}

internal fun Uri.homeWidgetShortcut(owner: ProfileStorageIdentity): HomeShortcut? {
    if (scheme != "nzik-widget" || host != "home" || pathSegments.size != 2 ||
        pathSegments[0] != owner.generation || owner.generation.isBlank()
    ) return null
    val type = pathSegments[1]
    val id = getQueryParameter("id") ?: return null
    return HomeShortcut(type, id, type).takeIf { it.valid() || (type == "quickPick" && id.isNotBlank()) }
}
