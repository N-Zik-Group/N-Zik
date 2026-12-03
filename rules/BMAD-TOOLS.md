# BMad Coding Environments

**Version:** 2.0.1 | **Last updated:** 2026-12-03

Read this file at session startup. Apply tooling changes only when requested.

## Discovery

- Identify the current host from session evidence. Ask which tool the user intends only when unknown; never cycle through preferred IDEs when the host is already identified.
- Discover skills through the host's active skill list and read their actual `SKILL.md`. In this workspace `.agents/skills/` is the shared project skill root. Verify any IDE-specific path before using it.
- OpenCode and Codex can use the shared project skills; Antigravity was also selected in the installer. Installer selection does not prove a separate `.agent/skills/` directory exists or that the IDE loaded it.
- Preferred tools remain OpenCode, GitHub Copilot and Google Antigravity. Codex and other supported tools are valid. Preference does not replace the active host or prove installation.
- Do not hardcode a count of skills or supported IDEs, or a stale manifest snapshot. Inspect the installed records and host configuration when needed.
- Do not invent slash commands or assume `@skills/...` is a universal invocation syntax. Use the active host's supported skill mechanism; direct file loading must read the entire entry point.

## Shared setup, separate profiles

Initialize the common `N-Zik-Workspace/` workspace once through `bmad setup`. When first switching coding environments, use `bmad setup` there to confirm detected capabilities and available models. The child repositories inherit the common workspace; they do not each need a duplicate installation.

Store environment-specific model tiers under `[core.models.<harness>]`, and environment-specific capabilities under `[core.capabilities.<harness>]` in personal configuration. A Codex profile must not silently impose OpenAI model IDs on OpenCode or Antigravity. Shared task instructions, team defaults and artifacts remain common unless deliberately overridden.

Changing IDE does not waive repository gates. Preserve the current artifact, completed checks and pending human decisions when handing off. Report unavailable tools instead of pretending that another environment's capability is available here.

## Unavailable integration

Check the host's active project/global roots before concluding a skill is missing. For setup or repair, load the installed `bmad` entry point and follow its status/setup flow. Missing runtime scripts normally require initialization or refresh, not deletion and reinstallation. See `BMAD.md` and `RECOVERY.md`.
