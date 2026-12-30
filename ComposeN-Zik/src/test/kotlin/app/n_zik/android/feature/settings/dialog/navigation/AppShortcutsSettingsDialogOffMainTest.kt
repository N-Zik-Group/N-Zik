package app.n_zik.android.feature.settings.dialog.navigation

import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.Looper
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import timber.log.Timber

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.app.shortcuts.ALL_SHORTCUT_IDS
import app.n_zik.android.app.shortcuts.DEFAULT_ACTIVE_SHORTCUT_IDS
import app.n_zik.android.app.shortcuts.appShortcutsEnabledKey
import app.n_zik.android.app.shortcuts.appShortcutsOrderKey
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.readProfileEntriesOrThrow
import app.n_zik.android.data.profiles.preferences.saveProfileDisplayName
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.toast.ToastRelay

/** Exercises the registry read, editable choices and launcher update in the same dialog. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class AppShortcutsSettingsDialogOffMainTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val directory = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = app.getSharedPreferences("preferences", Context.MODE_PRIVATE)
    private val registry get() = directory.root.resolve(PROFILE_NAMES_FILE_NAME)
    private val reads = CopyOnWriteArrayList<String>()
    private val readsUnderLock = CopyOnWriteArrayList<Boolean>()
    private val publishedUnderLock = CopyOnWriteArrayList<Boolean>()
    private val apply = app.getString(R.string.common_action_apply)
    private var registered = emptyList<ShortcutInfo>()
    private val appearance = Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape)

    @Before
    fun setUp() {
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns app
        Dependencies.init(application)
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        compose.runOnIdle { AppShortcutsSettingsDialog.hideDialog() }
        unmockkStatic(Context::readProfileEntriesOrThrow)
    }

    private fun openDialog(gate: CountDownLatch? = null, failFirstRead: Boolean = false, applyGate: CountDownLatch? = null) {
        mockkStatic(Context::readProfileEntriesOrThrow)
        every { any<Context>().readProfileEntriesOrThrow() } answers {
            val firstRead = reads.isEmpty()
            readsUnderLock.add(Thread.holdsLock(DatabaseRestoreJournal))
            reads.add(Thread.currentThread().name)
            if (firstRead) {
                if (gate != null) check(gate.await(15, TimeUnit.SECONDS))
                check(!failFirstRead)
            } else if (applyGate != null) {
                check(applyGate.await(15, TimeUnit.SECONDS))
            }
            callOriginal()
        }
        val manager = mockk<ShortcutManager>()
        every { manager.setDynamicShortcuts(any()) } answers {
            publishedUnderLock.add(Thread.holdsLock(DatabaseRestoreJournal))
            registered = firstArg<List<ShortcutInfo>>()
            true
        }
        compose.setContent {
            val activity = LocalContext.current
            val context = remember(activity) {
                object : ContextWrapper(activity) {
                    override fun getFilesDir(): File = directory.root

                    override fun getSystemService(name: String): Any? =
                        if (name == Context.SHORTCUT_SERVICE) manager else super.getSystemService(name)
                }
            }
            CompositionLocalProvider(LocalAppearance provides appearance, LocalContext provides context) {
                AppShortcutsSettingsDialog.Render()
            }
        }
        compose.runOnIdle { AppShortcutsSettingsDialog.showDialog() }
    }

    private fun awaitCondition(condition: () -> Boolean) {
        compose.waitUntil(5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
    }

    private fun awaitEditor() = awaitCondition { compose.onAllNodesWithText(apply).fetchSemanticsNodes().size == 1 }

    private fun confirm() {
        compose.onNodeWithText(apply).performClick()
        awaitCondition { !AppShortcutsSettingsDialog.isActive }
    }

    @Test
    fun `one background read supplies the editor and confirmation rechecks profiles once`() {
        registry.writeText("work\tOld name\nroad\n")
        app.saveProfileDisplayName("work", "Studio")
        val order = "profile_work,profile_road,profile_default,rescue"
        prefs.edit().putString(appShortcutsOrderKey, order).putString(appShortcutsEnabledKey, "profile_work,rescue").commit()
        val gate = CountDownLatch(1)
        try {
            openDialog(gate)
            awaitCondition { reads.isNotEmpty() }
            compose.onNodeWithText(app.getString(R.string.common_loading_message)).assertExists()
            compose.onNodeWithText(apply).assertDoesNotExist()
            assertEquals(order, prefs.getString(appShortcutsOrderKey, null))
        } finally {
            gate.countDown()
        }
        awaitEditor()
        compose.onNodeWithText("Studio").assertIsOn()
        compose.onNodeWithText(app.getString(R.string.profile_base_name)).assertIsOff()
        compose.onNodeWithText("road").assertIsOff().performClick()
        assertTrue(reads.single().startsWith("DefaultDispatcher-worker-"))
        confirm()

        assertEquals(2, reads.size)
        assertTrue(reads.last().startsWith("DefaultDispatcher-worker-"))
        assertEquals(listOf(false, true), readsUnderLock.toList())
        assertEquals(listOf(true), publishedUnderLock.toList())
        assertEquals("profile_work,profile_road,rescue", prefs.getString(appShortcutsEnabledKey, null))
        assertEquals(listOf("profile_work", "profile_road", "rescue"), registered.map { it.id })
        assertEquals("Studio", registered.first().shortLabel)
    }

    @Test
    fun `reset keeps disabled profiles in registry order and a new opening sees an empty registry`() {
        registry.writeText("road\nwork\n")
        prefs.edit().putString(appShortcutsOrderKey, "profile_work,rescue").putString(appShortcutsEnabledKey, "profile_work").commit()
        openDialog()
        awaitEditor()
        compose.onNodeWithText(app.getString(R.string.common_action_reset)).performClick()
        confirm()

        val expected = ALL_SHORTCUT_IDS + listOf("profile_road", "profile_work", "profile_default")
        assertEquals(expected.joinToString(","), prefs.getString(appShortcutsOrderKey, null))
        assertEquals(DEFAULT_ACTIVE_SHORTCUT_IDS, registered.map { it.id })
        assertEquals(2, reads.size)

        registry.writeText("")
        compose.runOnIdle { AppShortcutsSettingsDialog.showDialog() }
        awaitEditor()
        confirm()
        assertEquals(ALL_SHORTCUT_IDS.joinToString(","), prefs.getString(appShortcutsOrderKey, null))
        assertEquals(DEFAULT_ACTIVE_SHORTCUT_IDS, registered.map { it.id })
        assertEquals(4, reads.size)
    }

    @Test
    fun `deleting the last profile while editing cannot republish either profile shortcut`() {
        registry.writeText("work\n")
        val saved = "profile_work,profile_default,rescue"
        prefs.edit().putString(appShortcutsOrderKey, saved).putString(appShortcutsEnabledKey, saved).commit()
        openDialog()
        awaitEditor()
        compose.onNodeWithText("work").assertIsOn()
        compose.onNodeWithText(app.getString(R.string.profile_base_name)).assertIsOn()
        registry.writeText("")
        confirm()

        assertEquals(listOf("rescue"), registered.map { it.id })
        assertEquals("rescue", prefs.getString(appShortcutsEnabledKey, null))
        assertEquals(ALL_SHORTCUT_IDS.toSet(), prefs.getString(appShortcutsOrderKey, null)?.split(',')?.toSet())
    }

    @Test
    fun `a failed read from the previous opening cannot close a reopened editor`() {
        registry.writeText("road\n")
        val gate = CountDownLatch(1)
        var staleFailureHandled = false
        val observer = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                if (tag == "AppShortcuts" && message.startsWith("Cannot load shortcut choices")) staleFailureHandled = true
            }
        }
        Timber.plant(observer)
        try {
            openDialog(gate, failFirstRead = true)
            awaitCondition { reads.isNotEmpty() }
            compose.runOnIdle {
                AppShortcutsSettingsDialog.hideDialog()
                AppShortcutsSettingsDialog.showDialog()
            }
            awaitEditor()
            gate.countDown()
            awaitCondition { staleFailureHandled }
        } finally {
            gate.countDown()
            Timber.uproot(observer)
        }
        compose.onNodeWithText("road").assertIsOff()
        assertTrue(AppShortcutsSettingsDialog.isActive)
        assertEquals(2, reads.size)
    }

    @Test
    fun `the current confirmation cannot be cancelled modified reset or submitted twice`() {
        registry.writeText("work\n")
        val saved = "profile_work,rescue"
        prefs.edit().putString(appShortcutsOrderKey, saved).putString(appShortcutsEnabledKey, saved).commit()
        val gate = CountDownLatch(1)
        try {
            openDialog(applyGate = gate)
            awaitEditor()
            compose.onNodeWithText(apply).performClick()
            awaitCondition { reads.size == 2 }
            compose.onNodeWithText("work").performClick()
            compose.onNodeWithText(app.getString(R.string.common_action_reset)).performClick()
            compose.onNodeWithText("work").assertIsOn()
            compose.onNodeWithText(apply).performClick()
            compose.onNodeWithText(app.getString(R.string.common_action_cancel)).performClick()
            assertTrue(AppShortcutsSettingsDialog.isActive)
        } finally {
            gate.countDown()
        }
        awaitCondition { !AppShortcutsSettingsDialog.isActive }
        assertEquals(2, reads.size)
        assertEquals(saved.split(','), registered.map { it.id })
    }

    @Test
    fun `unreadable registry at confirmation preserves preferences and allows retry`() {
        registry.writeText("work\n")
        val saved = "profile_work,rescue"
        prefs.edit().putString(appShortcutsOrderKey, saved).putString(appShortcutsEnabledKey, saved).commit()
        openDialog()
        awaitEditor()
        compose.onNodeWithText("work").assertIsOn().performClick()
        assertTrue(registry.delete())
        assertTrue(registry.mkdir())
        var failed = false
        val listener = ToastRelay.Listener {
            if (it.kind == ToastRelay.Kind.WARNING && it.message == app.getString(R.string.common_load_failed)) failed = true
        }
        ToastRelay.addListener(listener)
        try {
            compose.onNodeWithText(apply).performClick()
            awaitCondition { failed }
        } finally {
            ToastRelay.removeListener(listener)
        }
        assertEquals(2, reads.size)
        assertTrue(AppShortcutsSettingsDialog.isActive)
        assertTrue(registered.isEmpty())
        assertEquals(saved, prefs.getString(appShortcutsOrderKey, null))
        assertEquals(saved, prefs.getString(appShortcutsEnabledKey, null))
        assertTrue(registry.delete())
        registry.writeText("work\n")
        confirm()
        assertEquals("rescue", prefs.getString(appShortcutsEnabledKey, null))
        assertEquals(listOf("rescue"), registered.map { it.id })
    }

    @Test
    fun `an unreadable registry cannot replace the saved selection with fixed choices`() {
        assertTrue(registry.mkdir())
        val saved = "profile_work,rescue"
        prefs.edit().putString(appShortcutsOrderKey, saved).putString(appShortcutsEnabledKey, saved).commit()
        openDialog()
        awaitCondition { !AppShortcutsSettingsDialog.isActive }

        compose.onNodeWithText(apply).assertDoesNotExist()
        assertEquals(saved, prefs.getString(appShortcutsOrderKey, null))
        assertEquals(saved, prefs.getString(appShortcutsEnabledKey, null))
        assertTrue(registered.isEmpty())
        assertEquals(1, reads.size)
    }
}
