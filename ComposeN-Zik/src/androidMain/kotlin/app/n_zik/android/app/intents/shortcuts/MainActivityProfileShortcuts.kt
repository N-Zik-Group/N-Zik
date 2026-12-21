package app.n_zik.android.app.intents.shortcuts

import android.content.Context
import android.content.Intent
import timber.log.Timber

import app.n_zik.android.data.profiles.storage.selectColdStorageProfile
import app.n_zik.android.data.profiles.preferences.saveProfileLastUsed
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.app.intents.entry.prepareProfileShortcut

/** Selects storage before it binds, or delegates to the activity's profile handoff. */
internal fun consumeColdProfileShortcut(context: Context, intent: Intent?, handoff: (String) -> Unit) {
    val switchTarget = prepareProfileShortcut(context, intent) ?: return
    if (!selectColdStorageProfile(context, switchTarget)) {
        handoff(switchTarget)
        return
    }
    context.saveProfileLastUsed(switchTarget, System.currentTimeMillis())
    Timber.tag("MainActivity").i("Profile shortcut (cold): active profile set to $switchTarget before launch")
}

/** Consumes the profile ID before handing off to another profile in the running process. */
internal fun consumeWarmProfileShortcut(context: Context, intent: Intent?, handoff: (String) -> Unit) {
    prepareProfileShortcut(context, intent)?.let(handoff)
}
