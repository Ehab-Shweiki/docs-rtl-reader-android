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
| <a id="p52"></a>**P5.2** | **Shared screens.** Move what the Android screens still decide into `core` (building the viewer's requests, the tabs and their back stack, the history and comparison lists), then move the screens into a shared Compose module, screen by screen. On the desktop this brings history, comparisons with "since last read" and between two files ([P4.18](phase-4-polish.md#p418)), the files tree beside a file, the forward button and a page exported ([P4.19](phase-4-polish.md#p419)), the tree in every folder and the export's options ([P4.20](phase-4-polish.md#p420)), quick notes ([P4.21](phase-4-polish.md#p421)), tabs, search, settings and local files | ⬜ |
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
| 2026-12-14 | P5.2 also brings the files tree beside a file, the forward button and exporting a page (saved with the system's file chooser), built on the phone after P5.1 | P4.19: the tree and the export are in `core` and the viewer (`FileTree`, `PageExport`, `exportPage`) |
| 2026-12-14 | P5.6 also sets Chrome policies for the embedded Chromium | two requests to Google at start are left after the P5.1 fix, and no switch stops them ([report](../testing/reports/2026-12-14-p5.1.md#google)) |
| 2026-12-14 | P5.2 also brings the comparison of two files, built on the phone after P5.1; the long-press menus become right-click menus in P5.5 | P4.18's rules are in `core` (`FileCompare`) |
| 2026-12-14 | Phase started: the way it is built decided ([ADR-0009](../adr/0009-desktop-compose-and-jcef.md)), steps P5.1 to P5.6 written, P5.1 built | the owner asked to publish 0.3.0 and then to move on to the Windows app |
| 2026-12-10 | Phase created | the owner said the app is meant to move to Windows desktop and asked that the later steps be built on that |

<a id="log"></a>
## Log

| Commit | Date | Step | What it delivered |
| --- | --- | --- | --- |
| `f53ae36` | 2026-12-14 | P5.1 | Fix: eight more Chromium switches stop the network clock and the spelling dictionary at start; the record that no outside connection was left is corrected, with the two requests that remain and what the app costs (start, memory, size) ([report](../testing/reports/2026-12-14-p5.1.md#google)) |
| `77bd3d1` | 2026-12-14 | P5.1 | Records: the first run of the Windows `desktop` job on `070883d` ([report](../testing/reports/2026-12-14-p5.1.md#windows)). On `windows-latest`, the app drew `README.md` right to left in a native window and offscreen, and `DocsRtlReader-0.3.0.msi` was built |
| `070883d` | 2026-12-14 | P5.1 | The `desktop` module:<br>• `Main.kt` (the window), `DesktopModel` (repositories, folders, the open file over `StateStore` and `RepoStorage`), `DesktopRequests` (the viewer's request for a file);<br>• `ChromiumViewer` (JCEF, `bridge.js`, the origin `app.docsreader.invalid` served from resources and git), `DesktopDirs` (the data folder per system), `Bidi` (a name's direction from its first strong letter), `Smoke` (`--smoke`);<br>• the `:desktop:smoke` task;<br>• in CI, the `desktop` job on `windows-latest` with `tools/desktop-smoke.ps1` and an MSI;<br>• `:app:buildWeb` runs with `cmd` on Windows;<br>• 12 JVM tests |
