package app.n_zik.android.core.rescue.snapshot

import java.io.File

import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import io.mockk.every
import io.mockk.mockk

import app.n_zik.android.R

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
        every { context.getString(R.string.profile_base_name) } returns "N-Zik Fan"
        // Archive tests use a file-only context. ProfileNotificationChannelsTest covers the Android service.
        every { context.getSystemService(NotificationManager::class.java) } returns null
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
