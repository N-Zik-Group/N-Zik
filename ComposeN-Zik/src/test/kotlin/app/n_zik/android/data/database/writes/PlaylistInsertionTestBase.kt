package app.n_zik.android.data.database.writes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.models.Playlist
import app.n_zik.android.feature.library.playlists.actions.PlaylistInsertionPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.profiles.preferences.writeProfileEntries
import app.n_zik.android.core.database.DatabaseInitializer

internal abstract class PlaylistInsertionTestBase {
    protected val scenarios
        get() = PlaylistServiceImportScenarios(db, context, playlist, preferences)
    protected lateinit var db: DatabaseInitializer
    protected lateinit var context: Context
    protected lateinit var preferences: PlaylistInsertionPreferences
    protected val playlist = Playlist(id = 901, name = "Isolated playlist")

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        assertTrue(context.writeProfileEntries(listOf("insertion-test" to "", "insertion-other" to "")))
        setActiveProfile("insertion-test", context)
        context.preferences.edit().clear().commit()
        preferences = PlaylistInsertionPreferences(context)
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries().build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
        mockkStatic(::appContext)
        every { appContext() } returns context
    }

    @After
    fun cleanup() {
        unmockkStatic(::appContext)
        unmockkObject(DatabaseInitializer.Companion)
        db.close()
        setActiveProfile("default", context)
    }

    protected fun add(vararg ids: String) = scenarios.add(*ids)
    protected fun begin() = scenarios.begin()
    protected fun ids() = scenarios.ids()
    protected fun positions() = scenarios.positions()
}
