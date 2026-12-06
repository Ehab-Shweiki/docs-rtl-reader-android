[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0005 - Where a comment goes on GitHub

Status: accepted (2026-12-06; the three forms agreed with the owner on 2026-12-05)

## Context

GitHub has no "comment on any line of any file". A comment the user writes on a block
of a document has to become one of the forms the API offers.

## Decision

A comment is written once, on a source line range, with one of four **types**: note,
question, suggestion, error (the owner asked for few options). It is sent as the first
form that fits, and the user can pick another:

| Form | When it fits | What is sent |
| --- | --- | --- |
| Pull request review comment | the branch has an open pull request and the lines are part of its diff | `path`, `line` (and `start_line`), the comment; a *suggestion* carries a `suggestion` block the author can apply |
| Commit comment | the user is looking at what one commit changed | `path`, the position in that commit's diff |
| Issue | always | title from the first line, a permalink to the lines (`blob/<sha>/<path>#L10-L14`), the quoted text, the comment |

The type is a prefix in the comment text (`**question:**`), in the manner of
Conventional Comments; it needs no labels and no repository setup.

Comments are saved on the device first and sent from a queue, so writing works offline.

## Consequences

- The same composer serves the three forms; only the sender differs.
- Review comments are sent one by one, not as a batched review (simpler; a batch can
  come later).
- A comment's anchor is a commit id and a line range, so it stays exact after the
  branch moves.

## Added with P3.2 (2026-12-06): a comment on a file that moved on

- The app shows a comment on a newer version of the file by **following its lines
  through the diff** between the two versions: lines pushed down or up keep their
  comment.
- When the commented lines themselves changed, were removed, or got a line inserted
  between them, the app does **not** guess a new place. The comment is *outdated*: it
  is not drawn on the new version, the file says how many such comments it has, and
  the comment opens on the version it was written on. What is sent later is still the
  original commit and lines, which GitHub can always show.
- Comments live in their own file (`comments.json`), apart from the app's state, and
  are written at once: they are text the user typed.

## Added with P3.3 (2026-12-06): how the form is chosen and what is sent

- **The form follows what the user was reading**, with no setting:
  - written on the **latest version of a branch** -> a review comment on that branch's
    open pull request; when there is none, or GitHub answers that the lines are not in
    its diff (422) -> an issue;
  - written on **one fixed commit** (opened from a history or a commit's changes) -> a
    commit comment when the lines are in that commit's own diff, otherwise an issue;
  - *Send as an issue* in the comment's menu skips the first two.
- A review comment is sent with **the comment's own commit and lines**
  (`commit_id`, `line`, `start_line`, side `RIGHT`), not re-mapped to the newest
  commit: GitHub keeps it on its lines or shows it as outdated, exactly as the app
  does. To be confirmed on the real GitHub ([MT-52](../testing/manual.md)).
- A commit comment needs a **position in the diff**. The app asks GitHub for the
  commit's patch and counts in it, so the position matches GitHub's own diff whatever
  algorithm it used.
- **The issue stands on its own**: the type and the comment, a named link to the exact
  lines (`blob/<sha>/<path>?plain=1#L10-L14` for Markdown), then the lines in a code
  fence. The link is not left bare, so GitHub does not also embed the same lines.
- **A suggestion** is a `suggestion` block in a review comment (the author applies it
  with one tap). In a commit comment and in an issue, where GitHub has no such button,
  it is a before/after `diff` block.
- **Nothing is sent without a tap**: *Send* on the saved message, on the comment, or
  *Send all*. A reader may want to reread before publishing.
- **A refusal is not papered over.** A token without the pull-request permission does
  not silently turn the comment into an issue: the comment says which permission
  GitHub asks for, and the user chooses. Only "these lines are not in the diff" falls
  through to the issue, because that is the rule above, not an error.
- **The queue** lives in `comments.json` (a `queued` flag). No connection, a busy
  GitHub or a rate limit leave the comment queued; the queue runs on *Send*, when the
  network comes back and after a sign-in, **while the app is open**. Sending in the
  background belongs to [phase 4](../roadmap/phase-4-polish.md).
- A sent comment stays in the app with its link; it can no longer be edited there, and
  deleting it removes the local copy only.
- If the answer to a request is lost after GitHub accepted it, sending again makes a
  duplicate. Accepted: GitHub's create calls have no idempotency key.

## Added with P3.4 (2026-12-06): reading the comments on GitHub, and replying

- **What is read**: the review comments of the open pull request of the repository's
  branch, and the comments on a commit. Issues are not drawn in place: an issue is a
  discussion of its own, and its link to lines is text inside it.
- **When**: with the repository's **update** (and after a clone, a sign-in, a change of
  branch). One button brings the files and what was said about them. The comments on a
  commit are read when that commit is opened, once per run and again after an update;
  the commits the user commented on are read with the update, so answers are seen.
  Reading needs the account: GitHub also serves public repositories without one, but
  at 60 requests an hour for the whole network address.
- **Kept on the device** (`remote-comments.json`), so they are read without a
  connection. The file is a copy: each read replaces what it covers.
- **Where a comment is drawn**: a review comment carries the commit and lines it was
  written on (`original_commit_id`, `original_line`) and, while GitHub still shows it,
  where it is now (`commit_id`, `line`). The app follows the **original** lines with its
  own comparison, the same way as the user's comments; when that commit is not on the
  device (a shallow clone, a rewritten branch) it starts from GitHub's current place.
  Lines that changed since make the discussion *outdated*: counted above the file and
  listed in the Comments screen, not drawn.
- A commit comment carries a **position in the commit's diff**; the app turns it into a
  line with the commit's patch from GitHub, the inverse of what sending does.
- **Not drawn**: comments on removed lines (the old side of a diff), on a whole file,
  and on a whole commit. They have no line in the version shown.
- **A reply** is text only, without a type prefix. In a review discussion it goes to
  the discussion (GitHub's *replies* call, always on the first comment: GitHub does not
  nest replies). Commit comments have no discussions on GitHub: a reply there is a new
  comment on the same line. A reply never turns into an issue; when its discussion is
  gone, GitHub's refusal is shown under it.
- A reply is written, saved and sent **like any comment**: same queue, same *Send* tap,
  same waiting for the connection.
- A comment the user sent is shown **once**: after it is read back from GitHub it is
  part of its discussion in the file, and stays in the Comments screen as "sent".
- The type shown for a comment read from GitHub is read from its prefix
  (`**question:**`), so the types survive the round trip between two users of the app.
