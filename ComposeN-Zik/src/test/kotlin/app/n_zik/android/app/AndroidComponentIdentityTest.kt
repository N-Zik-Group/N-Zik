package app.n_zik.android.app

import java.io.File
import java.lang.reflect.Modifier
import javax.xml.parsers.DocumentBuilderFactory

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.BuildConfig
import app.n_zik.android.integration.downloadable.native.ModuleNativeLoader

/** Checks the class names that Android, JNI and WorkManager resolve at runtime. */
class AndroidComponentIdentityTest {
    private val loader = javaClass.classLoader

    @Test
    fun `native module loader exports the JNI symbol for its JVM class`() {
        val owner = ModuleNativeLoader::class.java.name.replace("_", "_1").replace('.', '_')
        val symbol = "Java_${owner}_nativeLoadTree"
        val relative = "src/androidMain/jni/module_loader.c"
        val source = listOf(File(relative), File("ComposeN-Zik/$relative")).first { it.isFile }.readText()
        assertTrue(Regex("""JNIEXPORT\s+jstring\s+JNICALL\s+$symbol\s*\(""").containsMatchIn(source), symbol)
    }

    @Test
    fun `manifest components resolve to concrete classes with public constructors`() {
        val parser = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
        val names = mutableSetOf<String>()
        val sourceSets = if (BuildConfig.BUILD_TYPE == "debug") listOf("androidMain", "debug") else listOf("androidMain")
        for (sourceSet in sourceSets) {
            val relative = "src/$sourceSet/AndroidManifest.xml"
            val manifest = parser.parse(listOf(File(relative), File("ComposeN-Zik/$relative")).first { it.isFile })
            for (tag in listOf("application", "activity", "service", "provider", "receiver")) {
                val elements = manifest.getElementsByTagName(tag)
                for (i in 0 until elements.length) {
                    val raw = elements.item(i).attributes
                        .getNamedItemNS("http://schemas.android.com/apk/res/android", "name")?.nodeValue ?: continue
                    val name = if (raw.startsWith(".")) "app.n_zik.android$raw" else raw
                    if (!name.startsWith("app.n_zik.android.")) continue
                    assertTrue(names.add(name), name)
                    val component = Class.forName(name, false, loader)
                    assertFalse(Modifier.isAbstract(component.modifiers), name)
                    component.getConstructor()
                }
            }
        }
        for (widget in listOf("Music", "Turntable", "Playlist", "QuickAccess", "QuickPicks")) {
            assertTrue("app.n_zik.android.integration.widgets.${widget}WidgetReceiver" in names, widget)
        }
    }

    @Test
    fun `lyrics fetching uses a direct constructor outside WorkManager`() {
        val name = "app.n_zik.android.feature.player.components.lyrics.fetching.LyricsFetchWorker"
        val helper = Class.forName(name, false, loader)
        assertFalse(ListenableWorker::class.java.isAssignableFrom(helper))
        helper.getConstructor()
    }

    @Test
    fun `scheduled workers expose the constructor used by WorkManager`() {
        val workers = listOf(
            "app.n_zik.android.data.backup.AutoBackupWorker",
            "app.n_zik.android.feature.rewind.data.RewindMonthlyPlaylistWorker",
            "app.n_zik.android.feature.rewind.data.RewindPostImportRegenerationWorker",
            "app.n_zik.android.feature.rewind.data.RewindYearlyPlaylistWorker",
            "app.n_zik.android.feature.rewind.screen.RewindReminderWorker",
            "app.n_zik.android.feature.rewind.screen.RewindYearlyReminderWorker",
            "app.n_zik.android.feature.settings.components.appearance.preview.ThemeStoreAlertWorker",
            "app.n_zik.android.feature.settings.components.appearance.preview.ThemeStoreDownloadWorker",
            "app.n_zik.android.integration.musicbrainz.workers.MbBackfillWorker",
            "app.n_zik.android.integration.widgets.PlaylistWidgetRefreshWorker",
        )
        for (name in workers) {
            val worker = Class.forName(name, false, loader).asSubclass(ListenableWorker::class.java)
            assertFalse(Modifier.isAbstract(worker.modifiers), name)
            worker.getConstructor(Context::class.java, WorkerParameters::class.java)
        }
    }
}
