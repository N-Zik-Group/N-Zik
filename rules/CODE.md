# Code Quality Rules

**Version:** 1.18.2 | **Last updated:** 2026-12-21

## Portable theme settings

- New appearance settings need a round-trip check against the typed Theme Store codec, the catalog schema, and the preview. Read ordered choices from their UI owners, and keep the same defaults in the live app and theme generation.
- Export allowlisted appearance and interface customization preferences, including controls outside the Customize pages. Account credentials, library content, and transient runtime state belong outside public theme documents.

## Section header actions

- Use `GlassSectionActions` for grouped section actions and `HeaderIconAction` for a standalone action. Keep the shared App Header geometry for Normal and Glass, including loading slots.

## Naming Conventions

- **Classes/PascalCase**: `Database`/`DatabaseInitializer`, `PlayerServiceModern`, `LyricsScreen`
- **Functions/camelCase**: `getSongById`, `updatePlaylist`, `handlePlaybackError`
- **Constants/UPPER_SNAKE_CASE**: `LOCAL_KEY_PREFIX`, `MAX_RETRY_COUNT`
- **Variables/camelCase**: `songList`, `isPlaying`, `currentPosition`
- **Packages/lowercase**: `app.n_zik.android.playback`, `app.n_zik.android.core.database`

## Kotlin/Compose Anti-Patterns

NEVER use these — they cause bugs, crashes, or performance issues:

```kotlin
// BAD — structured scope required
GlobalScope.launch { ... }

// GOOD — use lifecycle-aware scope
viewModelScope.launch { ... }
lifecycleScope.launch { ... }
```

```kotlin
// BAD — blocks thread
runBlocking { ... }

// GOOD — suspend function
suspend fun fetchData() { ... }
```

```kotlin
// BAD — may skip collection in background
collectAsState()

// GOOD — lifecycle-aware
collectAsStateWithLifecycle()
```

```kotlin
// BAD — race condition
_state.value = _state.value.copy(loading = true)

// GOOD — atomic update
_state.update { it.copy(loading = true) }
```

```kotlin
// BAD — no key, bad performance
LazyColumn {
    items(list) { item -> ItemRow(item) }
}

// GOOD — key + contentType
LazyColumn {
    items(list, key = { it.id }, contentType = { "item" }) { item ->
        ItemRow(item)
    }
}
```

Rules:

- NEVER use `GlobalScope` — use `viewModelScope`, `lifecycleScope`, or structured scopes
- NEVER use `runBlocking` in production code (use suspend functions). A few pre-existing production usages carry a justification comment (e.g. ExoPlayer sync APIs) — any NEW one must carry an equivalent comment. In JVM unit tests both `runBlocking` (dominant, 500+ usages) and `runTest` (~39 files) are used — mirror the neighboring tests
- NEVER use `collectAsState()` — use `collectAsStateWithLifecycle()`
- NEVER do a read-modify-write (`_state.value = _state.value.copy(...)`) — use `_state.update { it.copy(...) }`. Direct assignment (`_state.value = …`) is allowed only to set the initial state
- Use `StateFlow` over `LiveData` — expose a single `data class *UiState` per feature (sealed state class/interface only when states are mutually exclusive, e.g. `FindUiState`)
- Data params to children: annotate with `@Stable` or `@Immutable`
- No IO/DB/network in composition body
- LazyColumn/LazyRow must have `key` + `contentType`

## Kotlin Null-Safety

- NEVER use `!!` operator unless absolutely justified (add comment explaining why)
- Prefer `?.` + `let` for safe calls
- Use `requireNotNull()` for preconditions with clear error messages
- Use `checkNotNull()` for state assertions
- Return early for null values instead of deeply nested null checks

```kotlin
// BAD — will throw NPE
val name = user!!.name

// GOOD — safe call + let
user?.let { nameTextView.text = it.name }

// GOOD — requireNotNull with message
val playlist = requireNotNull(playlistDao.findById(id)) { "Playlist $id not found" }
```

## File Placement (MANDATORY)

New app Kotlin files belong under `app.n_zik.android.*`. Follow the owning extension module's package layout for extension Kotlin files.

| Component type                 | Location                                           |
| ------------------------------ | -------------------------------------------------- |
| Generic reusable dialogs       | `components/dialog/common/{responsibility}/`                        |
| Domain-specific dialogs | `components/dialog/{domain}/` for dialogs shared across screens. Group settings and song dialogs by responsibility under their domain. Mirror dialog packages in tests. Keep screen-only UI in its screen package, such as Rescue profile selection. |
| Menus | Keep FilterMenu, GridMenu, ListMenu and MenuConstants at the root of `components/menu/`. Group shared controls in `actions/`, `dropdown/`, `entries/`, `sheet/` and `state/`. Keep domain menus in their own subpackages and mirror ownership in tests. |
| Library screens | Keep album and artist under `components/ui/screens/`, and local playlist, online playlist, history and info under `ui/screens/`. Keep screen entry points at each feature root and group internals by responsibility. |
| Page-level screens             | `components/ui/screens/{screen}/` (exceptions: `components/onboarding/`, `updater/ui/UpdateScreen`, domain screen packages e.g. `components/musicbrainz/insights/`) |
| ViewModels                     | co-located with their screen (`components/ui/screens/{screen}/`, or the domain screen package, e.g. `components/musicbrainz/insights/`) |
| Repositories                   | collocated with their domain package (one repository per domain, e.g. `ShazamRepository` in `recognition/`) |
| Player UI + lyrics             | `components/player/` + `components/player/lyrics/` |
| App appearance and palette | `components/theme/` owns appearance resolution shared by startup and live settings. |
| Settings components            | `components/settings/`                             |
| Enums                          | `enums/{domain}/` for shared choices. Keep resource interfaces under `core/resources/`. |
| Extensions (optional features) | package `extensions/{feature}/` under `app.n_zik.android` (the Gradle subprojects in `N-Zik/extensions/` are separate API modules — see `settings.gradle.kts`) |
| Database tables & migrations   | `core/database/` (migrations in `core/database/migration/` grouped by source version range; note: `core/migration/` holds 5 launch-time cleanup objects — NOT Room migrations) |
| Wire-contract server (bridge)  | `bridge/` (`BridgeServer` + Core/Controller/Service, `DeviceAuthenticator`, `BridgeContract`, sub-pkgs `audio/`, `command/`, `library/`, `pairing/`, `state/` — the phone-side local server for the N-Zik-Desktop-Compagnon app) |
| Listen Together                | `listentogether/` (+ `src/main/proto/listentogether.proto`) |
| Widgets / shortcuts            | `widget/`, `shortcuts/`                             |
| Navigation UI | Use `components/navigation/graph/` for destinations and routes, `scaffold/` for Skeleton, `chrome/` for page insets and bars, `header/` for overlays and scrolling, `rail/` for the side rail and `floating/` for floating actions. Keep dock and navigation bar implementations in `dock/` and `nav/`. |
| Tab components | Group files under `components/tab/` by responsibility in `import/`, `collection/`, `playback/`, `controls/`, `toolbar/` or `layout/`. Mirror these packages in tests. |
| Domain component trees         | `components/import/`, `components/playlist/`, `components/song/`, and `components/musicbrainz/` — per-domain component packages (dialogs and menus have their own rows above) |
| Core feature packages          | `core/rewind/` (playlist scheduling and generation), `core/youtube/`, `core/backup/`, `core/profiles/`, `core/rescue/`, and `core/coil/` |
| Updater (in-app)               | `updater/` — `models/` (5 .kt), `services/` (2 .kt), `ui/` (`UpdateScreen`, see the Page-level screens row) |
| Shared component files         | Shared controls in `components/ui/` subpackages, media rows in `ui/items/`. Keep feature-specific components with their owners, including `components/player/sheet/`, `components/search/overlay/` and `components/import/`. |
| Playback utilities             | `playback/utils/` (audio helpers, `Shuffler`, `NZikRadio`, `BitmapProvider`, `SessionBitmapLoader`) |
| UI header & sliders            | `components/ui/header/` for header actions and badges, `components/ui/sliders/` for sliders and seek bars. |
| Network layer                  | `core/network/`                                    |
| Services (player, download)    | `playback/services/`, `download/services/`         |
| Dependency injection           | plain constructor injection (no DI framework in the app module); process-lifetime `Application` access goes through the `object Dependencies` service locator in `MainApplication.kt` |
| Navigation (interceptors only — routes are the legacy `NavRoutes` enum + strings; see **Navigation** below) | `core/navigation/` |
| Utilities                      | `utils/` by responsibility. Use `core/settings/` for preference storage and keys, `core/profiles/` for profile helpers, and `components/search/paging/` for shared search pages. |

## File size review

- Use 500 physical lines as a review threshold for handwritten source files, with no hard maximum. Split cohesive responsibilities and keep tightly coupled state together.

## Imports

- Imports at top of file ALWAYS
- NO wildcard imports (`import com.example.*`)
- NO inline fully qualified names (`java.util.List`) unless absolute naming conflict
- Remove unused imports before committing
- Group: stdlib, third-party, project-internal

## Comments

- Comments are the exception, not the rule — the code must read without them first
- Add comments only for complex or non-obvious logic; explain WHY, never WHAT
- Do NOT restate what the code already says
- Single-line `//` is the default; a comment block > 2 lines is a smell — split it or delete it
- No narrative paragraphs, no wall-of-text blocks, no banner/header comments
- Mark TODOs with `// TODO(author): description`
- NEVER use the em dash (—) in comments, code (identifiers, string literals), or text (KDoc, string resources, docs, commit messages), in ANY position, including as a mid-sentence separator (`foo — bar` is forbidden); use the regular hyphen (-), a comma, or a period instead (the em dash shown above is the one forbidden character; the short hyphen remains the default separator everywhere)

```kotlin
// BAD - restates the code
// Increment counter by one
counter++

// GOOD - explains WHY
// Offset by 1 because Room IDs are 1-indexed but list indices are 0-indexed
val adjustedIndex = roomIndex - 1
```

### KDoc — concise only

- Default: one line, no @tags: `/** Fetches song by id. */`
- Multi-line KDoc ONLY for genuinely complex APIs; one short sentence per @tag, never restate the type
- Hard cap: max 3 @tags (one line each) — beyond that, trim until only the non-obvious information remains

```kotlin
// GOOD — one-liner for a self-evident API
/** Marks the videoId as failed for CLIENT_FAILURE_TTL_MS. */

// GOOD — multi-line only when complex, ≤ 3 short @tags
/**
 * Fetches lyrics for a given song from the LRCLIB API.
 *
 * @param songId Unique song identifier
 * @param artistName Artist name for search
 * @param songTitle Song title for search
 */
suspend fun fetchLyrics(songId: String, artistName: String, songTitle: String): LyricsResult
```

### KDoc/comment cleanup (mandatory on touch)

When a diff touches a file whose existing comments/KDoc violate the rules above (wall-of-text block, restated code, over-cap KDoc), trim them in the same commit — minimal trims, no semantic change to the code itself. Do NOT launch a repo-wide comment-cleanup pass on your own initiative — that is a dedicated task, run only on explicit user request.

## Dead Code

- Remove commented-out code blocks
- Remove unused functions, classes, variables, parameters
- If kept for reference, add `// TODO: reason`

## Logging — Timber ONLY

NEVER use `println`, `Log.d`, `System.out`, `e.printStackTrace()`. Use Timber with tags.

> **Sanctioned exception:** `utils/logging/FileLoggingTree.kt` is itself a Timber `Tree` implementation and may use `android.util.Log` internally — do not flag or "fix" it.

```kotlin
import timber.log.Timber

class MyClass {
    fun doSomething() {
        Timber.tag("MyClass").d("Doing something")
    }
}
```

### Logging Levels

- **d** (debug): Development-only diagnostics, stripped in release
- **i** (info): Important lifecycle events (app start, feature used)
- **w** (warn): Recoverable issues (deprecated API, fallback used)
- **e** (error): Unrecoverable failures (API call failed, data corruption)

## Error Handling — runCatching

```kotlin
runCatching {
    riskyOperation()
}.onFailure { e ->
    Timber.tag("MyClass").e(e, "Operation failed")
}
```

NEVER swallow exceptions silently. ALWAYS log with Timber.

## Performance

- Use `NzikDispatchers` named dispatchers only — see **Coroutines & Dispatchers** below (raw `Dispatchers.*` is allowed inside `NzikDispatchers` itself, nowhere else new)
- Use `withContext` to switch between named dispatchers
- Cancel coroutines in `onCleared()` or `DisposableEffect`
- Avoid holding Activity/Context references in long-lived objects
- Route artwork requests through `ImageCacheFactory` and disk mutations through `ProfileArtworkCache`. Reuse the same source revision for presentation and session artwork. Scope replacements to the affected source.
- Reuse `SharedArtworkColors` for palette extraction. Keep the rendered frame until a replacement is presented.
- Schedule crossfade against media position via `CrossfadePositionScheduler`. Artwork prefetch runs independently of the audio trigger.
- Profile startup and rendering performance
- Avoid ANR: never block main thread for >5 seconds

## Coroutines & Dispatchers — NzikDispatchers (MANDATORY)

All named threads/dispatchers in the app come from `NzikDispatchers` (`app.n_zik.android.utils.coroutines`) — the single source of truth for threading (issue #606). NEVER add new raw `Dispatchers.IO` / `Dispatchers.Default` / `Dispatchers.Main` / hand-rolled `Executors.*` usages in app code — use the named entries below.

| Entry point                                            | Threads                       | Use for                                                                                                                        |
| ------------------------------------------------------ | ----------------------------- | ------------------------------------------------------------------------------------------------------------------------------ |
| `NzikDispatchers.UI`                                   | `Dispatchers.Main`            | UI & gestures; the ONLY place to touch ExoPlayer `player.*`                                                                     |
| `NzikDispatchers.PLAYBACK`                             | single `nzik-playback`        | Audio & playback work — single thread guarantees ordering                                                                       |
| `NzikDispatchers.VISUALIZER`                           | single `nzik-visualizer`      | Visualizer FFT capture — serializes access to the native `Visualizer` (shared per sessionId)                                    |
| `NzikDispatchers.MEDIA`                                | pool of 2 `nzik-media-*`      | CPU-bound media work: queue conversion at playback start, palette extraction, LRC/TTML parsing, bitmap circling, challenge JSON parsing |
| `NzikDispatchers.DATA`                                 | `Dispatchers.IO`              | Network & disk IO: album art, song info, DB changes, downloads                                                                  |
| `NzikDispatchers.ROOM_QUERY_EXECUTOR` / `ROOM_TX_EXECUTOR` | 4-thread `nzik-room-query-*` / `nzik-room-tx-*` | Pass to Room's `queryExecutor` / `transactionExecutor` — same off-main behavior as Room's default, visible by name in ANR/profiler traces |

Rules:

- Fire-and-forget scopes (deliberately never cancelled): build them with `NzikDispatchers.fireAndForget(dispatcher)` (or the `CoroutineContext` overload) — it adds a `SupervisorJob` + a Timber `CoroutineExceptionHandler`, so one exception can no longer cancel siblings or crash the process. The helper NEVER cancels the scope: callers that used to cancel their scope keep doing so on the returned `CoroutineScope`
- NEVER use a bare `Job()` for a scope that must survive individual failures (fire-and-forget / process-lifetime scopes): with a plain `Job`, one unhandled exception cancels the whole scope and its siblings — `SupervisorJob` is the only correct cancellation root here (the `fireAndForget` helpers provide it; if assembling a context by hand, use `SupervisorJob()` + `CoroutineName` for traceability)
- When the scope's context already carries a parent `Job` that must stay the cancellation root (e.g. a lifecycle-scoped child), use the `CoroutineContext` overload — it keeps that Job as the cancellation root and only adds a `SupervisorJob` when the context carries no Job
- NEVER cancel process-lifetime scopes from component lifecycle code (`onDestroy()` of an Activity/Service) — same reason as the executor rule above
- `NzikDispatchers` is a process-lifetime singleton with daemon threads — NEVER `shutdown()` its executors or close them from an `onDestroy()`/service scope: that kills the pools for the rest of the process
- Use `withContext(NzikDispatchers.X)` to move work between named dispatchers. `NzikDispatchers.UI.immediate` may preserve immediate main-thread behavior when needed. Cancel regular coroutines in `onCleared()` or `DisposableEffect`.
- Flow collection off the main thread: `collectAsStateWithLifecycle(..., context = NzikDispatchers.DATA)` is the established pattern — use it, do not collect on `UI`
- Unit tests may still use `Dispatchers.setMain()`/`Dispatchers.resetMain()`; the established test style is `runBlocking` (see Testing)

## UI — Jetpack Compose + Material 3

- All UI in Jetpack Compose (no XML layouts)
- Use the existing theming system. Dynamic palettes live in `app.n_zik.android.ui.styling.ColorPalette`, animation in `app.n_zik.android.components.theme.AnimatedAppearance`, palette enums in `app.n_zik.android.enums.appearance`, and typography in `app.n_zik.android.ui.styling.Typography`.
- Animations under 300ms for snappy feel
- Use `Modifier` for styling, chain for multiple effects
- Keep composables small (single responsibility)

### BottomSheet Animation

When dismissing a `CustomModalBottomSheet` manually, orchestrate hide animation BEFORE changing state:

```kotlin
// CORRECT
val scope = rememberCoroutineScope()
scope.launch {
    if (sheetState.isVisible) sheetState.hide()
    showSheet = false // Only AFTER animation
}

// INCORRECT — causes sudden disappearance
onDismiss = { showSheet = false }
```

## Accessibility

- All images/icons must have `contentDescription`
- Use semantic properties in Compose
- Maintain WCAG AA contrast ratios (4.5:1 text, 3:1 large text)
- Minimum touch target: 48dp
- Test with TalkBack when possible
- If accessibility violation detected → HALT, fix before continuing

## Database

NEVER edit schema without explicit instruction. Never add, remove, or rename columns, tables, or constraints.

### Room Patterns

- Table naming: **singular** (`Song`, `Playlist`) — entity table names are singular
- DAO suffix: **`*Table`** (`SongTable`, `PlaylistTable`) — 12 DAO interfaces, none named `*Dao`
- DAOs carry `@RewriteQueriesToDropUnusedColumns` (all 12 existing) — new DAOs must carry it
- Use `@Insert(onConflict = OnConflictStrategy.IGNORE)` for insert-or-ignore
- Use `@Upsert` for insert-or-update
- Use `@Query` with `Flow<T>` for reactive queries
- Use `Database.transaction` or a DAO `@Transaction` for atomic writes. `Database.asyncTransaction` queues suspend callbacks in submission order and retries SQLite lock failures up to three attempts. Use `Database.awaitWriteBatch` and keep dependent cache, file, or command dispatch work in the same callback when it must finish before the next queued batch.
- All DAO methods `suspend` (except Flow-returning queries)
- Migration testing required before reporting — frozen schema JSON fixtures live in `ComposeN-Zik/src/test/resources/schemas/app.n_zik.android.core.database.DatabaseInitializer/` (40-42.json, used by the `From*To*MigrationTest` suite); the LIVE Room export directory is `ComposeN-Zik/schemas/` (`schemaDirectory`) — new version JSONs land there after a DB change (the `app.n_zik.android.core.database.DatabaseInitializer/` dir now holds 1–43.json complete, incl. the once-missing `33.json`; three extra historical export dirs also exist — `database.MusicDatabase/23.json`, `database.MusicDatabaseConstructor/23.json` and `app.n_zik.android.core.database.legacy.DatabaseInitializer/` (versions 1–27.json) — do NOT clean or regenerate any of them without the user)

### Migration Safety

- **CRITICAL — `fallbackToDestructiveMigration()` is configured in the `DatabaseInitializer.kt` builder:** if a version bump lands without a complete migration chain, Room **silently drops all user data** (no error, no crash). A DB version bump without a valid migration from every reachable previous version = data loss for every user — HALT and flag it to the user before shipping; do NOT "clean up" the `fallbackToDestructiveMigration()` call without explicit instruction
- Always backup test database before migration testing
- Test migration with realistic data volumes
- If migration fails → HALT, do NOT commit, report to user
- Never modify an already-deployed migration — create a new one

## KMP (Kotlin Multiplatform)

- `commonMain` for shared logic
- `androidMain` for Android-specific code
- Use `expect/actual` declarations in correct source sets
- Never add Android-specific imports in commonMain
- Platform-specific features go in their respective source sets

## Network Resilience

- Handle `UnknownHostException` (network down) — the exception actually handled across the new code
- Implement retry with exponential backoff for transient failures
- Cache responses where appropriate
- Show user-friendly error for offline state

## Testing Conventions

- Test method names are backtick descriptive sentences (`` fun `shuffle should return list of same size`() ``) — match this style
- **Off-main tests** (name suffix `*OffMainTest`): assert that offloaded work actually lands on a named `NzikDispatchers` thread (thread-name prefix assertion, e.g. `nzik-media-`). Any new work moved off the main thread gets one — this is the verification pillar of issue #606
- Put new tests in the package that mirrors the source (see rules/BUILD.md).

## Compose UI Testing

- Compose `createComposeRule()` tests run under the **JUnit 4 vintage engine** (Robolectric) — write them JUnit 4 even though the module uses the JUnit Platform/JUnit 5 everywhere else
- Robolectric harness — do NOT "clean up" these without understanding: `src/test/resources/robolectric.properties` forces `application=android.app.Application` (because `MainApplication.onCreate()` touches `AndroidKeyStore`, absent on the JVM), and `ComposeN-Zik/src/debug/AndroidManifest.xml` declares `androidx.activity.ComponentActivity` as a Robolectric PR #4736 workaround for `createComposeRule()`
- Use `createComposeRule()` for Compose tests
- Test state changes with `onNodeWithTag` / `onNodeWithText`
- Use `SemanticsMatcher` for accessibility checks
- Test theme/color changes with `CompositionLocalProvider`

```kotlin
import androidx.compose.ui.test.junit4.createComposeRule

class LyricsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lyricsDisplay() {
        composeRule.setContent { LyricsScreen(lyrics = testLyrics) }
        composeRule.onNodeWithText("Verse 1").assertIsDisplayed()
    }
}
```

## Navigation

- Routes are a legacy `enum class NavRoutes` (`app/n_zik/android/enums/navigation/NavRoutes.kt`) plus string route helpers (e.g. `rewindDeckRoute(year, month)` in `MainActivity`) — no sealed route class exists; do NOT invent one without explicit instruction
- `core/navigation/` holds interceptors (e.g. `MiniPlayerQueueInterceptor`), NOT route definitions
- No deep links without validation

## Translations (Crowdin)

- Source strings live in thematic XML files under `ComposeN-Zik/src/androidMain/localization/source/`. Use the feature's file for feature-specific copy and shared files for reusable text
- Manage translated values in Crowdin. Structural changes in `localization/translations/` may move unchanged values or remove dead keys across all locales. Direct placeholder corrections require explicit approval.
- If a Crowdin sync commit/PR appears (bot-authored, touches only Crowdin-managed localized XML or Fastlane listing exports), it is exempt from the full BMAD workflow and from code review — merge as-is after a diff sanity check (human commit approval from AGENTS.md still applies: show the diff, ask before merging/committing)
- Adding a NEW string key: add it to the appropriate source XML only; Crowdin will propagate it to other locales automatically
- Removing a string key: check code usage, runtime lookups, and published Bridge identities first. Preserve published keys. For unused and unpublished keys, remove the element from its source XML and corresponding localized XML files so no stale copy lingers in a locale
- Never assume a translated string is wrong because it "reads oddly" in English — flag it to the user/translation team instead of editing it directly

## Dependency Injection

- Follow existing DI patterns in the codebase
- Plain constructor injection (no DI framework is applied in the app module)
- The one sanctioned service locator is `object Dependencies` (`MainApplication.kt`) — use it for the process-lifetime `Application` reference; do NOT add new entries to it without the user
