[↑ docs](../README.md) · [Root](../../README.md)

# Testing

> How the project is tested, level by level, and where the evidence of each commit is.

| Level | What it covers | Command | Where it runs |
| --- | --- | --- | --- |
| Viewer tests | RTL detection, rendered diff, code diff, link resolution, slugs | `cd web && npm test` | Node; CI |
| Core tests | Git layer against real temporary repositories; navigation model; state store; the GitHub client against a local fake server; comments (store, line tracking between versions) | `./gradlew :core:test` | JVM; CI |
| Viewer check | The built viewer page in a real browser: picking blocks and lines, comment marks, fitting tables and changing a column's width, side-by-side comparisons, formulas and diagrams, find in the file, a page exported and opened alone, quick notes on highlighted phrases, a table row whose words went into bold | [viewer check](#viewer-check) | headless Chromium with Playwright |
| Device tests | The git layer and the token store on a real Android runtime | [on a device](#on-a-device) | emulator or phone |
| API scan | No call to an Android API above minSdk in the built APK | [API-level scan](#api-level-scan) | any machine with the SDK |
| Manual tests | What a person sees: screens, the viewer, navigation | [manual.md](manual.md) | emulator or phone |

Evidence: [the test report of every commit](reports/README.md).

<a id="on-a-device"></a>
## On a device

The device tests clone from a repository the host serves, because an emulator in a
closed network cannot reach GitHub:

```sh
git daemon --export-all --base-path=/path/to/dir --port=9418 &   # dir holds sample.git
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.repoUrl=git://10.0.2.2/sample.git
```

Add `-PtestBuildType=release` to run them against the **R8 build**, the one users
install. In that mode only, extra keep rules
([proguard-instrumented.pro](../../app/proguard-instrumented.pro)) keep what the test
runner needs; JGit stays fully shrunk.

Without hardware acceleration (no `/dev/kvm`) use an **Android 9** image
(`system-images;android-28;default;x86_64`) with `ANDROID_I_WANT_MY_TCG=yes`; it boots
in about two minutes, and its WebView 66 is the oldest the viewer supports. Newer
images are too slow to drive without acceleration.

<a id="viewer-check"></a>
## Viewer check

The Node tests cover the viewer's logic; what happens in the page (which block a tap
picks, where a badge is put) needs a browser. [tools/viewer-check.mjs](../../tools/viewer-check.mjs)
serves the built page and a few files, drives it with Playwright as the app does
(`window.viewer.*` in, bridge messages out) and prints one line per check:

```sh
(cd web && npm run build)
node tools/viewer-check.mjs            # add a directory to keep screenshots
```

It also opens every document in [`samples/`](../../samples/README.md): the first line of each says
how many formula and diagram errors it has on purpose (`<!-- viewer-check: katex-errors=1
mermaid-errors=0 -->`), and the check fails on any other error, a library that did not load, a
formula not drawn or an image not loaded. A new sample needs that line.

It needs Playwright with Chromium on the machine, so it is not part of CI; its result
is written in the test report of a commit that changes the viewer page.

<a id="fake-github"></a>
## Fake GitHub

The core tests run the GitHub client and private clones against
[FakeGitHub](../../core/src/test/kotlin/io/github/ehabshweiki/docsreader/core/FakeGitHub.kt):
a local server with the REST paths the app uses under `/api` and repositories over
smart HTTP (through `git http-backend`), asking for the token the way GitHub does. It
records every request, so a test can assert what was sent, and what was **not**.

The same server runs on its own for the manual cases on an emulator. Tokens are made
up on the command line; none is ever written to the repository:

```sh
./gradlew :core:fakeGitHubClasspath          # writes core/build/fake-github.classpath
TOKEN="ghp_$(openssl rand -hex 18)"
java -cp "$(cat core/build/fake-github.classpath)" io.github.ehabshweiki.docsreader.core.FakeGitHub \
  --port 8099 --repos /path/to/root --user "$TOKEN=octo" --private team/handbook
# root holds <owner>/<name>.git; --deny <token>=<owner>/<name> hides a repository from a token
# for sending comments:
#   --pull <owner>/<name>=<head>:<base>   an open pull request (numbered 1, 2... per repository)
#   --without <token>=<permission>        a token without pull_requests, issues or contents
#   --no-issues <owner>/<name>            a repository with issues turned off
# for "Sign in with GitHub":
#   --client <id>                         a GitHub App whose device flow is accepted (the debug build sends fake-client)
#   --token-life <seconds>                how long an issued token lasts (28800 as on GitHub)
#   --installed <login>=<owner>/<name>,<owner>/<name>   the repositories that user gave the GitHub App
```

It answers the calls the app makes to send a comment: the open pull request of a
branch, a review comment (refused with 422 when the lines are not in the pull request's
diff, which it computes with `git diff`), a commit and its patches, a commit comment
(the position is checked against the patch), an issue. Every created object is printed
in its log, and kept in `created` for the JVM tests.

It also keeps the comments and gives them back: the review comments of a pull request
(in pages), the comments of a commit, and a reply to a review comment. A comment "made
on github.com by someone else" is made by a **second user** with the same calls the app
uses (`--user` twice):

```sh
curl -s -X POST -H "Authorization: Bearer $OTHER" http://127.0.0.1:8099/api/repos/team/handbook/pulls/1/comments \
  -d '{"body":"**question:** why?","commit_id":"<sha>","path":"docs/guide.md","line":3,"side":"RIGHT"}'
```

The JVM tests add entries to `reviewComments` and `commitComments` directly for what
the calls cannot produce: an outdated comment, one on a removed line.

It answers the **device flow** of a GitHub App (`/login/device/code`,
`/login/oauth/access_token`, the refresh included) and issues tokens that end. What
the user does in the browser is done with `curl`; the code to type is printed in the
fake's log (`device code issued: user_code=...`):

```sh
curl -X POST "http://127.0.0.1:8099/_fake/device?user_code=ABCD-EFGH&login=octo"   # approve as octo
curl -X POST "http://127.0.0.1:8099/_fake/device?user_code=ABCD-EFGH&deny=1"       # cancel
curl -X POST "http://127.0.0.1:8099/_fake/expire?login=octo"    # the tokens of octo's sign-in end now
curl -X POST "http://127.0.0.1:8099/_fake/revoke?login=octo"    # octo withdrew the permission
curl -X POST "http://127.0.0.1:8099/_fake/install?login=octo&repos=team/handbook,team/notes"   # octo chose these repositories (empty: none)
```

It lists **the repositories of the account**: `/user/repos` for a pasted token (every
repository under the root that the token is not denied), and for a sign-in
`/user/installations` with `/user/installations/<id>/repositories` (one installation
per owner of the installed repositories). As on GitHub, a token of a sign-in reads a
private repository only when the GitHub App was given it.

A **debug** build is pointed at it with an intent extra (and back with `off`):

```sh
adb shell am start -n io.github.ehabshweiki.docsreader/.MainActivity --es fakeGitHub http://10.0.2.2:8099
```

Settings then shows a red line "DEBUG: fake GitHub at ...". The repository URL in the
app is `http://10.0.2.2:8099/team/handbook.git`. The release build has none of this:
the hook lives in `app/src/debug` and cleartext HTTP is allowed in the debug manifest
only ([ADR-0004](../adr/0004-github-token-auth.md)).

Driving the emulator's screen from `adb` in software rendering: typing into a text
field inside a **dialog** can freeze the display. Fill the *Add repository* dialog
through a share intent instead (MT-01), and type long text in halves.

<a id="api-level-scan"></a>
## API-level scan

JGit is built for Java 11 and R8 does not complain about calls that are missing on old
Android versions ([ADR-0002](../adr/0002-jgit-bare-clones.md)). The scan reads the
method references in the APK's dex files and compares them with the SDK's
`platforms/android-36/data/api-versions.xml`. It must report nothing above API 26
except these, which are known and guarded:

| Reference | Why it is safe |
| --- | --- |
| `java.lang.ClassValue`, `java.util.concurrent.Flow`, `java.lang.instrument.*` | kotlinx and the desugaring library test for them before use |
| `ProcessHandle` | JGit's garbage collector; automatic GC is switched off |
| `javax.management.*`, `java.lang.management.*` | JGit's monitoring, only when enabled in git config |
| `InputStream.nullInputStream` (method reference), `java.sql.Timestamp.from` | `PatchApplier` and `ProposedTimestamp`, never used by the app |
| `StringBuilder.indexOf`, `setCharAt`, `setLength` | public on every Android version; `api-versions.xml` lists them under a hidden parent class, so the script does not see them |

The script is [tools/api-scan.py](../../tools/api-scan.py):

```sh
python3 tools/api-scan.py $ANDROID_HOME/platforms/android-36/data/api-versions.xml 26 \
  app/build/outputs/apk/release/*.apk
```

The first run is in the [report of phases 0 - 2](reports/2026-12-06-phases-0-2.md#api-scan).
Run it again on every JGit upgrade.
