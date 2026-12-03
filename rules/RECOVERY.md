# Error Recovery & Rollback Rules

**Version:** 1.6.0 | **Last updated:** 2026-12-03

**HALT semantics (applies to every HALT in every rule file):** HALT = stop ALL autonomous work (no edits, no builds, no commits, no skills). Present the required report, then wait for an explicit user instruction before resuming. The only exception is when the HALT rule itself prescribes follow-up actions — run them, then HALT again.

## Build Failure Recovery

1. Read error messages carefully
2. Fix the first error (often cascading)
3. Rebuild
4. **HALT after 3 failed attempts** — report to user with full error log

```
BUILD FAILURE ESCALATION:
Attempt 1 → Fix obvious issue → Rebuild
Attempt 2 → Research error → Fix → Rebuild
Attempt 3 → HALT → Report to user with error log
```

## BMAD Skill Failure

If a BMAD skill fails or gets stuck:

1. **Skill not found** → Search the IDE-specific skills directory for the user's IDE (see `rules/BMAD-TOOLS.md` table — most IDEs use `{project-root}/.agents/skills/`). Remember: `{project-root}` is the parent of `N-Zik/` where `_bmad/` and `.agents/` live.
2. If still not found, HALT and report the missing entry point. Use the installed `bmad` setup flow to diagnose installation and offer its supported repair; do not invent installer commands or reinstall automatically.
3. **SKILL.md malformed**: HALT and report the error. Use `bmad` to diagnose the installation; use `bmad-toolsmith` only for an explicitly requested skill repair.
4. **Skill execution error** → HALT, report the error, then ask the user via question tool: (1) retry the skill, (2) switch to `bmad-build` (implementation tasks only — user's explicit choice), (3) stop. Never switch skills without the user's answer.
5. **Agent stuck in loop** → HALT after 5 iterations, ask user

## Database Migration Failure

1. **NEVER** modify an already-deployed migration
2. If migration fails → HALT immediately
3. Do NOT commit migration code
4. Report error to user
5. Create new migration to fix (never edit old one)

```
MIGRATION FAILURE:
1. HALT — stop all DB operations
2. Log the exact error
3. Report to user
4. If data corruption suspected → do NOT touch DB
5. Create new migration to reverse changes if needed
```

## Code Changes Break Existing Features

1. Revert uncommitted changes: `git checkout -- <file>`
2. Revert uncommitted work: `git stash`
3. Identify what broke
4. Fix incrementally, testing after each change
5. If unable to fix → HALT, report to user with diagnosis

## Git Submodule Failure (missing / stale `modules/*`)

Symptom: Gradle sync or build fails before compilation with unresolved module errors (`betterlyrics`, `discordrpc`, `nextvisualizer`).

1. From the repo root `N-Zik/`: `git submodule update --init --recursive`
2. Rebuild
3. If a submodule pointer itself changed unexpectedly (not by the user) → HALT, report to user

> **Config caveat:** `.git/config` carries a stale `[submodule "discord"]` section that no longer exists in `.gitmodules` — `git submodule` output will show it; ignore it and do NOT delete or act on it without explicit instruction. (The former `upstream` remote was removed at the user's request. If it reappears, ask before acting.)

## Known Flaky Tests

`RescueScreenProcessStatusTest` is a known pre-existing flaky test (noted repeatedly in `Done.txt`). A failure there on otherwise-green code → do NOT burn the 3-attempt build counter chasing it: re-run once, and if it fails again → HALT and report as the known flaky case instead of treating it as a regression.

## Network / Dependency Errors

1. Check internet connection
2. Verify Maven/Gradle repositories are accessible
3. Try `./gradlew --refresh-dependencies`
4. If proxy issue → HALT, inform user
5. If repository down → HALT, suggest using cached dependencies

## Gradle Wrapper Issues

If `./gradlew` fails or is corrupted:

1. Check `gradlew`/`gradlew.bat` (Windows) and `gradle/wrapper/gradle-wrapper.jar` exist
2. Try `./gradlew --version` (or `gradlew.bat --version` on Windows) to verify wrapper works
3. If corrupted → HALT, suggest re-cloning or re-downloading wrapper
4. Never modify `gradle-wrapper.properties` without explicit instruction

## KMP Compilation Issues

1. Check `commonMain` for Android-specific imports
2. If `expect/actual` declarations are used, verify they match across source sets (none exist in this module currently)
3. Check source set configuration
4. If unresolved → HALT, report with full compilation output

## Corrupted \_bmad/ Directory

1. Never manually edit shipped `_bmad/` internals or render snapshots.
2. Load `bmad` and follow its setup/status diagnostics. An absent runtime can mean setup has not run yet; it is not proof of corruption.
3. For stale or missing runtime scripts, follow the setup flow and confirm any pending answers. If `uv` or an action fails, report its output and HALT as prescribed by the skill.
4. Do not delete or migrate `_bmad/` without explicit approval. Before an approved destructive repair, preserve `_bmad/custom/` and required artifacts outside the affected directory; follow the supported repair procedure and verify restored customizations.

## Loop Detection

If you notice yourself repeating the same action:

1. Stop immediately
2. Count iterations — HALT at 5
3. Report to user: "I'm stuck in a loop doing [X]. Please advise."
4. Wait for user input before continuing

## General Rollback

- `git log --oneline -5` — find safe rollback point
- **Reflog caveat:** this repo's reflog is dense with historical `reset`/`amend`/`rebase` churn (hundreds of entries, loose subjects like "temporary push") — use `git log` for rollback targets, not the reflog, unless the user asks specifically about a recent reset
- `git reset --soft HEAD~1` — undo last commit but keep changes staged (only if not pushed)
- **NEVER** force push without explicit user instruction
- **NEVER** delete committed history
