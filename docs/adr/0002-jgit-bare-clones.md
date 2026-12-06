[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0002 - JGit 6 over bare clones, rewritten for Android 8 - 12

Status: accepted (2026-12-06)

## Context

The app only reads repositories: it never edits, commits or pushes. It needs any
commit's version of a file at once, and updates that can never conflict. Phone storage
is small, so shallow clones matter.

JGit 6 is built for Java 11. A scan of the built APK against the Android API levels
found calls that exist only from Android 13 (`InputStream.readAllBytes`, `readNBytes`,
`new IndexOutOfBoundsException(int)`), on the path that reads every repository's
config. JGit 5.13 targets Java 8 but has no shallow clone.

## Decision

- Repositories are **bare clones**: files are read from git objects, there is no
  working tree, `fetch` only moves refs.
- **JGit 6.10** stays. A class visitor in `buildSrc` (AGP instrumentation, applied to
  `org.eclipse.jgit.*` only) redirects those calls to `core/JavaCompat`.
- A custom `SystemReader` keeps JGit away from what Android lacks: no user or system
  git config, no `git` process, automatic garbage collection off.

## Consequences

- minSdk stays 26 with shallow clones available.
- Every JGit upgrade needs the [API scan](../testing/README.md#api-level-scan) and the
  [device test](../testing/README.md#on-a-device) again, on the R8 build too.
- `JavaCompat`'s method names and signatures are part of the build: changing them
  breaks the rewrite.

## Alternatives

- **JGit 5.13**: no rewrite, but no shallow clone.
- **A native git (libgit2)**: an NDK build and JNI layer to own.
