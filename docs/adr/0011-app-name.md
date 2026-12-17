[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0011 - The app's name: RepoLens RTL (`repo-lens-rtl`), and the identifiers that stay

Status: accepted (2026-12-16, before 0.3.3; owner: "rename the app to repo-lens-rtl, with RepoLens RTL as
its general name"). The identifiers it kept were renamed on 2026-12-17 by [ADR-0012](0012-every-name.md).

## Context

The app began as a reader of documentation on Android, *Docs RTL Reader* (in Arabic *قارئ التوثيق*),
in the repository `docs-rtl-reader-android`. It now reads any git repository, compares its versions,
comments on GitHub and runs on Windows too, so the owner chose a name that says so: **RepoLens RTL**,
written `repo-lens-rtl` where a name has no spaces.

Some of the old name's places hold an identity or data, and changing them has a cost that a new name
does not justify:

| Identifier | What changing it would cost |
| --- | --- |
| Android's application id and the package `io.github.ehabshweiki.docsreader` | Android would see a new app: no update over the installed one, its repositories, notes and account lost ([ADR-0008](0008-application-id.md)) |
| The signing keys | An APK signed by another key does not update the installed one. The sideload certificate's name (*Docs RTL Reader sideload*) is inside the certificate and stays |
| The MSI's upgrade id | Windows would install the new version beside the old one instead of replacing it |
| The desktop's data folder `%LOCALAPPDATA%\DocsRtlReader` (`~/.local/share/docs-rtl-reader` on Linux), its Chromium policy key `Software\DocsRtlReader\ChromiumPolicies`, the variables `DOCS_READER_*` | The repositories, the account, the settings and the notes would be left behind, or have to be moved while Chromium may hold its files |
| The GitHub App and its slug `docs-rtl-reader` (`githubAppSlug`) | It is registered by the owner on GitHub; its name there is the owner's to change, and then its new slug is written in `gradle.properties` |
| The repository's name on GitHub | The owner's action; GitHub redirects the old address to the new one |

## Decision

1. **The name shown is RepoLens RTL**, in English and in Arabic: Android's launcher and every place
   that says the app's name, the desktop's window, its tray icon and notifications, the footer of
   an export, and the generator of an exported page.
2. **The files take `repo-lens-rtl`**: a release attaches `repo-lens-rtl-<version>.apk`,
   `repo-lens-rtl-<version>-debug.apk` and `repo-lens-rtl-<version>.msi`; the build's artifacts are
   `repo-lens-rtl` and `repo-lens-rtl-windows`; the HTTP `User-Agent` sent to GitHub is
   `repo-lens-rtl`; the Gradle root project and the viewer's npm package follow it.
3. **The Windows program** is `RepoLensRTL` (its `.exe` and its entry in *Installed apps*), installed
   in `%LOCALAPPDATA%\RepoLens RTL`, with *RepoLens RTL* in the Start menu.
4. **The identifiers in the table above stay**, each with a note where it is defined.

## Consequences

- Android updates the installed app in place; only its name under the icon changes.
- On Windows the MSI of 0.3.3 replaces the installed program by its upgrade id: it removes the old
  program from `%LOCALAPPDATA%\Docs RTL Reader` and its shortcuts, installs the new one in
  `%LOCALAPPDATA%\RepoLens RTL`, and finds the repositories and the account where they were.
- The releases up to 0.3.2 keep their files' old names; the notes of those versions are not
  rewritten.
- The internal names (the package, the data folder) no longer match the name shown. That is
  accepted, as ADR-0008 accepted a package that does not match the repository.

## Alternatives

- **Moving the data folder to `RepoLensRTL` at the first start.** It would make the folder match
  the name, but a move can fail half-way (a file held by Chromium or by an antivirus) and gives the
  owner nothing they can see. It can come later, with a test, if wanted.
- **A new application id with the name.** Refused by ADR-0008: the installed app would not update.
- **Keeping the old name for the files** of a release. They are what a person downloads, so they
  carry the new name.
