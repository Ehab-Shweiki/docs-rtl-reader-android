[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0006 - Sign in with a GitHub App over the device flow

Status: accepted (2026-12-06, owner: "connect directly to GitHub after I give the
permission, in a safer way, as the Claude app does"). Adds to
[ADR-0004](0004-github-token-auth.md): the pasted token stays as the second way. Since P4.43 a sign-in
adds one GitHub account among others ([ADR-0013](0013-accounts-on-several-sites.md)).

## Context

With ADR-0004 the user creates a personal access token on github.com, picks its
permissions by hand, copies it and pastes it into the app. The owner asked for a direct
connection: approve on GitHub, then choose a repository. The secret should not pass
through the clipboard, and the access should be narrower and shorter-lived.

An Android app has no server, so nothing in it stays secret: whatever is compiled into
the APK can be read out of it.

## Decision

- The app signs in as a **GitHub App** registered by the owner
  ([how](../github-app.md)), with the **device flow**: the app asks GitHub for a short
  code, the user types it on `github.com/login/device` in their own browser and
  approves, and the app receives a token. No client secret exists in the app; the
  client id it sends is public.
- The app never sees the password, and the user's two-factor sign-in applies, because
  the approval happens in the browser.
- What the app may do is fixed by the registration (Contents read; Pull requests and
  Issues read and write), and it reaches **only the repositories the user installed
  the GitHub App on**. The user changes that list on GitHub, not in the app.
- The token lives **8 hours**. It comes with a refresh token that is used once: the
  app renews before the token ends, saves the new pair, and the old pair stops
  working. Both are stored like the pasted token: encrypted under an Android Keystore
  key, never in `state.json` or logs.
- The pasted **personal access token stays** as the second way, behind one link: for a
  build without a registered GitHub App, for an organisation that does not allow the
  app, and for tests.
- The client id and the app's slug are build settings (`githubAppClientId`,
  `githubAppSlug` in `gradle.properties`). Empty: the app offers the token only.

## Consequences

- One thing to register and keep on GitHub (the owner's GitHub App). An organisation
  may have to approve its installation.
- Signing in takes two steps the first time: approve the app (the code), then install
  it on the repositories to read. A sign-in that reaches no repository is not an error.
- A refresh needs the network. Without it the old token is kept and the request that
  follows fails for the same reason. If the app is killed between GitHub's answer to a
  refresh and the save, the pair is lost and the user signs in again.
- A refresh token that GitHub refuses (six months without use, or the permission
  withdrawn on GitHub) ends the sign-in: the app says so and asks for a new one.
- *Sign out* deletes the tokens from the device. It cannot revoke them on GitHub (that
  call needs the client secret); the access token ends by itself within 8 hours, and
  the user can withdraw the permission at once on GitHub
  (Settings -> Applications -> Authorized GitHub Apps).

## How it was built (P3.5)

- `GitHubAuth` in `core`: the device code, one poll, a refresh. It sends no
  `Authorization` header and talks to `GitHubEndpoints.loginBase` only.
- `GitHubSession` owns the current tokens: `token()` renews when less than ten minutes
  are left, under a lock (a refresh token works once); `renewAfterRejection` covers a
  token GitHub ended before its time.
- The fake GitHub answers the device flow and the refresh, ends tokens, and takes the
  part of the user in the browser (`approve`, `deny`).

## How it was built (P3.6)

- The repositories a sign-in reaches come from `GET /user/installations` and, for each
  installation, `GET /user/installations/{id}/repositories`: the way GitHub documents
  for a GitHub App's user token. A pasted token has no installations and is asked
  `GET /user/repos` instead (`GitHubApi.reachable`).
- The list lives in *Add repository*, under the link field, and the app opens that
  screen after a sign-in. The list is read when the screen opens, on *Reload*, and on
  the return from GitHub's page; it is not stored.
- *Choose repositories on GitHub* opens `github.com/apps/<slug>/installations/new`,
  where the user adds or removes repositories. The same page is offered when a clone
  is refused for a repository the app was not given.

## Alternatives

- **OAuth web flow with a redirect back into the app**: the token exchange needs the
  client secret, which cannot be kept in an APK. It would need a server of the owner's.
- **An OAuth App with the device flow** (what `gh` does): no installation step, but its
  `repo` scope gives read and write on every repository of the user, and its tokens do
  not expire. Wider and longer-lived than the token of ADR-0004.
- **Only the pasted token**: nothing to register, but the weaknesses in the context.
