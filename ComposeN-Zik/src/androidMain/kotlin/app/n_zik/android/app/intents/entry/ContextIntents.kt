package app.n_zik.android.app.intents.entry

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

inline fun <reified T> Context.intent(): Intent =
    Intent(this, T::class.java)

inline fun <reified T : BroadcastReceiver> Context.broadcastPendingIntent(
    requestCode: Int = 0,
    flags: Int = PendingIntent.FLAG_IMMUTABLE,
): PendingIntent =
    PendingIntent.getBroadcast(this, requestCode, intent<T>(), flags)
