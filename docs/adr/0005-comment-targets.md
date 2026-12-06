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
