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
