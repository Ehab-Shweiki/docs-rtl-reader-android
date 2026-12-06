[↑ docs](README.md) · [Root](../README.md)

# Progress

> Where the project is today. Updated by every commit that changes the current step,
> what works, or what waits. The story of each commit is in the
> [Arabic log](progress-log.ar.md); the numbers are in the
> [test reports](testing/reports/README.md).

<a id="where-we-are"></a>
## Where we are

| | |
| --- | --- |
| Version | 0.1.0 (reader and compare); 0.2.0 is phase 3 |
| Done in phase 3 | [P3.1](roadmap/phase-3-review.md#p31) GitHub account with a personal access token |
| Current step | [P3.2](roadmap/phase-3-review.md#p32) write a comment |
| Next | [P3.3](roadmap/phase-3-review.md#p33) send comments to GitHub |
| Branch | `claude/android-docs-review-app-o86ym0` (no pull request opened; the owner has not asked for one) |
| CI | green on `7b0cc4e` |

## What works today

Everything in [phases 0 - 2](roadmap/phases-0-2-reader.md): clone and update public
repositories, browse, read Markdown right to left, follow links, tabs with their own
history, compare any two versions of a file, file and repository history.

From phase 3: sign in to GitHub with a personal access token (stored encrypted), clone
and update **private** repositories, clear messages when access is refused. The user-facing
list is in the [README](../README.md#الميزات).

## What was verified, and how

| What | How | Result |
| --- | --- | --- |
| Viewer (rendering, direction, diff, links) | Node tests | pass |
| Git layer | JVM tests against repositories created on disk | pass |
| Git layer on Android's runtime, debug and R8 builds | Instrumented test on an Android 9 emulator, cloning over `git://` from the host | pass |
| The app end to end | [Manual cases MT-01 - MT-11](testing/manual.md) on the same emulator, R8 build | pass |
| Old system WebView | The emulator's WebView 66 | pass after fixes |
| GitHub client, credentials only to GitHub, private clone and update | JVM tests against a [fake GitHub server](testing/README.md#fake-github) (REST and git over HTTP) | pass |
| Token store on the Android Keystore, debug and R8 builds | Instrumented test on the emulator | pass |
| Sign-in, sign-out and every refusal message | [Manual cases MT-14 - MT-22](testing/manual.md) on the emulator against the fake server | pass |
| APIs above minSdk | [API scan](testing/README.md#api-level-scan) of the release APK | only guarded references |

<a id="waits-for-the-owner"></a>
## What waits for the owner

| # | What | Why it needs the owner |
| --- | --- | --- |
| 1 | Install the APK on a **real phone** and run [MT-12 and MT-13](testing/manual.md): clone a public repository over https from GitHub, read, compare | The emulator here has no internet access and is Android 9 only; newer Android versions were too slow to drive without hardware acceleration |
| 2 | Sign in with a real token ([how to create it](github-token.md)), clone a **private** repository from GitHub, try *Create a token* ([MT-23, MT-24](testing/manual.md)) | Everything about the account was verified against a fake server only. A real token must never be given to a session or committed; only the owner's phone can hold it |
| 3 | Decide whether to tag `v0.1.0` (CI then attaches the APK to a GitHub release) | A release is the owner's call |
| 4 | The VS Code extension has the same bug fixed here in `a538d90` (a changed image description breaks the word diff) | It is another repository; no change was asked for there |

## Known limits

- Only GitHub is supported for accounts and comments; other hosts can be cloned when
  they are public ([ADR-0004](adr/0004-github-token-auth.md)).
- Large repositories: a full clone of a big history is slow on a phone; the shallow
  option exists for that.
- No search, no background update yet ([phase 4](roadmap/phase-4-polish.md)).
