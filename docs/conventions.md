[↑ docs](README.md) · [Root](../README.md)

# Conventions

> The project profile: the values a session needs before it changes anything. The way
> of working (steps, one commit per step, records in the same commit, one fact in one
> place) follows the owner's general engineering rules, as used in the owner's
> BimPlatformServices project, in proportion to the size of this one.

## Commands

| What | Command | Needs |
| --- | --- | --- |
| Viewer type check and tests | `cd web && npm ci && npm run typecheck && npm test` | Node 20+ |
| Git layer and GitHub client tests (JVM) | `./gradlew :core:test` | JDK 17+ |
| Debug APK (builds the viewer first) | `./gradlew :app:assembleDebug` | Android SDK, platform 36 |
| Release APK and bundle (R8) | `./gradlew :app:assembleRelease :app:bundleRelease` | same |
| Lint | `./gradlew :app:lintDebug` | same |
| Links between the documents | `python3 tools/check-links.py` | Python 3 |
| A release is ready to publish | `tools/release-check.sh <version> --skip-tag` (`--replace` for a version published again) | bash, git |
| The viewer page in a browser, when it changed | see [testing - viewer check](testing/README.md#viewer-check) | Playwright with Chromium |
| Tests on a device or emulator | see [testing - on a device](testing/README.md#on-a-device) | a running device |
| Desktop tests | `./gradlew :desktop:test` | JDK 17+ |
| The desktop app run on a file, with screenshots (`SMOKE` lines) | `xvfb-run -a ./gradlew :desktop:smoke -Pargs="<repo dir or link> <path> out.png"` on Linux; `tools/desktop-smoke.ps1` on Windows | a display (Xvfb) |
| The desktop app | `./gradlew :desktop:run` | a display |
| The Windows installer | `./gradlew :desktop:packageMsi` | Windows, WiX (downloaded by the build) |

**The check** of a step is the first six rows, and the desktop rows when the desktop changed; CI
([build.yml](../.github/workflows/build.yml)) runs all of them except lint on every push, the desktop ones on Windows.

## Steps and commits

- A **step** has an id `P<phase>.<step>` ([roadmap](roadmap/README.md)) and is one
  commit. Its message starts with the id: `P3.1 GitHub account with a personal access token`.
- Work that belongs to no step starts with `docs`, `fix` or `chore`.
- Branch: the one the session was given. `main` receives work through a pull request
  the owner asks for.
- Versions: `versionName` and `versionCode` in [app/build.gradle.kts](../app/build.gradle.kts).
  A release is made by the *release* workflow with the notes in
  [docs/releases/](releases/README.md) (a tag `v<version>` pushed by hand does the
  same); `tools/release-check.sh <version>` checks it is ready.

<a id="definition-of-done-for-a-step"></a>
## Definition of done for a step

A step's commit contains **all** of these:

- [ ] Code and automated tests; the check passes.
- [ ] The [manual test guide](testing/manual.md) updated for new behaviour a person can
      see, and the new cases **run** where this environment can run them (an emulator);
      what could not be run is listed as *not tested* in the report.
- [ ] The [test report](testing/reports/README.md) of the commit.
- [ ] The [changelog](../CHANGELOG.md) entry, under the step id.
- [ ] The phase file: step status and a log line ([roadmap](roadmap/README.md)).
- [ ] [progress.md](progress.md), if the current step, what works or what waits changed.
- [ ] A section in [progress-log.ar.md](progress-log.ar.md).
- [ ] The [README](../README.md), if what a user can do changed.
- [ ] An [ADR](adr/README.md), if an architecture decision was taken.
- [ ] [architecture.md](architecture.md), if a part or a link between parts changed.

## Writing

- English for documents and commit messages; Arabic for the README, the Arabic log,
  code comments and every user-facing string (with an English `values/strings.xml`).
- Every document starts with a navigation line back to its parent and the root.
- One fact, one place: a number that grows (test counts) is written only in the test
  report of its commit and in the Arabic log's table.
- User-facing strings never contain a technical exception text alone: say what happened
  and what the user can do.

## Never in git

- `keystore.properties`, `*.jks`: the Google Play signing key
  ([README - التوقيع](../README.md#التوقيع-والنشر-على-google-play)). The committed
  `app/sideload.keystore` is for sideloading only, on purpose.
- Access tokens of any kind. The app stores the user's token encrypted on the device
  ([ADR-0004](adr/0004-github-token-auth.md)); tests build fake tokens at run time.
- `local.properties`, build output, `web/node_modules`, the built viewer
  (`app/src/main/assets/web/`).
