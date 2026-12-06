[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0001 - Native shell, WebView viewer

Status: accepted (2026-12-05, owner: "the best performing")

## Context

The app must render Markdown exactly as the VS Code extension
[markdown-rtl-diff](https://github.com/Ehab-Shweiki/markdown-rtl-diff) does (per-block
direction, rendered diffs with word marks), and it must clone and read repositories
that can be large, on a phone.

## Decision

A native Kotlin app with Jetpack Compose for every screen, and a WebView that runs the
extension's rendering core for the document itself. Git runs natively (JGit).

## Consequences

- The rendering is the extension's own code, so both stay visually identical.
- Git work happens off the WebView, in Kotlin, with real threads and files.
- Two toolchains (Gradle and Node) and a bridge between them; the viewer must run on
  old WebViews (the bundle targets Chrome 66, checked on Android 9).

## Alternatives

- **A web app in a shell (Capacitor) with isomorphic-git**: one toolchain, but git in
  JavaScript is slow and memory hungry on large repositories.
- **Rendering Markdown natively**: no shared code with the extension; the diff
  renderer would have to be written and kept in step twice.
