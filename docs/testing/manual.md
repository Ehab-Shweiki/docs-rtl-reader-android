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
