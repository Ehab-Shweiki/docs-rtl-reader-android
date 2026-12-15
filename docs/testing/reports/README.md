[↑ Testing](../README.md) · [Root](../../../README.md)

# Test reports

> What was checked in each commit: the automated numbers, the manual cases that were
> run, and what was **not** tested. One row per commit, newest first; a commit with
> more to say has its own file.

| Commit | Date | Step | Viewer tests | Core tests | Device tests | Manual | Report |
| --- | --- | --- | --- | --- | --- | --- | --- |
| this commit | 2026-12-15 | P5.3 (first part) | not changed; the desktop smoke keeps a token and draws an issue page | 202 pass (2 new); desktop 33 pass (4 new) | not run (the emulator was not used) | MT-423 - MT-434 **not run** | [P5.3](2026-12-15-p5.3.md) |
| `d03f85b` | 2026-12-15 | P4.26 | 114 pass (not changed); viewer check 64 pass (1 new) | 200 pass (8 new); desktop 29 pass (not changed) | not run (the emulator was not used) | MT-412 - MT-422 **not run** | [P4.26](2026-12-15-p4.26.md) |
| `cf72ef1` | 2026-12-15 | P4.25 | 114 pass (3 new); viewer check 63 pass (4 new); the desktop smoke moves to the first change and reads its dots | not changed | not run (the emulator was not used) | MT-406 - MT-411 **not run** | [P4.25](2026-12-15-p4.25.md) |
| `9408db4` | 2026-12-15 | P4.24 | 111 pass (4 new); viewer check 59 pass; the owner's README comparison and 56 comparisons of this repository's documents in Node | not changed | not run (the emulator was not used) | MT-401 - MT-405 **not run** | [P4.24](2026-12-15-p4.24.md) |
| `2cb615b` | 2026-12-15 | P5.2 (fourth part) | not changed | 192 pass (3 new); desktop 29 pass (3 new); the desktop app run under Xvfb: a word highlighted, a note written on it, saved and drawn; on Windows, in both drawing modes, a note was written on a highlighted word and drawn on it (state `same`, 1 mark, 1 badge) | not run (the emulator was not used) | MT-391 - MT-400 **not run**: the app was not run on Windows by hand | [P5.2 fourth part](2026-12-15-p5.2-notes.md) |
| `0fcac21` | 2026-12-15 | P5.2 (third part) | not changed | 189 pass (2 new); desktop 26 pass (4 new); the desktop app run under Xvfb: a page exported, a local copy drawn and shown in the tree; on Windows, in both drawing modes, the page was exported (67,765 bytes) and the local copy was drawn and shown in the tree (274 files) | not run (the emulator was not used) | MT-381 - MT-390 **not run**: the app was not run on Windows by hand | [P5.2 third part](2026-12-15-p5.2-files.md) |
| `1eac68a` | 2026-12-15 | P5.2 (second part) | not changed | not changed; desktop 22 pass (2 new); the desktop app run under Xvfb: a text search and its hit opened with the find bar on the word; on Windows, in both drawing modes, the text search found 16 lines in 14 files and the find bar found the word at line 3 | not run (the emulator was not used; the app did not change) | MT-372 - MT-380 **not run**: the app was not run on Windows by hand | [P5.2 second part](2026-12-15-p5.2.md) |
| `671db3f` | 2026-12-15 | release 0.3.1 | not changed | not changed | - | records only; `tools/release-check.sh 0.3.1 --skip-tag` passes; Windows CI on `8f97932`: the comparison from the history drawn with 3 changes in both drawing modes | - |
| `8f97932` | 2026-12-14 | P5.2 (first part) | not changed | 187 pass (13 new); desktop 20 pass (7 new); the desktop app run under Xvfb on `README.md`, its history and a comparison from it | not run (the emulator was not used) | MT-364 - MT-371 **not run**: nobody has used the app on Windows yet | [P5.2](2026-12-14-p5.2.md) |
| `7420eec` | 2026-12-14 | chore | not changed | not changed | - | `tools/release-check.sh --replace` on 5 cases (2 pass, 3 refused); the workflow parsed as YAML; the workflow with *replace* has **not run** | - |
| `222bfeb` | 2026-12-14 | release 0.3.0 again | not changed | not changed | - | records only; `tools/release-check.sh 0.3.0 --skip-tag` passes | - |
| `1b2e810` | 2026-12-14 | P4.23 | 107 pass (not changed), 59 browser checks (1 new, 1 changed) | 174 pass (2 new, 1 changed); desktop 13 pass (not changed) | not run (the emulator was not used) | MT-359 - MT-363 **not run**: the emulator was not used | [P4.23](2026-12-14-p4.23.md) |
| `bdf9de9` | 2026-12-14 | P4.22 | 107 pass (5 new, 1 changed), 58 browser checks (2 new) | 172 pass (not changed); desktop 13 pass (not changed) | not run (the emulator was not used) | MT-356 - MT-358 **not run**: the emulator was not used | [P4.22](2026-12-14-p4.22.md) |
| `5057952` | 2026-12-14 | P4.21 | 102 pass (7 new), 56 browser checks (5 new) | 172 pass (7 new); desktop 13 pass (not changed) | not run (the emulator was not used) | MT-346 - MT-355 **not run**: the emulator was not used | [P4.21](2026-12-14-p4.21.md) |
| `c8e7411` | 2026-12-14 | P4.20 | 95 pass (not changed), 51 browser checks (2 new) | 165 pass (1 new); desktop 13 pass (not changed) | not run (the emulator was not used) | MT-339 - MT-345 **not run**: the emulator was not used | [P4.20](2026-12-14-p4.20.md) |
| `b50a860` | 2026-12-14 | P4.19 | 95 pass (8 new), 49 browser checks (4 new) | 164 pass (8 new); desktop 13 pass (not changed) | not run (the emulator was not used) | MT-321 - MT-338 **not run**: the emulator was not used | [P4.19](2026-12-14-p4.19.md) |
| `f53ae36` | 2026-12-14 | P5.1 fix | not changed | not changed; desktop 13 pass (1 new) | - | the app run under Xvfb with Chromium's network log: two of four kinds of request to Google stopped, two left; the record that none was left corrected | [Google](2026-12-14-p5.1.md#google) |
| `fe5b9bd` | 2026-12-14 | P4.18 | not changed (the viewer run on 4 comparisons of two files in Chromium) | 156 pass (7 new); desktop 12 pass (not changed) | not run (the emulator was not used) | MT-306 - MT-320 **not run**: the emulator was not used | [P4.18](2026-12-14-p4.18.md) |
| `77bd3d1` | 2026-12-14 | P5.1 | not changed | not changed | - | records only: the first run of the Windows CI job, green in both drawing modes, MSI built | [Windows](2026-12-14-p5.1.md#windows) |
| `070883d` | 2026-12-14 | P5.1 | not changed | 149 pass (not changed); desktop 12 pass (all new); the desktop app run on 4 files under Xvfb | - | MT-296 - MT-305 **not run**: nobody has used the app on Windows yet | [P5.1](2026-12-14-p5.1.md) |
| `d87a446` | 2026-12-14 | release 0.3.0 | not changed | not changed | - | records only | - |
| `638995e` | 2026-12-14 | P4.17 | 87 pass (5 new), 45 browser checks (1 new) | 149 pass (not changed) | not run (the emulator was not used) | MT-292 - MT-295 **not run**: the emulator was not used | [P4.17](2026-12-14-p4.17.md) |
| `bcab2c5` | 2026-12-14 | P4.5 | not changed (the extension: 41 pass, 23 new; its VS Code integration test, 16 cases, pass) | not changed | - | MT-289 - MT-291 **not run** (the extension's side preview in VS Code) | [P4.5](2026-12-14-p4.5.md) |
| `388a2b7` | 2026-12-14 | P4.13 | 82 pass (15 new), 44 browser checks (1 changed) | 149 pass (not changed) | not run (the emulator was not used) | MT-285 - MT-288 **not run**: the emulator was not used | [P4.13](2026-12-14-p4.13.md) |
| `92b903b` | 2026-12-14 | P4.16 | not changed | 149 pass (5 new) | not run (no emulator) | MT-276 - MT-284 **not run**: no emulator in this session | [P4.16](2026-12-14-p4.16.md) |
| `1feb275` | 2026-12-14 | P4.15 | not changed | not changed | - | records only | - |
| `1ca1594` | 2026-12-14 | P4.15 | not changed | 144 pass (2 new) | not run (no emulator) | MT-272 - MT-275 **not run**: no emulator in this session | [P4.15](2026-12-14-p4.15.md) |
| `a6db4ec` | 2026-12-14 | P4.14 | not changed | 142 pass (5 new) | not run (no emulator) | MT-264 - MT-271 **not run**: no emulator in this session | [P4.14](2026-12-14-p4.14.md) |
| `9f1c0fa` | 2026-12-14 | P4.1 | not changed | 137 pass (5 new) | not run (no emulator) | MT-254 - MT-263 **not run**: no emulator in this session | [P4.1](2026-12-14-p4.1.md) |
| `76891ac` | 2026-12-14 | P4.12 | 67 pass (not changed), 44 browser checks (1 new) | 132 pass (not changed) | not run (no emulator) | MT-253 **not run**: no emulator in this session | [the comparison sample](2026-12-14-p4.12.md#compare) |
| `ddb7201` | 2026-12-14 | P4.12 | 67 pass (not changed), 43 browser checks (2 new) | 132 pass (not changed) | not run (no emulator) | MT-248 - MT-253 **not run**: no emulator in this session | [P4.12](2026-12-14-p4.12.md) |
| `300aed6` | 2026-12-14 | P4.11 | 67 pass (5 new), 41 browser checks (4 new) | 132 pass (1 new) | not run (no emulator) | MT-235 - MT-247 **not run**: no emulator in this session | [P4.11](2026-12-14-p4.11.md) |
| `c326242` | 2026-12-14 | P4.10 | 62 pass (not changed) | 131 pass (6 new) | not run (no emulator) | MT-227 - MT-234 **not run**: no emulator in this session | [P4.10](2026-12-14-p4.10.md) |
| `5aafa9c` | 2026-12-13 | P4.3 | 62 pass (7 new), 37 browser checks (5 new) | 125 pass (not changed) | not run (no emulator) | MT-216 - MT-226 **not run**: no emulator in this session | [P4.3](2026-12-13-p4.3.md) |
| `453dd6c` | 2026-12-13 | P4.4 | 55 pass (6 new), 32 browser checks (4 new) | 125 pass (1 new) | not run (no emulator) | MT-208 - MT-215 **not run**: no emulator in this session | [P4.4](2026-12-13-p4.4.md) |
| `bbcb34a` | 2026-12-13 | P4.9 | 49 pass (9 new), 28 browser checks (8 new) | 124 pass (5 new) | not run (no emulator) | MT-196 - MT-207 **not run**: no emulator in this session | [P4.9](2026-12-13-p4.9.md) |
| `a25cc40` | 2026-12-10 | P4.8 | 40 pass (not changed) | 119 pass (7 new) | not run (no emulator) | MT-185 - MT-195 **not run**: no emulator in this session | [P4.8](2026-12-10-p4.8.md) |
| `9df30c2` | 2026-12-10 | P4.7 | 40 pass (not changed) | 112 pass (4 new) | not run (no emulator) | MT-179 - MT-184 **not run**: no emulator in this session | [P4.7](2026-12-10-p4.7.md) |
| `bc28ac4` | 2026-12-10 | P4.2 | 40 pass (not changed) | 108 pass (8 new) | not run (no emulator) | MT-169 - MT-178 **not run**: no emulator in this session | [P4.2](2026-12-10-p4.2.md) |
| `784313c` | 2026-12-10 | P4.6 | 40 pass (not changed) | 100 pass (6 new) | not run (no emulator) | MT-163 - MT-168 **not run**: no emulator in this session | [P4.6](2026-12-10-p4.6.md) |
| `f2832b3` | 2026-12-10 | P3.15 | 40 pass (not changed), 20 browser checks (1 new) | 94 pass (not changed) | not run (no emulator) | MT-156 - MT-162 **not run**: no emulator in this session | [P3.15](2026-12-10-p3.15.md) |
| `302d2e9` | 2026-12-10 | P3.14 | 40 pass (not changed) | 94 pass (1 new) | not run (no emulator) | MT-151 - MT-155 **not run**: no emulator in this session | [P3.14](2026-12-10-p3.14.md) |
| `2df4357` | 2026-12-10 | P3.13 | 40 pass (not changed) | 93 pass (19 new) | not run (no emulator) | MT-142 - MT-150 **not run**: no emulator in this session | [P3.13](2026-12-10-p3.13.md) |
| `b191127` | 2026-12-10 | P3.12 | 40 pass (not changed) | 74 pass (1 new) | not run (no emulator) | MT-128 - MT-141 **not run**: no emulator in this session | [P3.12](2026-12-10-p3.12.md) |
| `128b358` | 2026-12-09 | P3.11 | 40 pass (not changed) | 73 pass (1 new) | not run (no emulator) | MT-121 - MT-127 **not run**: no emulator in this session | [P3.11](2026-12-09-p3.11.md) |
| `faf6556` | 2026-12-07 | P3.10 | 40 pass (not changed); 19 browser checks | 72 pass (3 new) | not run (no emulator) | MT-112 - MT-120 **not run**: no emulator in this session | [P3.10](2026-12-07-p3.10.md) |
| `6e14452` | 2026-12-07 | P3.9 | 40 pass (7 new); 17 browser checks | 69 pass (not changed) | not run (no emulator) | MT-106 - MT-111 **not run**: no emulator in this session | [P3.9](2026-12-07-p3.9.md) |
| `13b6f89` | 2026-12-07 | P3.8 | 33 pass (not changed) | 69 pass | not run (no emulator) | MT-97 - MT-105 **not run**: no emulator in this session | [P3.8](2026-12-07-p3.8.md) |
| `c703ede` | 2026-12-07 | P3.7 | 33 pass (not changed); 16 browser checks | 65 pass | not run (no emulator) | MT-90 - MT-96 **not run**: no emulator in this session | [P3.7](2026-12-07-p3.7.md) |
| `28c324b` | 2026-12-07 | chore | 33 pass (not changed) | 63 pass (not changed) | not run (no app code changed) | not run | `tools/release-check.sh` run on 4 passing and 8 refused cases; both workflows parsed as YAML; the *release* workflow ran once on GitHub as a dry run (check and build pass, publishing skipped); its publishing step has **not run** |
| `ff41742` | 2026-12-07 | P3.6 | 33 pass (not changed) | 63 pass | 6 pass (debug) | MT-76 - MT-88 ✅ against the fake GitHub; MT-89 (the real GitHub) waits for the owner | [P3.6](2026-12-07-p3.6.md) |
| `ddf3a55` | 2026-12-06 | P3.5 | 33 pass (not changed) | 59 pass | 6 pass (debug) | MT-65 - MT-74 ✅ against the fake GitHub; MT-75 (the real GitHub) waits for the owner | [P3.5](2026-12-06-p3.5.md) |
| `cfa77c0` | 2026-12-06 | P3.4 | 33 pass; 15 browser checks | 50 pass | 6 pass (debug) | MT-53 - MT-63 ✅ against the fake GitHub; MT-64 (the real GitHub) waits for the owner | [P3.4](2026-12-06-p3.4.md) |
| `368449d` | 2026-12-06 | P3.3 | 33 pass (not changed) | 41 pass | 6 pass (debug) | MT-39 - MT-51 ✅ against the fake GitHub; MT-52 (the real GitHub) waits for the owner | [P3.3](2026-12-06-p3.3.md) |
| `afeb35e` | 2026-12-06 | P3.2 | 33 pass; 14 browser checks | 32 pass | 6 pass (debug and R8) | MT-25 - MT-37 ✅; MT-38 waits for the owner | [P3.2](2026-12-06-p3.2.md) |
| `a175161` | 2026-12-06 | P3.1 | 30 pass | 25 pass | 6 pass (debug and R8) | MT-14 - MT-22 ✅; MT-23, MT-24 wait for the owner | [P3.1](2026-12-06-p3.1.md) |
| `7b0cc4e` | 2026-12-06 | docs | 30 pass | 9 pass | not run (no code changed) | not run | documents only: the links between the documents were checked by a script (none broken) |
| `a538d90` | 2026-12-06 | fix | 30 pass | 9 pass | 2 pass (debug and R8) | MT-01 - MT-11 ✅ | [phases 0 - 2](2026-12-06-phases-0-2.md) |
| `e57e0b8` | 2026-12-06 | phases 0 - 2 | 29 pass | 9 pass | not run yet | not run yet | same |
