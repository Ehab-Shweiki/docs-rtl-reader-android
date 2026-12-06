[↑ docs](../README.md) · [Root](../../README.md)

# Roadmap

> **Where we are now** (current step, what waits): [progress](../progress.md).

The work is split into **phases** and **steps** (`P<phase>.<step>`, one commit each).
Every phase file has the step details, the exit criteria and a **log** of what each
commit delivered.

## Phases

Legend: ✅ done · 🔄 in progress · ⬜ planned

| Phase | Goal | Status | Version | File |
| --- | --- | --- | --- | --- |
| **0** | Foundation: repository, shared viewer core with tests, app skeleton, APK from CI | ✅ | 0.1.0 | [phases-0-2-reader](phases-0-2-reader.md) |
| **1** | Reader: clone and update, file tree, Markdown with RTL, links and back, tabs | ✅ | 0.1.0 | same |
| **2** | Compare: file history, rendered diff with any commit, "since last read", code view and code diff | ✅ | 0.1.0 | same |
| **3** | Review: GitHub account, private repositories, comments sent to GitHub, existing comments, offline queue | 🔄 | 0.2.0 | [phase-3-review](phase-3-review.md) |
| **4** | Polish: background updates with notifications, search, KaTeX and Mermaid, side-by-side diff on tablets | ⬜ | 0.3.0 | [phase-4-polish](phase-4-polish.md) |

```mermaid
flowchart LR
  P0["0 Foundation"] --> P1["1 Reader"] --> P2["2 Compare"] --> P3["3 Review<br/>GitHub comments"] --> P4["4 Polish"]
```

## How the plan changes

- A step is added, split or dropped in its phase file, with a line in the file's
  *Plan changes* section saying why. Step ids are never reused.
- A decision that shapes more than one step gets an [ADR](../adr/README.md).
- Publishing on Google Play is not a phase: the build already produces a signed bundle
  when a release key is configured ([README](../../README.md#التوقيع-والنشر-على-google-play));
  the owner decides when.
