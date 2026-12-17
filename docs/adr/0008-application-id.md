[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0008 - The application id `io.github.ehabshweiki.docsreader`

Status: accepted (chosen when the project started, 2026-12-05; written down on
2026-12-10 after the owner asked why the folder carries that name). Since 2026-12-17 the id and the
packages are `io.github.ehabshweiki.repolens` ([ADR-0012](0012-every-name.md)); the reasoning below
holds for the new name.

## Context

The folder `app/src/main/java/io/github/ehabshweiki/docsreader/` is the Kotlin package
`io.github.ehabshweiki.docsreader`. The same string is used in three roles:

| Role | Where | What it is for |
| --- | --- | --- |
| `applicationId` | [app/build.gradle.kts](../../app/build.gradle.kts) | The identity of the app on a phone and on Google Play: what makes an install an update of the previous one |
| `namespace` | same file | The package the build generates `R` and `BuildConfig` in |
| Kotlin packages | `app/`, `core/` | The code's own organisation; users never see them |

Its three parts are not the repository's name. `io.github` is the usual start for a
project hosted on GitHub that has no domain of its own (it is the reverse of
`github.io`, which GitHub gives every account); `ehabshweiki` is **the owner's GitHub
account name**; `docsreader` is the app. The repository is called
`docs-rtl-reader-android` and appears nowhere in it. The account part makes the id
unique in the world: another person's `docsreader` has a different id.

## Decision

Keep it. A neutral id (one on a domain the project owns, or on a GitHub organisation)
is possible, but only the owner can choose that name, and nothing forces the choice
now.

## Consequences

What changing it later costs depends on which of the three roles changes:

- **`applicationId`** is the expensive one. A different id is a *different app* to
  Android: the installed copy is not updated, the new one sits beside it with empty
  state and no sign-in, and on Google Play the id can **never** be changed once the
  app is published. So it must be settled before the first Play release. Today the
  only installs are the owner's sideloaded ones.
- **`namespace` and the Kotlin packages** can change without touching the
  `applicationId` (they are separate settings). Renaming them is mechanical: move the
  folders of `app/` and `core/` (and their tests), the imports, the keep rules in
  `app/proguard-*.pro`, and the links in the documents. Nothing a user sees changes.
- **Windows desktop** ([ADR-0007](0007-windows-desktop-is-a-target.md)): the desktop
  app reuses `core` with its package as it is, and has its own identity in its
  installer, which need not match the Android id.

If the owner wants a neutral name, it is one `chore` commit (the id, and the packages
if wanted), done before the first Play release.

## Alternatives weighed

- **A package named after the repository** (`...docsrtlreader`): it would tie the code
  to a repository name that can change, and say nothing about who owns the id.
- **`com.example.*` or `app.docsreader`**: not unique, and Google Play refuses
  `com.example`.
