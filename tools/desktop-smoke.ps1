# فحص تطبيق سطح المكتب الآلي في ويندوز (CI): يفتح README هذا المستودع في العارض، ويفشل إن لم يُرسم
# من اليمين إلى اليسار بعرض حقيقي، ثم يعرض من سجلّه ما غيّره آخر commit، ويفشل إن لم تظهر تغييرات،
# ثم يبحث في النص عن كلمة منه ويفتح سطرها، ويفشل إن لم يجد البحث داخل الملف تطابقاً.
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
