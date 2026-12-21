package app.n_zik.android.data.profiles.storage

import java.io.File

import android.content.Context

/** Directory of a profile's own files (its custom face photo lives at `<dir>/avatar.jpg`). */
fun profileDataDir(context: Context, profileId: String): File =
    File(context.filesDir, "profiles/${profileId}")
