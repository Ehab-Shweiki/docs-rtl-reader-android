[↑ docs](README.md) · [Root](../README.md)

# The GitHub token

> How to create the personal access token the app asks for, and what each permission
> is for. Why a token and how it is stored: [ADR-0004](adr/0004-github-token-auth.md).

## Fine-grained token (recommended)

On github.com: Settings -> Developer settings -> Personal access tokens ->
Fine-grained tokens -> Generate new token
(`https://github.com/settings/personal-access-tokens/new`).

1. **Repository access**: *Only select repositories*, and choose the repositories you
   read in the app (or *All repositories*).
2. **Repository permissions**:

| Permission | Level | Needed for |
| --- | --- | --- |
| Contents | Read-only | cloning and updating private repositories; commit comments |
| Pull requests | Read and write | reading and writing review comments on pull requests |
| Issues | Read and write | creating an issue from selected lines |
| Metadata | Read-only | added by GitHub automatically |

Reading private repositories needs **Contents** only; add the other two when you want
to comment.

## Classic token

Settings -> Developer settings -> Personal access tokens -> Tokens (classic), with the
scope **`repo`**. It covers everything above for every repository you can reach, which
is more than the app needs.

## In the app

Settings -> GitHub account -> paste the token. The app checks it, shows the account
name, and keeps the token encrypted on the device. *Sign out* deletes it. A token that
expired or was revoked shows as "sign in again" the next time GitHub refuses it.

An organisation may require approval of fine-grained tokens, or SSO authorisation of a
classic token, before its repositories open.
