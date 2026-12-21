# GitHub workflows

All of them are in `.github/workflows`. [`TESTING.md`](TESTING.md) says what the flows and checks test; this page says when each workflow runs, what it takes and what it leaves. Nothing here needs a secret except `release.yml`.

| Workflow | Runs | Checks of a PR | Needs |
| --- | --- | --- | --- |
| `test.yml` | Every PR | `test` | Nothing |
| `maestro.yml` | Every PR that changes more than docs | `shards`, `build (coverage)`, `build (release)`, `flows (<build>, <1 to 8>)`, `coverage` | An emulator with KVM (GitHub's runner has it) |
| `upgrade.yml` | A PR that changes the app, `:core` or the build | `build`, `update` | Skipped by the label `breaking-upgrade` |
| `rates.yml` | Once a week, by hand, a PR that changes it | `lookup` (only on such a PR) | The live service api.frankfurter.dev |
| `compat.yml` | Once a week, by hand, a PR that changes it | `shards`, `build`, `flows (api <33 or 36>, <1 to 8>)` (only on such a PR) | An emulator with KVM |
| `release.yml` | A pushed tag `v0.*`, by hand | None | The four signing secrets |

## What starts a workflow

- **A PR** (`pull_request`, into any branch): `test.yml`, `maestro.yml`, `upgrade.yml`, and `rates.yml` and `compat.yml` when the PR changes their files. The paths are those of the whole PR against its base: a PR from `phase-9` into `main` includes `compat.yml` and so runs it, a small PR into `phase-9` does not.
  - `maestro.yml` skips a PR whose changes are all under `docs/` or end in `.md`.
  - `upgrade.yml` also runs when the label `breaking-upgrade` is added or removed, and when the PR changes `app/`, `core/`, `gradle/`, a root `*.gradle.kts`, `maestro/upgrade`, `maestro/subflows`, `maestro/data`, `scripts/maestro-device.sh` or the workflow itself.
  - `rates.yml` runs for `maestro/rates/**` and itself, `compat.yml` for itself only.
- **A schedule** (`rates.yml` Mondays 05:23 UTC, `compat.yml` Tuesdays 05:41 UTC): GitHub fires schedules only for the default branch, so they start once `main` has the files.
- **By hand** (`workflow_dispatch`): `rates.yml` and `compat.yml` take no input. In the browser: Actions, the workflow, Run workflow. With `gh`: `gh workflow run rates.yml --ref <branch>`. GitHub offers a manual run only for a workflow that is on the default branch.
- **A tag**: `release.yml` runs for every pushed `v0.*` tag.

A new push to a PR cancels the running `maestro.yml`, `upgrade.yml`, `rates.yml` and `compat.yml` runs of that branch (`concurrency`, `cancel-in-progress`); `test.yml` and `release.yml` have none.

## The workflows

**`test.yml`** runs on JDK 21: `scripts/setup-android-sdk.sh`, `./gradlew test assembleDebug assembleRelease`, `scripts/check-ocr-apk.sh` and `scripts/check-apk-api.sh` on the unsigned release APKs, and uploads both debug APKs (1 day, as they are, not zipped), signed with the debug key, which cannot update an installed release.

**`maestro.yml`** builds the APKs of the coverage build and of a release build, signed with a key made for the run, once each (`build (coverage)` and `build (release)`, two jobs), then runs the flows of `maestro/flows` on `SHARDS` emulators per build (`flows`, 2 × 8 jobs, `fail-fast: false`; each runs `scripts/maestro-device.sh --build <build> --apks apks --shard <n>/8`) and adds up the coverage counters of the coverage build (`coverage`, runs unless cancelled, writes its table to the run's summary). The emulator is Android 35, `google_apis`, x86_64, Pixel 6 profile, 4 GB and 3 cores; every job but `shards` has a 30 minute limit. The flows of a build start when that build is done, and `coverage` waits only for the coverage flows. A run takes about 19 minutes.

**`upgrade.yml`** builds the app of the PR's base commit and the PR's app with one key (`build`; skipped with the label `breaking-upgrade`), installs the old one on an emulator with `scripts/maestro-device.sh --build release --apks apks/old maestro/upgrade/update.yaml` and installs the new one over it (`NEW_APK`, `update`).

**`rates.yml`** builds the release APKs and runs `maestro/rates/live-rate.yaml` on one emulator (`lookup`, 40 minutes). It is the only workflow whose result depends on a service outside the repository.

**`compat.yml`** builds the release APKs once (`build`) and runs the flows like `maestro.yml` on Android 33 and 36 (`flows`, 2 × 8 jobs, 40 minutes each).

**`release.yml`** builds and publishes both signed APKs of one commit, and the coverage build for the phone.

- Inputs of a manual run: `tag` (a version such as `v1.0.1`, which must match `v<major>.<minor>.<patch>` and must not exist yet) and `commit` (the full SHA to build). Agents start it with `gh workflow run release.yml --ref main -f tag=vX.Y.Z -f commit=<full SHA>`. A pushed `v0.*` tag takes the tag from the push and builds its commit.
- Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. The run stops when they are missing. The version name is the tag without the `v`.
- It runs `./gradlew test assembleRelease`, the two APK checks and `./gradlew :app:assembleCoverage :ocr:assembleDebug` (arm64, the version of the release, both signed with the debug key that the run makes), and creates the release with the four APKs and generated notes. The coverage pair is `sliptrail-<version>.<code>-coverage.apk` and `sliptrail-ocr-<version>.<code>-debug.apk`. A `v0.*` tag publishes a pre-release (and creates the tag when it does not exist). Any other tag leaves a draft without a tag, and the owner's publishing creates the tag at the built commit; a new run for the same tag first deletes the old draft.
- It needs `contents: write`; every other workflow has `contents: read`.

## What they leave

| Artifact | From | Holds | Kept |
| --- | --- | --- | --- |
| `flows-<build>-<shard>`, `flows-api<33 or 36>-<shard>` | `maestro.yml`, `compat.yml` | `build/maestro`: JUnit files and Maestro's own output | 14 days |
| `update`, `rates` | `upgrade.yml`, `rates.yml` | The same, of that run | 14 days |
| `coverage` | `maestro.yml` | The counters of the flows and the JaCoCo report | 14 days |
| `unit-test-counters` | `test.yml` | The two `.exec` files of the unit tests of `:core` and `:app` | 14 days |
| `apks-<build>`, `apks`, `counters-<shard>`, the debug APKs | all of them | Hand-overs between jobs | 1 day |

An agent cannot download an artifact: it reads a job's log with `gh api repos/andreashuber69/sliptrail/actions/jobs/<id>/logs`, where a failed flow ends with the screen it left.

## Changing a workflow

- The Maestro version and its SHA-256 (`MAESTRO_VERSION`, `MAESTRO_SHA256`) are in `maestro.yml`, `upgrade.yml`, `rates.yml` and `compat.yml`, and the version is also in [`TESTING.md`](TESTING.md): change them together.
- The emulator action `reactivecircus/android-emulator-runner` (Apache 2.0, the one action from outside GitHub) is pinned to a commit in the same four files.
- `SHARDS` is 8 in `maestro.yml` and `compat.yml`. GitHub's free plan runs 20 jobs at a time, and `maestro.yml` has 2 × `SHARDS` emulator jobs; `compat.yml` has 2 × `SHARDS` too, so a PR that starts both queues part of them.
- A new flow needs a line in `maestro/durations.txt`, which the shards are dealt by.
- A job that fails for a reason outside the PR (Maven Central answering 429, the download of an SDK package, GitHub's artifact upload) gets one re-run of the failed jobs, after the whole run has finished: `gh api -X POST repos/andreashuber69/sliptrail/actions/runs/<run id>/rerun-failed-jobs`. Anything that fails twice has a cause to find.
