#!/usr/bin/env bash
# يتحقق من أن الإصدار جاهز للنشر، ويستخرج نص صفحة الإصدار من ملف ملاحظاته.
#
# الاستعمال (من جذر المستودع):
#   tools/release-check.sh <version> [--tagged] [--skip-tag] [--replace] [--body <file>]
#
#   <version>    مثل 0.2.0 (بلا v)
#   --tagged     الوسم v<version> موجود ويشير إلى الكوميت الحالي (دُفع الوسم بيد المالك)
#   --skip-tag   لا يفحص الوسم (بعد أن فحصته خطوة سابقة)
#   --replace    إعادة نشر بطلب المالك: الوسم v<version> يجب أن يكون موجوداً، فيُحذف ثم يُنشر من جديد
#   --body FILE  يكتب نص صفحة الإصدار: ما في docs/releases/<version>.md بعد عنوانه الأول
#
# بلا --tagged ولا --skip-tag: الوسم v<version> يجب ألا يكون موجوداً (إصدار جديد من Actions).
# يخرج بالرمز 1 مع شرح ما ينقص. انظر docs/releases/README.md.
set -euo pipefail

usage() { sed -n '2,14p' "$0" | sed 's/^# \{0,1\}//' >&2; exit 2; }
[ $# -ge 1 ] || usage
version="$1"; shift
tagged=0; skip_tag=0; replace=0; body=""
while [ $# -gt 0 ]; do
  case "$1" in
    --tagged) tagged=1 ;;
    --skip-tag) skip_tag=1 ;;
    --replace) replace=1 ;;
    --body) shift; body="${1:?--body needs a file}" ;;
    *) usage ;;
  esac
  shift
done

fail() { echo "release-check: $*" >&2; exit 1; }
cd "$(dirname "$0")/.."

[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]] || fail "version '$version' is not like 0.2.0 (no leading v)"

gradle=app/build.gradle.kts
name=$(grep -m1 'versionName' "$gradle" | sed -E 's/.*"(.*)".*/\1/')
code=$(grep -m1 'versionCode' "$gradle" | sed -E 's/[^0-9]*([0-9]+).*/\1/')
[ "$name" = "$version" ] || fail "versionName in $gradle is '$name', not '$version': change it (and versionCode) in the release commit"
[[ "$code" =~ ^[0-9]+$ ]] || fail "versionCode in $gradle is not a number"

# versionCode يجب أن يزيد عن آخر إصدار منشور، وإلا لا يُقبل التحديث فوق نسخة أحدث
last=$(git tag --list 'v*' --sort=-v:refname | grep -vx "v$version" | head -1 || true)
if [ -n "$last" ]; then
  prev=$(git show "$last:$gradle" 2>/dev/null | grep -m1 'versionCode' | sed -E 's/[^0-9]*([0-9]+).*/\1/' || true)
  if [[ "${prev:-}" =~ ^[0-9]+$ ]] && [ "$code" -le "$prev" ]; then
    fail "versionCode $code is not above $prev of $last: raise it, or Android does not treat this build as an update"
  fi
fi

notes="docs/releases/$version.md"
[ -f "$notes" ] || fail "$notes is missing: write the release notes (template in docs/releases/README.md)"
for heading in '## الجديد' '## طريقة التثبيت' '## ما لم يُجرَّب بعد'; do
  grep -qxF "$heading" "$notes" || fail "$notes has no heading '$heading'"
done
grep -qm1 '^# ' "$notes" || fail "$notes has no first-level heading"

if [ "$skip_tag" -eq 0 ]; then
  tag="refs/tags/v$version"
  if [ "$replace" -eq 1 ]; then
    # يُعاد نشر ما نُشر فقط: رقم لم يُنشر بعد يُنشر بلا replace
    if ! git rev-parse -q --verify "$tag" >/dev/null; then
      git remote get-url origin >/dev/null 2>&1 && git ls-remote --exit-code --tags origin "$tag" >/dev/null 2>&1 \
        || fail "tag v$version does not exist: there is nothing to replace; run without replace"
    fi
  elif [ "$tagged" -eq 1 ]; then
    git rev-parse -q --verify "$tag" >/dev/null || fail "tag v$version does not exist"
    [ "$(git rev-parse "$tag^{commit}")" = "$(git rev-parse HEAD)" ] || fail "tag v$version does not point at this commit"
  else
    git rev-parse -q --verify "$tag" >/dev/null && fail "tag v$version already exists: a release is never replaced; use the next version"
    if git remote get-url origin >/dev/null 2>&1 && git ls-remote --exit-code --tags origin "$tag" >/dev/null 2>&1; then
      fail "tag v$version already exists on the remote: a release is never replaced; use the next version"
    fi
  fi
fi

if [ -n "$body" ]; then
  mkdir -p "$(dirname "$body")"
  # يُحذف سطر التنقّل وعنوان الوثيقة: الصفحة تعرض العنوان وحدها
  sed '1,/^# /d' "$notes" > "$body"
  [ -s "$body" ] || fail "the release notes of $version are empty after their title"
fi
echo "release-check: $version is ready (versionCode $code, notes $notes)"
