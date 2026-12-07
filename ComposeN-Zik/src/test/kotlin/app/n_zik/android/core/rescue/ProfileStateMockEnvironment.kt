package app.n_zik.android.core.rescue

import android.content.ContentResolver
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import java.io.File

internal object ProfileStateMockEnvironment {
    fun profileStateEditor(store: MutableMap<String, Any?>): SharedPreferences.Editor {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.commit() } returns true
        every { editor.putString(any(), any()) } answers {
            store[firstArg<String>()] = secondArg<String>()
            editor
        }
        every { editor.remove(any()) } answers {
            store.remove(firstArg<String>())
            editor
        }
        return editor
    }

    fun profileStatePreferences(
        editor: SharedPreferences.Editor,
        store: MutableMap<String, Any?>,
    ): SharedPreferences =
        mockk<SharedPreferences> {
            every { edit() } answers { editor }
            // Reads go through the same in-memory map the editor writes to.
            every { getString(any(), any()) } answers { store[firstArg<String>()] as String? }
        }

    fun wireProfileStateContext(
        tmp: File,
        filesDir: File,
        resolver: ContentResolver,
        context: Context,
        prefs: SharedPreferences,
    ) {
        every { context.filesDir } returns filesDir
        every { context.cacheDir } returns tmp.resolve("cache").apply { mkdirs() }
        every { context.externalCacheDir } returns null
        every { context.externalCacheDirs } returns emptyArray()
        val appInfo = mockk<ApplicationInfo>()
        ApplicationInfo::class.java.getDeclaredField("dataDir").apply {
            isAccessible = true
            set(appInfo, tmp.absolutePath)
        }
        every { context.applicationInfo } returns appInfo
        every { context.getDatabasePath(any()) } answers { tmp.resolve("databases").apply { mkdirs() }.resolve(firstArg<String>()) }

        every { context.contentResolver } returns resolver
        every { context.getSharedPreferences("profile_preferences", Context.MODE_PRIVATE) } returns prefs
    }
}
