# BMad Technical Reference

**Version:** 2.0.3 | **Last updated:** 2026-12-21

Read this file before executing a BMad skill. Repository quality, security and human approval rules remain mandatory, subject to the host instruction hierarchy.

## Workspace and installation

- The shared workspace is `N-Zik-Workspace/`, normally the parent of the Android repository. Run Android Git and Gradle commands inside `N-Zik/`.
- Resolve `{project-root}` exactly as the loaded skill says: nearest ancestor with `_bmad/`; use its linked-worktree fallback when needed. The resolver also supports `git config bmad.workspace <absolute-workspace-path>` for repositories outside that tree. Verify any existing link before using it.
- Skills are discovered in active host roots. This workspace has `.agents/skills/`; other IDE directories must be checked, never assumed. See `BMAD-TOOLS.md`.
- Module versions and dependencies come from installed `bmod.toml` records and `bmad` setup status. Old v6 manifests, module YAML and fixed skill counts are not current configuration authorities.
- Installed skills and initialized runtime are separate: `_bmad/` can be absent while the skills exist. Use the `bmad` skill's setup flow to initialize or refresh scripts, records and confirmed answers. `uv` is required; do not generate the runtime manually.
- Do not delete, reinstall or migrate the runtime without the user's approval. Diagnose through `bmad` first and preserve customizations and artifacts.

## Setup across IDEs

Set up the shared workspace once. When first using another coding environment, run `bmad setup` there to detect its tools and confirm its own model/capability profile. Reuse shared project answers instead of creating parallel installations in every child repository.

The initial setup must wait for pending module answers and environment confirmation. This documentation does not accept those answers on the user's behalf. Existing skills, output or rules are not proof that setup finished.

## Central configuration

The installed resolver is authoritative. Current precedence, from low to high:

1. Installed module `bmod.config_defaults`.
2. Team files for each resolved workspace/repository root: `_bmad/config.toml`, then `_bmad/custom/config.toml` (outer workspace before inner repository).
3. Personal `_bmad/custom/config.user.toml` layers (outer before inner, with the resolver's read-only worktree fallback).

`_bmad/config.user.toml` and per-module v6 YAML are not current configuration layers. Do not copy their values blindly. Keep team overrides sparse in `custom/config.toml`; personal models, tools and preferences belong in `custom/config.user.toml`. Verify that personal files are ignored. Only the user edits an existing custom `.gitignore`.

- `[core.models.<harness>]` overrides the corresponding shared `[core.models]` tiers for that environment. Tiers are `quick`, `standard`, `deep`, with optional `router`; use real available model IDs. An empty standard tier follows the session model.
- `[core.capabilities.<harness>]` supports environment-specific capabilities. Detect tools in the active session; do not advertise tools merely because another IDE has them.
- Read-in `knowledge_sources` and write-out `artifact_destinations` are separate. External destinations default to confirmation (`ask`) unless explicitly configured otherwise. A configured destination never overrides approval rules.
- `core.output_folder` determines generated artifact placement. Resolve it, do not hardcode a legacy directory layout. An inner repository can opt out of outer inheritance using `core.standalone = true` when deliberately configured.
- `_bmad/` is outside the Android Git repository. Never add it to the Android repository through path tricks. Local artifacts remain canonical; preserve older specs and any `DONTREAD/` archive without reorganizing them.

Use the installed `bmad` setup flow and its `detect_env.py` writer to save confirmed environment settings; use `resolve_config.py` to inspect effective values. Quote paths because the workspace may contain spaces.

## Skill activation and customization

- Read the entire installed `SKILL.md` first. Execute only the activation commands and fallback behavior it prescribes. There is no universal bootstrap or manual merge recipe for all skills.
- Rendered skills such as `bmad-build` and `bmad-code-review` currently call `render_skill.py --require-version 2` once without changing CWD. Follow the emitted workflow and its selected route. Never execute raw workflow sources when rendering fails.
- Persona skills can resolve customization directly. Apply persona prefixes only when the loaded skill requires them, not to unrelated tasks.
- Per-skill overrides live in `_bmad/custom/<skill>.toml` and `<skill>.user.toml`; shipped `customize.toml` files remain read-only. Use `bmad-customize` for requested overrides and follow the installed schema and merge rules rather than assuming old fields still exist.
- Honor the loaded workflow's persistent facts, artifact writes, checkpoints, review lenses, external handoffs and completion hook when present. Run each once; do not invent hooks or duplicate actions already performed by the workflow.
- Do not assume `memlog.py`, legacy module builders or setup aliases exist. Use the scripts and entry points shipped with the active skill.

The repository's plan approval, build/test evidence, Step 8b review choice, release mode and final commit approval still apply. If a skill would cross one of those gates, stop at the gate and obtain the required decision; do not run a conflicting action first. See `WORKFLOW.md`.

## Android project context for BMad

Use the existing project harness and source owners when planning work; setup does not introduce another stack.

| Concern | Owning source or verification |
| --- | --- |
| Build and tests | `ComposeN-Zik/build.gradle.kts`, `settings.gradle.kts`, `gradle/libs.versions.toml`; Gradle JVM tests use JUnit Platform, MockK and Robolectric, including Compose UI tests through the vintage engine |
| Native app design | `ComposeN-Zik/src/androidMain/kotlin/app/n_zik/android/design/styling/` for palette, dimensions and typography; `design/theme/` for shared runtime appearance |
| Theme Store integration | `feature/settings/components/appearance/preview/format/ThemePreviewFormat.kt` owns the portable codec; `components/settings/appearance/preview/catalog/ThemeStoreCatalog.kt` selects supported catalogs; coordinate with sibling Theme Store schemas and validators |
| Desktop integration | `bridge/BridgeContract.kt` and the shared contract referenced there; coordinate changes with the sibling desktop repository and preserve phone ownership of library/playback |
| Localization | English thematic source XML under `src/androidMain/localization/source/`; Crowdin exports and Gradle generated resources follow CODE.md |

Paths in the last four rows are relative to the Android source root where shortened. Use targeted existing tests such as `ThemePreviewFormatTest`, `ThemeStoreCatalogTest`, `ThemeStoreApplicationTest` or the touched bridge tests. Native Android verification uses the Gradle/test harness in BUILD.md; a browser automation capability does not make Playwright the app's test framework.

Treat `docs/` in the outer workspace as read-only reference projects, not the current app implementation. If a referenced shared contract or artifact is absent, report the missing source instead of inventing or regenerating it from assumptions. No common design guide or external knowledge destination is configured by these rules; confirm setup answers separately.
