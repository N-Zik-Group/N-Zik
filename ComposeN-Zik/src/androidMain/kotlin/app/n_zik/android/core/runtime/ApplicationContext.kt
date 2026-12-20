package app.n_zik.android.core.runtime

import android.content.Context
import android.content.res.Resources
import androidx.core.content.ContextCompat

import app.n_zik.android.Dependencies

fun appContext(): Context = Dependencies.application.applicationContext

/** Resolves text resources using the app language even outside an Activity. */
fun appTextResources(): Resources = ContextCompat.getContextForLanguage(appContext()).resources
fun context(): Context = Dependencies.application
