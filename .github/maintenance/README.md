# Mobile maintenance checks

From the Mobile root, after the normal Android setup (initialized submodules,
release notes, SDK and JDK 21 on PATH), run:

```sh
python -B .github/scripts/check_maintenance.py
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
- Physical lines count LF and CRLF, including an unterminated last line.
  Review files from line 501 onward. Exactly 500 lines is accepted.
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
python -B .github/scripts/check_organization.py
python -B .github/scripts/check_maintenance.py --organization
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
- `summary.uiRoots` counts conventional screen and ViewModel locations, including
  existing `ui/screens` domains. The tracked `organization.json` here records
  individual domain UI and historical test exceptions as [kind, exact path,
  reason]. Only matching declarations consume an entry. Review `stale` and
  justify any changes separately. New files never inherit a filename exemption.
