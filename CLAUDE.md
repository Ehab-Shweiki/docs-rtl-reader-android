# Notes for AI coding sessions

<a id="language"></a>
## Language

- Every reply to the owner, every question and every progress note is in **Arabic**
  (Modern Standard Arabic).
- Repository documents, commit messages and identifiers are in English, except the
  [README](README.md) and [docs/progress-log.ar.md](docs/progress-log.ar.md), which are
  Arabic. Code comments are Arabic, as in the VS Code extension this app grew from.

## Memory

What earlier conversations with the owner left behind (decisions, preferences, lessons
about this environment) is loaded from this file. Keep it current:

@docs/session-memory.md

## This project

Read these before changing anything:

1. [docs/conventions.md](docs/conventions.md) - the project profile: check commands,
   step ids, what a step's commit must contain, what never goes into git.
2. [docs/progress.md](docs/progress.md) - the current step and what waits for the owner.
3. [docs/roadmap/README.md](docs/roadmap/README.md) - phases and steps; work on one
   step at a time, one step per commit.
4. [docs/architecture.md](docs/architecture.md) - the parts and how they connect.

Every commit follows the
[definition of done](docs/conventions.md#definition-of-done-for-a-step): code, tests,
the records (changelog, phase log, Arabic log, test report) in the **same** commit.
Every fact is written in one place only and linked from the others.
