[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0004 - GitHub access with a personal access token

Status: accepted (2026-12-06, owner: "personal access token"). Since P3.5 the token is
the second way to sign in: [ADR-0006](0006-github-app-sign-in.md) puts a GitHub App
sign-in before it. Since P4.43 a token makes one GitHub account among others, each in its own
encrypted file ([ADR-0013](0013-accounts-on-several-sites.md)).

## Context

Private repositories and comments need the user's identity on GitHub. The choices were
a personal access token the user creates, or the OAuth device flow, which needs an
OAuth app registered and maintained by the owner.

## Decision

- The user pastes a **personal access token** (fine-grained or classic). The app checks
  it with `GET /user` and keeps the login for display.
- The token is encrypted with AES-GCM under a key generated inside the **Android
  Keystore** (not exportable), stored in `account.bin`, excluded from backups and never
  written to `state.json` or logs.
- The token is sent to `github.com` (git over HTTPS) and `api.github.com` only. A
  repository on any other host is cloned without credentials.
- The GitHub client lives in `core` behind a small transport interface, so it is tested
  on the JVM against a local fake server.

## Consequences

- Nothing to register or maintain on GitHub; works for any account at once.
- The user chooses what the token may do; the app explains the permissions each feature
  needs ([github-token.md](../github-token.md)).
- A token expires or is revoked outside the app: every GitHub call must turn a 401 into
  a clear "sign in again".

## How it was built (P3.1)

- `GitCredentials` is bound to a host: JGit asks for credentials for every address it
  contacts, a redirect target included, and gets the token for `https://github.com` only.
- `GitHubApi` does not follow a redirect to another origin, so the `Authorization`
  header cannot travel.
- For tests the two hosts are a value (`GitHubEndpoints`). Only a debug build can
  change it, towards the [fake GitHub](../testing/README.md#fake-github).

## Alternatives

- **OAuth device flow**: friendlier sign-in, but an OAuth app to register, and
  organisations may have to approve it. Can be added later beside the token (done in
  P3.5 with a GitHub App: [ADR-0006](0006-github-app-sign-in.md)).
- **Other platforms (GitLab, Gitea)**: not now (owner, 2026-12-05). The git layer
  already takes credentials per call; a second host would add its own client.
