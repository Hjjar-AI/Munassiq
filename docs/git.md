# Git and GitHub workflows

The Munassiq checkout currently tracks `origin/Final` in
[Hjjar-AI/Munassiq](https://github.com/Hjjar-AI/Munassiq). Android, Django,
operations, and docs live in one repository. Older consolidation records mention
`master`. Keep those records as history and use `Final` for current changes.
Use short-lived feature and fix branches for review, then merge into `Final`.
Review staged changes before committing and keep runtime files and credentials
in ignored storage.

## Source checks

Run these from the root:

```bash
git diff --check
python3 -B .github/scripts/check-repository.py
python3 -B operations/scripts/check_android_source.py
python3 -B .github/scripts/check-ci-policy.py
```

The policy checker requires PyYAML. Hosted CI installs the checksum-pinned wheel
from `.github/requirements-ci.txt`. The source checker validates the wrapper
pins and selected credential formats without printing matching values. To use
the source-only Git hook in an individual checkout, run
`git config --local core.hooksPath .githooks` after reviewing any existing hooks.

## Manual Actions catalog

| Workflow | Output |
| --- | --- |
| 01 Repository | Source integrity, APK inspection regression tests, workflow policy and actionlint |
| 02 Android | Compile, Telegram JVM checks, both together (review), Android lint, lint baseline generation, or debug APK previews |
| 03 Android on emulators | API 24 and 35 Telegram demo, Live fixtures, and backend validation results |
| 04 Dependencies | Resolved variant, KSP, and settings/project buildscript Maven coordinates and OSV findings |
| 05 History | Redacted finding count for repository history |
| 06 Security | Android and Actions CodeQL where the repository has access |
| 07 Delivery | Signed Telegram APK or demo, with optional GitHub draft |
| 08 Release inspection | Unsigned Telegram release APKs and package checks |
| 09 Maintenance | Preview or remove specified completed workflow runs |
| 10 Tool updates | Review report for current Action, CI tool and Gradle 8 releases |
| 11 Backend | Django test suite (core, accounts, catalog, notifications, dashboard) |

All dispatches are manual. Hosted builds use standard Ubuntu, Gradle 8.14.9, JDK 21,
and Build Tools 35.0.0. PRs and pushes do not launch workflows. Android checks run
against local validation or demo data. Django tests run manually via workflow 11; the service and
deployment are deferred. CodeQL on a private repository requires existing code-scanning access.
Set `MUNASSIQ_CODEQL_READY=true` only after confirming that access.

Lint warnings are frozen by a baseline (`android/app/lint-baseline.xml`). The
`lint { baseline = file("lint-baseline.xml") }` config and the generated file
must land in the same commit: with the config alone, CI lint fails in
baseline-creation mode. To (re)generate locally, delete the file and run all
three lint tasks from the repo root with `-Dlint.baselines.continue=true`
(exact command in `handoff.md`), then commit both. New warnings after that
fail lint until fixed or deliberately baselined. Workflow 02 with
`selection=baseline` generates the file in CI and commits it together with
the config block to the dispatched branch (feature branches only; the
`verify` job's `contents: write` permission exists for this step and is the
one deliberate exception in `check-ci-policy.py`). A one-day artifact is
also uploaded.

The December 12 dependency run reported advisories in the buildscript and Room
processor graphs. The remediation updates Kotlin/KSP and places the Netty BOM and
other library minimums on the buildscript classpath, with a separate KSP-only
Guava constraint. The inventory includes the settings classpath that supplies the
D8/R8 override. Run workflow 04 on the new revision to verify the resolved graph.

Android jobs share the same wrapper command and Gradle setup. The runner setup
caps Gradle at two workers and a 3 GiB heap below 10 GiB of host RAM, or up to
four workers and a 4 GiB heap on larger runners. Kotlin compilation uses that
heap. The **review** selection runs compilation and Telegram JVM tests in one
Gradle invocation. Verification jobs reuse cached Gradle task outputs where
eligible. Signed delivery packages an unsigned APK with the build cache disabled,
then passes it to the isolated signing job.

For **preview**, choose `preview_edition`. It defaults to `telegramDemo`.
Choose `telegramLive`, `backendLive`, or `all` for the other previews. The
installable artifact contains APKs with verified debug signatures, their checksums,
and receipts with certificate fingerprints. Open the artifact linked from the
job summary, extract it, and install the selected debug APK. Telegram Live previews
use `org.munassiq.app.telegram.preview`, a separate app label, and a private
workspace distinct from the signed Live app. Use debug previews with disposable
groups. Use workflow 07 for a real catalog. Workflow 08 uses the filename
`munassiq-unsigned.apk` for inspection.

The emulator workflow builds the Telegram demo, Live preview, and backend
validation APKs and their test APKs once, then runs API 24 and 35 in sequence.
The Live suite uses offline fixtures for workspace recovery, reset, and tile reuse.
The backend suite exercises offline presentation and confirms validation mode.
Each emulator uses two virtual CPUs and 2 GiB
of guest RAM. If one API fails, the workflow still attempts the other and records
their evidence separately. Android workflows restore Gradle state saved by a successful
default-branch Android review. Emulator images have separate cache entries by API
and only successful default-branch runs save them. Hosted Gradle invocations retry
temporary dependency download failures once using the existing cache. A plugin
resolution failure before tasks start can trigger one retry with refreshed dependencies.
Job summaries report the commit, Gradle duration and task-cache
hits, and emulator pass counts and image cache results. CI artifacts expire after
one day. Download any evidence you need to keep while it is available.
Maintenance previews by default and takes up to 20 explicit completed run IDs
older than seven days. Removing a run removes its attached evidence. Releases
and version reservations have independent lifecycles.

## Signed Telegram delivery

Before dispatch, an owner configures the GitHub environments `telegram-signing`
and `telegram-demo-signing`, restricted to the actual default branch. Each holds
its own keystore and alias, with the original signer preserved if an edition has
already shipped. Use the following environment configuration:

| Kind | Name |
| --- | --- |
| Secret | `MUNASSIQ_SIGN_KEYSTORE_BASE64` |
| Secret | `MUNASSIQ_SIGN_KEY_ALIAS` |
| Secret | `MUNASSIQ_SIGN_STORE_PASSWORD` |
| Secret | `MUNASSIQ_SIGN_KEY_PASSWORD` |
| Variable | `MUNASSIQ_SIGN_CERT_SHA256` |

Set the corresponding repository variable `MUNASSIQ_TELEGRAM_SIGNING_READY` or
`MUNASSIQ_DEMO_SIGNING_READY` to `true`. Set `MUNASSIQ_ANDROID_VERSION_FLOOR` to
the greatest distributed version code, or `1` for a new pilot. Include any
locally distributed APKs in that floor. Keep the signer and increase the version
code to update an installed package.

Before dispatching workflow 07, run **02 Android** with `selection=review`,
**04 Dependencies**, and **08 Release inspection** on the exact default-branch
commit you intend to sign. Workflow 07 checks the latest matching dispatch for
each workflow and links its result in the job summary. It reserves no version
code until all three have succeeded.

Workflow 07 then reserves the next code with an `android-build-N` tag bound to
that commit. It packages an unsigned APK and hands that run's exact payload to
an isolated signing job. The resulting bundle contains the signed APK, SHA-256,
expected public signing-certificate fingerprint, and source receipt. A failure
after reservation consumes the code. Start a fresh dispatch for a new build.
Inspect any existing draft or reservation if a request returned an uncertain result.

Select `artifact` for a one-day signed download. Select `draft` to also create
an unpublished GitHub Release and verify downloaded asset bytes. Review its
identity and test update installation before making a draft public.

Review the [proposed branch rules](../.github/repository-settings/default-branch.json)
and [Android tag rules](../.github/repository-settings/android-tags.json) before an
administrator applies them. Workflow files alone do not enable these settings or
configure any signing secrets. Earlier Git history and recovery references remain
documented in the [work log](work-log.md).
