[↑ docs](../README.md) · [Root](../../README.md)

# Releases

> How a version reaches the GitHub releases page with its APK, and the notes that
> accompany it. One file per version in this folder.

## Publish a release

1. **Release commit** on the branch (or `main`), containing:
   - `versionName` and `versionCode` raised in [app/build.gradle.kts](../../app/build.gradle.kts)
     (`versionCode` must be above the last release's, or Android does not treat the
     build as an update);
   - `docs/releases/<version>.md`: the release notes (template below), and the
     [changelog](../../CHANGELOG.md) heading `[Unreleased]` renamed to the version and date.
2. **It publishes itself** when this commit reaches the repository's **default branch**:
   [release.yml](../../.github/workflows/release.yml) runs on every push that touches
   `app/build.gradle.kts`, and `tools/release-needed.sh` says to publish only if
   `versionName` differs from the one before the push **and** no tag `v<version>` exists
   yet. A push that does not change the version does nothing; a branch that is not the
   default one never publishes. Or run it by hand: on GitHub: *Actions* -> *release* -> *Run workflow*, choose the branch,
   type the version (`0.2.0`, no `v`). Tick *dry_run* first to see it check and build
   without publishing. Or push the tag yourself: `git tag v0.2.0 && git push origin v0.2.0`.
3. The workflow ([release.yml](../../.github/workflows/release.yml)):
   1. `tools/release-check.sh` refuses, before any build, a version that does not equal
      `versionName`, a `versionCode` that did not go up, missing notes or missing
      headings, and a tag that already exists;
   2. builds as [build.yml](../../.github/workflows/build.yml) does (viewer tests, core tests, APKs);
   3. creates the tag `v<version>` and the release, with the notes as its text and
      `docs-rtl-reader-<version>.apk`, `docs-rtl-reader-<version>-debug.apk` and
      `sha256sums.txt` attached.

Every push also builds the APKs without publishing ([build.yml](../../.github/workflows/build.yml)):
the run's page has the artifact `docs-rtl-reader` (release APK, debug APK, bundle), kept
90 days, for trying a build before its version is released.

A release is **never replaced**: a mistake gets the next version. The check runs the
same way on your machine: `tools/release-check.sh 0.2.0 --skip-tag`.

The one exception would be the owner's own request to publish a version again with what was
built after it. It was prepared for 0.3.0 on 2026-12-14, and then not used: the owner chose to
publish that work as 0.3.1. Should it be needed, the version's notes and the `CHANGELOG` are
updated first, in one commit; then the owner runs *Actions* -> *release* -> *Run workflow* on that commit's branch with the
version and **replace** ticked. The check then requires the tag to exist (`--replace`), the
build runs, and only then is the old release deleted with its tag and the version published
again from that commit, so a failed build leaves the old release in place. Nothing does this
by itself: `tools/release-needed.sh` still answers `false` while the tag exists, and
*replace* is only an input of *Run workflow*. Tick *dry_run* with it to check and build
without deleting anything.

## The notes file

`docs/releases/<version>.md` is the text of the release page, in Arabic (it is read by
the person installing, like the [README](../../README.md)). The first line is a
navigation line and the first `#` heading is the title; both are dropped from the
page, which shows the rest. Links to other documents are written as full
`https://github.com/.../blob/HEAD/...` addresses because relative ones do not work on
the release page. The check requires these three headings, spelt exactly:

```markdown
[↑ Releases](README.md) · [Root](../../README.md)

# قارئ التوثيق RTL <version>

<div dir="rtl">

<one paragraph: what this version is>

## الجديد
## طريقة التثبيت
## ما لم يُجرَّب بعد

</div>
```

*What is new* says what a user can now do; *how to install* is the same steps every
time (copy the last file); *what was not tried yet* is the honest list from
[progress](../progress.md), so nobody installs expecting more than was checked.

## Versions

| Version | Notes | Status |
| --- | --- | --- |
| 0.3.1 | [0.3.1.md](0.3.1.md) | P4.18 - P4.23, built after 0.3.0; published by [release.yml](../../.github/workflows/release.yml) itself when its release commit reached the default branch |
| 0.3.0 | [0.3.0.md](0.3.0.md) | phase 4 (P4.1 - P4.17); published by [release.yml](../../.github/workflows/release.yml) itself when its release commit reached the default branch |
| 0.2.1 | [0.2.1.md](0.2.1.md) | phase 3 up to P3.15; published by [release.yml](../../.github/workflows/release.yml) itself when its release commit reached the default branch (the automatic path) |
| 0.2.0 | [0.2.0.md](0.2.0.md) | published by the owner, tag `v0.2.0` on `4239d08` (phase 3 up to P3.10, the GitHub App's client id and slug in the build) |
| 0.1.1 | no notes file (published before this folder) | published by the owner, tag `v0.1.1` on `ff41742` (phase 3 up to P3.6); the APK inside still says versionName 0.1.0 |
| 0.1.0 | no notes file (published before this folder) | published, tag `v0.1.0` on `cfa77c0` |
