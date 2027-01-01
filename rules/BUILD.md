# Build & Test Rules

**Version:** 1.18.2 | **Last updated:** 2027-01-01

## Gradle Version Catalog

Use `N-Zik/gradle/libs.versions.toml` references. NEVER hardcode versions.

```kotlin
// GOOD
implementation(libs.timber)
implementation(libs.room)

// BAD
implementation("com.jakewharton.timber:timber:5.0.1")
```

If a needed library isn't in the catalog → HALT and ask user before adding to `libs.versions.toml`.

## Build Commands

```bash
./gradlew :ComposeN-Zik:assembleDebug          # Debug build (primary)
./gradlew :ComposeN-Zik:assembleFoss           # FOSS build
./gradlew :ComposeN-Zik:assembleBeta64         # Beta build (64-bit ABIs only)
./gradlew :ComposeN-Zik:test                   # All tests
./gradlew :ComposeN-Zik:testDebugUnitTest --tests "app.n_zik.android.playback.utils.ShufflerTest"
./gradlew clean :ComposeN-Zik:assembleDebug    # Clean + debug
```

> **Windows:** use `gradlew.bat` instead of `./gradlew` (e.g. `gradlew.bat :ComposeN-Zik:assembleDebug`).
> **CWD:** all `gradlew` and `git` commands run from the repo root `N-Zik/` - the parent workspace has its own Git history and hosts the shared BMad files.

## Java Process Cleanup

- Track the Java processes used for task builds and tests, including Gradle and Kotlin daemons. Identify them by PID and confirm ownership using the build working directory in the daemon log or the process parent chain.
- At the end of every task, after builds and tests finish, stop the task's dedicated Java processes and verify their PIDs have exited. Clean them up after failed or cancelled tasks too.
- Leave IDE Java processes, shared daemons, and processes used by other tasks running. Stop only verified task PIDs and avoid global commands such as `gradlew --stop` or killing Java by process name when tasks run in parallel.

## Android Emulator Cleanup

- Record the ADB serial of each emulator started for the task. As soon as verification no longer needs it, including after failure or cancellation, shut it down with `adb -s <serial> emu kill` and verify that its instance has exited.
- Leave shared emulators and emulators started by the user or other tasks running. Preserve pre-existing AVD definitions, installed apps and data when shutting down an instance started for this task.
- If the task created a disposable AVD, delete it with `avdmanager delete avd -n <name>` after shutdown. Verify its absence from `emulator -list-avds` and verify its registered files and data directory are gone. Keep a disposable AVD only when requested as a deliverable.

## Verification

ALWAYS verify changes compile before reporting. If build fails:

1. Read error messages
2. Fix the first error (often cascading)
3. Rebuild
4. **HALT after 3 failed attempts** - report to user with full error log (the 3-attempt counter is per autonomous cycle - it resets when the user gives a new explicit direction after a HALT)

```
BUILD FAILURE ESCALATION:
Attempt 1 → Fix obvious issue → Rebuild
Attempt 2 → Research error → Fix → Rebuild
Attempt 3 → HALT → Report to user with error log
```

### Release version reference

For each stable Android release, update the [version table](../Updater/README.md). Insert the newest version at the top, use the Android version code from the release tag, and link the release and its numbered updater changelog. If the tag and published version differ, use the published APK manifest for the version code.

### Done.txt Format

File: `N-Zik/assets/notes/Done.txt` - repo root (NOT an Android `assets/` source set); same folder holds `Changelog_Template.txt`

When committing, update `Done.txt` using its own template (`Changelog_Template.txt` in same folder):

```
<keyword>(<scope>): <short summary> (issue ref)
  - Technical detail 1
  - Technical detail 2
```

Include full issue link (use `issue https://...` to avoid auto-closing).
Entries are grouped under the section headers defined by the template (`Hotfix:` / `Added:` / `Changed:` / `Improved:` / `Fixed:` / `Refactor:` / `Removed:` / `Deprecated:` / `Other:`) - place each entry under the matching section.
The entry keyword for Done.txt follows the template's sections - it is not automatically a commit type: e.g. `change(...)` is a valid Done.txt entry but NOT a valid commit message type; `improve(...)` is valid in both (see Commit Convention).

## Git Submodules

`modules/betterlyrics`, `modules/discordrpc`, `modules/nextvisualizer` are **git submodules** (see `.gitmodules`) and are included in `settings.gradle.kts`. After a fresh clone, run `git submodule update --init --recursive` BEFORE any Gradle command - sync fails without them (CI always checks out with submodules). A changed submodule pointer in a diff → HALT and ask before touching it.

## Git Worktrees - Parallel Work

When a new task starts while the main checkout holds in-progress work (uncommitted changes), do NOT work in the dirty tree: propose a git worktree via the question tool; on approval, create it and run the whole task there, so the user keeps working in `N-Zik/` in parallel.

- **Work on `main` directly - no feature branch** (user preference 2026-10-26: avoids useless branches + merges): the worktree is DETACHED on `origin/main`, commits land on the detached HEAD, and after approval they are pushed straight to `origin/main` - the user's local `main` checkout (unpushed commits, uncommitted work) is never touched; the user syncs it at their own pace (from `N-Zik/`):

  ```bash
  git fetch origin
  git worktree add --detach ../worktrees/n-zik/issue-979 origin/main
  # ... work, commit on the detached HEAD ...
  git push origin HEAD:main        # fast-forward: the base is origin/main
  ```

  Create every new N-Zik task worktree under `{project-root}/worktrees/n-zik/<task-id>/` (outside the repo), using a unique task identifier such as `issue-979`. If `origin/main` moved between the fetch and the push, redo on top of the new `origin/main`.
- **Set a code task up exactly like the README's fresh clone** (a doc-only task needs nothing beyond the checkout; README "Clone the repo"):
  1. `git submodule update --init --recursive` - a worktree does not auto-init submodules; Gradle sync fails without them
  2. Create `ComposeN-Zik/src/androidMain/res/raw/release_notes.txt` (gitignored - it does not exist in a fresh checkout) with the README's initial content:
     ```
     New:
     - Initial release
     ```
- Run all `gradlew`/`git` commands from the worktree root, exactly as from `N-Zik/`
- **Removal on Windows:** verify the absolute path is the registered task directory under `worktrees/n-zik/`. After confirming the worktree is clean, run `git -c core.longpaths=true submodule deinit --all` from that worktree if it has submodules, then use `git -c core.longpaths=true worktree remove <wt>`. If Git requires `--force` solely because the clean worktree used submodules, verify there are no pending changes or artifacts and retry with that option. If Git unregisters it but leaves files, verify their ownership and remove only that registered task directory with a literal path.
- **End of task (deliverables + cleanup):** preserve the final changes and requested artifacts outside the temporary worktree before removing it. Verify an approved push, a transfer into the destination checkout, or an applicable patch that includes any new files. Then remove the task worktree and verify its absence from both `git worktree list` and the filesystem. Apply emulator cleanup as well when both resources were used. If either cleanup is blocked or the user asks to keep a resource, report the exact resource and reason.

## Build Types

| Type     | Command          | Notes                                                                    |
| -------- | ---------------- | ------------------------------------------------------------------------ |
| `debug`  | `assembleDebug`  | Primary development build (universal, 4 ABIs)                             |
| `foss`   | `assembleFoss`   | FOSS build without auto-updater (universal, 4 ABIs, suitable for alternative stores) |
| `beta64` | `assembleBeta64` | Beta build, 64-bit ABIs only (unsigned locally, signed in CI)            |

Other build types (see `ComposeN-Zik/build.gradle.kts`): `release64`, `release32`, `minified64` (R8 minify + shrinkResources), `minified32`, `beta32`, `dev64`, `dev32`. The `release` build type is explicitly **disabled** (`assembleRelease` does not exist). **Build-matrix rename (spec-ffmpeg-extension-module):** every ABI-specific build carries an explicit `64`/`32` suffix; `foss` + `debug` are universal and keep their bare names (`foss` keeps its name for the Obtainium `apkFilterRegEx`). **FFmpeg is no longer bundled in any build**; the FFmpegKit Java classes are in every APK but the native `.so`s are stripped from all builds (`packaging.jniLibs.excludes`); FFmpeg ships as a downloadable extension module at runtime (the `app.n_zik.android.integration.downloadable` system, Extensions page in Settings). **ABI restriction:** `64` types ship only arm64-v8a + x86_64, `32` types only armeabi-v7a + x86, `foss` + `debug` ship all 4 ABIs. The only dedicated per-buildType source set is `src/debug/`, which holds its own `AndroidManifest.xml` (Compose test-harness activity, see Done.txt). A custom `assembleFossRelease` task exists as an alias of `assembleFoss`. Variant behavioral differences (see `build.gradle.kts` + CI): `dev64`/`dev32` get a dated `versionNameSuffix` (CI passes `-PdevDate`); `foss` additionally sets `IS_AUTOUPDATE=false` and a `.foss` applicationId suffix.

## Proguard/R8

- `minified` build uses R8 shrinkResources
- Do NOT add Proguard rules unless explicitly asked
- Test minified build if modifying serialization or reflection-heavy code

## Commit Convention

Format: `type(scope): short description`

| Type       | When to use                                |
| ---------- | ------------------------------------------ |
| `feat`     | New feature or capability                  |
| `fix`      | Bug fix                                    |
| `refactor` | Code restructuring without behavior change |
| `chore`    | Build, CI, dependency, or tooling changes  |
| `docs`     | Documentation changes only                 |
| `test`     | Adding or updating tests                   |
| `perf`     | Performance improvement                    |
| `improve`  | Incremental improvement/refinement of existing behavior (used widely in this repo's history) |

Examples:

```
feat(lyrics): add synced lyrics display
fix(player): handle seek to end of track
refactor(database): extract playlist DAO logic
chore(deps): update room to 2.6.0
```

Rules:

- Under 72 characters
- Imperative mood ("add" not "added")
- Scope optional but recommended
- No period at end
- Include GitHub issue URL when applicable - use `issue https://...` (avoid keywords that auto-close issues like "fixes" or "closes")
- The table is the single source of truth - some historical subjects (e.g. "Agents : Updates rules") predate the convention and are NOT a pattern to follow

## Branching

- Work on `main` unless user specifies a branch
- Branch naming: `feat/<name>`, `fix/<name>`, `chore/<name>`
- If merge conflict → HALT, report to user

## Testing - JUnit 5 (Jupiter) + JUnit 4 (vintage engine, incl. Compose `createComposeRule` tests) + MockK

Both run on the JUnit Platform (`useJUnitPlatform()` + `junit-vintage-engine`). For a new test, mirror the framework of the test files it belongs to (check neighboring imports).

```kotlin
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShufflerTest {
    @Test
    fun `shuffle should return list of same size`() {
        val shuffler = Shuffler()
        val input = listOf(1, 2, 3, 4, 5)
        val result = shuffler.shuffle(input)
        assertEquals(input.size, result.size)
    }
}
```

Test files: use `ComposeN-Zik/src/test/kotlin/` and mirror the source package structure. Existing exceptions: the top-level test packages `test/kotlin/utils/` and `test/kotlin/painters/`, and the packages `app/n_zik/android/database/` (source in `data/database/` with Room identities in `core/database/`) and `app/n_zik/android/lyrics/` (no matching main package) - all predate the mirroring rule, do NOT move them; new tests follow the mirroring rule.

New features/bug fixes should include at least one test. If no test framework is available → HALT and note it.

### Test volume - a bar, not a quota

"at least one test per fix" is a **minimum**, not a target: one focused test that would have caught the regression (or proves the fix) is enough. A fix spanning N distinct areas → at most one test file per area. Do not pad for coverage - a green, targeted test beats an exhaustive suite nobody re-runs. The repo's large suite (~3k tests) is a byproduct of agent-driven dev where tests are the per-fix evidence pillar (AGENTS.md "Show evidence") - not a per-fix quota.

### Run strategy - targeted locally, full at the gates

- **Local dev:** targeted run on the touched classes only (`--tests "app.n_zik.android…Test"`). A full suite is NOT required for every change.
- **Full suite** (`:ComposeN-Zik:test`, ~22 min, carries pre-existing env failures - see RECOVERY.md "Known Flaky Tests") → only before a version bump/release, or via CI.

## CI Expectations

- No pre-commit hooks are configured in this repo - do not wait for hook signals; run build with the commands in this file
- `android-checks.yml` assembles Debug and runs focused Android unit tests and repository script tests for relevant pull requests and manual runs. Run targeted local tests before reporting. Release signing and publication remain in their separate workflows.
- CI signs the unsigned APKs in GitHub Actions via `secrets.RELEASE_KEYSTORE*` - the 4 build workflows: `build-beta-flavor.yaml` (beta manual), `build-all-flavors-weekly.yml` (weekly all-flavors), `build-dev.yml` (dev nightly + maintainer-only manual, no push trigger), `build-test.yaml` (test manual full-only)
- Stable CI keeps one job per flavor and shares compilation, APK verification, and upload through `.github/actions/build-stable-flavor`. Preserve the canonical checkout, `unsigned-<variant>` artifacts, and signing job dependencies.
- **Dev eligibility:** `.github/scripts/dev_build_guard.py` checks the complete paginated last-day commit history for actual GitHub author `NEVARLeVrai`, rejects bot authors/committers and merge-only commits, and compares application/build inputs with each commit's first parent. Kotlin, runtime resources/modules, packaging and meaningful build/dependency changes qualify. Localization (including sources), store metadata, documentation, changelogs/notes, generated contributor/translator lists, metrics, automation-only and tests-only changes do not. Version catalog edits confined to `nzikVersionCode`/`nzikVersionName`, comments or formatting do not qualify; dependency edits still can. Renames/deletions are evaluated, and excluded changes do not suppress qualifying work in the same range. Manual dispatch is restricted to `NEVARLeVrai` and bypasses this substantive-work requirement. The daily release limit still applies to both triggers. API/Git failures fail the guard and block builds; an ordinary ineligible result skips them successfully. Regression tests: `.github/tests/test_dev_build_guard.py`.
- `cache-builder.yaml` is another **active** Gradle workflow: it runs builds for cache warming only (`assembleBeta64`, `assembleRelease64`, and `assembleMinified64` with `--build-cache`) on 3 triggers - `push` (path-filtered to `**/*.gradle*` + wrapper), weekly `schedule` (Friday 16:00) and manual `workflow_dispatch` - it neither signs nor releases
- The workflows under `.github/workflows/` cover build, signing, security, and repository automation. CodeQL assembles the debug variant for analysis. Check each workflow's `on` block for active triggers. Bot-generated contributor and translator resources are expected. Flag manual edits to those resources in feature commits.
- If CI pipeline fails after push → HALT, investigate, fix

## Code Formatting

- Run `python -B .github/scripts/maintenance/check_maintenance.py` for focused read-only ktlint, Detekt, Android Lint and file size checks. See [Maintenance checks](../.github/maintenance/README.md) for scope and reference maintenance.
- Keep new Kotlin methods below a Detekt cyclomatic score of 15. Do not raise a legacy method above its reviewed `complexity.json` ceiling. Review `staleComplexity` in the report and tighten or remove obsolete ceilings after inspecting the changes.
- Use Android Studio auto-format for consistent style
- Follow existing file formatting patterns
- No trailing whitespace, newline at end of file
