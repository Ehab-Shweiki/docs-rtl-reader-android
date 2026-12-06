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
| Done in phase 3 | all four steps: [P3.1](roadmap/phase-3-review.md#p31) GitHub account with a personal access token; [P3.2](roadmap/phase-3-review.md#p32) write a comment, kept on the device; [P3.3](roadmap/phase-3-review.md#p33) send comments to GitHub; [P3.4](roadmap/phase-3-review.md#p34) show the comments already on GitHub, and reply |
| Current step | none open. The phase's exit waits for the [owner's run on the real GitHub](#waits-for-the-owner) |
| Next | version 0.2.0 when the owner decides, then [phase 4](roadmap/phase-4-polish.md) |
| Branch | `claude/android-docs-review-app-o86ym0` (no pull request opened; the owner has not asked for one) |
| CI | green on `368449d` |

## What works today

Everything in [phases 0 - 2](roadmap/phases-0-2-reader.md): clone and update public
repositories, browse, read Markdown right to left, follow links, tabs with their own
history, compare any two versions of a file, file and repository history.

From phase 3: sign in to GitHub with a personal access token (stored encrypted), clone
and update **private** repositories, clear messages when access is refused; write a
comment on a block or a line (four types), kept on the device with its block marked,
following its lines across updates; **send** it to GitHub as a review comment on the
branch's pull request, a comment on a commit or an issue, from a queue that waits for
the connection; **see the comments others wrote on GitHub** on their lines (review
comments of the branch's pull request, comments on a commit), kept for reading offline,
and **reply** to them through the same queue. **Everything that talks to GitHub was
verified against the fake GitHub only.** The user-facing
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
| Comment store, line tracking between versions, placement | JVM tests | pass |
| Picking blocks and lines, comment marks in the viewer page | [Viewer check](testing/README.md#viewer-check) in headless Chromium | pass |
| Writing, editing, deleting comments; restart; update that moves or changes the lines | [Manual cases MT-25 - MT-37](testing/manual.md) on the emulator (debug; the restart case also on R8) | pass |
| Choosing the form of a comment, what is sent in each, positions in a diff, each refusal | JVM tests against the fake GitHub serving a real git repository | pass |
| Sending from the app: the three forms, a suggestion on several lines, the queue without a connection, a refusal, a revoked token, *Send all*, signed out | [Manual cases MT-39 - MT-51](testing/manual.md) on the emulator against the fake server (debug build; saved send state also read by the R8 build) | pass |
| Reading review and commit comments, turning them into lines, replies, the saved copy | JVM tests against the fake GitHub, a second user writing the comments | pass |
| Comments from GitHub in the app: badges, the discussion panel, a reply sent and read back once, offline, restart, lines that moved or changed, a missing permission, signed out | [Manual cases MT-53 - MT-63](testing/manual.md) on the emulator against the fake server (debug build) | pass |
| APIs above minSdk | [API scan](testing/README.md#api-level-scan) of the release APK | only guarded references |

<a id="waits-for-the-owner"></a>
## What waits for the owner

| # | What | Why it needs the owner |
| --- | --- | --- |
| 1 | Install the APK on a **real phone** and run [MT-12 and MT-13](testing/manual.md): clone a public repository over https from GitHub, read, compare | The emulator here has no internet access and is Android 9 only; newer Android versions were too slow to drive without hardware acceleration |
| 2 | Sign in with a real token ([how to create it](github-token.md)), clone a **private** repository from GitHub, try *Create a token* ([MT-23, MT-24](testing/manual.md)) | Everything about the account was verified against a fake server only. A real token must never be given to a session or committed; only the owner's phone can hold it |
| 3 | **Send comments to the real GitHub** from the phone: a review comment, a suggestion on two lines, a commit comment, an issue ([MT-52](testing/manual.md)); tell the session what github.com shows | The three forms were exercised against a fake server written from GitHub's documentation. Only the real GitHub can confirm it accepts them as sent, in particular a review comment bound to a commit that is not the newest of the pull request |
| 4 | **Read and answer comments on the real GitHub**: write a review comment and a commit comment on github.com, *Update* in the app, reply to both, then push a change to a commented line ([MT-64](testing/manual.md)); tell the session what the app and github.com show | The names of the fields GitHub sends were taken from its documentation, and the fake server was written from the same reading, so it cannot show a mistake in it |
| 5 | Write a comment **in Arabic** on the phone, and look at the comment panels in the dark theme ([MT-38](testing/manual.md)) | `adb` cannot type Arabic into the emulator; only Latin text was typed there |
| 6 | Decide when phase 3 becomes **version 0.2.0**, and whether to tag `v0.1.0` (CI then attaches the APK to a GitHub release) | A release is the owner's call |
| 7 | The VS Code extension has the same bug fixed here in `a538d90` (a changed image description breaks the word diff) | It is another repository; no change was asked for there |

## Known limits

- No automated test runs the Compose screens: they are checked by the
  [manual cases](testing/manual.md) only (a crash in the comment form was found that
  way in P3.2). A Compose UI test for the comment flow is still worth adding.
- A draft being typed is lost if the app is closed before *Save*.
- Waiting comments are sent **while the app is open** (on *Send*, when the network
  comes back, after a sign-in), not in the background.
- The release build talks to the real GitHub only, so sending and reading comments
  were exercised on the **debug** build; on the R8 build only reading the saved send
  state was checked (in P3.3).
- Comments on GitHub are read **when the repository is updated** (and when a commit is
  shown), not in the background. Comments on the old side of a diff, on a whole file
  or a whole commit, and issues are not shown, and nothing says they exist. At most
  1000 review comments of a pull request are read. A discussion cannot be resolved,
  and someone else's comment cannot be edited, from the app.
- A sent comment cannot be edited or deleted on GitHub from the app; if GitHub's answer
  is lost on the way back, sending again makes a duplicate.
- A pull request opened **from a fork** is not found: the app looks for the branch in
  the repository it cloned.
- Only GitHub is supported for accounts and comments; other hosts can be cloned when
  they are public ([ADR-0004](adr/0004-github-token-auth.md)).
- Large repositories: a full clone of a big history is slow on a phone; the shallow
  option exists for that.
- No search, no background update yet ([phase 4](roadmap/phase-4-polish.md)).
