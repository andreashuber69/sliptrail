# GitHub workflows

All of them are in `.github/workflows`. [`TESTING.md`](TESTING.md) says what the flows and checks test; this page says when each workflow runs, what it takes and what it leaves. Nothing here needs a secret except `release.yml`.

| Workflow | Runs | Checks of a PR | Needs |
| --- | --- | --- | --- |
| `test.yml` | Every PR, a push to `main` or `phase-*` | `test` | Nothing |
| `maestro.yml` | Every PR that changes more than docs, such a push to `main` or `phase-*` | `shards`, `build (coverage)`, `build (release)`, `flows (<build>, <1 to 8>)`, `coverage` | An emulator with KVM (GitHub's runner has it) |
| `upgrade.yml` | A PR into `main` that changes the app, `:core` or the build; a PR into another branch that changes the schema or its migrations; the release run | `check`, `build`, `update` | Skipped by the label `breaking-upgrade` |
| `rates.yml` | Once a week, by hand, a PR that changes it | `lookup` (only on such a PR) | The live service api.frankfurter.dev |
| `compat.yml` | A PR into `main` that changes more than docs, the release run, once a week, by hand | `shards`, `build`, `flows (api <33 or 36>, <1 to 8>)` (only on a PR into `main`) | An emulator with KVM |
| `coverage-manual.yml` | By hand, a PR that changes it | `report` (only on such a PR) | The `maestro` and `test` runs of the commit, not older than 14 days |
| `release.yml` | A pushed tag `v0.*`, by hand | None | The four signing secrets. A run by hand first runs `compat.yml` and `upgrade.yml` on the commit, and builds only if both pass |

## What starts a workflow

- **A PR** (`pull_request`): `test.yml` and `maestro.yml` for a PR into any branch; `compat.yml` for a PR into `main`, so that a work PR into a phase branch does not wait for it and the phase PR does not skip it; `upgrade.yml` for a PR into `main`, and also for a PR into another branch that changes the schema; `rates.yml` and `coverage-manual.yml` when the PR changes their files. The paths are those of the whole PR against its base.
  - `maestro.yml` and `compat.yml` skip a PR whose changes are all under `docs/` or end in `.md`.
  - `upgrade.yml` also runs when the label `breaking-upgrade` is added or removed, and when the PR changes `app/`, `core/`, `gradle/`, a root `*.gradle.kts`, `maestro/upgrade`, `maestro/subflows`, `maestro/data`, `scripts/maestro-device.sh`, `scripts/test-key.sh`, the emulator action or the workflow itself. For a PR into another branch than `main` its job `check` lets the run go on only if the PR changes `app/schemas` or `LedgerDatabase.kt`: a broken migration is the one failure that loses data.
  - `rates.yml` runs for `maestro/rates/**`, itself, the emulator action, `scripts/build-test-apks.sh` and `scripts/test-key.sh`.
  - **A stacked PR** (GitHub's own stacks, the event `added_to_stack`): GitHub starts the workflows of every PR in a stack as if it targeted the base of the stack, so the filter `branches: [main]` and `github.base_ref` say `main` for each of them. `compat.yml` and `upgrade.yml` therefore read the PR's own base, `github.event.pull_request.base.ref`: the lowest PR of a stack, the one that targets `main` itself, and its top PR (`stack.position == stack.size`, which holds everything below it) get the full run of both, with the base of the stack (`stack.base.sha`, main) as the old build of the top PR; each PR between is treated as a PR into another branch. When the lowest PR is merged, GitHub rebases the stack and the next PR is the lowest one. The paths filters look at the PR's own diff against the branch below it, so a top PR that changes only docs, or nothing under the paths of `upgrade.yml`, starts no run although the PRs below it changed the app. Adding a PR to a stack starts no workflow: the first run comes with its next push.
- **A push** to `main` or `phase-*`: `test.yml` and `maestro.yml`, so that what was merged into the branch is tested as it is (a PR's run only saw the branch as it was). When the content is the one that a PR's run has tested (the PR started at the tip of its base, as it must when it is merged), `maestro.yml` runs nothing, as below.
- **A schedule** (`rates.yml` Mondays 05:23 UTC, `compat.yml` Tuesdays 05:41 UTC): GitHub fires schedules only for the default branch, so they start once `main` has the files.
- **By hand** (`workflow_dispatch`): `rates.yml` takes no input, `compat.yml` an optional commit `ref`, `upgrade.yml` the commits `old` and `new` (`new` may be empty), `coverage-manual.yml` the `commit` and the phone's `counters`. In the browser: Actions, the workflow, Run workflow. With `gh`: `gh workflow run rates.yml --ref <branch>`. GitHub offers a manual run only for a workflow that is on the default branch.
- **A tag**: `release.yml` runs for every pushed `v0.*` tag.
- **The release run**: `release.yml` calls `compat.yml` and `upgrade.yml` (`workflow_call`) on the commit to build, and `upgrade.yml` takes the latest published release as the old build.

**A PR's new head commit with the same content** (a PR branch rebased onto its base, by hand or by GitHub when the base of a stacked PR was merged) does not run `maestro.yml`, `compat.yml` or `upgrade.yml` again, and neither does the push that merges a PR into `main` or `phase-*` when the content is the one that passed (`maestro.yml`, the only one of the three that a push starts). Each starts with a job `check` that runs `scripts/tree-passed.sh`: the trees of the commit that the run checks out (and, for `upgrade.yml`, of the base) make a key, and a run in which every job passed leaves the artifact `passed-<workflow>-<key>` (the job `passed`). When the `synchronize` event of a PR or a push finds that artifact, the other jobs are skipped, which the checks show as passed, and the summary names the run that passed. Any other event (opened, reopened, a label, by hand, a schedule, the release run) runs everything, and so does a lookup that fails. A skipped `maestro.yml` run copies the artifact `coverage` of the run that passed (the job `reuse`), so that `coverage-manual.yml` finds the counters in the run of the commit all the same. `test.yml` is cheap and always runs. A new job that tests something goes into the `needs` of `passed`.

A new push to a PR cancels the running `maestro.yml`, `upgrade.yml`, `rates.yml` and `compat.yml` runs of that PR (`concurrency`, `cancel-in-progress`, only for `pull_request`: a release or a run by hand is never canceled); `test.yml` and `release.yml` have none.

## The workflows

**`test.yml`** starts with `scripts/check-strings.py` (no text literal and no hand-built plural in `:app`, no `Locale.getDefault()` outside `AppLocale`; a text that stays English on purpose carries `// stays English`), then runs on JDK 21: `scripts/setup-android-sdk.sh`, `./gradlew test assembleDebug assembleRelease`, `scripts/check-ocr-apk.sh` and `scripts/check-apk-api.sh` on the unsigned release APKs, and uploads both debug APKs (1 day, as they are, not zipped), signed with the debug key, which cannot update an installed release.

**`maestro.yml`** builds the APKs of the coverage build and of a release build, signed with a key made for the run, once each (`build (coverage)` and `build (release)`, two jobs), then runs the flows of `maestro/flows` on `SHARDS` emulators per build (`flows`, 2 × 8 jobs, `fail-fast: false`; each runs `scripts/maestro-device.sh --build <build> --apks apks --shard <n>/8`) and adds up the coverage counters of the coverage build and of the unit tests, which it takes from the `test` run of the same commit (`coverage`, runs unless canceled, writes its table to the run's summary; without the unit tests' counters the table says that it is of the flows alone). The emulator is Android 35, `google_apis`, x86_64, Pixel 6 profile, 4 GB and 3 cores; every job but `shards` has a 30 minute limit. The flows of a build start when that build is done, and `coverage` waits only for the coverage flows. A run takes about 19 minutes.

**`upgrade.yml`** builds the app and the OCR helper of the PR's base commit (in the release run: the last release; by hand: `old`) and those of the PR with one key (`build`, after `check`; skipped with the label `breaking-upgrade`), installs the old pair on an emulator with `scripts/maestro-device.sh --build release --apks apks/old maestro/upgrade/update.yaml` and installs the new pair over it (`NEW_APK` and `NEW_OCR_APK`, `update`).

**`rates.yml`** builds the release APKs and runs `maestro/rates/live-rate.yaml` on one emulator (`lookup`, 40 minutes). It is the only workflow whose result depends on a service outside the repository.

**`compat.yml`** builds the release APKs once (`build`, of `ref` or the commit that started the run) and runs the flows like `maestro.yml` on Android 33 and 36 (`flows`, 2 × 8 jobs, 40 minutes each).

**`coverage-manual.yml`** (`report`, 60 minutes) takes the counters of the flows and the unit tests from the `maestro` and `test` runs of the commit with `scripts/fetch-artifact.sh`, the phone's from the input `counters` (`scripts/coverage-manual.sh` starts the run with what `scripts/coverage-pack.py` made), runs `:app:coverageReport` for the phone alone, for CI alone and for both, and writes to the summary the table of both, the lines that only the phone ran, the lines that nothing ran (`coverage-summary.py --missed`, last on the command line so that the script of an older commit ignores it) and the number of classes of the phone's counters that are of another build (only the run for the phone alone shows them, since JaCoCo warns of a class only when no other counters match it). A PR's run has no phone: it waits for the PR's `maestro` run and packs CI's own counters as a phone's would be, which checks the packer and the way through. How to use it: [`TESTING.md`](TESTING.md), Part 1 step 6, and "Coverage" there.

**`release.yml`** builds and publishes both signed APKs of one commit, and the coverage build for the phone.

- The steps around the run, from the commit to the published draft, are Part 1 of [`TESTING.md`](TESTING.md).
- Inputs of a manual run: `tag` (a version such as `v1.0.1`, which must match `v<major>.<minor>.<patch>` and must not exist yet) and `commit` (the full SHA to build). Agents start it with `gh workflow run release.yml --ref main -f tag=vX.Y.Z -f commit=<full SHA>`. A pushed `v0.*` tag takes the tag from the push and builds its commit.
- Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. The run stops when they are missing. The version name is the tag without the `v`.
- It first runs `compat.yml` and `upgrade.yml` on the commit (a pushed `v0.*` tag skips them), and builds only if both pass. It stops when one failed, timed out or was skipped, or when the last release cannot be looked up; fix the cause and start the run again, or re-run its failed jobs. Then it runs `./gradlew test assembleRelease`, the two APK checks, `scripts/check-signer.sh` on a run by hand (the new APKs and the last release's must have one signing key) and `./gradlew :app:assembleCoverage :ocr:assembleDebug` (arm64, the version of the release, both signed with the debug key that the run makes), and creates the release with the four APKs and generated notes. The release is titled with the full version (`v1.4.0.41`: the tag and the run number, which is the versionCode); the tag stays `v1.4.0`. The coverage pair is `sliptrail-<version>.<code>-coverage.apk` and `sliptrail-ocr-<version>.<code>-debug.apk`. A `v0.*` tag publishes a pre-release (and creates the tag when it does not exist). Any other tag leaves a draft without a tag, and the owner's publishing creates the tag at the built commit; a new run for the same tag first deletes the old draft.
- It needs `contents: write`; every other workflow has `contents: read`, and the `coverage` job of `maestro.yml` and `coverage-manual.yml` also `actions: read`, to take counters from other runs.

## What they leave

| Artifact | From | Holds | Kept |
| --- | --- | --- | --- |
| `flows-<build>-<shard>`, `flows-api<33 or 36>-<shard>` | `maestro.yml`, `compat.yml` | `build/maestro`: JUnit files and Maestro's own output | 14 days |
| `update`, `rates` | `upgrade.yml`, `rates.yml` | The same, of that run | 14 days |
| `coverage` | `maestro.yml` | The counters of the flows and of the unit tests, and the JaCoCo report | 14 days |
| `coverage-manual` | `coverage-manual.yml` | The counters of CI and of the phone, and the JaCoCo report of all of them | 14 days |
| `passed-<workflow>-<key>` | `maestro.yml`, `compat.yml`, `upgrade.yml`, of a PR only | A one-line file: the name is what counts (see above) | 14 days |
| `unit-test-counters` | `test.yml` | The two `.exec` files of the unit tests of `:core` and `:app` | 14 days |
| `apks-<build>`, `apks`, `counters-<shard>`, the debug APKs | all of them | Hand-overs between jobs | 1 day |

An agent cannot download an artifact: it reads a job's log with `gh api repos/andreashuber69/sliptrail/actions/jobs/<id>/logs`, where a failed flow ends with the screen it left.

## Changing a workflow

- `.github/actions/maestro-emulator` installs Maestro and runs a script on an emulator, for `maestro.yml`, `compat.yml`, `upgrade.yml` and `rates.yml`. It holds the Maestro version and its SHA-256 (the version is also in [`TESTING.md`](TESTING.md): change them together), the emulator's hardware and the pinned commit of `reactivecircus/android-emulator-runner` (Apache 2.0, the one action from outside GitHub).
- `scripts/build-test-apks.sh` builds the APKs that the flows run on, signed with the key that `scripts/test-key.sh` makes for the run; `upgrade.yml` uses the key for its two builds.
- A run takes the action and the scripts from the commit that it checks out, and the workflow from the branch that started it. So a release or a manual run of a commit older than these files fails.
- `SHARDS` is 8 in `maestro.yml` and `compat.yml`. GitHub's free plan runs 20 jobs at a time, and `maestro.yml` has 2 × `SHARDS` emulator jobs; `compat.yml` has 2 × `SHARDS` too, so a PR that starts both queues part of them.
- A new flow needs a line in `maestro/durations.txt`, which the shards are dealt by.
- An artifact name belongs to the whole run, not to the workflow that uploads it: `release.yml` calls `compat.yml` and `upgrade.yml` in one run, so a name that both use is the one that was uploaded last. The APKs of the upgrade check are `apks-upgrade` for that reason (both were `apks`, and the flows of compat that started after the upgrade's build found its `old` and `new` folders instead of the APKs, in the first release run of phase 11).
- A job that fails for a reason outside the PR (Maven Central answering 429, the download of an SDK package, GitHub's artifact upload) gets one re-run of the failed jobs, after the whole run has finished: `gh api -X POST repos/andreashuber69/sliptrail/actions/runs/<run id>/rerun-failed-jobs`. Anything that fails twice has a cause to find.
