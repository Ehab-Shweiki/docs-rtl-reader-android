[↑ Roadmap](README.md) · [Root](../../README.md)

# Phases 0 - 2: foundation, reader, compare

> Status: ✅ done on 2026-12-06, version 0.1.0. These phases were built before the step
> records existed, in two commits; the log below is their record.

## What was delivered

| Phase | Delivered |
| --- | --- |
| 0 Foundation | The repository; `web/` with the extension's `rtl`, `diff`, `renderer` and their tests ([ADR-0003](../adr/0003-copied-viewer-core.md)); the Gradle project (`core`, `app`, `buildSrc`); CI that builds debug and release APKs and a bundle |
| 1 Reader | Clone (full or shallow), update, branches; file tree with breadcrumbs; Markdown with per-block direction; relative, absolute, heading and line links; back and forward per tab; several tabs, kept across restarts; Arabic and English interface |
| 2 Compare | File history that follows renames; commit list and the files each commit changed; rendered Markdown diff with word marks; code view with highlighting and unified code diff with intra-line marks and folding; compare with last read, a branch or any commit; "changed since you last read it" |

## Exit criteria

| Criterion | Result |
| --- | --- |
| The git layer works on a real Android runtime, on the R8 build | ✅ Android 9 emulator ([report](../testing/reports/2026-12-06-phases-0-2.md#on-a-device)) |
| The viewer works on an old WebView | ✅ WebView 66 (same report) |
| No reference to an API above minSdk 26 reaches a used code path | ✅ [API scan](../testing/README.md#api-level-scan) |
| CI builds the APKs and the bundle | ✅ both pushes |

Not verified, carried to the owner: a clone over **https from GitHub** and a run on a
**real phone** ([progress - waits](../progress.md#where-we-are)).

<a id="log"></a>
## Log

| Commit | Date | What it delivered |
| --- | --- | --- |
| `e57e0b8` | 2026-12-06 | The whole app of phases 0 - 2: viewer bundle, git layer with JVM tests, Compose screens, CI, Arabic README |
| `a538d90` | 2026-12-06 | Verification on Android 9 and the fixes it led to: the JGit rewrite for Android 8 - 12, old-WebView support, the image-description diff bug, text direction in the Arabic interface, the compare sheet; the on-device test |
