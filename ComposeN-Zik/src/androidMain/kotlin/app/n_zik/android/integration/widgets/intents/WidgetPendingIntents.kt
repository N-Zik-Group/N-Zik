package app.n_zik.android.integration.widgets.intents

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

import app.n_zik.android.MainActivity
import app.n_zik.android.integration.widgets.MusicWidgetReceiver
import app.n_zik.android.integration.widgets.TurntableWidgetReceiver

internal fun getOpenAppIntent(context: Context): PendingIntent {
    val intent = Intent(context, MainActivity::class.java)
    return PendingIntent.getActivity(
        context,
        0,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

internal fun getPlayPauseIntent(context: Context): PendingIntent {
    val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
        action = MusicWidgetReceiver.ACTION_PLAY_PAUSE
    }
    return PendingIntent.getBroadcast(
        context,
        1,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

internal fun getLikeIntent(context: Context): PendingIntent {
    val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
        action = MusicWidgetReceiver.ACTION_LIKE
    }
    return PendingIntent.getBroadcast(
        context,
        2,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

internal fun getPreviousIntent(context: Context): PendingIntent {
    val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
        action = MusicWidgetReceiver.ACTION_PREVIOUS
    }
    return PendingIntent.getBroadcast(
        context,
        10,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

internal fun getNextIntent(context: Context): PendingIntent {
    val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
        action = MusicWidgetReceiver.ACTION_NEXT
    }
    return PendingIntent.getBroadcast(
        context,
        11,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

internal fun getTurntablePlayPauseIntent(context: Context): PendingIntent {
    val intent = Intent(context, TurntableWidgetReceiver::class.java).apply {
        action = TurntableWidgetReceiver.ACTION_TURNTABLE_PLAY_PAUSE
    }
    return PendingIntent.getBroadcast(
        context,
        3,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

internal fun getTurntableNextIntent(context: Context): PendingIntent {
    val intent = Intent(context, TurntableWidgetReceiver::class.java).apply {
        action = TurntableWidgetReceiver.ACTION_TURNTABLE_NEXT
    }
    return PendingIntent.getBroadcast(
        context,
        4,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

internal fun getTurntablePreviousIntent(context: Context): PendingIntent {
    val intent = Intent(context, TurntableWidgetReceiver::class.java).apply {
        action = TurntableWidgetReceiver.ACTION_TURNTABLE_PREVIOUS
    }
    return PendingIntent.getBroadcast(
        context,
        5,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
