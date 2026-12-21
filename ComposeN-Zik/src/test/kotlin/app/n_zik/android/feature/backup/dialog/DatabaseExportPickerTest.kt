package app.n_zik.android.feature.backup.dialog

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.n_zik.android.feature.backup.exporting.dialog.rememberDatabaseExport
import app.n_zik.android.data.backup.database.DatabaseBackup
import app.n_zik.android.data.backup.database.DatabaseExportStaging
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DatabaseExportPickerTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `ZIP export requests a ZIP document and writes the prepared bytes`() {
        val activity = composeRule.activity
        val lease = DatabaseExportStaging.create(activity)
        val stage = lease.directory
        val payload = byteArrayOf(0x50, 0x4b, 0x03, 0x04, 1, 2, 3)
        val stagedFile = stage.resolve("backup.zip").apply { writeBytes(payload) }
        val output = File.createTempFile("backup-picker-", ".zip", activity.cacheDir)
        val outputAtReceipt = AtomicReference<ByteArray?>()
        try {
            composeRule.setContent {
                val export = rememberDatabaseExport(
                    prepare = { DatabaseBackup.Export(stagedFile, DatabaseBackup.Format.ZIP, lease) },
                    context = activity,
                    onResult = { it.getOrThrow() },
                    onFinished = { saved -> if (saved) outputAtReceipt.set(output.readBytes()) },
                )
                Button(onClick = export.launch) { Text("Export database") }
            }
            composeRule.onNodeWithText("Export database").performClick()

            val shadow = Shadows.shadowOf(activity)
            composeRule.waitUntil(10_000) { shadow.peekNextStartedActivityForResult() != null }
            val launch = checkNotNull(shadow.nextStartedActivityForResult)
            val picker = launch.intent
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.action)
            assertEquals("application/zip", picker.type)
            assertTrue(picker.getStringExtra(Intent.EXTRA_TITLE).orEmpty().endsWith(".zip"))
            assertNull(outputAtReceipt.get())

            composeRule.activityRule.scenario.onActivity { current ->
                assertTrue(current.activityResultRegistry.dispatchResult(
                    launch.requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(output)),
                ))
            }
            composeRule.waitUntil(10_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                !stage.exists() && outputAtReceipt.get() != null
            }
            assertArrayEquals(payload, output.readBytes())
            assertArrayEquals(payload, outputAtReceipt.get())
        } finally {
            lease.close()
            output.delete()
        }
    }
}
