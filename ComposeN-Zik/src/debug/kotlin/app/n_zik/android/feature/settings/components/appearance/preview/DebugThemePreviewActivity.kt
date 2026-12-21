package app.n_zik.android.feature.settings.components.appearance.preview

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.os.Bundle
import app.n_zik.android.R

class DebugThemePreviewActivity : ThemePreviewActivity() {
    override val automation = true

    override fun onCreate(savedInstanceState: Bundle?) {
        if (intent.getBooleanExtra("postThemeUpdateAndDownloadExamples", false)) {
            intent.removeExtra("postThemeUpdateAndDownloadExamples")
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                "debug_theme_store_examples",
                getString(R.string.notification_debug_theme_examples_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
            manager.createNotificationChannel(channel)
            val openPreviews = PendingIntent.getActivity(
                this, 20, ThemePreviewActivity.intent(this), PendingIntent.FLAG_IMMUTABLE,
            )
            val examples = listOf(
                getString(R.string.notification_debug_theme_update_title) to
                    getString(R.string.notification_debug_theme_update_detail, "Artwork Gradient", 2),
                getString(R.string.notification_debug_theme_downloaded_title) to
                    getString(R.string.notification_debug_theme_downloaded_detail, "Artwork Gradient"),
            )
            examples.forEachIndexed { index, (title, message) ->
                val builder = Notification.Builder(this, channel.id)
                    .setSmallIcon(R.drawable.notification2)
                    .setContentTitle(title)
                    .setContentText(message)
                    .setContentIntent(openPreviews)
                    .setAutoCancel(true)
                if (index == 0) {
                    builder.addAction(
                        R.drawable.download,
                        getString(R.string.notification_debug_download_update_action),
                        DebugThemeDownloadActions.action(this, "update"),
                    )
                } else {
                    builder.addAction(R.drawable.ui, getString(R.string.notification_debug_open_preview_action), openPreviews)
                }
                manager.notify("theme-store-example", index, builder.build())
            }
            DebugThemeDownloadActions.post(this, "Carousel")
        }
        if (intent.getBooleanExtra("postNotificationSuite", false)) {
            intent.removeExtra("postNotificationSuite")
            postNotificationSuite()
        }
        if (intent.getBooleanExtra("postNotificationExample", false)) {
            intent.removeExtra("postNotificationExample")
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                "debug_inbox_example",
                getString(R.string.notification_debug_inbox_example_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
            manager.createNotificationChannel(channel)
            val openPreviews = PendingIntent.getActivity(
                this, 0, ThemePreviewActivity.intent(this), PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify("inbox-example", 1, Notification.Builder(this, channel.id)
                .setSmallIcon(R.drawable.notification2)
                .setContentTitle(getString(R.string.notification_debug_new_theme_title))
                .setContentText(getString(R.string.notification_debug_new_theme_detail, "Artwork Gradient"))
                .setContentIntent(openPreviews)
                .addAction(Notification.Action.Builder(null, getString(R.string.notification_debug_view_previews_action), openPreviews).build())
                .build())
        }
        super.onCreate(savedInstanceState)
    }

    private fun postNotificationSuite() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            "debug_inbox_suite",
            getString(R.string.notification_debug_test_suite_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
        val samples = listOf(
            Triple(R.string.notification_debug_playback_title, R.string.notification_debug_playback_detail, true),
            Triple(R.string.notification_debug_music_downloads_title, R.string.notification_debug_music_downloads_detail, true),
            Triple(R.string.notification_debug_listen_together_title, R.string.notification_debug_listen_together_detail, false),
            Triple(R.string.notification_debug_app_update_title, R.string.notification_debug_app_update_detail, false),
            Triple(R.string.notification_debug_modules_title, R.string.notification_debug_modules_detail, false),
            Triple(R.string.notification_debug_rewind_title, R.string.notification_debug_rewind_detail, false),
            Triple(R.string.notification_debug_bridge_title, R.string.notification_debug_bridge_detail, true),
        )
        val openPreviews = PendingIntent.getActivity(
            this, 1, ThemePreviewActivity.intent(this), PendingIntent.FLAG_IMMUTABLE,
        )
        samples.forEachIndexed { index, (title, message, ongoing) ->
            val builder = Notification.Builder(this, channel.id)
                .setSmallIcon(R.drawable.notification2)
                .setContentTitle(getString(title))
                .setContentText(getString(message))
                .setCategory(if (index == 0) Notification.CATEGORY_TRANSPORT else null)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
            val labels = when (index) {
                1 -> listOf(R.string.player_notification_pause, R.string.common_action_cancel)
                2 -> listOf(R.string.listen_together_action_approve, R.string.listen_together_action_reject)
                3 -> listOf(R.string.notification_debug_install_update_action)
                4 -> listOf(R.string.common_action_retry)
                5 -> listOf(R.string.notification_debug_open_playlist_action)
                6 -> listOf(R.string.notification_debug_open_bridge_action)
                else -> emptyList()
            }
            labels.forEach { label ->
                builder.addAction(Notification.Action.Builder(null, getString(label), openPreviews).build())
            }
            if (index == 1) {
                builder.setProgress(100, 42, false)
                    .setStyle(
                        Notification.InboxStyle()
                            .addLine(getString(R.string.notification_debug_track_progress, 1, debugNotificationProgress(resources, 42)))
                            .addLine(getString(R.string.notification_debug_track_waiting, 2)),
                    )
            }
            manager.notify("inbox-suite", 100 + index, builder.build())
        }
    }
}

internal fun debugNotificationProgress(resources: android.content.res.Resources, percent: Int): String =
    java.text.NumberFormat.getPercentInstance(resources.configuration.locales[0]).format(percent / 100.0)
