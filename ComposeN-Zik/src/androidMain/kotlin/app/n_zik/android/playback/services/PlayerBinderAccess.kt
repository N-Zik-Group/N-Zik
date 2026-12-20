package app.n_zik.android.playback.services

import androidx.compose.runtime.Composable

import app.n_zik.android.LocalPlayerServiceBinder

@Composable
fun binder() = LocalPlayerServiceBinder.current?.service
