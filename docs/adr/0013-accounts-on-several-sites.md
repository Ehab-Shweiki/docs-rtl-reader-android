[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0013 - Accounts on several sites, one account per repository

Status: accepted (2026-12-17, with [P4.43](../roadmap/phase-4-polish.md#p443); owner: "support signing in
to GitLab, Bitbucket, Codeberg and Gitea, and several sign-ins on one site such as GitHub or on several
sites inside the app, with full safety and without the accounts mixing"). It extends
[ADR-0004](0004-github-token-auth.md) and [ADR-0006](0006-github-app-sign-in.md): their token, and the
GitHub App's sign-in, now make one GitHub account among others.

## Context

Until 0.3.3 the app held one GitHub sign-in. A token was sent only to github.com (or the configured
GitHub endpoints), so private repositories on other sites could not be cloned, and a second GitHub
account meant signing out of the first. The owner asked for accounts on the other sites, and for
several at once, with no token ever reaching a server or a repository it was not meant for.

## Decision

**Accounts.** The state holds a list of accounts (`AppState.accounts`, `HostAccount` in `core`): the
site's kind (GitHub, GitLab, Bitbucket, Gitea), the site's web and API bases, the login, the name, the
git user, the token's expiry and scopes, and whether it signed out by itself. Several accounts on one
site, and accounts on several sites, live side by side. Adding an account whose site and login are
already there replaces its token and keeps its id.

| Site | How an account is added | The token is sent as | The scopes asked for |
| --- | --- | --- | --- |
| GitHub | The GitHub App's short code ([ADR-0006](0006-github-app-sign-in.md)), or a pasted token ([ADR-0004](0004-github-token-auth.md)) | `Authorization: Bearer` | `repo` (a classic token) |
| GitLab (gitlab.com or a server of the owner's) | A personal access token | `PRIVATE-TOKEN` | `read_user, read_api, read_repository` |
| Bitbucket | The Atlassian account's email and an API token | Basic `email:token`; git uses the user `x-bitbucket-api-token-auth` | `read:user:bitbucket, read:workspace:bitbucket, read:repository:bitbucket` |
| Codeberg, or a Gitea or Forgejo server | An access token | `Authorization: token …` | `read:user, read:repository` |

A server of the owner's is written by its address, and only `https` is accepted: a token is never sent
unencrypted.

**One account per repository.** Each repository holds the id of the account it uses
(`RepoEntry.accountId`), or none for a public one.

- A repository can be bound only to an account that serves it: the same host and port, over `https`
  (`HostAccount.serves`).
- An account is chosen by itself only when it is the only one that serves the repository's link
  (`AccountBinding.suggested`). With two or more, the person chooses, when cloning or from the
  repository's menu (*Account*).
- There is no fallback. A repository bound to one account never uses another, and a repository with
  no account sends no token.

**Where a token goes.**

- git receives the token only for its own account's host and port (`GitCredentials.forAccount`).
- The REST calls go only to the account's API base. An absolute link to another origin is refused,
  and so is a redirect to one; Bitbucket's `next` pages are checked the same way.
- GitHub's features (sending comments, reading them, replies, issues and pull requests) use the GitHub
  account bound to that repository, per repository (`GitHubCalls.call(repoId, …)`). A repository with
  no GitHub account is told so, and its comments wait.

**Storage.** Each account's token has its own encrypted file and its own key.

- Android: `files/accounts/<id>.bin`, with the Android Keystore key `account-token-<id>`.
- The desktop: `accounts/<id>.bin` in its data folder, encrypted by Windows (DPAPI) with an entropy
  that names the account.
- An id is `[A-Za-z0-9-]{1,64}`, so a path cannot leave the folder.
- Tokens are never logged or shown again.

**Sign-out and removal.**

- A token the site rejects signs its account out: the token is deleted, the account stays marked
  *signed out*, and its repositories keep their binding until it signs in again.
- Removing an account deletes its token and unbinds its repositories; they stay as public ones.

## Consequences

- Private repositories on GitLab, Bitbucket, Codeberg and Gitea clone and update.
- The Add repository screen lists any account's repositories. For Bitbucket the list goes through
  the account's workspaces; when that fails, a link still clones.
- Two accounts of one site never mix. A token reaches only its own server, and only for the
  repositories bound to it. Tests in `core` and the desktop check each of these.
- Comments, issues and pull requests stay GitHub's alone: the other sites have no such features in
  the app yet.
- The state of 0.3.3 (`AppState.account`) is not read. The new application id
  ([ADR-0012](0012-every-name.md)) already starts the data again.
- A server reached over plain `http` cannot take an account. Its public repositories are still read.

## Alternatives

| Alternative | Why not |
| --- | --- |
| One account per site, chosen by the link's host | It cannot hold two GitHub accounts, which the owner asked for |
| Try each account of the host until one works | A token would be sent to repositories that belong to another account, which is the mixing the owner forbade |
| One encrypted file for every token | One key would open them all, and a damaged file would lose every account |
| Sign in through each site's OAuth in the browser | It needs an app registered on each site, and on each server of the owner's; a token the person creates is the same on every site and asks only for reading |
