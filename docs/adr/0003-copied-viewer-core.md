[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0003 - The viewer core is copied from the extension

Status: accepted (2026-12-05, owner: "copy")

## Context

`rtl.ts`, `diff.ts` and `renderer.ts` come from the VS Code extension. They could be
shared as a package or copied.

## Decision

Copy them into [`web/src/core`](../../web/src/core) together with their tests, and let
the two projects move separately.

## Consequences

- No release coupling between the extension and the app.
- A fix on one side has to be carried to the other by hand. Known case: the word-diff
  fix for a changed image description (2026-12-06) is in the app and not yet in the
  extension ([progress - waits](../progress.md#where-we-are)).
