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
