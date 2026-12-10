[↑ Roadmap](README.md) · [Root](../../README.md)

# Phase 5: Windows desktop

> Status: ⬜ planned, not started. The owner wants the app on Windows desktop
> ([ADR-0007](../adr/0007-windows-desktop-is-a-target.md)). This file holds only what is
> known today; its steps are written when the phase starts, and the way the screens are
> built (the same Compose screens or a desktop shell of their own) gets its own ADR then.

## What is decided

The rules the steps of [phase 4](phase-4-polish.md) and later follow so that the move
is cheap: logic in `core`, platform services behind interfaces, mouse and keyboard
ways for every touch action, a viewer free of Android.

## What is left open

| Question | Why it waits |
| --- | --- |
| Screens: shared Compose or a desktop shell | Depends on how far the Compose screens end up free of Android services |
| The viewer in a desktop web view (WebView2 or an embedded Chromium) | Needs a trial with the real bundle |
| Where tokens are kept on Windows (Credential Manager or DPAPI) | Behind the `TokenVault` interface of `core` |
| Background update and notifications on Windows | [P4.1](phase-4-polish.md) is built for the phone first |
| Packaging: an installer, updates, signing | The owner's choice |

## Plan changes

| Date | Change | Why |
| --- | --- | --- |
| 2026-12-10 | Phase created | the owner said the app is meant to move to Windows desktop and asked that the later steps be built on that |
