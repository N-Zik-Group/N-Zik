package app.n_zik.android.feature.settings.components.appearance.preview.creators

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import timber.log.Timber

private const val EXTRA_SUBMISSION_NUMBER = "submission_number"

internal fun creatorSubmissionIntent(context: Context, number: Int): PendingIntent {
    require(number > 0)
    val intent = Intent(context, CreatorSubmissionActivity::class.java)
        .putExtra(EXTRA_SUBMISSION_NUMBER, number)
    return PendingIntent.getActivity(context, number, intent, PendingIntent.FLAG_IMMUTABLE)
}

/** Rebuilds the public URL from a PR number without forwarding notification data. */
internal class CreatorSubmissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openCreatorSubmission(intent.getIntExtra(EXTRA_SUBMISSION_NUMBER, 0))
        finish()
    }
}

internal fun Context.openCreatorSubmission(number: Int) {
    if (number <= 0) return
    try {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(creatorPullUrl(number)))
        if (this !is Activity) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(view)
    } catch (_: ActivityNotFoundException) {
        Timber.tag("ThemeStore").w("No application can open the submission")
    } catch (_: SecurityException) {
        Timber.tag("ThemeStore").w("Opening the submission is restricted")
    }
}
