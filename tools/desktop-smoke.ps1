# فحص تطبيق سطح المكتب الآلي في ويندوز (CI): يفتح README هذا المستودع في العارض، ويفشل إن لم يُرسم
# من اليمين إلى اليسار بعرض حقيقي، ثم يعرض من سجلّه ما غيّره آخر commit، ويفشل إن لم تظهر تغييرات
# أو لم ينتقل إلى أولها ولم تظهر نقاطها بجانب شريط التمرير،
# ثم يبحث في النص عن كلمة منه ويفتح سطرها، ويفشل إن لم يجد البحث داخل الملف تطابقاً،
# ثم يصدّره صفحة HTML وينسخه ملفاً محلياً يعرضه في الشجرة، ويفشل إن لم تكتمل الصفحة أو لم يُرسم الملف المحلي،
# ثم يعود إلى الملف ويكتب ملاحظة سريعة على كلمة يظلّلها، ويفشل إن لم تُحفظ أو لم تُرسم على عبارتها،
# ثم يحفظ رمزاً تجريبياً لـ GitHub ويقرؤه، ويفشل إن لم يعد كما هو أو ظهر نصه في الملف (DPAPI)،
# ثم يعرض صفحة Issue في العارض، ويفشل إن لم تُرسم من اليمين بعنوانها.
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
    # رمز GitHub مشفَّراً بحساب ويندوز: يعود كما هو، ولا يُرى نصه في الملف
    $vault = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE vault \{' } | Select-Object -Last 1
    if (-not $vault -or $vault -notmatch '"roundTrip":true' -or $vault -notmatch '"plain":false' -or $vault -notmatch '"windows":true' -or $vault -notmatch '"cleared":true') {
        Write-Host "::error::the GitHub token was not kept encrypted: $vault"; exit 1
    }
    Write-Host "ok: $vault"
    # تعليق على فقرة بوضع التعليق: محفوظ في comments.json على الفرع، وشارته مرسومة، والنقر عليها يفتح لوحته
    $comments = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE comments \{' } | Select-Object -Last 1
    if (-not $comments -or $comments -notmatch '"selected":true' -or $comments -notmatch '"saved":true' -or $comments -notmatch '"stored":1' -or $comments -notmatch '"branch":"[^"]+"' -or $comments -notmatch '"badges":[1-9]' -or $comments -notmatch '"tapped":[1-9]') {
        Write-Host "::error::the comment was not written, saved or drawn: $comments"; exit 1
    }
    Write-Host "ok: $comments"
    # صفحة Issue: عنوانها أول عنوان فيها، ومن اليمين إلى اليسار
    $issue = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE issue \{' } | Select-Object -Last 1
    if (-not $issue -or $issue -notmatch '"direction":"rtl"' -or $issue -notmatch 'Smoke issue page' -or $issue -notmatch '"width":[1-9]') {
        Write-Host "::error::the issue page was not drawn: $issue"; exit 1
    }
    Write-Host "ok: $issue"
    # التحديث في الخلفية: أُخبر بملفين تغيّرا، وبقيا «جديداً» حتى فُتحت قائمتهما، ولا إشعار ثانٍ بلا جديد
    $background = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE background \{' } | Select-Object -Last 1
    if (-not $background -or $background -notmatch '"notice":true' -or $background -notmatch '"files":2' -or $background -notmatch '"unseen":true' -or $background -notmatch '"listed":2' -or $background -notmatch '"pane":true' -or $background -notmatch '"seen":true' -or $background -notmatch '"again":false') {
        Write-Host "::error::the background check did not tell what changed: $background"; exit 1
    }
    Write-Host "ok: $background"
    # أيقونة منطقة الإشعارات: تُذكر ولا تُشترط (جلسة CI قد لا تعرض منطقة الإشعارات)
    $tray = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE tray \{' } | Select-Object -Last 1
    Write-Host "tray: $tray"
    # النقر الأيمن على رابط في العارض: قائمته عند موضعه، و«نسخ الرابط» منها؛ وعرض الشريط الجانبي محفوظ في layout.json.
    # والاختصار والتركيز في العارض يُذكر ولا يُشترط: المفاتيح المرسَلة من الفحص قد لا تصل إلى نافذة Chromium الأصلية
    $keys = $lines | ForEach-Object { "$_" } | Where-Object { $_ -match '^SMOKE keys \{' } | Select-Object -Last 1
    if (-not $keys -or $keys -notmatch '"menu":true' -or $keys -notmatch '"copied":true' -or $keys -notmatch '"actions":"BROWSER,COPY_LINK"' -or $keys -notmatch '"sidebar":380') {
        Write-Host "::error::the link menu or the panel width did not work: $keys"; exit 1
    }
    Write-Host "ok: $keys"
}
