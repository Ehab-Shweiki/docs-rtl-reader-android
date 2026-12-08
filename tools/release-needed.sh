#!/usr/bin/env bash
# هل يجب نشر إصدار تلقائياً بعد دفع كوميت؟ يطبع true أو false (وسبباً على stderr).
#
# الاستعمال (من جذر المستودع):  tools/release-needed.sh <before-sha>
#
# يكون الجواب true إذا تغيّر versionName في app/build.gradle.kts بين <before-sha> والكوميت
# الحالي (أو لم يكن <before-sha> معروفاً: فرع جديد)، ولم يكن الوسم v<version> موجوداً.
# إصدار منشور لا يُستبدل أبداً: وسم موجود يعني false، لا خطأ.
set -euo pipefail
cd "$(dirname "$0")/.."

before="${1:-}"
gradle=app/build.gradle.kts
name_of() { grep -m1 'versionName' | sed -E 's/.*"(.*)".*/\1/'; }

now=$(name_of < "$gradle")
[ -n "$now" ] || { echo "no versionName in $gradle" >&2; exit 1; }

if [[ "$before" =~ ^[0-9a-f]{40}$ ]] && [[ ! "$before" =~ ^0+$ ]] && git cat-file -e "$before^{commit}" 2>/dev/null; then
  was=$(git show "$before:$gradle" 2>/dev/null | name_of || true)
  if [ "$was" = "$now" ]; then
    echo "versionName is still $now" >&2
    echo false
    exit 0
  fi
fi

tag="refs/tags/v$now"
if git rev-parse -q --verify "$tag" >/dev/null || { git remote get-url origin >/dev/null 2>&1 && git ls-remote --exit-code --tags origin "$tag" >/dev/null 2>&1; }; then
  echo "tag v$now already exists: a release is never replaced" >&2
  echo false
  exit 0
fi
echo "versionName $now has no release yet" >&2
echo true
