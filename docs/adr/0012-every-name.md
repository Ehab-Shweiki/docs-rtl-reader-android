[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0012 - Every identifier takes the name RepoLens; the data starts again

Status: accepted (2026-12-17, with [P4.41](../roadmap/phase-4-polish.md#p441); owner: "change the app's name in the
remaining places too; do not worry about the data"). It replaces the list of identifiers that
[ADR-0011](0011-app-name.md) kept, and the id that [ADR-0008](0008-application-id.md) chose. Its rows for
Android's application id and the sideload key are replaced by [ADR-0014](0014-update-in-place.md): the first
id and key came back, and the data is carried over.

## Context

ADR-0011 renamed what a person sees and downloads, and kept the identifiers that hold data or an
identity, so that 0.3.3 updated 0.3.2 in place. The owner asked for the rest to follow, and accepted
that the data does not carry over.

## Decision

| Identifier | Before | Now |
| --- | --- | --- |
| Android's application id and the Kotlin packages | `io.github.ehabshweiki.docsreader` | `io.github.ehabshweiki.repolens` (the account part stays, for the reason of ADR-0008) |
| The application and theme classes | `DocsApp`, `DocsTheme`, `Theme.DocsReader` | `RepoLensApp`, `RepoLensTheme`, `Theme.RepoLens` |
| The sideload signing key | *Docs RTL Reader sideload* | a new key, *RepoLens RTL sideload* (RSA 3072) |
| The desktop's data folder | `%LOCALAPPDATA%\DocsRtlReader`, `~/.local/share/docs-rtl-reader` | `%LOCALAPPDATA%\RepoLensRTL`, `~/.local/share/repo-lens-rtl` |
| Chromium's policies | `Software\DocsRtlReader\ChromiumPolicies`, `docs-rtl-reader.json` | `Software\RepoLensRTL\ChromiumPolicies`, `repo-lens-rtl.json` |
| The reserved names Chromium is sent to | `*.docsreader.invalid` | `*.repolens.invalid` |
| The variables of the desktop's tests and runs | `DOCS_READER_*` | `REPO_LENS_*` |

What still keeps a former name, and why:

- **The MSI's upgrade id.** It is not a name; keeping it makes the new MSI remove the installed
  program instead of installing a second one beside it.
- **The GitHub App** (`githubAppSlug=docs-rtl-reader`). It is registered on GitHub by the owner. If
  the owner renames it there, its slug changes, and the new slug goes in `gradle.properties`.
- **The repository's name** (`docs-rtl-reader-android`). Renaming it is the owner's act on GitHub;
  GitHub then redirects the old address. Done on 2026-12-17: the repository is `repo-lens-rtl`, and the
  links to it in the release notes and a report point to the new address.
- **The records** (reports, the logs, earlier ADRs and release notes) say what was true when they were
  written.

## Consequences

- **Android sees a new app.** The next APK installs beside 0.3.3 (whose id is the old one) instead of
  updating it, with no repositories, notes or account. Both are called *RepoLens RTL*; the old one is
  uninstalled by hand.
- **Windows:** the next MSI replaces the program, and the app starts with an empty data folder;
  `%LOCALAPPDATA%\DocsRtlReader` and the old registry key stay until deleted by hand.
- The new sideload key signs only what comes after it; an APK signed by the old key cannot update an
  app signed by the new one, which no longer matters because the id changed too.

## Alternatives

- **Moving the data to the new folder at the first start.** Not needed: the owner accepted the loss.
- **Keeping the old sideload key.** Possible, since the id changes anyway, but its name was the last
  place the old name appeared in a build.
