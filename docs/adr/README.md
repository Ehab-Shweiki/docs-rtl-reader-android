[↑ docs](../README.md) · [Root](../../README.md)

# Architecture Decision Records

> Why things are the way they are. One file per decision; a decision that changes gets
> a new record that names the one it replaces.

| ADR | Decision | Status |
| --- | --- | --- |
| [0001](0001-native-shell-webview-viewer.md) | Native Kotlin shell, the document rendered in a WebView by the extension's TypeScript core | accepted |
| [0002](0002-jgit-bare-clones.md) | JGit 6 over bare clones, made to run on Android 8 - 12 by a build-time rewrite | accepted |
| [0003](0003-copied-viewer-core.md) | The viewer core is copied from the VS Code extension, not shared as a package | accepted |
| [0004](0004-github-token-auth.md) | GitHub access with a personal access token, encrypted with the Android Keystore | accepted; [0006](0006-github-app-sign-in.md) adds a first way before it |
| [0005](0005-comment-targets.md) | A comment goes to GitHub as a pull request review comment, a commit comment or an issue | accepted |
| [0006](0006-github-app-sign-in.md) | Sign in with a GitHub App over the device flow: no secret in the app, short-lived tokens, only the installed repositories; the pasted token stays as the second way | accepted |

Template: context (what forced a choice), decision, consequences, alternatives that
were weighed.
