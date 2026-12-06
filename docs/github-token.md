[↑ docs](README.md) · [Root](../README.md)

# The GitHub token

> How to create the personal access token the app accepts, and what each permission
> is for. Since P3.5 this is the **second** way to sign in, behind *Use an access token
> instead*; the first is [Sign in with GitHub](github-app.md). Why a token and how it is
> stored: [ADR-0004](adr/0004-github-token-auth.md).

## Fine-grained token (recommended)

On github.com: Settings -> Developer settings -> Personal access tokens ->
Fine-grained tokens -> Generate new token
(`https://github.com/settings/personal-access-tokens/new`).

1. **Repository access**: *Only select repositories*, and choose the repositories you
   read in the app (or *All repositories*).
2. **Repository permissions**:

| Permission | Level | Needed for |
| --- | --- | --- |
| Contents | Read-only | cloning and updating private repositories; reading what a commit changed, commenting on it and reading the comments on it |
| Pull requests | Read and write | finding the branch's pull request, reading its review comments, writing them and replying |
| Issues | Read and write | creating an issue from selected lines |
| Metadata | Read-only | added by GitHub automatically |

Reading private repositories needs **Contents** only; add the other two when you want
to comment. When a permission is missing the app does not guess: the comment stays on
the device and says which permission GitHub asked for. A token with *Issues* but
without *Pull requests* can still send every comment with *Send as an issue*.

## Classic token

Settings -> Developer settings -> Personal access tokens -> Tokens (classic), with the
scope **`repo`**. It covers everything above for every repository you can reach, which
is more than the app needs.

## In the app

Settings -> GitHub account -> *Use an access token instead*. *Create a token* opens GitHub's page with the name and the
three permissions above already filled in: choose the repositories and the expiry
(GitHub proposes 30 days), generate, copy. Then paste the token and tap *Sign in*. The app checks it, shows the account
name, and keeps the token encrypted on the device. *Sign out* deletes it. A token that
expired or was revoked shows as "sign in again" the next time GitHub refuses it.

A repository address copied in its SSH form (`git@github.com:owner/name.git`) is
turned into the https form, because the app signs in with the token, not an SSH key.

An organisation may require approval of fine-grained tokens, or SSO authorisation of a
classic token, before its repositories open.
