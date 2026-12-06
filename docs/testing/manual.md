[↑ Testing](README.md) · [Root](../../README.md)

# Manual tests

> What to do by hand, and what you should see. Each case has an id, the step that
> added it, and the last time it was run. A case run only on an emulator says so.

Setup for an emulator: [testing - on a device](README.md#on-a-device). On a phone use
any public repository URL instead of `git://10.0.2.2/sample.git`.

## Reader (phases 0 - 2)

| Id | Do | Expect | Last run |
| --- | --- | --- | --- |
| MT-01 | Share a repository URL from another app to the reader | The *Add repository* dialog opens with the URL filled in | 2026-12-06, Android 9 emulator ✅ |
| MT-02 | Add a repository and tap *Clone* | Progress, then the file tree of the default branch | same ✅ |
| MT-03 | Open an Arabic `README.md` | Text right to left, images from the repository, inline code left to right, tables aligned to the right | same ✅ |
| MT-04 | Tap a relative link, a `/absolute` link, and a link to a heading in another file; press back after each | The target opens (scrolled to the heading); back returns to the same scroll position | same ✅ |
| MT-05 | Tap a link to a file that does not exist | A message "Not found in this version: path" | same ✅ |
| MT-06 | Long-press a link | A new tab opens in the background; the tab count goes up; the tab list shows both | same ✅ |
| MT-07 | Close the app and open it again | The same tabs and the same file | same ✅ |
| MT-08 | Push a commit to the remote, tap *Update* | A banner "N files changed in the last update"; tapping it lists the files; a new file opens as an all-green diff | same ✅ |
| MT-09 | Open a file, tap *Compare*, choose an older commit | A rendered diff: added, changed and removed blocks, changed words marked; the arrows jump between changes | same ✅ |
| MT-10 | Open a source file, compare it with an older commit | Line numbers of both sides, changed characters marked, unchanged lines folded ("N unchanged lines") | same ✅ |
| MT-11 | Set the device language to Arabic | Every screen mirrored; file names such as `.vscode` read correctly; commit rows keep the id in one piece | same ✅ |
| MT-12 | Clone a public repository **from GitHub over https** | As MT-02 | not run: the emulator has no internet here; **owner, on a phone** |
| MT-13 | Use the app for a few minutes on a real phone: scroll long files, switch tabs, rotate | No stutter, no crash | not run; **owner** |

## GitHub account (P3.1)

On an emulator these cases use the debug build and the
[fake GitHub server](README.md#fake-github); on a phone, the real GitHub and a token
made as in [github-token.md](../github-token.md).

| Id | Do | Expect | Last run |
| --- | --- | --- | --- |
| MT-14 | Settings: paste a wrong token, tap *Sign in* | A message under the field: GitHub did not accept this token. Leave Settings and come back: the message is gone | 2026-12-06, Android 9 emulator, fake GitHub ✅ |
| MT-15 | Paste a valid token, tap *Sign in* | The account's login and name replace the form; "Signed in as ..." | same ✅ |
| MT-16 | Signed out, add (or update) a private repository | "This repository is private or does not exist. Sign in ..." with a *Sign in* button that opens Settings | same ✅ |
| MT-17 | Signed in, add a private repository; push a commit to it and tap *Update* | It clones and opens; the update shows the changed file | same ✅ |
| MT-18 | Restart the device, open the app, update the private repository | Still signed in; the update works | same ✅ |
| MT-19 | Sign in with a token that does not include the repository, tap *Update* | "GitHub did not find this repository for your account ..." with a *GitHub account* button; still signed in | same ✅ |
| MT-20 | Revoke the token on GitHub, tap *Update* | "GitHub no longer accepts your token ..."; the app is signed out | same ✅ |
| MT-21 | Settings: *Sign out*, confirm | The form is back; the next update of a private repository asks for a sign-in; cloned repositories still open | same ✅ |
| MT-22 | With GitHub unreachable (network off), paste a token, tap *Sign in* | "No connection to the server." | same ✅ (server stopped; debug and R8 builds) |
| MT-23 | **With a real token**: sign in, clone one of your private repositories from GitHub, update it | As MT-15 and MT-17 | not run: no real token may be given to a session; **owner, on a phone** |
| MT-24 | Tap *Create a token* | The browser opens GitHub's new-token page with the name and the three permissions filled in | not run: no browser with internet on the emulator; **owner** |
