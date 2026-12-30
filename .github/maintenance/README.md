# Mobile maintenance checks

From the Mobile root, after the normal Android setup (initialized submodules,
release notes, SDK and JDK 21 on PATH), run:

```sh
python -B .github/scripts/maintenance/check_maintenance.py
```

Use Python 3.10 or later. Run one check at a time. The wrapper resolves two
standalone CLI jars pinned in the version catalog and runs Debug Android Lint
with one Gradle worker. The script runs Detekt and ktlint sequentially on a
temporary copy under `build/maintenance/`. It never formats or deletes sources.
Ordinary assembly has no dependency on the analysis tools.

## Reading the result

- Exit 0 means no new candidates. Exit 1 means new candidates need review.
  Exit 2 means incomplete analysis. Fix missing tools, submodules, build
  errors or reports before interpreting results.
- Read `build/maintenance/report.json` for relative paths, lines and known and
  new candidates. Raw XML and CLI logs stay next to the report.
  Detekt diagnostics include best-effort enclosing declarations. The check
  compares file counts from each pinned CLI log with the staged inventory
  and checks a probe in the same run. Checkstyle alone omits clean files.
  The temporary copy escapes bare calls to the private test helper `context()`
  in two Auto test files, leaving strings and comments unchanged.
- The file size check excludes Kotlin import directives. Package declarations,
  blank lines, comments and the final unterminated line still count. Exactly
  500 lines is accepted. The report points to the original location of the
  501st counted line. Detekt and ktlint retain physical line numbers.
- Git provides tracked working files and non-ignored untracked Kotlin files
  in Mobile and its initialized submodules, including extensions and tests.
  Output directories before the source tree are excluded. Kotlin packages
  named build or generated under src are included. Missing sparse checkout
  sources require a full checkout.
- ktlint checks unused imports. Detekt checks parameters, private functions
  and properties (including private constants). These are syntax checks.
  They cannot establish all callers across modules, reflection, delegated
  properties, Android callbacks, Room code generation or serialization.
  Check aliases and test-only references before removing any declaration.
  Preserve public APIs and historical keys such as `blurDarkenFactorKey`.
- Android Lint checks Debug unused resources including Android dependencies. JVM-only extensions are covered by the Kotlin scans. Inspect
  dynamic lookups and other variants before acting. Crowdin translation
  gaps, upstream version differences, disabled YouTube Music sync, native
  Auto More and the fixed Auto accent are outside these checks.

## Maintaining the reference

Review new rows against code, callers and contracts. Fix regressions first.
For a reviewed exception add a JSON array containing the exact rule, path,
message and a non-empty reason to `reference.json`. Each entry accepts
one occurrence. Line numbers are intentionally excluded so inserting lines
does not create noise. The report lists unconsumed
entries under `stale` without changing the exit status. Remove obsolete
entries when fixing an issue. Review
the reference diff separately, then rerun the command and script tests.
No run updates the reference.

## Kotlin method complexity

The default command runs Detekt's `CyclomaticComplexMethod` with an inclusive
threshold of 15, using the same staged sources, pinned CLI and coverage checks.
A probe must score exactly 15. Missing evidence, a malformed score or an
ambiguous declaration makes the run incomplete (exit 2). A new method scoring
15 or more or an increase above a reviewed ceiling fails the check (exit 1).
This is a conservative local guard. CodeFactor and the separate lexical
optimization inventory count decisions differently.

The guard compares the methods Detekt reports. In Detekt 1.23.8 a companion
object and a named object in the same class can produce separate findings.
A method in an anonymous object assigned to a property can go unreported.
Review those methods directly. The file count and probe verify that the
scan ran but cannot guarantee coverage of every declaration.

Each complexity row in `report.json` includes the path, physical line, method,
signature, current `score` and `previousCeiling` (null for a new declaration).
The version 1 `complexity.json` reference stores only high legacy scores as
`[path, method, signature, ceiling]`. The signature hashes the enclosing
declarations and tokens from `fun` through the parameter list, including any
extension receiver. Line shifts and formatting do not need a new ceiling.
Moving or copying code to another path, owner or overload requires review.
The comparison uses no Git history and works with shallow checkouts.

Review `staleComplexity` separately. A smaller score passes and suggests
tightening the ceiling to the reported value. A null score means that exact
declaration no longer appears at or above 15. Check for a removal, rename or
improvement before deleting its entry. Review reference diffs against the
original and current code, simplify regressions and rerun Maintenance and its
script tests. Never regenerate ceilings from a candidate report.

## Optional Kotlin organization inventory

Run either command from Mobile with initialized submodules.

```sh
python -B .github/scripts/maintenance/check_organization.py
python -B .github/scripts/maintenance/check_maintenance.py --organization
```

The first command needs only Git and Python 3.10+. The second runs the inventory
before normal maintenance, sequentially. Findings and stale entries are advisory
(exit 0 standalone). Incomplete input or invalid configuration exits 2. A completed
combined run keeps the maintenance exit code and its separate `report.json`.
Neither command updates an exception list or changes CI enforcement.

Read the ignored `build/maintenance/organization.json` only after a successful
inventory. The report lists each eligible path once under `files`, with Gradle
module and source set totals in `summary`. The same Git walker excludes ignored
untracked paths and skips output directories before `src`. The latter appear
under `excluded`. Missing indexed Kotlin files, missing modules and unreadable
sources invalidate the inventory. Keep the module map aligned with
`settings.gradle.kts`, including `extensions/innertube` as `:oldtube`.
The BetterLyrics, DiscordRPC and Next-Visualizer submodules each use their
own `app.n_zik.android.<module>` namespace. Use the Gradle module and source
set to distinguish library classes from Android app code.

- `discrepancies` compares the declared package to directory segments below
  `src/<set>/kotlin` or `java` and reports missing declarations. Check the
  source before acting. The scanner uses lexical patterns, with limited support
  for nested comments, escaped names and unusual multiline declarations.
- `review` needs human judgment. Unknown roots and namespaces, non-app imports
  of app packages, screen and ViewModel filenames, test packages absent from
  production in the same module, shared filenames and identical nonempty bytes
  (SHA-256) are leads. Related paths are samples based on imports and names.
  Source sets containing "test" are treated as tests. This is not a Gradle
  dependency graph or a proof of duplication, dead code or necessary moves.
- `summary.uiRoots` counts screen and ViewModel locations by `feature/<domain>`
  for packages with a `screen` segment. The tracked `organization.json`
  records individual domain UI and historical test exceptions as [kind,
  exact path, reason]. Only matching declarations consume an entry. Review `stale` and
  justify any changes separately. New files never inherit a filename exemption.

### Repository layout

The same commands include all Git-visible file types and physical directories in
the checkout and initialized gitlinks. Read `layout.files` and `layout.directories`
(paths relative to Mobile, including the root dot). Git metadata, ignored
untracked paths and build, generated, .gradle and .kotlin outputs before src
are outside scope. Links are leaves. Missing indexed inputs or unsafe Kotlin
links invalidate coverage. Non-source binaries are inventoried by path only.
`directFiles` and `childDirectories` count immediate eligible children.
`totalFiles` includes descendants. Only a physical directory without any entries
has empty set, even when filters hide all children.

`summary.layout` counts paths and reports separate per-rule totals for
`layout.review` and `layout.known`. Each known entry retains the original
evidence and adds `knownReason`. Inspect
location before considering cleanup. Conventional roots, namespaces, tooling,
resources, localization, schemas, assets and release trees retain counts without
package cleanup suggestions. Other leaves with one file and directories with
30 or more direct files are review prompts. Unknown root files are leads.
Production files directly under app/n_zik/android are reviewed separately
except for MainActivity and MainApplication.
Within a module and source root, variants ignore case and punctuation (-_. and
space), and parallel nonempty trees share two trailing segments, such as
`header/actions/` under different features. Standalone app enums outside
domain `options/` folders or retained `enums/` packages are review leads. Uppercase package
segments like onDevice, generic buckets, utilities or enums, Home filenames
under quickpicks and shared production filename prefixes matching a folder
are naming or ownership clues. Test counterparts use same-module production
stems. Literal settings mappings and selected old paths in Gradle, workflow,
Crowdin and ignore files are lexical checks that cannot resolve dynamic DSLs.
No lead proves a move is necessary.

Review parallel trees using their module, source root and actual contents.
A matching folder suffix alone cannot establish duplicate code. Inspect
shared Kotlin or Java filenames and immediate subdirectories. Check the
package exceptions and stale entries separately.

Run the suites sequentially before regenerating the report.

~~~sh
python -B -m unittest discover -s .github/tests/maintenance -p "test_maintenance*.py"
python -B -m unittest discover -s .github/tests/maintenance -p "test_organization*.py"
python -B .github/scripts/maintenance/check_organization.py
~~~

### Offline architecture browser

Open `build/maintenance/organization.html` locally after a successful inventory.
Both reports must be ignored regular files under the real build directory.
An unsafe destination aborts before replacing the pair. Disregard previous
reports after any failure (exit 2). The page embeds the snapshot and needs
JavaScript, with no server, network or installation.

Expand a folder to see its immediate subfolders and files together. Counts
include eligible descendants across Git boundaries. Compare the module totals
(Gradle ownership, with root for unmapped paths) with the Git repository totals
(each nested checkout counted separately, including its own root).
Search by path and combine decision, action and structure filters. Ancestors stay
visible for context. Restore clears filters and returns to the previous expansion.
The folder selector limits results to the selected directory and its descendants,
retaining the search text and other filters. Expand related paths to inspect evidence.

The JSON `architecture.nodes` index starts at `.`. Each child has one parent.
`mixed` ranks folders containing both files and folders by direct file count.
`wide` ranks all parents by immediate folder count. Both include namespace and
protected roots. Neither ranking recommends changing a path.

- Preserve takes priority for protected locations, links and accepted files.
  The original diagnostics remain in the separate inventory sections.
- Known explains accepted overlaps. Independent findings may still apply.
  Ordinary indicates no finding. Neither guarantees correctness.
- Review entries point to `architecture.findings` by zero-based evidence index.
  Compare paths and package ownership before moving files. Check spelling
  variants and shared Kotlin names before renaming. Compare parallel trees,
  split features and identical Kotlin files before grouping or merging.
  Delete review applies only to physically empty directories flagged by the
  layout check. Inspect covers other clues. Check runtime, generated and
  external references separately. Missing static references never prove disuse.
## Reviewed Android inventory at cd1d9b7056

The numbers below refer to the 76 UnusedParameter entries in baseline order.
The other 18 entries comprise one import, seven iteration variables and ten
Android resources. Keep reviewing new candidates independently.

### Corrected behavior and import

- ChipsViewport keeps one unit.offset import for constraints.offset. The second
  identical import was redundant.
- 4 HeaderWithIcon applies the caller modifier before root Row padding.
  HeaderTest measures the outer width including that padding.
- 21-23 GenericYtmSections calls onAlbumClick, onArtistClick or onPlaylistClick
  with item.key. GenericYtmSectionsItemSizesTest checks each dispatch and
  absence of direct navigation. Long press still opens the corresponding menu.
- 40 and 42 KaraokeLyricsView sends lyricsSizeAnimate to KaraokeLyricRow.
  KaraokeLineTiming keeps backing vocals at 0.85 and zooms active or finishing
  main lines to 1.08 only when enabled. LyricsTextPainter uses 1.08/0.92 for
  current/other synced lines when enabled and 1 otherwise. LyricsScreen retains
  the false default. Word drawing and opacity have separate inputs.

### Removed inputs and forwarding

| IDs | Symbols and evidence |
| --- | --- |
| 1-3 | headerScrollOpacity uses offset and range. Status inset still clips the header. Skeleton rendered no miniPlayer slot. Rewind and library destinations with direct slots retain theirs. autoSyncToolbutton uses messageId and syncAction without reading preferenceKey. |
| 5-9 | IconInfo ignored spacer. AlbumItem and ArtistItem size their containers in Dp. Only the Innertube AlbumItem overload ignored showAuthors. Local and text cards retain it. MusicAnimation ignored show. |
| 10-14 | PlaylistItem preview and remote cards use Dp. isEditable never reached the badge decision, which calls canEditPlaylistMembership. Remote hearts use isBookmarkedResolved, while preview and icon variants still consume isYoutubePlaylist. SeekBarColored paints barColor and backgroundColor. Its color input only supplied the unused scrubberColor default. |
| 15-19, 24-28 | HomeScreen had no onPlaylistUrl dispatch. YtmSectionItems and GenericYtmSections use the rail width and card Dp, with separate song sizing in ChartsSection. MyTopSection, RewindSection, NewAlbumsOfYourArtistsSection, RelatedAlbumsSection and SimilarArtistsSection own their title layouts without sectionTextModifier. |
| 20, 29-31 | OnDeviceSong and HomeSongs omitted buttons and HomeSongs omitted matchButton. HomeSongsScreen owns the toolbar and matching action. ArtistScreen used its own modifiers. |
| 33-36 | ImportSongsFromServices.init passes playlistIdForMatch and source to importPlaylistService. playlistName never reached it. LocalPlaylistSongs received an empty onDelete while LocalPlaylistDeletionAction owns deletion. PlaylistScreen keeps browseId, scope and params without maxDepth. LyricsScreen computes font size from orientation and preferences without the supplied size. |
| 37-39, 41, 43-44 | KaraokeLyricsView used neither outline nor palette mode. Neither timed view consumed landscape or trailingContent. LyricsScreen keeps its own landscape and overlay logic. |
| 45-49, 68 | GetSeekBar uses playback time and duration. Buffering still reaches transport controls. AudioDeviceMenu ignored onDismiss. PlayerMenu ignored onMatchingSong and disableScrollingText. Thumbnail ignored onMaximize. Static waves ignore audioSessionId. The dynamic wave path still reads the player session. |
| 50-54 | ControlsEssential ignored position and mediaId. InfoAlbumAndArtistEssential reads individual metadata fields without media. ControlsModern ignored position and isGradientBackgroundEnabled. Timeline position, Essential gradient and actionBubbles are independent. |
| 55-58 | Podcast loads by browseId without params or maxDepth. rewindCollageFrame uses shape and settings without color. ItemsList received an empty headerContent. |
| 59-65, 67 | SearchResultScreen ignored onSearchAgain. SearchScreen ignored onDismiss and onViewPlaylist. LocalSongSearch ignored onAction1 through onAction4. The parent owns tab selection. SettingsScreen had no miniPlayer consumer. |
| 69-70 | AutoMediaItemMapper.browsableMediaItem uses the supplied ID. Artist and album builders form it from parentId and id, independently of path and searchPath. Song paths and cancellable artwork stay separate. InnerTubeXPlayer.playerResponseForPlayback ignored connectivityManager. Network scope checks and session retries remain with callers. |

### Retained contracts and exclusions

- 32 addToYtPlaylist.position and 74-75 Innertube.registerPlayback.clientName
  and cpn are public named arguments. Keep callers compatible.
- 66 DiscordRpcPreviewCard.tick changes a Compose input to invalidate its
  preview. 73 playbackField.owner binds the reified fixture type.
- 71-72 UpdateScreen.navController and ChangelogCard.colorPaletteMode belong
  to the excluded updater interface. 76 DiscordRpcConnection.clearActivity.status
  belongs to the independently versioned DiscordRPC submodule.

### Iteration false positives

HomeWorkCoordinator.loadHomeFeedAttempts uses index to advance a bounded retry
loop. CreatorGitHubPublisher uses attempt in ensureCreatorThemeStoreFork
for the same purpose. BridgePlayerSource.start consumes
request and check from two channels. ScreenEdgeFloatingActionTest and
PlayerInfoRailGeometryScenarios advance one animation step per frame.
The loop bodies do not need to inspect the element value.

### Protected Android resources

Raw lint.xml and the organization inventory retain full coverage. report.json
lists matching UnusedResources diagnostics separately in reviewedResources
with a count in summary. Matching requires the exact app resource type and
name under ComposeN-Zik/src/androidMain/res or ComposeN-Zik/src/main/res,
including density variants. Other modules and homonymous types remain visible.

- Preserve drawable.query_stats, raw.ayp_youtube_player and
  drawable.ic_banner_foreground. A static lookup misses URI-based consumers
  such as PersistentQueueArtwork, which resolves names with getIdentifier.
- Preserve color.ic_launcher_foreground, color.ic_banner_background and
  color.ic_launcher_background separately from the active drawable layers and
  dark window background. The manifest references mipmap.ic_launcher and
  mipmap.ic_banner.
- Preserve mipmap.ic_launcher_round, mipmap.ic_channel and both mipmap layers
  ic_channel_background and ic_channel_foreground. The adaptive channel XML
  references both layers. These protections express a retention decision,
  without claiming runtime use of every variant.

### Organization decisions

VisualizerSettingsMenu belongs with player menus. Bar visibility and insets
belong to design/layout, modifier extensions to layout/modifiers, composition
and transitions to state/effects, typography and Monet to styling and scrolling
to collection/scroll. Auto access, artwork, mapping and selection each own
their production and test packages directly under automotive.

Keep isolated test mirrors visible, including utils, painters, database and
lyrics. Preserve Room, serialized enum and Bridge identities. HomeShortcutConfigTest,
ThemeCollectionArchiveTest, ThemeStoreCatalogTest and From46To47MigrationTest
cross owners. Public PageHelper and LastFmAuthUtils can have external callers.
A single-file leaf or parallel tree alone does not establish a misplaced file.

### Organization review decisions

The explorer opens with pending findings. Filter by **known** for reviewed
paths and reasons. A parent path can have both known and pending evidence.
The summary separates pending, reviewed and staleDecisions. Package
discrepancies remain independent. Old decisions never remove files from the tree.

Each row of `organization-decisions.json` contains a rule, first path,
evidence fingerprint and reason. Only reviewed advisory rules qualify.
The fingerprint covers the complete finding, related paths, the members of
affected folders and normalized Kotlin contents. It ignores CRLF differences.
Renames, edits and membership changes invalidate the matching decision.
An obsolete decision is listed separately even if the original signal
disappeared. Inspect the new evidence before removing or replacing the old row.
Use the fingerprint on the pending row in organization.json only after review.
Never bulk-accept a new inventory. Toast sources and tests now share the
`design/toast` package. When a package moves, verify that reversing the rename
recovers the original evidence fingerprint before renewing a decision.

## Phase 3 / Offline optimization inventory

Run from Mobile with Git, initialized submodules and Python 3.10+.
No Gradle, device, server or dependency downloads are involved. Run sequentially.
The optional offline UI test uses Node.js when installed and checks the emitted
JavaScript with a minimal DOM. The inventory itself requires only Python and Git.
JSON inputs allow up to 64 nested objects or arrays.
Each module needs production Kotlin sources. Prior reports need complete module
and source counts, unique file paths and valid file hashes. An interrupted write
attempts to restore both outputs and preserves backups if recovery fails.

~~~sh
python -B -m unittest discover -s .github/tests/maintenance
python -B .github/scripts/maintenance/check_optimization.py
python -B .github/scripts/maintenance/check_optimization.py --previous build/maintenance/optimization.json
~~~

Open the ignored build/maintenance/optimization.html locally with JavaScript.
It contains the entire optimization.json snapshot. Search by rule, owner, path
or fingerprint. Combine category, module, source, priority, decision and change filters.
Show more advances by 80 groups. All findings are advisory (exit 0).
Exit 2 means incomplete input or output. Earlier reports may still be present.
Use only the last successful pair. The scanner stages both outputs and restores
the old pair on replacement errors. If restoration fails, the error identifies
the directory containing recovery copies. Keep a separate copy for long-term comparisons.

Coverage follows the Kotlin Git walker above, including local nonignored files,
all nine mapped modules and separate test scopes. Unmapped paths fail the scan.
Excluded counts cover Git-visible Kotlin outputs before src. Git ignores other
untracked outputs entirely. Revisions and dirty flags identify each checkout.
No CI, maintenance reference or organization decisions change. Preserve Crowdin,
resources, Fastlane, Updater, Room identities, disabled YTM sync, native More,
the fixed Auto accent, the pinned InnertubeX revision and accepted 500-line files.
A separate runtime cost can still warrant measurement in the same component.

### Evidence and decisions

- Function bodies need 32 tokens and ten distinct tokens. Local val/var renaming
  can expose near copies. Strings, characters and numbers retain their values.
  For fragments the scanner selects 48-token windows with twelve distinct
  tokens by a sliding minimum over 16 positions. Overlapping windows for the same
  participants use one representative. Exact function copies take precedence.
  Compose and business fragments are indexed separately. Production and test
  matches never share a group.
- Constant literals need five characters including quotes. Other probes cover
  equal braced if/else arms, single forwarding calls and 12 or more decisions
  (if, loops, catch, boolean short circuit and Elvis). Check API ownership first.
- Function-local rules look for two matching collectors, database, network or
  resolver calls, traversal inside loops, allocation chains, cache declarations,
  independent scopes, listeners, blocking operations, full reads, refreshes,
  pagination, retries, preloads, widget updates and Auto refreshes. Compose
  probes inspect transforms, effect keys, lazy keys, animations and artwork.
  High priority means production nested scans, loop queries, repeated requests,
  resolution or queue preparation before start. Queue checks use the same
  lexical parent. Repeat probes separate named event callbacks and direct
  opposite branches. Lazy sequence chains suppress intermediate allocation
  hints while keeping potential nested traversal evidence. Test rows come last.
- Review queue caps and Unlimited separately. In CollectionPlaybackSelection,
  forcePlay precedes MEDIA preparation. Unlimited becomes a null limit. Check
  selected item, remainder and publication separately. Crossfade diagnostics
  lack a tap timestamp. Queue search, UI publication and first audio are
  different events. Behavioral tests alone cannot time them.
- These lexical checks skip comments and treat literals as opaque. Nested
  interpolation, complex generics, anonymous functions, expression continuations,
  aliases, inferred receivers and callback execution order can escape or confuse
  matching. Name matches cannot prove threading, recomposition, key stability,
  bounds, leaks, duplicate parameters, hot paths or regressions. Confirm actual
  behavior separately. No finding is automatically marked confirmed.

After individual review, append an object to optimization-decisions.json using
the exact rule, fingerprint and a nonempty reason. Use status `fix` for
a confirmed defect, `measure` when runtime evidence is missing, and
`justified` for an intentional pattern. Older entries without status count
as justified. Unreviewed and changed evidence remains `pending`. The explorer
opens on fixes first, then pending reviews, then measurements, or all entries
when only justified rows remain. Test observations stay separate from
production through the source filter. A measurement request is not a result.

Search for "Static test triage" to isolate the original fixture classifications.
The probes refer to the file and can include other functions. Review repeated
test helpers against their owners, resource lifetimes and independent assertions.
A deliberate fixture may be justified without making a timing claim. Keep
production latency, allocation and device rendering questions under `measure`
until a representative trace or benchmark answers the recorded question.
A clean review queue can therefore coexist with outstanding measurements.

The ID covers the rule,
evidence and participant paths, owners and token positions. The fingerprint
also covers every participant file normalized for CRLF. Changed membership,
moves or edits reopen evidence. Review stale records manually. The previous
report matches fingerprints for new, continuing and resolved groups separately
from pending or justified status. Resolved means absent, with no speed claim.

### Optional measurements

Collect samples separately and pass --metrics build/maintenance/samples.json.
Use one revision per side and nonnegative finite samples. For example, synthetic
data for first audio could look like this.

~~~json
{
  "before": [{"revision":"abc1234","scenario":"first-audio","device":"Pixel 8 API 35",
    "build":"release64","conditions":"cold cache, 5000 tracks, Unlimited",
    "metric":"tap-to-audio","unit":"ms","samples":[130,150]}],
  "after": [{"revision":"def5678","scenario":"first-audio","device":"Pixel 8 API 35",
    "build":"release64","conditions":"cold cache, 5000 tracks, Unlimited",
    "metric":"tap-to-audio","unit":"ms","samples":[120,140]}]
}
~~~

Scenario names are cold-start, scrolling, memory, first-audio, large-queue,
capped and unlimited. Hold device, build, data conditions, metric and unit
constant. Record cache state, collection size and queue limit. Matching rows
pool samples. Compare counts, medians and after minus before. Unmatched rows
remain incomparable. Missing scenarios remain gaps. No samples means unmeasured.
