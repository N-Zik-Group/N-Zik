package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import app.n_zik.android.data.settings.preferences
import org.json.JSONArray

/** Keeps known stored IDs in order, then appends missing defaults. */
internal fun homeCategoryOrder( context: Context, orderKey: String, defaultOrder: List<String> ): List<String> {
    val stored = try { context.preferences.getString( orderKey, "" ) } catch ( e: Exception ) { null }
    if ( stored.isNullOrBlank() ) return defaultOrder
    return try {
        val arr = JSONArray( stored )
        val parsed = ( 0 until arr.length() ).map { arr.getString( it ) }
        val ordered = parsed.filterTo(mutableListOf()) { it in defaultOrder }
        for ( id in defaultOrder ) {
            if ( id !in ordered ) ordered.add( id )
        }
        ordered
    } catch (_: Exception) { defaultOrder }
}
