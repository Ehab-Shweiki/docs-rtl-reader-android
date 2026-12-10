[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0007 - Windows desktop is a target: the next steps keep logic out of the Android shell

Status: accepted (2026-12-10, owner: "do not forget that the app is meant to be moved
to Windows desktop, so build the later steps on that").

## Context

The app is Android only today. Its parts already differ in how much they depend on the
phone ([architecture](../architecture.md#parts)):

- `web/` is the viewer: TypeScript that any web view can run.
- `core/` is plain JVM Kotlin: the git layer over JGit, the navigation model, the
  saved state, the GitHub client, comments. It imports nothing from Android.
- `app/` is the Android shell: Compose screens, the WebView, the Keystore token store,
  the clipboard, the connectivity callback.

How the Windows app will be built is **not decided** (the same Compose screens on the
desktop, or a desktop shell with screens of its own over `core`), and choosing now
would be guessing. What can be decided now is what the steps from today on must not do
to make that move harder.

## Decision

Rules for every step from [phase 4](../roadmap/phase-4-polish.md) on:

1. **Logic lives in `core`.** Whatever decides something (an order, a search, what a
   path is, what to copy) is a pure function or class in `core`, tested on the JVM.
   `app` draws it and connects it to the phone. `core` imports no `android.*`.
2. **A platform service sits behind a small interface in `core`**, implemented in
   `app`: the token vault already does ([ADR-0004](0004-github-token-auth.md)); the
   next ones (clipboard text, notifications, the folders clones live in) follow the
   same way. A step that needs one adds the interface first.
3. **Input is not only touch.** An action that a long press reaches must also be
   reachable with a mouse and a keyboard (a right click, a shortcut, the Enter and
   Escape keys in a field). Android binds the gesture; the desktop binds its own.
   Each step's report says in one line what is in `core` and what is Android only
   (*Desktop* in the report).
4. **The viewer stays free of Android.** The app and the viewer talk through
   `window.viewer` and the messages ([architecture](../architecture.md#the-links-between-the-parts)),
   nothing else.
5. **A screen's composables take values and lambdas** (state in, events out) and read
   no Android service themselves, so they can move; the part that reads one is a thin
   wrapper.

What the desktop gets for free: clones are **bare** ([ADR-0002](0002-jgit-bare-clones.md)),
so there is no working tree and the Windows file-name problems (reserved names, case
only differences, long paths) never touch repository files; paths inside a repository
always use `/`.

## Consequences

- A step costs a little more: an interface or a function in `core` and a JVM test,
  where an Android-only line would have done.
- The Windows work starts from `core` and `web/` as they are, and its UI choice gets
  its own ADR when that phase starts ([roadmap](../roadmap/README.md#phases), phase 5).
- Android-only code that already exists (the screens, the token store) is not
  rewritten now; it is moved only when the desktop needs it.

## Alternatives weighed

- **Convert `core` to Kotlin Multiplatform now.** Not needed: a Windows app on the JVM
  uses `core` as it is, and the conversion would cost every step until then.
- **Wait until the desktop phase and untangle then.** Each step added meanwhile would
  put more logic into screens, which is the expensive part to pull out later.
- **A web or Electron shell reusing only the viewer.** It would need git rewritten in
  JavaScript; `core` already does it.
