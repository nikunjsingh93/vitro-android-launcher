# Agent Instructions

These instructions apply to every coding agent working on this repository (Codex, Claude Code,
OpenCode, Pi Agent and others).

## Starting a session

1. Read `.ai/PROJECT.md` for what the project is, how it is built and the decisions already made.
2. Read `.ai/HANDOFF.md` for where the last session stopped and what comes next.
3. Run `git status` and `git log --oneline -10` to see uncommitted work and recent history.
4. Continue from the latest state. Do not redo finished work or reverse recorded decisions
   without a reason you can state.

## During development

- Follow the patterns already in the code (Compose UI in `ui/`, state in `LauncherState`,
  preferences in `Prefs`, glass through `Modifier.glass`). Read nearby code before adding new
  abstractions.
- The source code is the source of truth. If these docs disagree with the code, trust the code
  and fix the docs.
- Record important decisions (and why) in `.ai/PROJECT.md` under "Important Decisions".
- Record new pitfalls in `.ai/PROJECT.md` under "Known Issues and Pitfalls".
- Never put passwords, API keys, signing keys, device addresses or pairing codes in this
  repository, including these docs.

## Ending a session

Update `.ai/HANDOFF.md` before you stop:

- What was completed and what remains.
- Files changed.
- Bugs or blockers found.
- Commands you ran and their real results.
- The specific next step.

Do not claim something was tested unless the test or check actually ran. Say what was verified
on a device and what was only compiled. Do not invent history you cannot verify; mark unknowns
as unknown.
