package app.n_zik.android.data.settings

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SnapshotMutationPolicy
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import kotlinx.serialization.json.Json
import timber.log.Timber
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

@Composable
fun rememberPreference(key: String, defaultValue: List<Song>): MutableState<List<Song>> {
    val context = LocalContext.current
    val json = Json.encodeToString(defaultValue)
    return remember {
        mutableStatePreferenceOf(
            try {
                val raw = context.preferences.getString(key, json)
                if (raw == null || raw == "null") {
                    emptyList()
                } else {
                    Json.decodeFromString<List<Song>>(raw)
                }
            } catch (e: Exception) {
                Timber.tag("Preferences").e("RememberPreference List<Song> Error: ${ e.stackTraceToString() }")
                emptyList()
            }
        ) {
            context.preferences.edit { putString(
                key,
                Json.encodeToString(it)
            ) }
        }
    }
}

@Composable
fun rememberPreference(key: String, defaultValue: Song?): MutableState<Song?> {
    val context = LocalContext.current
    val json = Json.encodeToString(defaultValue)
    return remember {
        mutableStatePreferenceOf(
            try {
                val raw = context.preferences.getString(key, json)
                if (raw == null || raw == "null") {
                    null
                } else {
                    Json.decodeFromString<Song>(raw)
                }
            } catch (e: Exception) {
                Timber.tag("Preferences").e("RememberPreference Song Error: ${ e.stackTraceToString() }")
                null
            }
        ) {
            context.preferences.edit { putString(
                key,
                Json.encodeToString(it)
            ) }
        }
    }
}

@Composable
fun rememberPreference(key: String, defaultValue: Innertube.DiscoverPage?): MutableState<Innertube.DiscoverPage?> {
    val context = LocalContext.current
    val json = Json.encodeToString(defaultValue)
    return remember {
        mutableStatePreferenceOf(
            try {
                val raw = context.preferences.getString(key, json)
                if (raw == null || raw == "null") {
                    null
                } else {
                    Json.decodeFromString<Innertube.DiscoverPage>(raw)
                }
            } catch (e: Exception) {
                Timber.tag("Preferences").e("RememberPreference DiscoverPage Error: ${ e.stackTraceToString() }")
                null
            }
        ) {
            context.preferences.edit { putString(
                key,
                Json.encodeToString(it)
            ) }
        }
    }
}

@Composable
fun rememberPreference(key: String, defaultValue: Innertube.ChartsPage?): MutableState<Innertube.ChartsPage?> {
    val context = LocalContext.current
    val json = Json.encodeToString(defaultValue)
    return remember {
        mutableStatePreferenceOf(
            try {
                val raw = context.preferences.getString(key, json)
                if (raw == null || raw == "null") {
                    null
                } else {
                    Json.decodeFromString<Innertube.ChartsPage>(raw)
                }
            } catch (e: Exception) {
                Timber.tag("Preferences").e("RememberPreference ChartsPage Error: ${ e.stackTraceToString() }")
                null
            }
        ) {
            context.preferences.edit { putString(
                key,
                Json.encodeToString(it)
            ) }
        }
    }
}

@Composable
fun rememberPreference(key: String, defaultValue: Innertube.RelatedPage?): MutableState<Innertube.RelatedPage?> {
    val context = LocalContext.current
    val json = Json.encodeToString(defaultValue)
    return remember {
        mutableStatePreferenceOf(
            try {
                val raw = context.preferences.getString(key, json)
                if (raw == null || raw == "null") {
                    null
                } else {
                    Json.decodeFromString<Innertube.RelatedPage>(raw)
                }
            } catch (e: Exception) {
                Timber.tag("Preferences").e("RememberPreference RelatedPage Error: ${ e.stackTraceToString() }")
                null
            }
        ) {
            context.preferences.edit { putString(
                key,
                Json.encodeToString(it)
            ) }
        }
    }
}

@Composable
fun rememberPreference(key: String, defaultValue: HomePage?): MutableState<HomePage?> {
    val context = LocalContext.current
    val json = Json.encodeToString(defaultValue)
    return remember {
        mutableStatePreferenceOf(
            try {
                val raw = context.preferences.getString(key, json)
                if (raw == null || raw == "null") {
                    null
                } else {
                    Json.decodeFromString<HomePage>(raw)
                }
            } catch (e: Exception) {
                Timber.tag("Preferences").e("RememberPreference HomePage Error: ${ e.stackTraceToString() }")
                null
            }
        ) {
            context.preferences.edit { putString(
                key,
                Json.encodeToString(it)
            ) }
        }
    }
}

@Composable
fun rememberPreference(key: String, defaultValue: Boolean): MutableState<Boolean> {
    val prefs = LocalContext.current.preferences
    val observed = remember(prefs, key, defaultValue) { mutableStateOf(prefs.getBoolean(key, defaultValue)) }
    val state = remember(observed) {
        object : MutableState<Boolean> {
            override var value: Boolean
                get() = observed.value
                set(value) {
                    if (observed.value == value) return
                    observed.value = value
                    prefs.edit { putBoolean(key, value) }
                }

            override fun component1(): Boolean = value
            override fun component2(): (Boolean) -> Unit = { value = it }
        }
    }

    DisposableEffect(prefs, observed) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, changedKey ->
            if (changedKey == key || changedKey == null) {
                observed.value = sharedPreferences.getBoolean(key, defaultValue)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        observed.value = prefs.getBoolean(key, defaultValue)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    return state
}

@Composable
fun rememberPreference(key: String, defaultValue: Int): MutableState<Int> {
    val context = LocalContext.current
    val prefs = context.preferences
    val state = remember {
        mutableStatePreferenceOf(prefs.getInt(key, defaultValue)) {
            prefs.edit { putInt(key, it) }
        }
    }

    val listener = remember(prefs, key) {
        SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, changedKey ->
            if (changedKey == key) {
                val newValue = sharedPreferences.getInt(key, defaultValue)
                if (state.value != newValue) {
                    state.value = newValue
                }
            }
        }
    }

    DisposableEffect(prefs, listener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}


@Composable
fun rememberPreference(key: String, defaultValue: Float): MutableState<Float> {
    val prefs = LocalContext.current.preferences
    val observed = remember(prefs, key, defaultValue) { mutableStateOf(prefs.getFloat(key, defaultValue)) }
    val state = remember(observed) {
        object : MutableState<Float> {
            override var value: Float
                get() = observed.value
                set(value) {
                    if (observed.value == value) return
                    observed.value = value
                    prefs.edit { putFloat(key, value) }
                }

            override fun component1(): Float = value
            override fun component2(): (Float) -> Unit = { value = it }
        }
    }

    DisposableEffect(prefs, observed) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, changedKey ->
            if (changedKey == key || changedKey == null) {
                observed.value = sharedPreferences.getFloat(key, defaultValue)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        observed.value = prefs.getFloat(key, defaultValue)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    return state
}

@Composable
fun rememberPreference(key: String, defaultValue: Long): MutableState<Long> {
    val context = LocalContext.current
    val prefs = context.preferences
    val state = remember(prefs, key, defaultValue) {
        mutableStatePreferenceOf(prefs.getLong(key, defaultValue)) {
            prefs.edit { putLong(key, it) }
        }
    }

    val listener = remember(prefs, key, state) {
        SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, changedKey ->
            if (changedKey == key) {
                val newValue = sharedPreferences.getLong(key, defaultValue)
                if (state.value != newValue) {
                    state.value = newValue
                }
            }
        }
    }

    DisposableEffect(prefs, listener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}

@Composable
fun rememberPreference(key: String, defaultValue: String): MutableState<String> {
    val context = LocalContext.current
    val prefs = context.preferences
    val state = remember {
        mutableStatePreferenceOf(prefs.getString(key, null) ?: defaultValue) {
            prefs.edit { putString(key, it) }
        }
    }

    val listener = remember(prefs, key) {
        SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, changedKey ->
            if (changedKey == key) {
                val newValue = sharedPreferences.getString(key, null) ?: defaultValue
                if (state.value != newValue) {
                    state.value = newValue
                }
            }
        }
    }

    DisposableEffect(prefs, listener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}

@Composable
inline fun <reified T : Enum<T>> rememberPreference(key: String, defaultValue: T): MutableState<T> {
    val context = LocalContext.current
    val prefs = context.preferences
    val state = remember {
        mutableStatePreferenceOf(prefs.getEnum(key, defaultValue)) {
            prefs.edit { putEnum(key, it) }
        }
    }

    val listener = remember(prefs, key) {
        SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, changedKey ->
            if (changedKey == key) {
                val newValue = sharedPreferences.getEnum(key, defaultValue)
                if (state.value != newValue) {
                    state.value = newValue
                }
            }
        }
    }

    DisposableEffect(prefs, listener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}

inline fun <T> mutableStatePreferenceOf(
    value: T,
    crossinline onStructuralInequality: (newValue: T) -> Unit
) =
    mutableStateOf(
        value = value,
        policy = object : SnapshotMutationPolicy<T> {
            override fun equivalent(a: T, b: T): Boolean {
                val areEquals = a == b
                if (!areEquals) onStructuralInequality(b)
                return areEquals
            }
        })
