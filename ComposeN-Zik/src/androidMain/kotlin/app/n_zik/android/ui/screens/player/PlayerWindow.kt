package app.n_zik.android.ui.screens.player

import android.app.Activity
import android.view.Window
import android.content.ContextWrapper
import android.content.Context

internal fun findPlayerWindow(viewContext: Context): Window? {
    var context = viewContext
    while (context is ContextWrapper) {
        if (context is Activity) return context.window
        context = context.baseContext
    }
    return null
}
