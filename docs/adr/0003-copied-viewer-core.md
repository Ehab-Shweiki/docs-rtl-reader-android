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
- A fix on one side has to be carried to the other by hand. The fixes made in the app up
  to 2026-12-14 (the image description, GitHub heading ids, tables row by row, lists item
  by item, blocks paired by likeness) were carried to the extension's side preview in
  [P4.5](../roadmap/phase-4-polish.md#p45); the functions are kept the same in both, the
  extension's without the side-by-side branches. Features of the app's viewer (side by
  side, formulas and diagrams, fitting tables, find) stay in the app.
