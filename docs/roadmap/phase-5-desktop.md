[↑ Roadmap](README.md) · [Root](../../README.md)

# Phase 5: Windows desktop

> Status: 🔄 started on 2026-12-14, after release 0.3.0, at the owner's request ("then
> move on to the Windows app"). The way it is built is
> [ADR-0009](../adr/0009-desktop-compose-and-jcef.md):
>
> - Compose for desktop over `core`;
> - the same viewer (`web/`) in an embedded Chromium (JCEF);
> - checked by running the real app on Windows in CI.
>
> The rules of [ADR-0007](../adr/0007-windows-desktop-is-a-target.md) still hold.

Legend: ✅ done · 🔄 in progress · ⬜ planned

| Step | What | Status |
| --- | --- | --- |
| <a id="p51"></a>**P5.1** | **Walking skeleton.** A `desktop` module (Compose for desktop, Arabic right to left) over `core`:<br>• add a repository by its link (a clone with its progress), remove it;<br>• the folders of the branch;<br>• open a file in the viewer and follow its links (a file or folder of the repository inside the app, another site in the system browser).<br>The viewer is `web/` in an embedded Chromium with the same contract as Android (`window.viewer`, messages through `Bridge`, files from an intercepted origin). Chromium's files are inside the build, and the data folder is per system. A smoke check runs the real app on a file; CI runs it on Windows in both drawing modes and builds an MSI | ✅ |
| <a id="p52"></a>**P5.2** | **Shared screens.** Move what the Android screens still decide into `core` (building the viewer's requests, the tabs and their back stack, the history and comparison lists), and write the desktop's screens over it. On the desktop this brings history, comparisons with "since last read" and between two files ([P4.18](phase-4-polish.md#p418)), the files tree beside a file, the forward button and a page exported ([P4.19](phase-4-polish.md#p419)), the tree in every folder and the export's options ([P4.20](phase-4-polish.md#p420)), quick notes ([P4.21](phase-4-polish.md#p421)), tabs, search, settings and local files.<br>**First part built:** `ViewerRequests` and `FileHistory` in `core`. On the desktop: back and forward, a file's history pane, *with the previous*, *show* and *with the current*, *changed since you read it*, two files compared and swapped, and an update of the repository (F5).<br>**Second part built:** tabs (a strip over the viewer; Ctrl+T, Ctrl+W, Ctrl+Tab; Ctrl+click opens in a new tab; kept after a restart), a search of names or of text in the open folder with its options, find in the open file (Ctrl+F; a text hit opens with its search running), and a settings dialog.<br>**Third part built:** the files tree in the sidebar (a switch beside the folder's name; the shown file's folders open; kept after a restart), local files added to the open folder with their badge, shown, compared and deleted, and a page exported as HTML through the system's save dialog; `core` builds the export's request for both apps (`PageExport.request`) | 🔄 |
| <a id="p53"></a>**P5.3** | **GitHub on the desktop.** A `TokenVault` for Windows (DPAPI or the Credential Manager), sign-in by the device flow, private repositories, existing comments, and writing and sending comments | ⬜ |
| <a id="p54"></a>**P5.4** | **Updates in the background.** Fetch on a schedule while the app runs or sits in the tray, and a Windows notification of what changed since the user last opened each repository (the rules already in `BackgroundUpdates`) | ⬜ |
| <a id="p55"></a>**P5.5** | **Keyboard and mouse.** A shortcut for every action (Ctrl+F, Ctrl+L, Alt+← and Alt+→, F5, Ctrl+W for a tab), and a right click wherever the phone uses a long press. Panes resized by dragging, and their sizes kept | ⬜ |
| <a id="p56"></a>**P5.6** | **Packaging.** An MSI with a trimmed Java runtime and the upgrade id kept between versions, attached to a release by the release workflow. Chrome policies for the embedded Chromium (no Google sign-in, no AI mode), so that it asks Google for nothing at start. Code signing if the owner provides a certificate | ⬜ |

## Exit criteria

- On Windows, the app reads, compares and comments as the phone does.
- It is installed from an MSI attached to a release.
- The owner has run it on their own Windows machine.

## Plan changes

| Date | Change | Why |
| --- | --- | --- |
| 2026-12-15 | On the desktop the files tree takes the place of the folder's list in the sidebar (a switch beside the folder's name) instead of a pane beside the viewer, and an exported page is saved through the system's save dialog, with no share | the sidebar is already beside the viewer on a desktop; Windows has no share sheet for a file, and a saved page is opened or attached by the user |
| 2026-12-15 | P5.2's second part brings the shortcuts of what it adds (Ctrl+F, Ctrl+T, Ctrl+W, Ctrl+Tab and Ctrl+Shift+Tab); P5.5 keeps the rest (Ctrl+L, right-click menus, panes resized by dragging) | a tab or a find bar with no key is not how a desktop app is used, so each shortcut is written with the action it starts |
| 2026-12-14 | P5.2 moves the decisions into `core` first, and the desktop's screens are written over them in Compose for desktop; the screens are not moved into a shared Compose module | the Android screens use Android's string resources, its WebView and its services, so a shared module would mean writing them again anyway; what must not differ between the two apps is the decisions (what is opened, what is compared with what, when *since last read* is offered), and those are now one code |
| 2026-12-14 | P5.2's first part also brings an update of the repository (a button and F5) | without it the desktop never gets a new commit, so *changed since you read it* could never appear; the schedule in the background stays P5.4 |
| 2026-12-14 | P5.2 also brings the files tree beside a file, the forward button and exporting a page (saved with the system's file chooser), built on the phone after P5.1 | P4.19: the tree and the export are in `core` and the viewer (`FileTree`, `PageExport`, `exportPage`) |
| 2026-12-14 | P5.6 also sets Chrome policies for the embedded Chromium | two requests to Google at start are left after the P5.1 fix, and no switch stops them ([report](../testing/reports/2026-12-14-p5.1.md#google)) |
| 2026-12-14 | P5.2 also brings the comparison of two files, built on the phone after P5.1; the long-press menus become right-click menus in P5.5 | P4.18's rules are in `core` (`FileCompare`) |
| 2026-12-14 | Phase started: the way it is built decided ([ADR-0009](../adr/0009-desktop-compose-and-jcef.md)), steps P5.1 to P5.6 written, P5.1 built | the owner asked to publish 0.3.0 and then to move on to the Windows app |
| 2026-12-10 | Phase created | the owner said the app is meant to move to Windows desktop and asked that the later steps be built on that |

<a id="log"></a>
## Log

| Commit | Date | Step | What it delivered |
| --- | --- | --- | --- |
| this commit | 2026-12-15 | P5.2 | Third part:<br>• in `core`, `PageExport.request` and `PageExport.title` build the export's request with the platform's words (`ExportLabels`); the Android app calls them;<br>• `DesktopModel` builds the files tree (`FileTree`, kept in `settings.treePanel`), adds local files to the open folder (`LocalFiles`, a taken name gets a number), opens, compares and deletes them, and exports the page shown;<br>• `ChromiumViewer` serves `~local` files, keeps the comparison's layout, and joins the exported page's parts (`PageChunks`);<br>• fix: text outside the basic plane (an emoji) cut a message between the page and the app; `bridge.js` and `bmpOnly` write each half of its pair as `\uXXXX`;<br>• `FilesPanels.kt`: the tree, the local rows with their badge, the export dialog and the system's file dialogs;<br>• the smoke run exports the page and opens a local copy of the file in the tree, and `tools/desktop-smoke.ps1` checks both;<br>• 2 core tests, 4 desktop tests ([report](../testing/reports/2026-12-15-p5.2-files.md)) |
| `1eac68a` | 2026-12-15 | P5.2 | Second part:<br>• `DesktopModel` keeps a `Workspace` of tabs (open, close, step, a new tab from a click with Ctrl), saved and restored after a restart, and the tabs of a removed repository are closed;<br>• a search of names (`PathSearch`) or of text (`GitRepo.searchText` with `TextMatcher`) in the open folder, run off the window's thread and cancelled by a new query; a text hit opens its file at its line with its search running;<br>• `ChromiumViewer` handles the viewer's `findOpen`, `findClose` and `found`, and calls `find`, `findStep` and `findClear`;<br>• `Panels.kt`: the tab strip, the search box and its results, the find bar and the settings dialog;<br>• the smoke run searches the text for a word of the file and opens the hit, and `tools/desktop-smoke.ps1` fails if the find bar found nothing;<br>• 2 desktop tests ([report](../testing/reports/2026-12-15-p5.2.md)) |
| `8f97932` | 2026-12-14 | P5.2 | First part:<br>• in `core`, `ViewerRequests` (the viewer's request for a location, moved from the app) and `FileHistory` (a version, *with the previous*, *with the current*, *since last read*, the read mark); the Android app calls them;<br>• on the desktop, `DesktopModel` keeps a tab with back and forward, the history, the comparison of two files and the read marks, and updates a repository; `Main.kt` has a bar over the viewer, the banners and the history pane;<br>• the smoke run opens the history and a comparison from it, and `tools/desktop-smoke.ps1` fails if it shows no change;<br>• 13 core tests and 7 desktop tests ([report](../testing/reports/2026-12-14-p5.2.md)) |
| `f53ae36` | 2026-12-14 | P5.1 | Fix: eight more Chromium switches stop the network clock and the spelling dictionary at start; the record that no outside connection was left is corrected, with the two requests that remain and what the app costs (start, memory, size) ([report](../testing/reports/2026-12-14-p5.1.md#google)) |
| `77bd3d1` | 2026-12-14 | P5.1 | Records: the first run of the Windows `desktop` job on `070883d` ([report](../testing/reports/2026-12-14-p5.1.md#windows)). On `windows-latest`, the app drew `README.md` right to left in a native window and offscreen, and `DocsRtlReader-0.3.0.msi` was built |
| `070883d` | 2026-12-14 | P5.1 | The `desktop` module:<br>• `Main.kt` (the window), `DesktopModel` (repositories, folders, the open file over `StateStore` and `RepoStorage`), `DesktopRequests` (the viewer's request for a file);<br>• `ChromiumViewer` (JCEF, `bridge.js`, the origin `app.docsreader.invalid` served from resources and git), `DesktopDirs` (the data folder per system), `Bidi` (a name's direction from its first strong letter), `Smoke` (`--smoke`);<br>• the `:desktop:smoke` task;<br>• in CI, the `desktop` job on `windows-latest` with `tools/desktop-smoke.ps1` and an MSI;<br>• `:app:buildWeb` runs with `cmd` on Windows;<br>• 12 JVM tests |
