[↑ Roadmap](README.md) · [Root](../../README.md)

# Phase 4: polish

> Status: 🔄 started on 2026-12-10 at the owner's request, while the owner's run of phase 3
> on a device and on the real GitHub is still to come. Every step is built to the rules of
> [ADR-0007](../adr/0007-windows-desktop-is-a-target.md): the app is meant to move to
> Windows desktop later ([phase 5](phase-5-desktop.md)).

Legend: ✅ done · 🔄 in progress · ⬜ planned

| Step | What | Status |
| --- | --- | --- |
| <a id="p46"></a>**P4.6** | Sort the repositories on the home screen by date added, last opened or name, in either direction; `lastOpenedAt` recorded when a repository is opened. The order is `RepoSorting` in `core` | ✅ |
| <a id="p42"></a>**P4.2** | Search for a file or a folder by name inside the open path, at the open commit, also while a comparison is marked (deleted files too). The search is `PathSearch` in `core`; Enter opens the first result, Escape closes | ✅ |
| <a id="p47"></a>**P4.7** | A long press on a part of the path copies the path **up to that part**, not what follows; on desktop the same action is bound to a right click. The text is chosen by `PathParts` in `core` | ✅ |
| <a id="p49"></a>**P4.9** | Fit wide tables to the screen: long text wraps so the columns fit the width (or the width times a factor, such as 1.5), the longest columns made narrower first; a long press on a column header (a right click on desktop) changes that column's width, kept per file. The widths are computed in the viewer core (`tables.ts`), the setting and the kept widths are in `core` | ✅ |
| <a id="p48"></a>**P4.8** | Search for text inside the files of the open path at the open commit; each result shows its line and opens the file at it. The search is in `core` | ✅ |
| <a id="p410"></a>**P4.10** | Options for the search in the text of files, as in code editors: **regular expression**, **whole word** and **match case** (chips under the field, Alt+R, Alt+W, Alt+C), kept in the settings for the search in files and in the open file. Arabic diacritics are ignored in every mode. The matching is `TextMatcher` in `core` | ✅ |
| <a id="p411"></a>**P4.11** | Search inside the open file (the magnifier, or Ctrl+F), every match marked, next and previous, with the options of P4.10; a result of the search in files opens its file with that search already done, **at the match on its line**, and going back finds the search as it was. The matching is in the viewer core (`find.ts`), with the meaning of `TextMatcher` | ✅ |
| <a id="p412"></a>**P4.12** | Sample documents in [`samples/`](../../samples/README.md) that try every part of the viewer at length: mixed directions, formulas, the 20 kinds of diagram the app draws (and three that it does not, on purpose), tables, code, links and images, the search, a forced direction, a long file, and a file changed in the next commit to compare. The viewer check opens each one and counts its errors. Fixes they showed: a very wide diagram scrolls sideways instead of shrinking below half its size, a broken diagram shows where it broke, and an item against its list's direction keeps its bullet inside the page | ✅ |
| P4.1 | Update repositories in the background on a schedule, with a notification that lists what changed. *What changed since the last check* is decided in `core`; only the schedule and the notification are Android's | ⬜ |
| <a id="p43"></a>**P4.3** | Formulas (KaTeX) and diagrams (Mermaid) in Markdown: `$...$` in a line, `$$` and ` ```math ` on their own lines, ` ```mermaid ` blocks, drawn in the page from the app's own files and loaded only when a document needs them; a broken diagram keeps its text with a line saying why; a formula or a diagram is picked for a comment on its lines and compared whole. In the viewer, free of Android (`math.ts`, `viewer/rich.ts`) | ✅ |
| <a id="p44"></a>**P4.4** | Side-by-side diff on wide screens (a desktop window is one): the old version on one side and the new on the other, block by block for Markdown (changed words marked on their own side, a changed table as two tables) and line by line for code (a changed line and its new form in one row). Automatic from a page 840 px wide, or chosen in the settings. Built in the viewer core (`renderDiff` and `renderCodeDiff` with a layout) | ✅ |
| P4.5 | Carry the viewer-core fixes made here back to the VS Code extension | ⬜ |
| <a id="p413"></a>P4.13 | Compare a list **item by item**, as a table is compared row by row (an item removed and one added read as such, not as words changed across the items), and pair a changed block with **the most alike** of the other version, not the next one in order (a heading renamed after a removed section reads as renamed). Seen in the comparison of [`samples/10-compare.md`](../../samples/10-compare.md); in the viewer core (`diff.ts`) | ⬜ |

## Exit criteria

- The steps above done, each with its records. ⬜
- Version 0.3.0 published. ⬜

## Plan changes

| Date | Change | Why |
| --- | --- | --- |
| 2026-12-14 | P4.13 added, not built: the comparison of the two versions of the sample showed that a list is compared as one block of words and that changed blocks are paired in order | found by the sample; the owner decides when |
| 2026-12-14 | P4.12 (sample documents) added and built before P4.1, with the viewer fixes the samples showed | the owner asked for Markdown files in the repository that try the viewer's advanced features at length |
| 2026-12-14 | P4.10 (search options) and P4.11 (find in the open file, the search carried to it) added and built before P4.1 | the owner asked for them, then to continue with the steps |
| 2026-12-13 | P4.3 built after P4.4, with the smaller Mermaid build (no mind map, no architecture diagram) to keep the APK small | the owner asked to continue with the suggested steps |
| 2026-12-13 | P4.4 built after P4.9, as the suggested step | the owner asked to continue with the suggested steps |
| 2026-12-13 | P4.9 (fitting tables) added and built before P4.4 | the owner asked for it, then to continue with the suggested steps |
| 2026-12-10 | P4.2 narrowed to names of files and folders in the open path, and split: the text inside files is P4.8 | the owner asked for a search for a file or a folder inside the open path at any open commit, also while comparing, and to continue with the suggested step (search) |
| 2026-12-10 | P4.6 (sorting) and P4.7 (copying a path) added; they are built before the steps that were listed first | the owner asked for them |
| 2026-12-10 | Phase started before phase 3's last exit criterion; every step follows ADR-0007 | the owner asked to continue, and said the app is meant to move to Windows desktop |

<a id="log"></a>
## Log

| Commit | Date | Step | What it delivered |
| --- | --- | --- | --- |
| this commit | 2026-12-14 | P4.12 | the second version of `samples/10-compare.md` (changed words, an item removed and one added, two rows changed, a formula, a diagram and code changed, a paragraph removed, a heading renamed, a paragraph added); the viewer check compares the two versions, inline and side by side, the first one read from git |
| `ddb7201` | 2026-12-14 | P4.12 | twelve sample documents, three code files and two images in `samples/`, each saying in its first line how many errors it has on purpose; the viewer check opens all of them (and the code files), waits for every diagram, counts the errors and checks every formula drawn and every image loaded; `MIN_DIAGRAM_SCALE` (0.5) as a least width from the diagram's own box; the detail of a diagram's error in a fixed-width block; room for the bullet of an item against its list's direction; `check-links.py` skips a line marked as broken on purpose |
| `300aed6` | 2026-12-14 | P4.11 | `createMatcher` in the viewer core (`core/find.ts`); in the page (`viewer/find.ts`): the text of each block searched whole, marks wrapped from the last to the first, the current match, the match on a line, again after a redraw of the same file, Ctrl+F, F3, Escape; `find`, `findStep`, `findClear` and the `find` of a request, the `found`, `findOpen`, `findClose` messages; `FindBar` and the magnifier in the viewer (history moved to the menu); `Location.File.find`, `Location.Dir.search` and `searchInText` in `core`; a result opens its file with the text and keeps the folder's search |
| `c326242` | 2026-12-14 | P4.10 | `SearchOptions` (`regex`, `wholeWord`, `matchCase`) and `ViewSettings.searchOptions` in `core`; `TextMatcher` with the options (a Java expression on the line without diacritics, offsets back to the line, word bounds in any language, empty matches skipped, `SearchCancelled` from inside a long expression); `searchText` returns what it found when cancelled inside a line; `SearchOptionChips` and `searchOptionKey` in the search pane; the error line of an invalid expression |
| `5aafa9c` | 2026-12-13 | P4.3 | The `math_inline` and `math_block` rules and the `math` and `mermaid` fences in the viewer core (`math.ts`, `renderer.ts`); an inline formula is one word in a diff, a display formula or a diagram is compared whole (`diff.ts`); in the page (`viewer/rich.ts`) KaTeX and Mermaid (`@mermaid-js/tiny`) loaded on demand from the viewer's files, drawn before `rendered`, at most 4 s; the error line (`diagramError` label); the libraries, KaTeX's fonts and their licences copied by `build.mjs` |
| `453dd6c` | 2026-12-13 | P4.4 | `markSide` (one side's own text with only its changes marked) and the `split` layout of `renderDiff` (a row per block; tables through `renderTableDiff` for one side) in the viewer core; `split` in `renderCodeDiff` (four columns, folding shared with the inline view); the page chooses the layout (`auto` from 840 px, `inline`, `split`) and lays it out again when the width crosses the line; the old side is never picked for a comment; `DiffLayout` and `ViewSettings.diffLayout` in `core`; the *Comparison layout* setting |
| `bbcb34a` | 2026-12-13 | P4.9 | `capWidths`, `fitColumns`, `fitTarget` and the width step in the viewer core (`tables.ts`); in the page (`viewer/tables.ts`): measuring each regular table at its natural and its narrowest width, applying the widths to the first row, the width tools on a long press or a right click (−, +, Auto, Reset table, Done, a drag handle, arrow keys); `TableFit`, `ViewSettings.tableFit` and `tableFactor`, `FileTableWidths` and `TableWidths` in `core`; the *Wide tables* settings; the `tableWidths` message |
| `a25cc40` | 2026-12-10 | P4.8 | `TextMatcher` (case, Arabic diacritics and elongation, snippet around the match), `TextHit`, `TextFound` and `GitRepo.searchText` (one pass over the tree of a revision under a path, binary and large files, limits, cancelling) in `core`; the *Text in files* mode in `DirScreen` and `DirSearchPane` (the pane is now generic: hint, notes, empty text and a list from the caller) |
| `9df30c2` | 2026-12-10 | P4.7 | `PathParts` in `core` (the parts of a path, the text a long press copies); `Breadcrumbs` takes `onCopy`, and each part is a `Crumb` (a long press buzzes and copies, the last part included); `AppViewModel.copyToClipboard` |
| `bc28ac4` | 2026-12-10 | P4.2 | `PathSearch`, `PathHit` and `PathFound` in `core` (names of the files and folders under a path, words all required, a slash matches the path, ghosts for files deleted in a comparison); in `DirScreen`: the magnifier, the search index (`allFiles` and `changedFiles` read once), the results as rows like the tree's (`DirRowItem`, `rowTarget`, shared with the tree), `DirSearchPane` |
| `784313c` | 2026-12-10 | P4.6 | `RepoSort` and `RepoSorting` (order and its natural direction), `RepoEntry.lastOpenedAt`, `ViewSettings.repoSort` and `repoSortAscending` in `core`; `markOpened` in the view model (tab navigation, back, forward, tab switch) and `chooseRepoSort`; the sort button and menu on the home screen |
