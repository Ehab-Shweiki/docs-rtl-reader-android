[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0009 - The desktop app: Compose for desktop over `core`, the viewer in an embedded Chromium (JCEF)

Status: accepted (2026-12-14, when phase 5 started; owner: "then move on to the Windows
app").

## Context

[ADR-0007](0007-windows-desktop-is-a-target.md) made Windows desktop a target and left
the way it is built open until the phase started:

| Question left open | What is known now |
| --- | --- |
| The screens: the same Compose screens, or a desktop shell | `core` is plain JVM Kotlin and runs on a desktop as it is. The Android screens are Compose (androidx), but parts of them still read Android services (`ViewModel`, `Context`, the WebView, the Keystore) |
| The viewer in WebView2 or in an embedded Chromium | The viewer (`web/`) needs four things from its host: run `window.viewer.open(request)`, receive JSON messages, serve its own files and the repository's files from one origin **without a server**, and a Chromium recent enough for its CSS and for KaTeX and Mermaid |
| Tokens, background updates, packaging | Each behind an interface or a later step |

## Decision

1. **A `desktop` Gradle module** in Kotlin/JVM 17 with **Compose Multiplatform for
   desktop** (1.9.3), over `core` as it is. The desktop screens are written in this
   module first (P5.1 is a walking skeleton). An Android screen moves into a shared
   Compose module when the step that needs it on the desktop frees it of Android
   services (P5.2 on). There is no rewrite of everything at once.
2. **The viewer is `web/` as built for Android**, run in a Chromium embedded through
   **JCEF** (`me.friwi:jcefmaven` 152.0.6, Chromium 152). The contract is the same as
   on Android ([architecture](../architecture.md#the-links-between-the-parts)):
   - the app calls `window.viewer.open(request)`;
   - the page sends messages through `window.Bridge.postMessage`. On the desktop this
     is a small script (`desktop/src/main/resources/desktop/bridge.js`) that the app
     inserts into `viewer.html` when it serves the page. It forwards the messages to
     JCEF's `window.cefQuery`;
   - files come from the origin `https://app.docsreader.invalid`. This is a name
     reserved by RFC 2606, so no server answers it: a JCEF resource handler answers
     every request itself (Chromium may still look the name up first). `/assets/web/*` comes from the
     app's resources and `/repo/<id>/<rev>/<path>` comes from git;
   - a link to another site opens in the system browser, and the page itself never
     navigates away.
3. **Chromium's files ship inside the build.** The `jcef-natives-<platform>` jar is
   chosen for the build machine (a Windows build carries Windows files). The files are
   unpacked into the data folder on first start. Nothing is downloaded at run time.
4. **The data folder** depends on the system, and the `DOCS_READER_HOME` variable
   overrides it:

   | System | Folder |
   | --- | --- |
   | Windows | `%LOCALAPPDATA%\DocsRtlReader`. Not the roaming `%APPDATA%`, because clones are large |
   | macOS | `~/Library/Application Support/DocsRtlReader` |
   | Linux | `$XDG_DATA_HOME/docs-rtl-reader` |

   It uses the same `state.json` ([`StateStore`](../../core/src/main/kotlin/io/github/ehabshweiki/docsreader/core/StateStore.kt))
   and the same `repos/` layout (`RepoStorage`) as Android.
5. **How Chromium draws.** On Windows and macOS it draws in a native window. On Linux
   it draws offscreen, because there a native window inside Compose's `SwingPanel`
   gets no size. `DOCS_READER_OFFSCREEN=true|false` overrides the default. These
   switches are always passed:
   - `--no-first-run`;
   - `--disable-background-networking` and `--disable-component-update`;
   - `--disable-features=NetworkTimeServiceQuerying` (the network clock);
   - `--disable-sync`, `--disable-domain-reliability`,
     `--disable-client-side-phishing-detection`, `--no-service-autorun`,
     `--disable-default-apps`, `--disable-field-trial-config`, `--metrics-recording-only`
     (with them the spelling dictionary is not downloaded).

   The viewer is local pages and needs nothing from Google's services. Two requests are
   still sent at start, by services of the Chrome runtime that no switch stops: the
   profile's Google accounts and a check of Chrome's AI mode
   ([report](../testing/reports/2026-12-14-p5.1.md#google)). Chrome policies set by the
   installer are to stop them (P5.6).

   Done in P5.6, not by the installer but by the app at each start, in a place of its own
   (`chrome_policy_id`). The accounts' request, which no policy stopped, is sent to a reserved name
   by `--gaia-url`; the check of the AI mode, which a policy stopped on Linux but not on Windows,
   goes to another by `--google-base-url`; a policy stops connections ahead
   ([report](../testing/reports/2026-12-15-p5.6.md#google)).
6. **Checked by running the real app.** `--smoke <repository> <file> [image]` runs
   these steps in order:
   1. clones the repository into a temporary folder;
   2. opens the file and waits for the viewer's `rendered`;
   3. reads the page through the bridge (direction, headings, tables, formulas,
      diagrams, broken images);
   4. saves a picture of the window.

   CI runs it on `windows-latest` in both drawing modes and builds an MSI installer.

## Why `--no-first-run` is not optional

From Chromium 152, a new cache folder counts as a **first run**. Under JCEF, Chromium
then stops before any page is shown, and the stop depends on how it draws:

| How it draws | What happens |
| --- | --- |
| Offscreen | `ContentMainRun` exits with code 28 (`EULA_REFUSED`) |
| Native window | `CefApp.N_Initialize` waits forever, and the app hangs on its first window |

The cause was found in a Linux container under Xvfb, from Chromium's own log
(`DOCS_READER_CEF_LOG`). Every new install starts with a new cache folder, so a
Windows user would meet it on the first start too.

## Consequences

- **Size.** The install is large: the build machine's Chromium (the Linux natives jar
  is about 150 MB and unpacks to about 360 MB) plus a Java runtime. The packaging step (P5.6) trims the Java
  modules (117 MB instead of 162 MB with JDK 21); Chromium stays as it is.
- **Updates.** Chromium is updated by raising the jcefmaven version. Its security fixes
  follow Chromium's with JCEF's delay.
- **One viewer.** A fix to the viewer reaches Android and the desktop together. The
  desktop never needs a copy.
- **Chromium is Chrome.** CEF 152 runs Chrome's own services in the app's profile. The
  switches above stop most of what they ask from Google at start; what is left needs
  Chrome policies (P5.6).
- **Two drawing modes to keep working.** The smoke check covers both on Windows.
- **Duplicated screens for now.** Until P5.2 moves them, some screens exist twice: the
  Android ones, and the desktop's own in `desktop/`.

## Alternatives weighed

| Alternative | Why it was not chosen |
| --- | --- |
| **WebView2** (Edge's engine, already installed on Windows 10 and 11) | Much smaller. But it has no maintained Java binding: it needs JNI or a separate native host, and it is Windows only |
| **JavaFX WebView** | An old WebKit, behind on CSS and on bidirectional text, and a second UI toolkit beside Compose |
| **An Electron or Tauri shell** | Git would have to be rewritten in JavaScript, or run as a JVM sidecar ([ADR-0007](0007-windows-desktop-is-a-target.md#alternatives-weighed)) |
| **A local HTTP server for the viewer** | Simpler than intercepting requests, but it opens a port through which other programs on the machine could read the repositories |
| **Downloading Chromium on first start** (jcefmaven's default) | A smaller installer, but the first start needs the network and trusts a download made at run time |
