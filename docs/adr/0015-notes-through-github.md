[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0015 - Notes go through encrypted secret gists: one per account to sync, one per shared repository

Status: accepted (2026-12-18, with [P4.52](../roadmap/phase-4-polish.md#p452)).

The owner asked whether notes could be shared between devices without shared cloud storage, using GitHub
but no commits. They then asked for that, and also for a way to let others see the notes on the same
repository when wanted, and for an explanation of how to allow gists.

## Context

Quick notes ([P4.21](../roadmap/phase-4-polish.md#p421)) live in `notes.json` on each device. The owner
reads the same repositories on a phone and on Windows, and wanted the notes on both. Four constraints
applied:

- The app has no server of its own.
- The notes must not be committed to the repository being read: it is often someone else's, and a commit
  would show to everyone.
- The app already holds a GitHub account (ADR-0006, ADR-0013).
- The same repository has a different local id on each device.

## Decision

| What | How |
| --- | --- |
| Where | **Secret gists** in the user's own GitHub account, written through the REST API (`/gists`). There are no commits and no repository, and nothing is listed on the profile |
| Sync between one's devices | **One gist per account**, found by its file `repolens-notes.json`. It holds one file per repository, `notes-<sha256(host/owner/name)[:16]>.enc`, plus `links.enc` for the user's shares and links |
| The sync key | Derived from a **passphrase** (10 characters or more) with PBKDF2-HMAC-SHA256 and 310,000 iterations. The salt is random. The gist keeps the salt, the iteration count and a check value, so a wrong passphrase is refused before anything is written. The device stores the derived key encrypted (Android Keystore; DPAPI on Windows), never the passphrase |
| Encryption | AES-256-GCM over gzip, stored as `rl1:` + base64(12-byte IV + ciphertext). The **file's name is the associated data**, so a file renamed or swapped fails to open |
| Which repository | `host/owner/name` in lower case, from the remote address. Notes on a repository with no remote, and on files opened from outside the app, stay on the device |
| Merging | By note id. The newer `updatedAt` wins; a body edited at the same time on another device goes into that note's history (P4.49). A deletion is a tombstone with its time, kept 365 days. A note changed on the device while a sync runs is not lost (`NotesMerge.rebase`). The notes of a repository that is not on the device stay in the gist unchanged. Only files that changed are uploaded |
| When | 3 s after start, 30 s after the last change, and on *Sync now*; each can be turned off. One sync runs at a time |
| Showing a repository's notes to others | **A second secret gist per shared repository**. Its file `notes.enc` is encrypted with a **random 32-byte key**, and the link carries that key after `#`: `<gist url>#notes-key=<base64url>`. The part after `#` never reaches a server. Readers need no account; their app shows the notes **read-only**, with the writer's name, in the same repository. *Stop sharing* deletes the gist. Only the account that made a share updates it |
| Links on several devices | The user's shares and the links they added travel in `links.enc`. Each one is merged by gist id; the newest change wins, and removing or hiding one is a change |
| `PATCH` on the JVM | Updating a gist needs `PATCH`, which `HttpURLConnection` refuses on the JVM. `UrlConnectionTransport` falls back to a transport set at start: `java.net.http` on the desktop, and in the core tests. Android's `HttpURLConnection` supports `PATCH` |
| Permission | The account permission **Gists: Read and write**: on the GitHub App (set by the owner and accepted by users), on a fine-grained token, or the `gist` scope on a classic token ([notes-sync.md](../notes-sync.md#allowing-gists)). When it is missing, the app reports the permission that GitHub names |

## Consequences

- Notes follow the user across Android and Windows with no server and no commit. The only cost is a GitHub
  account that may write gists.
- GitHub, and anyone who finds a gist, sees only ciphertext and a hash for each repository. A lost
  passphrase cannot be recovered, and the synced notes are lost with it. Each device keeps its own copy.
- A shared link works for anyone who holds it, until sharing stops. The notes sent before that cannot be
  called back.
- Notes on GitLab, Bitbucket, Codeberg and Gitea repositories sync too, as long as a GitHub account holds
  the gist. Those sites' own snippets are not used.
- The GitHub App needs a new account permission. Until the owner adds it and users accept it, sync through
  *Sign in with GitHub* is refused with a clear message, and a token with gists works.

## Alternatives

| Alternative | Why not |
| --- | --- |
| Commit the notes to the repository being read, or to a branch of it | The owner asked for no commits. The repository is often not one's own, and its history is public to its readers |
| A private repository of one's own for notes | Every save is a commit, it needs the Contents permission on another repository, and git history is a poor store for a small JSON file |
| A cloud drive (Google Drive, OneDrive) | Another sign-in and another SDK on two platforms; Windows and Android have no shared API for it |
| Gists without encryption | A secret gist can be read by anyone who has its address. Notes can be private |
| One gist per repository for sync | Many gists in the account, and their names would reveal which repositories are read |
| Share by inviting a GitHub user | Gists have no collaborators. A key in the link works for people with no account at all |
