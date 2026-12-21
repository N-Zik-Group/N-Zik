package app.n_zik.android.feature.library.playlists.actions

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.settings.preferences

internal class PlaylistSourceRefreshFixture {
    val context: Context = ApplicationProvider.getApplicationContext()
    lateinit var db: DatabaseInitializer
        private set

    fun setup() {
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        context.preferences.edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries().build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
        mockkStatic(::isYouTubeSyncEnabled)
        every { isYouTubeSyncEnabled() } returns false
    }

    fun cleanup() {
        context.preferences.edit().clear().commit()
        unmockkAll()
        db.close()
    }

    // The JUnit fixture synchronously seeds Room before Compose assertions.
    fun saved(id: String = "PLsource", editable: Boolean = false): Playlist = runBlocking {
        val row = Playlist(name = "Saved", browseId = id, isEditable = editable)
        return@runBlocking row.copy(id = db.playlistTable.insert(row))
    }
}
