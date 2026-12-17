[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0014 - The first application id and key come back; 0.3.3's data is carried over

Status: accepted (2026-12-17, with [P4.44](../roadmap/phase-4-polish.md#p444); owner: "the app was installed as
a new app instead of updating the old one, and all the data went; fix this in the new version so that the old
app stays"). It replaces two rows of [ADR-0012](0012-every-name.md): Android's application id and the sideload
key. The rest of ADR-0012 stays.

## Context

ADR-0012 gave Android a new application id and a new sideload key, and accepted that the data starts again.
When the owner installed the APK of P4.43, it came beside 0.3.3 as a second app, empty. The owner asked that
the next version update 0.3.3 in place, with its repositories, notes, comments and sign-in.

Android updates an installed app only when the new APK has the same application id and is signed by the same
key.

## Decision

| What | Now |
| --- | --- |
| Android's application id | `io.github.ehabshweiki.docsreader` again, the id of 0.1.0 - 0.3.3. The Kotlin packages and the `namespace` stay `io.github.ehabshweiki.repolens`: the id is only what Android knows the app by |
| The sideload key | the first key again, *Docs RTL Reader sideload* (`app/sideload.keystore` from before P4.41). The key's name is not shown to anyone |
| 0.3.3's GitHub sign-in | read from `state.json` (`"account"`) and its encrypted file (`account.bin`, Keystore alias `github-token`; on Windows DPAPI with the old entropy), made one account of [ADR-0013](0013-accounts-on-several-sites.md) with its token in its own file, and bound to the GitHub repositories that used it. The old file is deleted after the new state is saved (`LegacyAccount`) |
| The desktop's data | at its first start the app moves what is in `%LOCALAPPDATA%\DocsRtlReader` (`~/.local/share/docs-rtl-reader` on Linux) to `RepoLensRTL`, unless the new folder already holds a repository or an account. Chromium's unpacked files are not moved; the old folder is then deleted |

## Consequences

- The next APK updates 0.3.3 in place, with its data and its sign-in.
- The APK of P4.41 - P4.43 (id `io.github.ehabshweiki.repolens`, the second key) stays a separate app. It
  is uninstalled by hand. What was added in it is not carried over.
- A token that cannot be read after the update (a Keystore key lost) leaves the account *signed out*, with
  its repositories, until a new token is entered.
- On Windows the MSI already replaced the program (its upgrade id never changed); now the data follows.

## Alternatives

| Alternative | Why not |
| --- | --- |
| Keep the new id, and ask the owner to export and import the data | Android gives one app no way to read another's files; the owner asked for an update in place |
| Keep the new id and the new key, and let the old app stay beside it | That is what the owner reported as the fault |
| Rename the Kotlin packages back as well | The packages are not the id; renaming them again changes every file for nothing |
