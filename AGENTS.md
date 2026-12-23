# Project agent instructions

Preserve unrelated edits and read current project documentation before work. Android tooling rules below apply only to Android work.

## Read first

- `docs/handoff.md` — current state, verified evidence, and next steps.
- `docs/plan.md` and `docs/work-log.md` — agreed plan and dated history.
- Topic docs as needed: `docs/git.md` (branches and workflows), `docs/android.md`, `docs/telegram.md`, `docs/dashboard.md`, `docs/notifications.md`, `docs/deployment.md`, `docs/release.md`.

## Repository rules

- Work on the current branch; `Final` is the integration branch (see `docs/git.md`). Use short-lived branches for review, then merge into `Final`.
- All GitHub workflows are manual-dispatch only, enforced by `.github/scripts/check-ci-policy.py`. Do not add push, pull-request, or schedule triggers.
- Keep runtime data, credentials, and keystores out of Git (ignored storage). Review the staged diff before committing.
- Android strings are bilingual: every new string goes in both `values/` and `values-en/` (main and Telegram resources alike); `check_android_source.py` enforces parity.
- `docs/handoff.md` records confirmed decisions. If a change contradicts one, raise it and record the outcome in `docs/work-log.md` instead of silently flipping it.

## Verification

Local source checks (no Gradle needed):

```bash
git diff --check
python3 -B .github/scripts/check-repository.py
python3 -B operations/scripts/check_android_source.py
python3 -B .github/scripts/check-ci-policy.py
python3 -B -m unittest discover -s .github/scripts/tests
```

- Backend suite: locally via `bash operations/scripts/run_management.sh test ...`, or dispatch workflow 11 `- Verify backend` (optional `tests` input for targeted labels).
- Android builds, lint, and device tests: the user runs Gradle on their own machine. In CI use the manual workflows 02 `- Verify and preview Android` (compile/jvm/review/lint/preview) and 03 `- Verify Android on emulators` (optional single API level). Read the job annotations first — they name the failure; artifact downloads may be unavailable in sandboxes.
- Lint warnings are frozen by `android/app/lint-baseline.xml` once committed. Workflow 02 with `selection=baseline` generates the file and commits it with the config to feature branches (config and file land together, or CI lint fails in creation mode; see `docs/handoff.md`); fix new warnings instead of silently rebasing the baseline.

## Shared Android workstation

For Android toolchain/build-path work, read [the shared workstation guide](/opt/android-shared/AGENTS.md) and its README before changing configuration. Project rules and explicit session authorization still apply; the guide does not authorize execution. Use the registered common Gradle home and separate per-checkout work directories. Preserve `.idea`, useful downloads, keys and original evidence. Inspect any recreated `.gradle`/`.kotlin` contents before cleanup; their names alone do not establish that everything inside is disposable. Consult current shared records before using historical paths; no automatic cleanup or additional execution authorization is granted.
