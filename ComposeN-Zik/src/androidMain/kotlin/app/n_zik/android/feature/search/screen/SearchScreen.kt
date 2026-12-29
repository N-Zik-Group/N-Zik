package app.n_zik.android.feature.search.screen

import app.n_zik.android.design.layout.hideBarsInLandscapeMobile
import app.n_zik.android.feature.search.screen.online.OnlineSearch

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.app.navigation.dock.searchDockTabs
import app.n_zik.android.app.navigation.header.rememberTopContentInsetProvider
import app.n_zik.android.feature.search.components.bar.SearchBarBubble
import app.n_zik.android.feature.search.components.overlay.VoiceSearchOverlay
import app.n_zik.android.feature.search.components.overlay.VoiceSearchUtils
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.find.screen.MusicAudioSearchOverlay
import app.n_zik.android.design.state.persist.PersistMapCleanup
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.feature.search.components.overlay.VoiceSearchState
import app.n_zik.android.feature.search.screen.links.GoToLink
import app.n_zik.android.feature.search.screen.local.LocalSongSearch

@ExperimentalTextApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
fun SearchScreen(
    navController: NavController,
    initialTextInput: String,
    onSearch: (String) -> Unit,
    startWithLocalSearch: Boolean = false,
) {
    val preview = LocalThemePreview.current
    val saveableStateHolder = rememberSaveableStateHolder()

    val selectedTab = rememberSaveable {
        mutableStateOf(if (startWithLocalSearch || preview != null) 1 else 0)
    }
    val (tabIndex, onTabChanged) = selectedTab

    val (textFieldValue, onTextFieldValueChanged) = rememberSaveable(
        initialTextInput,
        stateSaver = TextFieldValue.Saver
    ) {
        mutableStateOf(
            TextFieldValue(
                text = initialTextInput,
                selection = TextRange(initialTextInput.length)
            )
        )
    }

    val (isListening, setIsListening) = rememberSaveable { mutableStateOf(false) }
    var voiceStartedOnline by rememberSaveable { mutableStateOf(false) }
    var isSpeaking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isCancelling by remember { mutableStateOf(false) }
    var isFindActive by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Full offline mode (spec-full-offline-mode): search collapses to the local
    // library tab. Online search and Go-to-link are removed.
    // The nav bar hides itself with a single item, so no grayed-out tabs exist.
    val offlineMode by OfflineMode.rememberEnabled()
    LaunchedEffect(offlineMode) {
        if (offlineMode && tabIndex != 1) onTabChanged(1)
    }

    val submitVoiceResult by rememberUpdatedState<(String) -> Unit> { result ->
        if (canSubmitVoice(offlineMode, voiceStartedOnline, selectedTab.value, isCancelling)) onSearch(result)
    }
    val voiceSearchUtils = remember {
        VoiceSearchUtils(
            context = context,
            onResult = { result ->
                onTextFieldValueChanged(
                    TextFieldValue(
                        text = result,
                        selection = TextRange(result.length)
                    )
                )
                submitVoiceResult(result)
            },
            onPartialResult = { partial ->
                onTextFieldValueChanged(
                    TextFieldValue(
                        text = partial,
                        selection = TextRange(partial.length)
                    )
                )
            },
            onError = {
                val message = context.getString(R.string.search_voice_no_match_message)
                errorMessage = message
                Toaster.e(message)
            },
            onListeningStateChanged = { listening ->
                setIsListening(listening)
                if (!listening) {
                    isSpeaking = false
                }
            },
            onSpeechDetected = {
                isSpeaking = true
                errorMessage = null
            }
        )
    }

    val startVoiceSearch = rememberVoicePermission(voiceSearchUtils)

    DisposableEffect(Unit) {
        onDispose {
            voiceSearchUtils.destroy()
        }
    }

    PersistMapCleanup(tagPrefix = "search/")

    val showVoice = !isCancelling && (isListening || errorMessage != null)
    if (preview == null) VoiceSearchState.isActive = showVoice || isFindActive

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            // The microphone is available on both tabs while online. Audio search is online-only.
            fun micBubble(online: Boolean) = SearchBarBubble(
                iconRes = R.drawable.microphone,
                contentDescriptionRes = R.string.search_voice_action_start,
                active = isListening,
                onClick = {
                    if (isListening) {
                        voiceSearchUtils.stopListening()
                    } else {
                        voiceStartedOnline = online
                        isCancelling = false
                        errorMessage = null
                        keyboardController?.hide()
                        startVoiceSearch()
                    }
                },
            )
            val musicSearchBubble = SearchBarBubble(
                iconRes = R.drawable.sound_effect,
                contentDescriptionRes = R.string.search_music_action_start,
                active = isFindActive,
                onClick = {
                    keyboardController?.hide()
                    isFindActive = true
                },
            )
            SearchTabs(
                navController, saveableStateHolder, offlineMode, tabIndex, onTabChanged,
                textFieldValue, onTextFieldValueChanged, onSearch, ::micBubble, musicSearchBubble,
            )
        }

        VoiceSearchOverlay(
            isVisible = showVoice,
            recognizedText = textFieldValue.text,
            isSpeaking = isSpeaking,
            errorMessage = errorMessage,
            onRetry = {
                isCancelling = false
                errorMessage = null
                voiceSearchUtils.startListening()
            },
            onCancel = {
                isCancelling = true
                isSpeaking = false
                setIsListening(false)
                errorMessage = null
                voiceSearchUtils.stopListening()
                VoiceSearchState.isActive = false
            },
            modifier = Modifier.zIndex(1000f)
        )

        AnimatedVisibility(
            visible = isFindActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.zIndex(1000f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
            ) {
                MusicAudioSearchOverlay(
                    onDismiss = { isFindActive = false },
                    onOpenSearch = { query ->
                        onTextFieldValueChanged(TextFieldValue(query))
                        onSearch(query)
                        isFindActive = false
                    }
                )
            }
        }

    }
}

@ExperimentalTextApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
private fun SearchTabs(
    navController: NavController,
    saveableStateHolder: SaveableStateHolder,
    offlineMode: Boolean,
    tabIndex: Int,
    onTabChanged: (Int) -> Unit,
    textFieldValue: TextFieldValue,
    onTextFieldValueChanged: (TextFieldValue) -> Unit,
    onSearch: (String) -> Unit,
    micBubble: (Boolean) -> SearchBarBubble,
    musicSearchBubble: SearchBarBubble,
) {
    val onlineActionBubbles = if (offlineMode) emptyList() else listOf(micBubble(true), musicSearchBubble)
    val localActionBubbles = if (offlineMode) emptyList() else listOf(micBubble(false))

    val topContentInset = rememberTopContentInsetProvider(hasNavBar = !offlineMode && !hideBarsInLandscapeMobile())

    Skeleton(
        navController,
        tabIndex,
        onTabChanged,
        topInsetHandledByContent = true,
        topContentInsetProvider = topContentInset,
        navBarContent = { item ->
            searchDockTabs.forEachIndexed { index, tab ->
                if (!offlineMode || index == 1) item(index, stringResource(tab.labelRes), tab.iconRes)
            }
        }
    ) { currentTabIndex ->
        saveableStateHolder.SaveableStateProvider(currentTabIndex) {
            // Full offline mode: the content is always the local library tab,
            // regardless of the raw index (the removed tabs must never render).
            when (if (offlineMode) 1 else currentTabIndex) {
                0 -> OnlineSearch(
                    topContentInsetProvider = topContentInset,
                    navController = navController,
                    textFieldValue = textFieldValue,
                    onTextFieldValueChanged = onTextFieldValueChanged,
                    onSearch = onSearch,
                    actionBubbles = onlineActionBubbles
                )

                1 -> LocalSongSearch(
                    topContentInsetProvider = topContentInset,
                    navController = navController,
                    textFieldValue = textFieldValue,
                    onTextFieldValueChanged = onTextFieldValueChanged,
                    actionBubbles = localActionBubbles,
                )

                2 -> GoToLink(
                    topContentInsetProvider = topContentInset,
                    navController = navController,
                    initialLink = textFieldValue.text,
                )

            }
        }
    }
}

private fun canSubmitVoice(offline: Boolean, startedOnline: Boolean, currentTab: Int, cancelling: Boolean): Boolean =
    !offline && startedOnline && currentTab == 0 && !cancelling

@Composable
private fun rememberVoicePermission(voiceSearchUtils: VoiceSearchUtils): () -> Unit {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        PermissionUsageJournal.result(context, PermissionFeature.VOICE_SEARCH, Manifest.permission.RECORD_AUDIO, isGranted)
        if (isGranted) {
            voiceSearchUtils.startListening()
        } else {
            Toaster.e(context.getString(R.string.search_voice_microphone_permission_error))
        }
    }
    return {
        if (ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            voiceSearchUtils.startListening()
        } else {
            PermissionUsageJournal.request(context, PermissionFeature.VOICE_SEARCH, Manifest.permission.RECORD_AUDIO)
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
