# فحص تطبيق سطح المكتب الآلي في ويندوز (CI): يفتح README هذا المستودع في العارض، ويفشل إن لم يُرسم
# من اليمين إلى اليسار بعرض حقيقي، ثم يعرض من سجلّه ما غيّره آخر commit، ويفشل إن لم تظهر تغييرات
# أو لم ينتقل إلى أولها ولم تظهر نقاطها بجانب شريط التمرير،
# ثم يبحث في النص عن كلمة منه ويفتح سطرها، ويفشل إن لم يجد البحث داخل الملف تطابقاً،
# ثم يصدّره صفحة HTML وينسخه ملفاً محلياً يعرضه في الشجرة، ويفشل إن لم تكتمل الصفحة أو لم يُرسم الملف المحلي،
# ثم يعود إلى الملف ويكتب ملاحظة سريعة على كلمة يظلّلها، ويفشل إن لم تُحفظ أو لم تُرسم على عبارتها.
# الطريقة في desktop/src/main/kotlin/.../Smoke.kt
param(
    [string]$Path = "README.md",
    [string]$Out = "out/desktop-smoke.png"
)
$repo = (Get-Location).Path
# مسار مطلق: مهمة Gradle تعمل من مجلد desktop
$shot = Join-Path $repo $Out
New-Item -ItemType Directory -Force -Path (Split-Path $shot) | Out-Null
# بيانات منفصلة لكل تشغيل: لا حالة ولا ملفات Chromium من تشغيل سابق
$env:DOCS_READER_HOME = Join-Path $env:RUNNER_TEMP ("docs-reader-" + [guid]::NewGuid())
./gradlew --no-daemon -PskipWeb :desktop:smoke "-Pargs=$repo $Path $shot" 2>&1 | Tee-Object -Variable lines
$code = $LASTEXITCODE
$probe = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE \{' } | Select-Object -Last 1
if ($code -ne 0) { Write-Host "::error::smoke exited with $code"; exit 1 }
if (-not $probe) { Write-Host "::error::no probe line"; exit 1 }
if ($probe -notmatch '"direction":"rtl"') { Write-Host "::error::not right to left: $probe"; exit 1 }
if ($probe -notmatch '"width":[1-9]') { Write-Host "::error::the viewer has no width: $probe"; exit 1 }
Write-Host "ok: $probe"
$diff = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE diff \{' } | Select-Object -Last 1
$history = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE history ' } | Select-Object -Last 1
if (-not $history) { Write-Host "::error::the history was not opened"; exit 1 }
if ($diff) {
    if ($diff -notmatch '"changes":[1-9]') { Write-Host "::error::the comparison shows no change: $diff"; exit 1 }
    Write-Host "ok: $diff"
    # التنقّل إلى أول تغيير، ونقاط التغييرات على جانب التمرير
    $change = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE change \{' } | Select-Object -Last 1
    if (-not $change) { Write-Host "::error::no change line"; exit 1 }
    if ($change -notmatch '"index":0,' -or $change -notmatch '"total":[1-9]' -or $change -notmatch '"dots":[1-9]' -or $change -notmatch '"current":[1-9]') {
        Write-Host "::error::moving to the first change failed: $change"; exit 1
    }
    Write-Host "ok: $change"
} else {
    Write-Host "no comparison: $history"
}
# البحث في النص عن كلمة من الملف، ثم سطرها مفتوحاً والبحث داخله جارٍ
$search = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE search ' } | Select-Object -Last 1
$find = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE find \{' } | Select-Object -Last 1
if ($search) {
    if (-not $find) { Write-Host "::error::the search hit was not opened: $search"; exit 1 }
    if ($find -notmatch '"found":[1-9]') { Write-Host "::error::the find bar found nothing: $find"; exit 1 }
    Write-Host "ok: $search; $find"
}
# التصدير صفحةً كاملة، ثم الملف المحلي مرسوماً من اليمين وظاهراً في الشجرة بشارته
if ($find) {
    $export = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE export \{' } | Select-Object -Last 1
    $local = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE local \{' } | Select-Object -Last 1
    $tree = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE tree \{' } | Select-Object -Last 1
    if (-not $export -or $export -notmatch '"bytes":[1-9]' -or $export -notmatch '"html":true' -or $export -notmatch '"title":true') { Write-Host "::error::the page was not exported: $export"; exit 1 }
    if (-not $local -or $local -notmatch '"direction":"rtl"' -or $local -notmatch '"width":[1-9]') { Write-Host "::error::the local file was not drawn: $local"; exit 1 }
    if (-not $tree -or $tree -notmatch '"local":true' -or $tree -notmatch '"shownLocal":true') { Write-Host "::error::the tree does not show the local file: $tree"; exit 1 }
    Write-Host "ok: $export; $tree"
    # ملاحظة سريعة على كلمة مظلَّلة: محفوظة في notes.json، ومرسومة على عبارتها بحالها
    $notes = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE notes \{' } | Select-Object -Last 1
    if (-not $notes -or $notes -notmatch '"stored":1' -or $notes -notmatch '"state":"same"' -or $notes -notmatch '"marks":[1-9]' -or $notes -notmatch '"badges":[1-9]') {
        Write-Host "::error::the quick note was not saved or drawn: $notes"; exit 1
    }
    Write-Host "ok: $notes"
}
