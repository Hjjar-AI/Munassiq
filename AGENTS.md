# Project agent instructions

Preserve unrelated edits. Read the current project docs before working. Apply the Android tooling rules to Android work.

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
- `android/app/lint-baseline.xml` records existing lint findings. Workflow 02 with `selection=baseline` uploads a generated baseline for review. Commit the baseline and any corresponding Gradle config change together. Fix new warnings instead of silently updating the baseline.

## Shared Android workstation

Before changing Android toolchain or build paths, read the current [shared
workstation guide](/opt/android-shared/AGENTS.md) and [README](/opt/android-shared/README.md).
Use the registered common Gradle home and separate per-checkout work directories.
Preserve `.idea`, useful downloads, keys, and original evidence. Inspect recreated
`.gradle` and `.kotlin` contents before cleanup. Check current shared records before
using historical paths. Follow project rules and existing session authorization
for execution and cleanup.
