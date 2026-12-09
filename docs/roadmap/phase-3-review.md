[↑ Roadmap](README.md) · [Root](../../README.md)

# Phase 3: review

> Goal: the user signs in to GitHub, reads private repositories, writes comments on
> the lines of a document and sends them to GitHub, and sees the comments already there.
> Decisions: [ADR-0004](../adr/0004-github-token-auth.md) (token),
> [ADR-0006](../adr/0006-github-app-sign-in.md) (sign in with GitHub),
> [ADR-0005](../adr/0005-comment-targets.md) (where a comment goes).

## Steps

Legend: ✅ done · 🔄 in progress · ⬜ planned

| Step | What | Done when | Status |
| --- | --- | --- | --- |
| <a id="p31"></a>**P3.1** | GitHub account: paste a token, check it, store it encrypted; clone and update private repositories; clear messages when access is refused | a private repository clones on a device with a token and fails with a "sign in" message without one; the token survives a restart and is gone after sign-out | ✅ (against the fake GitHub; the real one waits for the owner, [MT-23](../testing/manual.md)) |
| <a id="p32"></a>**P3.2** | Write a comment: pick a block or a line in the viewer, choose the type, write; the comment is kept on the device and marked on its block; a list of comments not sent yet | a comment written offline is still there after a restart, on the right lines | ✅ |
| <a id="p33"></a>**P3.3** | Send: review comment on the branch's pull request (with a suggestion block), commit comment, or issue with a permalink; a queue that retries when the network is back | each of the three forms appears on GitHub on the right lines | ✅ (against the fake GitHub; the real one waits for the owner, [MT-52](../testing/manual.md)) |
| <a id="p34"></a>**P3.4** | Existing comments: review comments and commit comments of the open file shown on their blocks; reply | a comment made on github.com appears in the app on its block after an update | ✅ (against the fake GitHub; the real one waits for the owner, [MT-64](../testing/manual.md)) |
| <a id="p35"></a>**P3.5** | Sign in with GitHub: a GitHub App over the device flow (a code typed on GitHub in the browser), a token that renews itself; the pasted token stays as the second way | the account appears after the approval on GitHub with nothing pasted; an update eight hours later needs no new sign-in; a sign-in ended on GitHub says so | ✅ (against the fake GitHub; the real one needs the owner's GitHub App, [MT-75](../testing/manual.md)) |
| <a id="p36"></a>**P3.6** | Choose a repository from the account: the repositories the sign-in reaches, listed in *Add repository* beside the link field; opened after a sign-in | a repository of the account is added by a tap, and a link to any git host still works | ✅ (against the fake GitHub; the real one is [MT-89](../testing/manual.md)) |
| <a id="p37"></a>**P3.7** | Fixes after the owner's run: the repository card, a theme setting, a swipeable message bar, *Update* inside a file, comments of every commit read, with a line saying what was read | a long branch name does not break the card; the theme can be chosen; a comment written on github.com on any commit is shown after an update | ✅ built and tested without a screen (no emulator); [MT-90 - MT-96](../testing/manual.md) wait for a run |
| <a id="p38"></a>**P3.8** | Commit view: lines added and removed per update and per file (can be hidden), the commit id on the file tree, the full tree of any commit with marks for added, changed and deleted files, changed files as a list or a tree, a filter (`.md`, all, custom) | the full tree of a commit shows what it changed, with line counts, and the filter hides what is not wanted | ✅ built and tested without a screen; [MT-97 - MT-105](../testing/manual.md) wait for a run |
| <a id="p39"></a>**P3.9** | Diff rendering: a table changes row by row (an unchanged row is neither deleted nor added again), a deleted row goes right under its line, only the changed words are marked | a table with one changed cell shows that cell's words marked and nothing else; a deleted row stays in its place | ✅ in Node and in a browser; [MT-106 - MT-111](../testing/manual.md) wait for a run on a device |
| <a id="p310"></a>**P3.10** | Comments: *Send all* as one group (the review comments as one review on the pull request), several elements in one comment, a comment on a sentence inside an element | three comments sent with one tap are one review on the pull request; one comment holds two paragraphs of the file and a sentence of one of them | ✅ core and viewer tested (fake GitHub, browser); the screens were not run, [MT-112 - MT-120](../testing/manual.md) wait for a run |
| <a id="p311"></a>**P3.11** | After the owner's first run with the account: a file opened from a commit's tree is a comparison with the previous commit, `+x −y` beside each commit in *History*, the full title and commit information on a tap | a changed file in a commit's tree opens compared; History shows the counts; a long title is readable in full | ✅ the counts tested in the JVM; the screens were not run, [MT-121 - MT-127](../testing/manual.md) wait for a run |
| <a id="p312"></a>**P3.12** | Comparing any two commits from *History* (with the number of commits between them), a long-press menu, cumulative line counts and the commit number on the branch, a side list of changed files on wide screens, a title panel that closes by its head | two commits picked in *History* open their changed files as a list or tree; each row shows its own and cumulative counts; a wide screen lists the changed files beside the comparison | ✅ the numbers tested in the JVM; the screens were not run, [MT-128 - MT-141](../testing/manual.md) wait for a run |

## Exit criteria

- The twelve steps done, each with its records. ✅
- The owner has sent one comment of each form from a phone to a real repository, and
  has seen a comment from github.com in the app and replied to it
  ([what to run](../progress.md#waits-for-the-owner)). ⬜
- Version 0.2.0. ⬜ (after the owner's run, and what it turns up)

## Plan changes

| Date | Change | Why |
| --- | --- | --- |
| 2026-12-07 | Four steps added after the owner's run: P3.7 (fixes), P3.8 (commit view), P3.9 (diff of tables), P3.10 (comments in groups) | the owner tried the app on a phone with a private repository and asked for these |
| 2026-12-06 | Two steps added after the owner tried the app: P3.5 (sign in with GitHub instead of a pasted token) and P3.6 (choose a repository from the account) ([ADR-0006](../adr/0006-github-app-sign-in.md)) | the owner asked for a direct and safer connection, "as the Claude app does", then a list of repositories; cloning from any link stays |
| 2026-12-06 | P3.4: the comments are read with the repository's update, not only for the open file; kept on the device; the Comments screen lists them; commit comments on one line are shown as one discussion ([ADR-0005](../adr/0005-comment-targets.md)) | a reader must learn that something was said without opening every file, and read it offline; GitHub has no discussions on commits |
| 2026-12-06 | P3.3: the form is chosen from where the comment was written (branch or fixed commit), sending needs a tap, the queue runs while the app is open ([ADR-0005](../adr/0005-comment-targets.md)) | the user should not have to know GitHub's three forms; a comment is public once sent; background work is phase 4 |
| 2026-12-06 | P3.2 also follows a comment's lines after an update, and marks it *outdated* when the lines changed ([ADR-0005](../adr/0005-comment-targets.md)) | "on the right lines" has to stay true when the branch moves between writing and sending |

<a id="log"></a>
## Log

| Commit | Date | Step | What it delivered |
| --- | --- | --- | --- |
| this commit | 2026-12-10 | P3.12 | `GitRepo.commitsBetween`, `lineCountsBetween`, `commitNumbers`; `ViewSettings.historyCounts`, `showCommitNumbers`, `sidePanel`; `HistoryView` shared by the three History screens (pick mode, long-press menu, own and cumulative counts, commit numbers); `ChangedFilesPanel`; expand/collapse all; the title panel closes by its head ([report](../testing/reports/2026-12-10-p3.12.md)) |
| `128b358` | 2026-12-09 | P3.11 | `GitRepo.commitLineCounts`; a marked commit tree opens changed files as a comparison with the previous commit (`DirRow.oldPath`); `+x −y` in `CommitRow`; `ScreenScaffold(details)` with a dialog and `commitDetails` for the full title ([report](../testing/reports/2026-12-09-p3.11.md)) |
| `faf6556` | 2026-12-07 | P3.10 | `CommentSender.sendReviewGroup` and `GitHubApi.createReview` (one review for the review comments of a branch and commit, refused whole falls back to single sends); `Comment.more` and `Comment.sentence` and their text in the three forms; the viewer picks several elements and reports selected text; the composer's elements, sentence chip and *Add to the comment* panel; extra marks for the other elements ([report](../testing/reports/2026-12-07-p3.10.md)) |
| `6e14452` | 2026-12-07 | P3.9 | `renderTableDiff` in `web/src/core/diff.ts`: a changed table compared row by row and cell by cell, a deleted row kept in place, rows numbered as in the new file; the viewer ignores taps on removed rows; the row styles ([report](../testing/reports/2026-12-07-p3.9.md)) |
| `13b6f89` | 2026-12-07 | P3.8 | `GitRepo.changedFiles(withStats)` and `allFiles`, `FileFilters`, `ChangeTree` in `core`; line counts on the home card, in the changed files and in the trees; the commit id in the tree's subtitle; `Location.Dir(mark, base)`: a commit's whole tree with added, changed and deleted marked; list or tree of changes; the file filter ([report](../testing/reports/2026-12-07-p3.8.md)) |
| `c703ede` | 2026-12-07 | P3.7 | the card layout, `ThemeMode` and the theme chooser (the viewer takes `data-theme` from the app), the swipeable message bar, *Update from the server* in the viewer's menu; `GitHubApi.repoCommitComments`, `CommentFetcher.commits` and `readReview`, the read summary on *Comments*; comments on a whole commit kept with an empty path ([report](../testing/reports/2026-12-07-p3.7.md)) |
| `ff41742` | 2026-12-07 | P3.6 | `GitHubApi.reachable` (installations and their repositories for a sign-in, `/user/repos` for a pasted token); *Add repository* as a screen with the link field and the account's repositories, a filter, *Choose repositories on GitHub*; opened after a sign-in; a clone refused for a repository the app was not given says so; the fake GitHub lists repositories and keeps installations ([report](../testing/reports/2026-12-07-p3.6.md)) |
| `ddf3a55` | 2026-12-06 | P3.5 | `GitHubAuth` (device code, poll, refresh) and `GitHubSession` (the current tokens, renewed under a lock) in `core`; the sign-in with its code in Settings, the token form behind a link; clone, update and every GitHub call renew a refused token once; the client id as a build setting; the fake GitHub answers the device flow and ends tokens; the owner's guide to registering the GitHub App ([report](../testing/reports/2026-12-06-p3.5.md)) |
| `cfa77c0` | 2026-12-06 | P3.4 | Calls for the review comments of a pull request, the comments of a commit and a reply in the GitHub client; `CommentFetcher`, the saved copy and `RemotePlacement` in `core`; reading with every update; discussions drawn on their blocks, their panel and the reply form; the Comments screen lists them; the fake GitHub keeps and returns comments ([report](../testing/reports/2026-12-06-p3.4.md)) |
| `368449d` | 2026-12-06 | P3.3 | Calls for the pull request, review comment, commit patch, commit comment and issue in the GitHub client; `CommentSender` and the text of each form in `core`; the send queue with retry when the network is back; the Comments screen as outbox; the fake GitHub answers those calls ([report](../testing/reports/2026-12-06-p3.3.md)) |
| `afeb35e` | 2026-12-06 | P3.2 | Comment model, store and line tracking in `core`; picking blocks and lines and comment marks in the viewer; the composer and the comment list under the document; the Comments screen ([report](../testing/reports/2026-12-06-p3.2.md)) |
| `a175161` | 2026-12-06 | P3.1 | GitHub client and host-bound git credentials in `core`, with a fake GitHub server for tests; encrypted token store; the account section in Settings; private clone and update; messages for each kind of refusal ([report](../testing/reports/2026-12-06-p3.1.md)) |
