#!/usr/bin/env node
/**
 * Drives the built viewer page in headless Chromium, the way the app's WebView does, and
 * checks what a person would do with comments: pick a block in comment mode, extend the
 * selection, see the badges of saved comments, tap one.
 *
 * Usage: node tools/viewer-check.mjs [screenshot-dir]      (needs Playwright; not part of CI)
 * Build the viewer first: (cd web && npm run build)
 */
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { execFileSync } from 'node:child_process';

const require = createRequire(import.meta.url);
const { chromium } = require('playwright');
const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), '..');
const assets = path.join(root, 'app/src/main/assets/web');
const shots = process.argv[2];

const FILES = {
  'docs/guide.md': [
    '---', 'dir: rtl', '---', //                    1-3
    '# دليل الفريق', //                            4
    '', //                                         5
    'الفقرة الأولى من الدليل،', //                  6
    'ولها سطر ثانٍ.', //                            7
    '', //                                         8
    '- بند أول', //                                9
    '- بند ثانٍ فيه [رابط](other.md)', //           10
    '  - بند داخلي', //                            11
    '', //                                         12
    '```kotlin', //                                13
    'val x = 1', //                                14
    '```', //                                      15
    '', //                                         16
    '| العمود | القيمة |', //                      17
    '|---|---|', //                                18
    '| أ | 1 |', //                                19
    '', //                                         20
    'فقرة أخيرة.', //                              21
  ].join('\n') + '\n',
  'src/App.kt': 'package app\n\nfun main() {\n    println("مرحبا")\n}\n',
  'docs/find.md': [
    '# بحث في الملف', //                                       0
    '', //                                                     1
    'الكتاب **الأول** هنا، والْكِتَابُ الثاني.', //            2
    '', //                                                     3
    '- The Cat sat on the cat mat; concatenate.', //           4
    '', //                                                     5
    'الطاقة $E = mc^2$ في سطر.', //                            6
    '', //                                                     7
    '```text', //                                              8
    'log: took 120 ms', //                                     9
    '```', //                                                  10
    '', //                                                     11
    'فقرة أخيرة فيها الكتاب.', //                              12
  ].join('\n') + '\n',
  'docs/math.md': [
    '# معادلات ومخططات', //                                    0
    '', //                                                     1
    'الطاقة $E = mc^2$ في سطر عربي، والكسر $`\\frac{a}{b}`$ أيضاً.', // 2
    '', //                                                     3
    '$$', //                                                   4
    '\\int_0^1 x^2\\,dx = \\frac{1}{3}', //                    5
    '$$', //                                                   6
    '', //                                                     7
    '```mermaid', //                                           8
    'graph LR', //                                             9
    '  A[البداية] --> B[النهاية]', //                           10
    '```', //                                                  11
    '', //                                                     12
    '```mermaid', //                                           13
    'graph LR', //                                             14
    '  A -->', //                                              15
    '```', //                                                  16
    '', //                                                     17
    'It costs $5 and $10.', //                                 18
    '', //                                                     19
    '```mermaid', //                                           20
    'mindmap', //                                              21
    '  root((جذر))', //                                        22
    '```', //                                                  23
  ].join('\n') + '\n',
  // P4.30: مخطط تعرفه النسخة المصغّرة وحدها، ثم نوع لا تعرفه أيّ من النسختين
  'docs/flow.md': ['# مخطط', '', '```mermaid', 'flowchart LR', '  A[فتح] --> B[عرض]', '```', ''].join('\n'),
  // ما يكتبه Mermaid بلون ثابت داكن في كل سمة: شجرة الملفات، والمرساة في وردلي، وعلاقات C4
  'docs/dark.md': [
    '# ألوان ثابتة', '',
    '```mermaid', 'treeView-beta', '  "docs"', '    "guide.md"', '```', '',
    '```mermaid', 'wardley-beta', '  anchor "القارئ" [0.95, 0.30]', '  component "الملف" [0.60, 0.60]', '  "القارئ" -> "الملف"', '```', '',
    '```mermaid', 'C4Context', '  Person(user, "Reader")', '  System(app, "Docs Reader")', '  Rel(user, app, "Reads")', '```', '',
  ].join('\n'),
  'docs/zen.md': ['# مخططان', '', '```mermaid', 'flowchart LR', '  A --> B', '```', '', '```mermaid', 'zenuml', '  A.method()', '```', ''].join('\n'),
  // P4.31: رسم مسطّح، ورسم ثلاثي الأبعاد بعده نص طويل يُمرَّر
  'docs/plot.md': ['# رسم', '', '```plotly', '{"data": [{"type": "box", "name": "أندرويد", "y": [1, 2, 3, 4, 9]}], "layout": {"title": {"text": "زمن الفتح"}}}', '```', '', 'بعد الرسم.', ''].join('\n'),
  'docs/plot3d.md': ['# سطح', '', '```plotly', '{"data": [{"type": "surface", "z": [[1, 2, 3], [2, 3, 4], [3, 4, 6]]}], "layout": {"height": 360}}', '```', '', ...Array.from({ length: 60 }, (_, i) => `فقرة ${i + 1} بعد السطح.\n`)].join('\n'),
  'docs/wide.md': [
    '| ID | Description | Path |',
    '|---|---|---|',
    '| 1 | A very long description that goes on and on across the whole screen and beyond it | io.github.ehabshweiki.docsreader.core.TableFit |',
    '| 2 | Short | app/src/main/java/io/github/ehabshweiki/docsreader/ui/SettingsScreen.kt |',
    '',
    '| الرقم | الوصف | الملاحظة |',
    '|---|---|---|',
    '| ١ | وصف طويل جداً يمتد عبر الشاشة كلها وما بعدها حتى لا يتسع له عرض الهاتف الضيق مهما صغر الخط | ملاحظة قصيرة |',
  ].join('\n') + '\n',
};
// مثل README كثيرة: الملف كله داخل <div dir="rtl"> لا يُغلق إلا في آخره
FILES['docs/wrapped.md'] = ['<div dir="rtl">', '', '# ملف ملفوف', '', 'فقرة أولى عُدّلت.', '', 'فقرة ثانية.', '', 'فقرة ثالثة.', '', '</div>', ''].join('\n');
FILES['old/docs/wrapped.md'] = FILES['docs/wrapped.md'].replace('فقرة أولى عُدّلت.', 'فقرة أولى.');
// ملف شيفرة طويل تغيّر سطر في وسطه: مقارنته فيها سطور مطوية قبل التغيير وبعده
FILES['src/long.kt'] = Array.from({ length: 60 }, (_, i) => (i === 30 ? 'val changed = "جديد"' : `val v${i} = ${i}`)).join('\n') + '\n';
FILES['old/src/long.kt'] = FILES['src/long.kt'].replace('val changed = "جديد"', 'val changed = "قديم"');
// HTML خام يحاول تشغيل سكربت: تمنعه سياسة العارض، ويجب ألا يعمل في الصفحة المصدَّرة أيضاً
FILES['docs/unsafe.md'] = [
  '# مستند غير موثوق', '',
  '<img src="data:," onerror="window.__ran=1">', '',
  '<a href="javascript:window.__ran=2">رابط مريب</a>', '',
  '<svg width="10" height="10" onload="window.__ran=3"><rect width="10" height="10"/></svg>', '',
  '<iframe srcdoc="<p>إطار</p>"></iframe>', '',
  '<form action="https://example.com/"><button>زر</button></form>', '',
  'فقرة عادية.', '',
].join('\n');
FILES['old/docs/guide.md'] = FILES['docs/guide.md'].replace('ولها سطر ثانٍ.', 'ولها سطر قديم.').replace('فقرة أخيرة.\n', '').replace('| أ | 1 |\n', '| أ | 1 |\n| ب | 2 |\n');

// الملاحظات السريعة: النسختان نفسهما في NotesTest (core)
FILES['old/docs/notes.md'] = [
  '# ملاحظات', '',
  'فقرة ثابتة فيها كلمة مهمة وكلمة مهمة أخرى.', '',
  'فقرة ستتغيّر: النص القديم هنا، والعبارة الباقية فيها.', '',
  'فقرة ستُحذف كلها مع عبارتها الخاصة.', '',
  'فقرة أخيرة.',
].join('\n') + '\n';
// جدول تعريفات كما في عقد: كلمات تغيّرت ودخلت مع تغييرها في تنسيق غامق، وصف تغيّرت كلماته وحدها
FILES['old/docs/terms.md'] = [
  '# تعريفات',
  '',
  '| المصطلح | تعريفه |',
  '| --- | --- |',
  '| "**أمر العمل**" | اتفاق التشغيل حسب النموذج المرفق كملحق أ للعقد; |',
  '| "**المشروع**" | كما يحدده أمر العمل; |',
  '| "**المهندس**" | من تعيّنه الشركة مهندساً لها; |',
  '',
].join('\n');
FILES['docs/terms.md'] = FILES['old/docs/terms.md'].replace('كملحق أ للعقد', 'ك**ملحق أ** للعقد').replace('مهندساً لها', 'مهندساً للمشروع');
// التنقل بين التغييرات: قائمة متداخلة، وفقرة بين ثوابت كثيرة، وفقرة مضافة وأخرى محذوفة
const FILLER = Array.from({ length: 24 }, (_, i) => `فقرة ثابتة رقم ${i + 1} لا تتغيّر بين النسختين.`);
FILES['old/docs/nav.md'] = [
  '# تنقّل', '', 'فقرة أولى ثابتة.', '',
  '- **أولاً**', '  - بند فرعي ثابت', '  - **المقارنة جنباً إلى جنب** في الشاشة.', '- **ثانياً**', '  - شيء آخر', '',
  ...FILLER.flatMap((f) => [f, '']),
  'فقرة فيها كلمة قديمة في وسطها.', '', 'فقرة ستُحذف من الملف.', '',
].join('\n');
FILES['docs/nav.md'] = [
  '# تنقّل', '', 'فقرة أولى ثابتة.', '',
  '- **أولاً**', '  - بند فرعي ثابت', '  - **تصدير صفحة** في ملف واحد.', '  - **المقارنة جنباً إلى جنب** في الشاشة. ومن القائمة.', '- **ثانياً**', '  - شيء آخر', '',
  ...FILLER.flatMap((f) => [f, '']),
  'فقرة فيها كلمة جديدة في وسطها.', '', '> اقتباس أُضيف في آخر الملف.', '',
].join('\n');
FILES['docs/notes.md'] = [
  '# ملاحظات', '',
  'سطر جديد في الأعلى.', '',
  'فقرة ثابتة فيها كلمة مهمة وكلمة مهمة أخرى.', '',
  'فقرة تغيّرت: النص الجديد هنا، والعبارة الباقية فيها.', '',
  'فقرة أخيرة.',
].join('\n') + '\n';

/** النسخة الأولى من ملف في git، أو undefined إن لم يكن السجل كاملاً (استنساخ سطحي). */
function firstVersion(file) {
  try {
    const added = execFileSync('git', ['log', '--diff-filter=A', '--format=%H', '--', file], { cwd: root, encoding: 'utf8' }).trim().split('\n').pop();
    return added ? execFileSync('git', ['show', `${added}:${file}`], { cwd: root, encoding: 'utf8' }) : undefined;
  } catch {
    return undefined;
  }
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://x');
  const repo = /^\/repo\/r1\/([^/]+)\/(.+)$/.exec(decodeURIComponent(url.pathname));
  if (repo) {
    // ملفات العيّنات تُقرأ من المستودع نفسه، بأنواعها (الصور)
    if (repo[2].startsWith('samples/') && !repo[2].includes('..')) {
      // «old» لملف المقارنة: نسخته الأولى من git (الكوميت الذي أضافه)
      if (repo[1] === 'old') {
        const text = firstVersion(repo[2]);
        return text === undefined ? res.writeHead(404).end() : res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' }).end(text);
      }
      const file = path.join(root, repo[2]);
      if (!fs.existsSync(file) || !fs.statSync(file).isFile()) return res.writeHead(404).end();
      const mime = { '.svg': 'image/svg+xml', '.png': 'image/png' }[path.extname(file)] ?? 'text/plain; charset=utf-8';
      return res.writeHead(200, { 'Content-Type': mime }).end(fs.readFileSync(file));
    }
    const body = FILES[(repo[1] === 'old' ? 'old/' : '') + repo[2]];
    if (body === undefined) return res.writeHead(404).end();
    return res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' }).end(body);
  }
  const rel = url.pathname.slice('/assets/web/'.length);
  const file = path.join(assets, rel);
  if (!url.pathname.startsWith('/assets/web/') || rel.includes('..') || !fs.existsSync(file)) return res.writeHead(404).end();
  const type = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2' }[path.extname(file)] ?? 'application/octet-stream';
  res.writeHead(200, { 'Content-Type': `${type}; charset=utf-8` }).end(fs.readFileSync(file));
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const origin = `http://127.0.0.1:${server.address().port}`;

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 400, height: 760 }, deviceScaleFactor: 2, hasTouch: true });
const errors = [];
page.on('pageerror', (e) => errors.push(String(e)));
page.on('console', (m) => m.type() === 'error' && errors.push(m.text()));
await page.addInitScript(() => {
  window.__msgs = [];
  window.Bridge = { postMessage: (json) => window.__msgs.push(JSON.parse(json)) };
});
await page.goto(`${origin}/assets/web/viewer.html`);

let token = 0;
async function open(req) {
  token++;
  await page.evaluate((r) => { window.__msgs.length = 0; window.viewer.open(r); }, {
    token, rawBase: `${origin}/repo/r1`, repo: {}, direction: 'auto', granularity: 'word',
    style: { fontSize: 16, lineHeight: 1.7, wrap: false }, labels: {}, rev: 'new', ...req,
  });
  await page.waitForFunction((t) => window.__msgs.some((m) => (m.type === 'rendered' || m.type === 'error') && m.token === t), token);
  const err = (await msgs('error'))[0];
  assert.equal(err, undefined, `viewer error: ${err?.message}`);
}
const msgs = (type) => page.evaluate((t) => window.__msgs.filter((m) => m.type === t), type);
const last = async (type) => (await msgs(type)).pop();
const clear = () => page.evaluate(() => { window.__msgs.length = 0; });
const shot = async (name) => shots && page.screenshot({ path: path.join(shots, `${name}.png`) });
const tapText = (text) => page.getByText(text, { exact: false }).first().tap();
const selected = () => page.evaluate(() => Array.from(document.querySelectorAll('.cm-sel')).map((e) => e.tagName + ':' + e.dataset.line));
let passed = 0;
async function check(name, fn) {
  await fn();
  passed++;
  console.log(`ok - ${name}`);
}

// ───────── Markdown ─────────
await open({ kind: 'markdown', path: 'docs/guide.md' });

await check('outside comment mode a tap on text selects nothing, and a link is followed', async () => {
  await tapText('الفقرة الأولى');
  assert.equal(await last('select'), undefined);
  await page.getByText('رابط').tap();
  assert.equal((await last('link')).target.path, 'docs/other.md');
});

await check('in comment mode a tap picks the paragraph with its source lines', async () => {
  await clear();
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await tapText('الفقرة الأولى');
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7 });
  assert.deepEqual(await selected(), ['P:5']);
  await shot('1-selected-paragraph');
});

await check('a link is not followed in comment mode; its list item is picked', async () => {
  await clear();
  await page.getByText('رابط').tap();
  assert.equal(await last('link'), undefined);
  // البند الثاني يضم البند الداخلي؛ السطر الفارغ بعده لا يدخل
  assert.deepEqual(await last('select'), { type: 'select', line: 10, lineEnd: 11 });
});

await check('the inner list item is picked alone', async () => {
  await tapText('بند داخلي');
  assert.deepEqual(await last('select'), { type: 'select', line: 11, lineEnd: 11 });
});

await check('extending adds the next block, shrinking removes it', async () => {
  await tapText('الفقرة الأولى');
  await page.evaluate(() => window.viewer.extendSelection(1));
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 9 });
  await page.evaluate(() => window.viewer.extendSelection(1));
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 11 });
  assert.deepEqual(await selected(), ['P:5', 'UL:8']);
  await shot('2-extended');
  await page.evaluate(() => window.viewer.extendSelection(-1));
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 9 });
  await page.evaluate(() => { window.viewer.extendSelection(-1); window.viewer.extendSelection(-1); });
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7 });
});

await check('several elements can be picked for one comment, and one is dropped by tapping it again', async () => {
  await tapText('الفقرة الأولى');
  await page.evaluate(() => window.viewer.addSelection());
  // الأول يبقى مختاراً، وينتظر التطبيق عنصراً آخر
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7, adding: true });
  await tapText('بند أول');
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7, extras: [{ line: 9, lineEnd: 9 }] });
  assert.equal(await page.locator('.cm-sel').count() >= 2, true, 'both are painted');
  await page.evaluate(() => window.viewer.addSelection());
  await tapText('الفقرة الأولى');
  assert.deepEqual(await last('select'), { type: 'select', line: 9, lineEnd: 9, adding: true }, 'the first one was dropped');
  await page.evaluate(() => window.viewer.clearSelection());
  assert.deepEqual(await selected(), []);
});

await check('an element added for the same comment can be removed, and adding can be undone', async () => {
  const picked = async () => (await selected()).slice().sort();
  await clear();
  await page.evaluate(() => window.viewer.setCommentMode(true));
  // الفقرة ثم بند: يُزال الأخير بسطوره كما أُبلغ بها التطبيق، فيبقى الأول وحده
  await tapText('الفقرة الأولى');
  await page.evaluate(() => window.viewer.addSelection());
  await tapText('بند أول');
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7, extras: [{ line: 9, lineEnd: 9 }] });
  await page.evaluate(() => window.viewer.removeElement(9, 9));
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7 });
  assert.deepEqual(await picked(), ['P:5']);
  // «أضف عنصراً» ثم تراجع: الفقرة تعود هي المختارة الجارية، وتُوسَّع كما كانت
  await page.evaluate(() => window.viewer.addSelection());
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7, adding: true });
  await page.evaluate(() => window.viewer.undoAdd());
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7 });
  await page.evaluate(() => window.viewer.extendSelection(1));
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 9 });
  await page.evaluate(() => window.viewer.extendSelection(-1));
  // التراجع بلا إضافة منتظرة لا يفعل شيئاً
  const before = await page.evaluate(() => window.__msgs.length);
  await page.evaluate(() => window.viewer.undoAdd());
  assert.equal(await page.evaluate(() => window.__msgs.length), before);
  // الفقرة (أُضيفت) والبند الجاري: إزالة الأول بسطوره تُبقي البند وحده
  await page.evaluate(() => window.viewer.addSelection());
  await tapText('بند أول');
  await page.evaluate(() => window.viewer.removeElement(6, 7));
  assert.deepEqual(await last('select'), { type: 'select', line: 9, lineEnd: 9 });
  assert.deepEqual(await picked(), ['LI:8']);
  // إزالة الجاري وفي التعليق عنصر آخر: يعود الآخر هو الجاري، فلا ينتظر التطبيق شيئاً
  await page.evaluate(() => window.viewer.addSelection());
  await tapText('الفقرة الأولى');
  await page.evaluate(() => window.viewer.removeElement(6, 7));
  assert.deepEqual(await last('select'), { type: 'select', line: 9, lineEnd: 9 });
  // سطور لا تطابق شيئاً مختاراً لا تغيّر شيئاً
  const count = await page.evaluate(() => window.__msgs.length);
  await page.evaluate(() => window.viewer.removeElement(40, 41));
  assert.equal(await page.evaluate(() => window.__msgs.length), count);
  // العنصر الوحيد: إزالته تُفرغ الاختيار
  await page.evaluate(() => window.viewer.removeElement(9, 9));
  assert.deepEqual(await last('select'), { type: 'select', line: 0, lineEnd: 0 });
  assert.deepEqual(await selected(), []);
});

await check('the text the user selects inside a picked element is reported', async () => {
  await tapText('الفقرة الأولى');
  await page.evaluate(() => {
    const p = document.querySelector('.cm-sel');
    const r = document.createRange();
    r.selectNodeContents(p.firstChild);
    const s = window.getSelection();
    s.removeAllRanges();
    s.addRange(r);
  });
  await page.waitForFunction(() => window.__msgs.some((m) => m.type === 'text' && m.text.includes('الفقرة')));
  const text = await last('text');
  assert.match(text.text, /الفقرة الأولى/);
  await page.evaluate(() => window.getSelection().removeAllRanges());
  await page.waitForFunction(() => window.__msgs.filter((m) => m.type === 'text').pop().text === '');
});

await check('a code block and a table row are picked by their lines', async () => {
  await tapText('val x');
  assert.deepEqual(await last('select'), { type: 'select', line: 13, lineEnd: 15 });
  await page.locator('td', { hasText: 'أ' }).first().tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 19, lineEnd: 19 });
});

await check('leaving comment mode clears the selection', async () => {
  await page.evaluate(() => window.viewer.setCommentMode(false));
  assert.deepEqual(await selected(), []);
});

await check('saved comments show as badges on their blocks; a tap reports their ids', async () => {
  await page.evaluate(() => window.viewer.setComments([
    { id: 'c1', line: 6, lineEnd: 7, type: 'question' },
    { id: 'c2', line: 6, lineEnd: 7, type: 'note' },
    { id: 'c3', line: 11, lineEnd: 11, type: 'error' },
    { id: 'c4', line: 13, lineEnd: 15, type: 'suggestion' },
    { id: 'c5', line: 19, lineEnd: 19, type: 'note' },
    { id: 'c6', line: 4, lineEnd: 7, type: 'note' },
  ]));
  const badges = await page.evaluate(() => Array.from(document.querySelectorAll('.cm-badge')).map((b) => `${b.parentElement.tagName}:${b.dataset.ids}:${b.textContent}`));
  assert.deepEqual(badges, ['H1:c6:💬', 'P:c1,c2:💬 2', 'LI:c3:💬', 'DIV:c4:💬', 'TD:c5:💬']);
  await shot('3-badges');
  await clear();
  await page.locator('.cm-badge', { hasText: '2' }).tap();
  assert.deepEqual(await last('comments'), { type: 'comments', ids: ['c1', 'c2'] });
  assert.equal(await last('select'), undefined);
});

await check('setting the comments again replaces the badges', async () => {
  await page.evaluate(() => window.viewer.setComments([{ id: 'c3', line: 11, lineEnd: 11, type: 'error' }]));
  assert.equal(await page.locator('.cm-badge').count(), 1);
  assert.equal(await page.locator('.cm-has').count(), 1);
  await page.evaluate(() => window.viewer.setComments([]));
  assert.equal(await page.locator('.cm-badge, .cm-badge-row, .cm-has').count(), 0);
});

await check('a thread read from GitHub gives the badge its own colour, also next to the user\'s comments', async () => {
  await page.evaluate(() => window.viewer.setComments([
    { id: 'c1', line: 6, lineEnd: 7, type: 'question' },
    { id: 'r1001', line: 6, lineEnd: 7, type: 'remote' },
    { id: 'r1002', line: 11, lineEnd: 11, type: 'remote' },
    { id: 'c3', line: 19, lineEnd: 19, type: 'error' },
  ]));
  const badges = await page.evaluate(() => Array.from(document.querySelectorAll('.cm-badge')).map((b) => `${b.className}:${b.dataset.ids}:${b.textContent}`));
  assert.deepEqual(badges, ['cm-badge cm-remote:c1,r1001:💬 2', 'cm-badge cm-remote:r1002:💬', 'cm-badge cm-error:c3:💬']);
  await shot('3b-remote-badges');
  await clear();
  await page.locator('.cm-badge', { hasText: '2' }).tap();
  assert.deepEqual(await last('comments'), { type: 'comments', ids: ['c1', 'r1001'] });
  await page.evaluate(() => window.viewer.setComments([]));
});

// ───────── شيفرة ─────────
await open({ kind: 'code', path: 'src/App.kt' });
await check('in a code file one line is picked, and extended line by line', async () => {
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await tapText('println');
  assert.deepEqual(await last('select'), { type: 'select', line: 4, lineEnd: 4 });
  await page.evaluate(() => window.viewer.extendSelection(1));
  assert.deepEqual(await last('select'), { type: 'select', line: 4, lineEnd: 5 });
  await page.evaluate(() => window.viewer.setComments([{ id: 'k1', line: 3, lineEnd: 3, type: 'note' }]));
  assert.equal(await page.locator('tr#L3 .cm-badge').count(), 1);
  await shot('4-code');
});
await check('an empty line of a code file is not picked', async () => {
  await page.evaluate(() => window.viewer.clearSelection());
  const before = (await msgs('select')).length;
  await page.locator('tr#L2').click({ position: { x: 60, y: 4 } });
  assert.equal((await msgs('select')).length, before);
  assert.equal(await page.locator('.cm-sel').count(), 0);
});

// ───────── مقارنة Markdown ─────────
await open({ kind: 'mdDiff', path: 'docs/guide.md', baseRev: 'old', basePath: 'docs/guide.md' });
await check('in a rendered diff the lines are those of the new version; removed text cannot be picked', async () => {
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await tapText('فقرة أخيرة');
  assert.deepEqual(await last('select'), { type: 'select', line: 21, lineEnd: 21 });
  await tapText('الفقرة الأولى');
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7 });
  await shot('5-diff');
});

await check('in a table diff the removed row stays under its neighbour and cannot be picked; the others are picked on their lines', async () => {
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await clear();
  assert.equal(await page.locator('table').count(), 1, 'one table');
  assert.equal(await page.locator('tr.diff-removed').count(), 1);
  assert.equal(await page.locator('tr', { hasText: 'أ' }).count() >= 1, true);
  const order = await page.locator('table tr').allTextContents();
  assert.ok(order.findIndex((t) => t.includes('ب')) > order.findIndex((t) => t.includes('أ')), 'the removed row is under the row before it');
  await page.locator('tr.diff-removed').first().tap();
  assert.equal(await last('select'), undefined);
  await page.locator('tr', { hasText: 'أ' }).first().tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 19, lineEnd: 19 });
  await shot('5b-table-diff');
});

// ───────── مقارنة شيفرة ─────────
await open({ kind: 'codeDiff', path: 'docs/guide.md', baseRev: 'old', basePath: 'docs/guide.md' });
await check('in a code diff a deleted row cannot be picked, an added row can', async () => {
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await clear();
  await page.locator('tr', { hasText: 'ولها سطر قديم' }).first().tap();
  assert.equal(await last('select'), undefined);
  await page.locator('tr', { hasText: 'ولها سطر ثانٍ' }).first().tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 7, lineEnd: 7 });
});

await check('opening another file leaves comment mode', async () => {
  await open({ kind: 'markdown', path: 'docs/guide.md' });
  await tapText('الفقرة الأولى');
  assert.equal(await last('select'), undefined);
});

await check('the theme the app chooses is the one drawn, whatever the browser prefers', async () => {
  const bg = () => page.evaluate(() => getComputedStyle(document.body).backgroundColor);
  await open({ kind: 'markdown', path: 'docs/guide.md', style: { fontSize: 16, lineHeight: 1.7, wrap: false, theme: 'dark' } });
  assert.equal(await bg(), 'rgb(13, 17, 23)');
  await open({ kind: 'markdown', path: 'docs/guide.md', style: { fontSize: 16, lineHeight: 1.7, wrap: false, theme: 'light' } });
  assert.equal(await bg(), 'rgb(255, 255, 255)');
});

// ───────── الجداول: الملاءمة لعرض الشاشة وتغيير عرض عمود ─────────
const tableStyle = (tableFit, tableFactor = 1.5) => ({ fontSize: 16, lineHeight: 1.7, wrap: false, tableFit, tableFactor });
/** عروض أعمدة الجدول رقم i، وعرض ما يظهر منه، وعرضه كله. */
const tableBox = (i) => page.evaluate((i) => {
  const t = document.querySelectorAll('table')[i];
  const p = t.parentElement, cs = getComputedStyle(p);
  return {
    cols: Array.from(t.rows[0].cells).map((c) => c.getBoundingClientRect().width),
    client: t.clientWidth, scroll: t.scrollWidth,
    available: p.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight),
  };
}, i);
const sum = (a) => a.reduce((s, x) => s + x, 0);
const cdp = await page.context().newCDPSession(page);
async function longPress(locator) {
  const b = await locator.boundingBox();
  const at = { x: b.x + b.width / 3, y: b.y + b.height / 2 };
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [at] });
  await page.waitForTimeout(750);
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
}
const editing = () => page.evaluate(() => window.viewer._tableEditing());

await open({ kind: 'markdown', path: 'docs/wide.md', style: tableStyle('off') });
const offBox = await tableBox(0);
await check('without fitting a wide table keeps its widths and scrolls sideways, as before', async () => {
  assert.ok(offBox.scroll > offBox.client + 50, `scroll ${offBox.scroll} client ${offBox.client}`);
  await shot('6a-table-off');
});

await check('fitted to the screen, the table is as wide as the screen and the short column is not touched', async () => {
  await open({ kind: 'markdown', path: 'docs/wide.md', style: tableStyle('screen') });
  const b = await tableBox(0);
  assert.ok(b.scroll <= b.client + 1, `scroll ${b.scroll} client ${b.client}`);
  assert.ok(sum(b.cols) <= b.available && sum(b.cols) > b.available - 12, `sum ${sum(b.cols)} available ${b.available}`);
  // «ID» على عرضه الطبيعي (حشوه أقل بثمانية بكسل)، والعمودان الطويلان يتقاسمان الباقي
  assert.ok(Math.abs(b.cols[0] - (offBox.cols[0] - 8)) < 1.5, `ID ${b.cols[0]} was ${offBox.cols[0]}`);
  assert.ok(Math.abs(b.cols[1] - b.cols[2]) < 1.5, `long columns ${b.cols[1]} ${b.cols[2]}`);
  const rtl = await tableBox(1);
  assert.ok(rtl.scroll <= rtl.client + 1, 'the Arabic table fits too');
  await shot('6b-table-screen');
});

await check('fitted to one and a half screens, the table is that wide and scrolls', async () => {
  await open({ kind: 'markdown', path: 'docs/wide.md', style: tableStyle('factor', 1.5) });
  const b = await tableBox(0);
  const want = b.available * 1.5;
  assert.ok(sum(b.cols) <= want && sum(b.cols) > want - 12, `sum ${sum(b.cols)} want ${want}`);
  assert.ok(b.scroll > b.client, 'it scrolls');
});

await check('a long press on a column header opens the width tools; + widens the column, the others give way', async () => {
  await open({ kind: 'markdown', path: 'docs/wide.md', style: tableStyle('screen') });
  const before = await tableBox(0);
  await longPress(page.locator('table').first().locator('th').nth(1));
  assert.deepEqual(await editing(), { key: 'v0', col: 1 });
  assert.equal(await page.locator('.tw-bar').count(), 1);
  assert.equal(await page.locator('td.tw-col').count(), 2, 'the column is marked');
  await shot('6c-table-editing');
  await page.locator('.tw-bar button', { hasText: '+' }).tap();
  const after = await tableBox(0);
  assert.ok(after.cols[1] > before.cols[1] + 15, `${before.cols[1]} → ${after.cols[1]}`);
  assert.ok(after.scroll <= after.client + 1, 'still fits');
  assert.ok(after.cols[2] < before.cols[2], 'the other long column gave way');
  await clear();
  await page.locator('.tw-bar button', { hasText: '✓' }).tap();
  assert.equal(await editing(), null);
  assert.equal(await page.locator('.tw-bar').count(), 0);
  const m = await last('tableWidths');
  assert.equal(m.path, 'docs/wide.md');
  assert.equal(m.key, 'v0');
  assert.equal(m.widths[0], null);
  assert.ok(Math.abs(m.widths[1] * 16 - after.cols[1]) < 2, `saved ${m.widths[1]}em for ${after.cols[1]}px`);
  assert.equal(m.widths[2], null);
});

await check('a saved width comes back when the file is opened again', async () => {
  await open({ kind: 'markdown', path: 'docs/wide.md', style: tableStyle('screen'), tableWidths: { v0: [null, 12, null] } });
  const b = await tableBox(0);
  assert.ok(Math.abs(b.cols[1] - 192) < 1, `${b.cols[1]}`);
});

await check('dragging the edge of the column changes its width; in an Arabic table dragging left widens', async () => {
  await open({ kind: 'markdown', path: 'docs/wide.md', style: tableStyle('screen') });
  await page.locator('table').nth(1).locator('th').nth(1).click({ button: 'right' });
  assert.deepEqual(await editing(), { key: 'v1', col: 1 }, 'a right click opens the same tools');
  const before = (await tableBox(1)).cols[1];
  const h = await page.locator('.tw-handle').boundingBox();
  await page.mouse.move(h.x + h.width / 2, h.y + h.height / 2);
  await page.mouse.down();
  await page.mouse.move(h.x + h.width / 2 - 40, h.y + h.height / 2, { steps: 4 });
  await page.mouse.up();
  const after = (await tableBox(1)).cols[1];
  assert.ok(Math.abs(after - (before + 40)) < 2, `${before} → ${after}`);
  await page.keyboard.press('Escape');
  assert.equal(await editing(), null, 'Escape closes');
  assert.equal((await last('tableWidths')).key, 'v1');
});

await check('a tap elsewhere closes the width tools; in comment mode a long press on a header does nothing', async () => {
  await page.locator('table').first().locator('th').first().click({ button: 'right' });
  assert.notEqual(await editing(), null);
  await page.locator('td', { hasText: 'Short' }).tap();
  assert.equal(await editing(), null);
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await longPress(page.locator('table').first().locator('th').nth(1));
  assert.equal(await editing(), null);
  await page.evaluate(() => window.viewer.setCommentMode(false));
});

await check('a rendered diff fits its tables too, under their own keys', async () => {
  await open({ kind: 'mdDiff', path: 'docs/guide.md', baseRev: 'old', basePath: 'docs/guide.md', style: tableStyle('screen') });
  assert.equal(await page.evaluate(() => document.querySelector('table').dataset.tw), 'd0');
});

// ───────── المعادلات والمخططات ─────────
await check('a document without formulas or diagrams loads neither library', async () => {
  await open({ kind: 'markdown', path: 'docs/guide.md' });
  assert.equal(await page.locator('script[src="katex.min.js"], script[src="mermaid.tiny.js"], script[src="mermaid.min.js"], script[src^="plotly"]').count(), 0);
});

await check('a diagram the tiny build knows loads the tiny build only', async () => {
  await open({ kind: 'markdown', path: 'docs/flow.md' });
  await page.waitForSelector('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error', { timeout: 30000 });
  assert.equal(await page.locator('.mermaid-block .mermaid-svg svg').count(), 1);
  assert.equal(await page.locator('script[src="mermaid.tiny.js"]').count(), 1);
  assert.equal(await page.locator('script[src="mermaid.min.js"]').count(), 0, 'the full build is not loaded for it');
});

await check('a type the tiny build does not know is tried with the full build, and keeps its text if that fails too', async () => {
  await open({ kind: 'markdown', path: 'docs/zen.md' });
  await page.waitForFunction(() => document.querySelectorAll('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error').length === 2, null, { timeout: 30000 });
  const blocks = page.locator('.mermaid-block');
  assert.equal(await blocks.nth(0).locator('svg').count(), 1, 'the flowchart is drawn');
  assert.equal(await blocks.nth(1).locator('.mermaid-error').count(), 1, 'zenuml is not in Mermaid itself');
  assert.equal(await blocks.nth(1).locator('.mermaid-src').count(), 1);
  assert.equal(await page.locator('script[src="mermaid.min.js"]').count(), 1, 'the full build was tried');
  assert.equal(await page.locator('body > [id^="dmmd-"], body > svg').count(), 0);
});

await check('in the dark theme what Mermaid writes in a fixed dark ink is light: the file tree, a wardley anchor, C4 relations', async () => {
  const ink = () => page.evaluate(() => {
    const light = (c) => { const [r, g, b] = (c.match(/\d+(\.\d+)?/g) ?? []).map(Number); return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255; };
    const fill = (sel) => { const el = document.querySelector(sel); return el ? light(getComputedStyle(el).fill) : -1; };
    return {
      tree: fill('.treeView-node-label'),
      line: (() => { const el = document.querySelector('.treeView-node-line'); return el ? light(getComputedStyle(el).stroke) : -1; })(),
      anchor: fill('text.wardley-node-label[font-weight="bold"]'),
      c4: document.querySelectorAll('svg[aria-roledescription="c4"] [fill="#444444"], svg[aria-roledescription="c4"] [stroke="#444444"]').length,
      drawn: document.querySelectorAll('.mermaid-block .mermaid-svg svg').length,
    };
  });
  const drawn = () => page.waitForFunction(() => document.querySelectorAll('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error').length === 3, null, { timeout: 30000 });
  await open({ kind: 'markdown', path: 'docs/dark.md', style: { fontSize: 16, lineHeight: 1.7, wrap: false, theme: 'dark' } });
  await drawn();
  const dark = await ink();
  assert.equal(dark.drawn, 3);
  assert.ok(dark.tree > 0.6, `the tree's names are light (${dark.tree})`);
  assert.ok(dark.line > 0.4, `the tree's lines are light (${dark.line})`);
  assert.ok(dark.anchor > 0.6, `the anchor's name is light (${dark.anchor})`);
  assert.equal(dark.c4, 0, "no C4 relation left in Mermaid's fixed grey");
  await shot('8c-mermaid-dark-ink');
  // في السمة الفاتحة تبقى كما رسمها Mermaid
  await open({ kind: 'markdown', path: 'docs/dark.md' });
  await drawn();
  const light = await ink();
  assert.ok(light.tree < 0.2 && light.anchor < 0.2, 'dark on the light page');
});

await check('formulas are drawn by KaTeX with its fonts, before the app is told the page is ready', async () => {
  await open({ kind: 'markdown', path: 'docs/math.md' });
  assert.equal(await page.locator('.math-inline .katex').count(), 2, 'both inline formulas');
  assert.equal(await page.locator('.math-display .katex-display').count(), 1);
  assert.equal(await page.locator('.math-failed').count(), 0);
  assert.ok(await page.evaluate(() => document.fonts.check('16px KaTeX_Main')), 'the KaTeX font is loaded from the viewer files');
  assert.equal(await page.locator('p', { hasText: 'It costs' }).locator('.math').count(), 0, 'money is not a formula');
});

await check('a diagram is drawn by Mermaid; a broken one keeps its text with a line saying why', async () => {
  const blocks = page.locator('.mermaid-block');
  assert.equal(await blocks.nth(0).locator('svg').count(), 1);
  assert.match(await blocks.nth(0).locator('svg').textContent(), /البداية/);
  assert.equal(await blocks.nth(1).locator('svg').count(), 0);
  assert.equal(await blocks.nth(1).locator('.mermaid-src').count(), 1, 'the text stays');
  assert.equal(await blocks.nth(1).locator('.mermaid-error').count(), 1);
  // الخريطة الذهنية ليست في النسخة المصغّرة: ترسمها الكاملة (P4.30)
  assert.equal(await blocks.nth(2).locator('.mermaid-error').count(), 0, 'a mind map is drawn');
  assert.equal(await blocks.nth(2).locator('svg').count(), 1);
  assert.match(await blocks.nth(2).locator('svg').textContent(), /جذر/);
  assert.equal(await page.locator('body > [id^="dmmd-"], body > svg').count(), 0, "Mermaid's own error box is not left in the page");
  await shot('8a-math-mermaid');
});

await check('a formula and a diagram are picked for a comment on their own lines', async () => {
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await clear();
  await page.locator('.math-display').tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 5, lineEnd: 7 });
  await page.locator('.mermaid-block').first().tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 9, lineEnd: 12 });
  await page.evaluate(() => window.viewer.setCommentMode(false));
});

await check('in the dark theme the diagram is drawn dark', async () => {
  await open({ kind: 'markdown', path: 'docs/math.md', style: { fontSize: 16, lineHeight: 1.7, wrap: false, theme: 'dark' } });
  assert.equal(await page.locator('.mermaid-block').first().locator('svg').count(), 1);
  await shot('8b-math-dark');
  await open({ kind: 'markdown', path: 'docs/math.md' });
});

// الرسم البياني قبل أن يُحمَّل جزؤه الثلاثي الأبعاد لأي ملف (P4.31)
const chartsDone = () => page.waitForFunction(() => document.querySelectorAll('.chart-block').length === document.querySelectorAll('.chart-done, .chart-block .chart-error, .chart-failed').length, null, { timeout: 30000 });

await check('a chart is drawn by the flat part of the library alone, in the colours of the page, and a finger drag scrolls the page', async () => {
  await open({ kind: 'markdown', path: 'docs/plot.md' });
  await chartsDone();
  assert.equal(await page.locator('.chart-block.chart-done .chart-plot .main-svg').count() > 0, true, 'drawn');
  assert.equal(await page.locator('.chart-block .chart-src').count(), 0, 'its JSON gone once drawn');
  assert.equal(await page.locator('script[src="plotly-cartesian.min.js"]').count(), 1);
  assert.equal(await page.locator('script[src="plotly-gl3d.min.js"]').count(), 0, 'the 3D part is not loaded for it');
  const got = await page.evaluate(() => {
    const gd = document.querySelector('.chart-plot');
    return { title: gd.textContent.includes('زمن الفتح'), paper: gd._fullLayout.paper_bgcolor, font: gd._fullLayout.font.color, ink: getComputedStyle(document.getElementById('content')).color, drag: gd._fullLayout.dragmode };
  });
  assert.ok(got.title, 'the Arabic title is drawn');
  assert.equal(got.paper.replace(/\s/g, ''), 'rgba(0,0,0,0)', 'a clear background');
  assert.equal(got.font, got.ink, "the page's own text colour");
  assert.equal(got.drag, false, 'on a touch screen a drag is the page’s');
  // لا زر يرفع الرسم إلى Plotly على الشبكة؛ يبقى التكبير والتحريك والإرجاع
  const buttons = await page.evaluate(() => Array.from(document.querySelectorAll('.chart-plot .modebar-btn')).map((x) => x.getAttribute('data-title')));
  assert.deepEqual(buttons, ['Zoom', 'Pan', 'Zoom in', 'Zoom out', 'Reset axes']);
  await shot('12a-chart');
});

// ───────── المقارنة جنباً إلى جنب ─────────
const diffStyle = (diffLayout) => ({ fontSize: 16, lineHeight: 1.7, wrap: false, diffLayout });
const mdDiff = { kind: 'mdDiff', path: 'docs/guide.md', baseRev: 'old', basePath: 'docs/guide.md' };
const codeDiff = { kind: 'codeDiff', path: 'docs/guide.md', baseRev: 'old', basePath: 'docs/guide.md' };

await check('automatic layout: inline on a phone, side by side once the page is 840 px wide, and back', async () => {
  await open({ ...mdDiff, style: diffStyle('auto') });
  assert.equal(await page.locator('.sbs-row').count(), 0);
  assert.equal((await last('rendered')).layout, 'inline');
  await clear();
  await page.setViewportSize({ width: 1000, height: 760 });
  await page.waitForFunction(() => window.__msgs.some((m) => m.type === 'rendered' && m.layout === 'split'), null, { timeout: 5000 });
  assert.ok((await page.locator('.sbs-row').count()) > 3);
  assert.equal((await last('rendered')).token, token, 'reported under the same request, so the app puts the comment marks back');
  await shot('7a-md-split');
  await clear();
  await page.setViewportSize({ width: 400, height: 760 });
  await page.waitForFunction(() => window.__msgs.some((m) => m.type === 'rendered' && m.layout === 'inline'), null, { timeout: 5000 });
  assert.equal(await page.locator('.sbs-row').count(), 0);
});

await check('side by side, the old side cannot be picked for a comment and the new side is picked on its lines', async () => {
  await page.setViewportSize({ width: 1000, height: 760 });
  await open({ ...mdDiff, style: diffStyle('split') });
  const row = page.locator('.sbs-row.sbs-modified', { hasText: 'ولها سطر' });
  assert.equal(await row.locator('.sbs-old del').count(), 1, 'the removed word on the old side');
  assert.equal(await row.locator('.sbs-old ins').count(), 0);
  assert.equal(await row.locator('.sbs-new ins').count(), 1, 'the added word on the new side');
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await clear();
  await row.locator('.sbs-old p').tap();
  assert.equal(await last('select'), undefined);
  await row.locator('.sbs-new p').tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 6, lineEnd: 7 });
  await page.evaluate(() => window.viewer.setCommentMode(false));
  // كل تغيير موضع واحد: الكلمة المحذوفة يساراً والمضافة يميناً على ارتفاع واحد موضع واحد
  const nav = await page.evaluate(() => window.viewer.gotoChange(1));
  assert.equal(nav.total, await page.locator('.sbs-chg').count(), 'one stop in each changed row here');
});

await check('a code diff side by side: the changed line and its new form in one row', async () => {
  await open({ ...codeDiff, style: diffStyle('split') });
  assert.equal(await page.locator('table.code-split').count(), 1);
  const row = page.locator('table.code-split tr', { hasText: 'ولها سطر ثانٍ' });
  assert.equal(await row.locator('td.src.del').count(), 1);
  assert.equal(await row.locator('td.src.add').count(), 1);
  assert.match(await row.locator('td.src.del').innerText(), /قديم/);
  await shot('7b-code-split');
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await clear();
  await page.locator('table.code-split tr', { hasText: 'فقرة أخيرة' }).locator('td.src.void').tap();
  // السطر المضاف يُلتقط من جهته الجديدة، والخلية الفارغة في الجهة القديمة لا تلتقط شيئاً
  assert.equal(await last('select'), undefined);
  await page.locator('table.code-split tr', { hasText: 'فقرة أخيرة' }).locator('td.src.add').tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 21, lineEnd: 21 });
  await page.evaluate(() => window.viewer.setCommentMode(false));
});

await check('side by side, a file wrapped in an unclosed <div dir="rtl"> still fills both columns, row after row', async () => {
  await open({ kind: 'mdDiff', path: 'docs/wrapped.md', baseRev: 'old', basePath: 'docs/wrapped.md', style: diffStyle('split') });
  const rows = await page.evaluate(() => Array.from(document.querySelectorAll('.sbs-row')).map((r) => {
    const box = (sel) => r.querySelector(`:scope > ${sel}`)?.getBoundingClientRect();
    const o = box('.sbs-old');
    const n = box('.sbs-new');
    return { inGrid: r.parentElement.classList.contains('sbs'), oldW: Math.round(o.width), newW: Math.round(n.width), apart: Math.round(Math.abs(o.left - n.left)) };
  }));
  assert.equal(rows.length, 6);
  // قبل الإصلاح: تتداخل الصفوف في خلية الصف الأول فتنضغط في نصف الصفحة ويبقى النصف الآخر فارغاً
  for (const r of rows) {
    assert.ok(r.inGrid, 'each row directly in the grid');
    assert.ok(r.oldW > 400 && r.newW > 400 && Math.abs(r.oldW - r.newW) <= 2, `two equal columns: ${JSON.stringify(r)}`);
    assert.ok(r.apart > 400, 'side by side, not one inside the other');
  }
  const dir = await page.locator('.sbs-row.sbs-modified .sbs-new p').evaluate((p) => getComputedStyle(p).direction);
  assert.equal(dir, 'rtl', 'what follows the wrapper keeps its direction');
  await shot('7c-wrapped-split');
});

await check('inline chosen in the settings stays inline on a wide page', async () => {
  await open({ ...mdDiff, style: diffStyle('inline') });
  assert.equal(await page.locator('.sbs-row').count(), 0);
  assert.ok((await page.locator('.diff-block').count()) > 0);
  await page.setViewportSize({ width: 400, height: 760 });
});

// ───────── البحث داخل الملف ─────────
const found = () => last('found');
const hitTexts = () => page.evaluate(() => {
  const by = new Map();
  document.querySelectorAll('mark.find-hit').forEach((m) => by.set(m.dataset.hit, (by.get(m.dataset.hit) ?? '') + m.textContent));
  return Array.from(by.values());
});
const find = (q, near) => page.evaluate(([q, near]) => window.viewer.find(q, near), [q, near]);

await check('find in the file marks every match, across bold text and Arabic diacritics', async () => {
  await open({ kind: 'markdown', path: 'docs/find.md' });
  const before = await page.locator('#content').innerText();
  await find({ query: 'الكتاب الأول' });
  assert.deepEqual(await hitTexts(), ['الكتاب الأول'], 'one match made of two marks, inside and outside the bold');
  assert.equal(await page.locator('mark.find-hit').count(), 2);
  await find({ query: 'الكتاب' });
  assert.deepEqual(await hitTexts(), ['الكتاب', 'الْكِتَابُ', 'الكتاب']);
  assert.deepEqual(await found(), { type: 'found', query: 'الكتاب', count: 3, index: 0 });
  assert.equal(await page.locator('mark.find-current').textContent(), 'الكتاب');
  await shot('9a-find');
  // التالي، ثم السابق مرتين بالالتفاف إلى الأخير
  await page.evaluate(() => window.viewer.findStep(1));
  assert.equal((await found()).index, 1);
  await page.evaluate(() => { window.viewer.findStep(-1); window.viewer.findStep(-1); });
  assert.equal((await found()).index, 2);
  assert.equal(await page.locator('mark.find-current').textContent(), 'الكتاب');
  await page.evaluate(() => window.viewer.findClear());
  assert.equal(await page.locator('mark.find-hit').count(), 0);
  assert.equal(await page.locator('#content').innerText(), before, 'the text is as it was');
});

await check('the options: whole word, match case, a regular expression; formulas are not searched', async () => {
  await find({ query: 'cat', wholeWord: true });
  assert.deepEqual(await hitTexts(), ['Cat', 'cat']);
  await find({ query: 'Cat', matchCase: true });
  assert.deepEqual(await hitTexts(), ['Cat']);
  await find({ query: '\\d+ ms', regex: true });
  assert.deepEqual(await hitTexts(), ['120 ms'], 'inside a code block');
  await find({ query: 'a(b', regex: true });
  const bad = await found();
  assert.equal(bad.count, 0);
  assert.ok(bad.error, 'the reason is reported');
  await find({ query: 'mc' });
  assert.equal((await found()).count, 0, 'the drawn formula is not searched');
  await page.evaluate(() => window.viewer.findClear());
});

await check('a file opened from a search result has the search done, at the match on its line', async () => {
  await open({ kind: 'markdown', path: 'docs/find.md', line: 13, lineEnd: 13, find: { query: 'الكتاب' } });
  assert.deepEqual(await found(), { type: 'found', query: 'الكتاب', count: 3, index: 2 });
  assert.equal(await page.locator('mark.find-current').evaluate((m) => m.closest('p').textContent), 'فقرة أخيرة فيها الكتاب.');
  // عرض المستند نفسه من جديد (إعداد تغيّر) يُبقي البحث؛ فتح مستند آخر يمحوه
  await open({ kind: 'markdown', path: 'docs/find.md' });
  assert.equal(await page.locator('mark.find-hit').count(), 3);
  await open({ kind: 'markdown', path: 'docs/guide.md' });
  assert.equal(await page.locator('mark.find-hit').count(), 0);
  await open({ kind: 'code', path: 'docs/find.md', line: 10, find: { query: 'took' } });
  assert.equal(await page.locator('tr#L10 mark.find-current').count(), 1, 'in the code view too, on its row');
});

await check('Ctrl+F asks the app for the find bar; F3 goes to the next match, Escape asks to close', async () => {
  await open({ kind: 'markdown', path: 'docs/find.md' });
  await find({ query: 'الكتاب' });
  await clear();
  await page.keyboard.press('Control+f');
  assert.ok(await last('findOpen'));
  await page.keyboard.press('F3');
  assert.equal((await found()).index, 1);
  await page.keyboard.press('Shift+F3');
  assert.equal((await found()).index, 0);
  await page.keyboard.press('Escape');
  assert.ok(await last('findClose'));
  await page.evaluate(() => window.viewer.findClear());
});

// ───────── ملفات العيّنات: كلها تُعرض بلا خطأ غير مقصود ─────────
await check('every sample file is drawn with only the errors it says it has on purpose', async () => {
  const dir = path.join(root, 'samples');
  const mds = fs.readdirSync(dir).filter((f) => f.endsWith('.md')).sort();
  assert.ok(mds.length >= 14, 'the samples are there');
  for (const f of mds) {
    const src = fs.readFileSync(path.join(dir, f), 'utf8');
    const want = /viewer-check: katex-errors=(\d+) mermaid-errors=(\d+)(?: chart-errors=(\d+))?/.exec(src);
    assert.ok(want, `${f} says what errors it expects`);
    await open({ kind: 'markdown', path: `samples/${f}` });
    // المخططات الكثيرة قد يتجاوز رسمها مهلة الأربع ثوانٍ قبل «rendered»: يُنتظر انتهاؤها
    await page.waitForFunction(() => {
      const all = document.querySelectorAll('.mermaid-block').length;
      const plots = document.querySelectorAll('.chart-block').length;
      return (
        all === document.querySelectorAll('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error, .mermaid-failed').length &&
        plots === document.querySelectorAll('.chart-done, .chart-block .chart-error, .chart-failed').length
      );
    }, null, { timeout: 30000 });
    const got = await page.evaluate(() => ({
      katex: document.querySelectorAll('.katex-error').length,
      mermaid: document.querySelectorAll('.mermaid-error').length,
      chart: document.querySelectorAll('.chart-error').length,
      failed: document.querySelectorAll('.math-failed, .mermaid-failed, .chart-failed').length,
      math: document.querySelectorAll('.math').length,
      drawn: document.querySelectorAll('.math-done').length,
      images: Array.from(document.images).map((i) => i.complete && i.naturalWidth > 0),
    }));
    assert.equal(got.katex, Number(want[1]), `${f}: KaTeX errors`);
    assert.equal(got.mermaid, Number(want[2]), `${f}: Mermaid errors`);
    assert.equal(got.chart, Number(want[3] ?? 0), `${f}: chart errors`);
    assert.equal(got.failed, 0, `${f}: a library failed to load`);
    assert.equal(got.drawn, got.math, `${f}: every formula drawn`);
    assert.ok(got.images.every(Boolean), `${f}: every image loaded`);
    if (['02-math.md', '03-diagrams.md', '04-tables.md', '01-text.md', '12-mermaid.md', '13-charts.md'].includes(f) && shots) {
      await page.screenshot({ path: path.join(shots, `s-${f.replace('.md', '')}.png`), fullPage: true });
    }
  }
  for (const f of fs.readdirSync(path.join(dir, 'code')).sort()) {
    await open({ kind: 'code', path: `samples/code/${f}` });
    assert.ok((await page.locator('table.code tr').count()) > 5, `${f} is shown as code`);
  }
});

await check('a wide diagram scrolls rather than shrinking past half, a broken one says where, a list item against its list keeps its marker, front matter sets the direction', async () => {
  await open({ kind: 'markdown', path: 'samples/03-diagrams.md' });
  await page.waitForFunction(() => {
    const all = document.querySelectorAll('.mermaid-block').length;
    return all === document.querySelectorAll('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error').length;
  }, null, { timeout: 30000 });
  const d = await page.evaluate(() => {
    const svgs = Array.from(document.querySelectorAll('.mermaid-svg svg'));
    const scales = svgs.map((s) => s.getBoundingClientRect().width / s.viewBox.baseVal.width);
    const chain = svgs.find((s) => s.getAttribute('aria-roledescription') === 'flowchart-v2' && s.viewBox.baseVal.width > 1000);
    const block = chain?.closest('.mermaid-block');
    const detail = Array.from(document.querySelectorAll('.mermaid-error-detail')).map((p) => p.textContent);
    return { min: Math.min(...scales), scrolls: !!block && block.scrollWidth > block.clientWidth + 50, detail };
  });
  assert.ok(d.min >= 0.49, `no diagram is drawn below half its size (${d.min.toFixed(2)})`);
  assert.ok(d.scrolls, 'the long chain scrolls sideways');
  assert.ok(d.detail.some((t) => t.includes('^') && t.includes('-->')), 'the broken diagram shows the line and where it broke');
  if (shots) {
    // لقطة الصفحة الكاملة لا تتجاوز 16384 نقطة في Chromium: يُصوَّر آخر مخطط مكسور وحده
    const broken = page.locator('.mermaid-block').filter({ has: page.locator('.mermaid-error-detail') }).last();
    await broken.scrollIntoViewIfNeeded();
    await broken.screenshot({ path: path.join(shots, 's-03-broken.png') });
  }

  await open({ kind: 'markdown', path: 'samples/01-text.md' });
  const gap = await page.evaluate(() => {
    const li = Array.from(document.querySelectorAll('li[dir="ltr"]')).find((l) => l.parentElement?.getAttribute('dir') === 'rtl');
    return li ? li.getBoundingClientRect().left - document.getElementById('content').getBoundingClientRect().left : -1;
  });
  assert.ok(gap >= 20, `an English item in an Arabic list leaves room for its bullet (${gap})`);

  await open({ kind: 'markdown', path: 'samples/09-forced-ltr.md' });
  assert.equal(await page.locator('#content').getAttribute('dir'), 'ltr', 'dir: ltr in the front matter wins over Arabic text');
  assert.equal(await page.locator('details.front-matter').count(), 1, 'the front matter is shown folded at the top');
});

await check('the two versions of the sample to compare: every kind of change shown, formulas and diagrams drawn on both sides', async () => {
  const before = firstVersion('samples/10-compare.md');
  const now = fs.readFileSync(path.join(root, 'samples/10-compare.md'), 'utf8');
  if (before === undefined || before === now) {
    console.log('# skipped: samples/10-compare.md has one version here');
    return;
  }
  for (const layout of ['inline', 'split']) {
    await open({ kind: 'mdDiff', path: 'samples/10-compare.md', baseRev: 'old', basePath: 'samples/10-compare.md', style: diffStyle(layout) });
    await page.waitForFunction(() => {
      const all = document.querySelectorAll('.mermaid-block').length;
      return all > 0 && all === document.querySelectorAll('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error').length;
    }, null, { timeout: 30000 });
    const d = await page.evaluate(() => ({
      errors: document.querySelectorAll('.katex-error, .mermaid-error, .math-failed, .mermaid-failed').length,
      ins: Array.from(document.querySelectorAll('ins.diff-ins')).map((e) => e.textContent),
      del: Array.from(document.querySelectorAll('del.diff-del')).map((e) => e.textContent),
      added: Array.from(document.querySelectorAll('.diff-added, .sbs-add')).map((e) => e.textContent),
      removed: Array.from(document.querySelectorAll('.diff-removed, .sbs-del')).map((e) => e.textContent),
      rows: document.querySelectorAll('tr.diff-removed, tr.diff-added, tr.diff-mod').length,
      itemsGone: Array.from(document.querySelectorAll('li.diff-removed')).map((e) => e.textContent.trim()),
      itemsCame: Array.from(document.querySelectorAll('li.diff-added')).map((e) => e.textContent.trim()),
      itemsChanged: document.querySelectorAll('li.diff-mod').length,
      headingsGone: Array.from(document.querySelectorAll('.diff-removed h2, .sbs-removed .sbs-old h2')).map((e) => e.textContent.trim()),
      headingsChanged: Array.from(document.querySelectorAll('h2 del.diff-del')).map((e) => e.textContent),
      diagrams: document.querySelectorAll('.mermaid-svg').length,
      formulas: document.querySelectorAll('.math-display.math-done').length,
    }));
    assert.equal(d.errors, 0, `${layout}: no error`);
    assert.ok(d.ins.some((t) => t.includes('المستندات')) && d.del.some((t) => t.includes('الملفات')), `${layout}: a changed word marked in its line`);
    const gone = [...d.del, ...d.removed].join('\n');
    const came = [...d.ins, ...d.added].join('\n');
    // القائمة بنداً ببند (P4.13): البند المحذوف محذوف كله في مكانه، والمضاف مضاف كله، لا كلمات تغيّرت عبر البنود
    assert.deepEqual(d.itemsGone, ['بند سيُحذف في النسخة التالية'], `${layout}: the removed item read as removed`);
    assert.deepEqual(d.itemsCame, ['بند أُضيف في النسخة الثانية'], `${layout}: the added item read as added`);
    assert.equal(d.itemsChanged, 0, `${layout}: no item read as changed`);
    // الكتلة المعدَّلة مع أشبه كتلة (P4.13): العنوان تغيّر اسمه، والقسم المحذوف قبله محذوف
    assert.deepEqual(d.headingsChanged, ['سيتغيّر'], `${layout}: the renamed heading read as renamed`);
    assert.ok(d.headingsGone.includes('فقرة ستُحذف'), `${layout}: the heading of the removed section read as removed`);
    assert.ok(d.rows >= 2, `${layout}: the table changed row by row`);
    assert.ok(gone.includes('هذه الفقرة كلها') && came.includes('هذه الفقرة لم تكن'), `${layout}: a paragraph removed and one added`);
    assert.ok(d.diagrams >= 2, `${layout}: the old and the new diagram drawn`);
    assert.ok(d.formulas >= 2, `${layout}: the old and the new formula drawn`);
    if (shots) await page.screenshot({ path: path.join(shots, `s-10-compare-${layout}.png`), fullPage: true });
  }
});

// ───────── التصدير صفحةً (P4.19) ─────────
let exportId = 0;
/** يصدّر المعروض كما يفعل التطبيق، ويجمع أجزاء الصفحة. */
async function exported(options = {}) {
  const id = ++exportId;
  await page.evaluate(([id, options]) => window.viewer.exportPage(id, {
    head: { title: 'عنوان', lines: ['github.com/o/r', 'الأصل: old'], footer: 'صُدّرت للفحص', lang: 'ar', dir: 'rtl' },
    statLabels: { added: 'أضيف', removed: 'حُذف', modified: 'عُدّل' },
    ...options,
  }), [id, options]);
  await page.waitForFunction((id) => {
    const p = window.__msgs.filter((m) => m.id === id);
    return p.some((m) => m.type === 'exportError') || (p.length > 0 && p.length === p[0].count);
  }, id, { timeout: 30000 });
  const parts = await page.evaluate((id) => window.__msgs.filter((m) => m.id === id), id);
  const err = parts.find((m) => m.type === 'exportError');
  assert.equal(err, undefined, `export error: ${err?.message}`);
  return parts.sort((a, b) => a.index - b.index).map((m) => m.data).join('');
}
/** يفتح الصفحة المصدَّرة وحدها، بلا الخادم، ويسجّل كل ما تطلبه من خارجها. */
async function openedAlone(html, width) {
  const ctx = await browser.newContext({ viewport: { width, height: 900 } });
  const p = await ctx.newPage();
  const outside = [];
  p.on('request', (r) => { if (!/^(data|about):/.test(r.url())) outside.push(r.url()); });
  await p.setContent(html, { waitUntil: 'load' });
  await p.evaluate(() => document.fonts.ready);
  return { p, ctx, outside };
}
const viewerCounts = (p) => p.evaluate(() => ({
  ins: document.querySelectorAll('#content ins.diff-ins, #content .x-ins').length,
  del: document.querySelectorAll('#content del.diff-del, #content .x-del').length,
  rows: document.querySelectorAll('#content .diff-block, #content .sbs-row, #content tr.ln-add, #content tr.ln-del').length,
  katex: document.querySelectorAll('#content .katex').length,
  svg: document.querySelectorAll('#content .mermaid-svg svg').length,
  hits: document.querySelectorAll('mark.find-hit').length,
  badges: document.querySelectorAll('.cm-badge, .cm-has, .cm-sel').length,
}));

await check('a comparison exported as a page: alone it asks for nothing outside it, keeps every mark, formula and diagram, and drops the marks of the app', async () => {
  const twoVersions = firstVersion('samples/10-compare.md') !== fs.readFileSync(path.join(root, 'samples/10-compare.md'), 'utf8');
  const req = twoVersions
    ? { kind: 'mdDiff', path: 'samples/10-compare.md', baseRev: 'old', basePath: 'samples/10-compare.md', style: diffStyle('split') }
    : { ...mdDiff, style: diffStyle('split') };
  await open(req);
  await page.waitForFunction(() => document.querySelectorAll('.mermaid-block').length === document.querySelectorAll('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error').length, null, { timeout: 30000 });
  // ما يخص التطبيق: تطابقات بحث وعلامة تعليق، لا تُصدَّر
  await find({ query: 'ال', regex: false, wholeWord: false, matchCase: false });
  await page.evaluate(() => window.viewer.setComments([{ id: 'c1', line: Number(document.querySelector('[data-sbs-line]')?.dataset.sbsLine ?? 1), lineEnd: Number(document.querySelector('[data-sbs-line]')?.dataset.sbsLine ?? 1), type: 'note' }]));
  const before = await viewerCounts(page);
  assert.ok(before.hits > 0 && before.badges > 0, 'the viewer shows find marks and a comment mark before the export');
  const html = await exported();
  const { p, ctx, outside } = await openedAlone(html, 390);
  try {
    assert.deepEqual(outside, [], 'nothing asked from outside the page');
    const after = await viewerCounts(p);
    assert.deepEqual({ ...after, hits: 0, badges: 0 }, { ...before, hits: 0, badges: 0 }, 'the same marks of the comparison');
    assert.equal(after.hits + after.badges, 0, 'no find mark and no comment mark');
    if (after.katex) {
      const fonts = await p.evaluate(() => Array.from(document.fonts).filter((f) => f.family.includes('KaTeX')).map((f) => f.status));
      assert.ok(fonts.length > 0 && fonts.includes('loaded'), `the formula fonts come from inside the page (${fonts})`);
    }
    const head = await p.evaluate(() => ({ dir: document.querySelector('.export-head').getAttribute('dir'), stats: document.querySelector('.export-stats')?.textContent }));
    assert.equal(head.dir, 'rtl');
    assert.match(head.stats, /^\+\d+ أضيف · ~\d+ عُدّل · −\d+ حُذف$/);
    // على هاتف: جهة تحت جهة، وما لم يتغيّر مرة واحدة
    const narrow = await p.evaluate(() => ({
      cols: getComputedStyle(document.querySelector('.sbs-row')).gridTemplateColumns.split(' ').length,
      sameShownTwice: Array.from(document.querySelectorAll('.sbs-row[data-diff="eq"] > .sbs-old')).some((e) => getComputedStyle(e).display !== 'none'),
    }));
    assert.deepEqual(narrow, { cols: 1, sameShownTwice: false }, 'side by side stacks on a phone');
    if (shots) await p.screenshot({ path: path.join(shots, 'export-compare-phone.png'), fullPage: true });
  } finally {
    await ctx.close();
  }
});

await check('an exported page carries its images inside it, and links to files of the repository go to the platform', async () => {
  await open({ kind: 'markdown', path: 'samples/06-links-images.md', repo: { host: 'github.com', owner: 'o', name: 'r' } });
  const html = await exported();
  const { p, ctx, outside } = await openedAlone(html, 900);
  try {
    assert.deepEqual(outside, [], 'nothing asked from outside the page');
    const d = await p.evaluate(() => ({
      imgs: document.querySelectorAll('#content img').length,
      loaded: Array.from(document.querySelectorAll('#content img')).filter((i) => i.complete && i.naturalWidth > 0).length,
      hrefs: Array.from(document.querySelectorAll('#content a[href]')).map((a) => a.getAttribute('href')),
    }));
    assert.ok(d.imgs > 0 && d.loaded === d.imgs, `every image loaded (${d.loaded}/${d.imgs})`);
    const repoLinks = d.hrefs.filter((h) => !h.startsWith('#') && !/^https?:\/\/(?!github\.com\/o\/r\/)/.test(h));
    assert.ok(repoLinks.length > 0 && repoLinks.every((h) => h.startsWith('https://github.com/o/r/blob/new/')), `repository links on the platform: ${repoLinks.slice(0, 3)}`);
  } finally {
    await ctx.close();
  }
});

await check('an exported code comparison keeps its folded lines, and a tap opens them', async () => {
  await open({ kind: 'codeDiff', path: 'src/long.kt', baseRev: 'old', basePath: 'src/long.kt', style: diffStyle('inline') });
  const html = await exported();
  const { p, ctx, outside } = await openedAlone(html, 900);
  try {
    assert.deepEqual(outside, [], 'nothing asked from outside the page');
    const folds = () => p.evaluate(() => ({ folds: document.querySelectorAll('tr.fold').length, folded: document.querySelectorAll('tr.folded').length }));
    const a = await folds();
    assert.ok(a.folds >= 1 && a.folded > 0, `folded lines kept (${JSON.stringify(a)})`);
    await p.click('tr.fold');
    const b = await folds();
    assert.ok(b.folds === a.folds - 1 && b.folded < a.folded, `a tap opens them (${JSON.stringify(b)})`);
  } finally {
    await ctx.close();
  }
});

await check('a comparison is exported in the layout chosen, inline or side by side, and the page shown stays as it was', async () => {
  const twoVersions = firstVersion('samples/10-compare.md') !== fs.readFileSync(path.join(root, 'samples/10-compare.md'), 'utf8');
  const base = twoVersions
    ? { kind: 'mdDiff', path: 'samples/10-compare.md', baseRev: 'old', basePath: 'samples/10-compare.md' }
    : { ...mdDiff };
  const shownRows = () => page.evaluate(() => ({ sbs: document.querySelectorAll('#content .sbs-row').length, blocks: document.querySelectorAll('#content .diff-block').length }));
  for (const [shown, wanted] of [['inline', 'split'], ['split', 'inline']]) {
    await open({ ...base, style: diffStyle(shown) });
    await page.waitForFunction(() => document.querySelectorAll('.mermaid-block').length === document.querySelectorAll('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error').length, null, { timeout: 30000 });
    const before = await shownRows();
    const html = await exported({ layout: wanted });
    assert.deepEqual(await shownRows(), before, `the page shown ${shown} did not change`);
    assert.equal(await page.evaluate(() => document.querySelectorAll('body > div[aria-hidden]:not(#change-strip)').length), 0, 'the hidden copy is gone');
    const { p, ctx, outside } = await openedAlone(html, 1000);
    try {
      assert.deepEqual(outside, [], 'nothing asked from outside the page');
      const d = await p.evaluate(() => ({
        sbs: document.querySelectorAll('#content .sbs-row').length,
        cls: document.querySelector('#content').className,
        katex: document.querySelectorAll('#content .katex').length,
        svg: document.querySelectorAll('#content .mermaid-svg svg').length,
        stats: document.querySelector('.export-stats')?.textContent ?? '',
      }));
      if (wanted === 'split') assert.ok(d.sbs > 0 && /sbs-mode/.test(d.cls), `side by side in the page (${JSON.stringify(d)})`);
      else assert.ok(d.sbs === 0 && !/sbs-mode/.test(d.cls), `inline in the page (${JSON.stringify(d)})`);
      if (twoVersions) assert.ok(d.katex > 0 && d.svg > 0, `formulas and diagrams drawn in the other layout (${d.katex}, ${d.svg})`);
      assert.match(d.stats, /^\+\d+ أضيف · ~\d+ عُدّل · −\d+ حُذف$/);
    } finally {
      await ctx.close();
    }
  }
});

await check('without the repository\'s details, links to its files keep their text and nothing else', async () => {
  await open({ kind: 'markdown', path: 'samples/06-links-images.md', repo: { host: 'github.com', owner: 'o', name: 'r' } });
  // التطبيق لا يكتب سطور المستودع في الرأس حينها
  const html = await exported({ details: false, head: { title: 'عنوان', footer: 'صُدّرت للفحص', lang: 'ar', dir: 'rtl' } });
  assert.doesNotMatch(html, /github\.com\/o\/r/, 'no address of the repository in the page');
  const { p, ctx } = await openedAlone(html, 900);
  try {
    const d = await p.evaluate(() => ({
      hrefs: Array.from(document.querySelectorAll('#content a[href]')).map((a) => a.getAttribute('href')),
      titled: document.querySelectorAll('#content a[title]').length,
      bare: document.querySelectorAll('#content a:not([href])').length,
      loaded: Array.from(document.querySelectorAll('#content img')).every((i) => i.complete && i.naturalWidth > 0),
    }));
    assert.ok(d.bare > 0, 'links to files of the repository lose their address');
    assert.equal(d.titled, 0, 'and their path');
    assert.ok(d.hrefs.every((h) => h.startsWith('#') || /^https?:\/\//.test(h)), `only anchors and other sites keep theirs: ${d.hrefs}`);
    assert.ok(d.loaded, 'the images are still inside the page');
  } finally {
    await ctx.close();
  }
});

await check('raw HTML that tries to run a script runs neither in the viewer nor in the exported page', async () => {
  const n = errors.length;
  await open({ kind: 'markdown', path: 'docs/unsafe.md' });
  const html = await exported();
  const refused = errors.splice(n);
  assert.ok(refused.every((e) => /Content Security Policy|Refused to/.test(e)), `only refusals of the viewer's policy: ${refused}`);
  assert.equal(await page.evaluate(() => window.__ran), undefined, 'nothing ran in the viewer');
  const { p, ctx, outside } = await openedAlone(html, 900);
  try {
    assert.deepEqual(outside, [], 'nothing asked from outside the page');
    const d = await p.evaluate(() => ({
      ran: window.__ran,
      scripts: document.querySelectorAll('script').length,
      handlers: Array.from(document.querySelectorAll('*')).filter((e) => Array.from(e.attributes).some((a) => a.name.startsWith('on'))).length,
      js: document.querySelectorAll('[href^="javascript"]').length,
      framesAndForms: document.querySelectorAll('iframe, form').length,
      text: document.querySelector('#content').textContent.includes('فقرة عادية.'),
      csp: document.querySelector('meta[http-equiv="Content-Security-Policy"]')?.content ?? '',
    }));
    assert.deepEqual({ ...d, csp: '' }, { ran: undefined, scripts: 0, handlers: 0, js: 0, framesAndForms: 0, text: true, csp: '' });
    assert.match(d.csp, /^default-src 'none'; script-src 'none';/);
    await p.getByText('رابط مريب').click();
    // ولو بقي معالج في الصفحة، فسياستها تمنعه
    const late = await p.evaluate(() => new Promise((r) => {
      const i = document.createElement('img');
      i.setAttribute('onerror', 'window.__ran=9');
      i.src = 'data:,x';
      document.body.append(i);
      setTimeout(() => r(window.__ran), 300);
    }));
    assert.equal(late, undefined, "the page's own policy blocks a handler");
  } finally {
    await ctx.close();
  }
});

// ───────── الرسوم البيانية (P4.31) ─────────

await check('in the dark theme the chart takes the dark page’s colours', async () => {
  await open({ kind: 'markdown', path: 'docs/plot.md', style: { fontSize: 16, lineHeight: 1.7, wrap: false, theme: 'dark' } });
  await chartsDone();
  const got = await page.evaluate(() => {
    const gd = document.querySelector('.chart-plot');
    return { font: gd._fullLayout.font.color, ink: getComputedStyle(document.getElementById('content')).color, grid: gd._fullLayout.yaxis.gridcolor };
  });
  assert.equal(got.font, got.ink);
  assert.match(got.grid, /255, ?255, ?255/, 'light grid lines');
  await shot('12b-chart-dark');
  await open({ kind: 'markdown', path: 'docs/plot.md' });
  await chartsDone();
});

await check('a chart is picked for a comment on its own lines', async () => {
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await clear();
  await page.locator('.chart-block').first().tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 3, lineEnd: 5 });
  await page.evaluate(() => window.viewer.setCommentMode(false));
});

await check('an exported page has the chart as an image, and asks for nothing outside it', async () => {
  const html = await exported();
  assert.match(html, /<img class="chart-img" alt="" src="data:image\/svg\+xml/);
  assert.doesNotMatch(html, /class="chart-plot|plotly-cartesian\.min\.js/, 'no live chart, no library');
  const { ctx, outside } = await openedAlone(html, 400);
  assert.deepEqual(outside, []);
  await ctx.close();
});

await check('a 3D chart loads the 3D part; on a touch screen a cover leaves the drag to the page until it is tapped, and comes back when the chart leaves the screen', async () => {
  // صورة الصفحة كاملةً (فحص العيّنات) تُسقط محاكاة اللمس في Chromium: تُعاد، فالغطاء لشاشة اللمس وحدها
  const cdp = await page.context().newCDPSession(page);
  await cdp.send('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 });
  assert.ok(await page.evaluate(() => matchMedia('(pointer: coarse)').matches), 'a touch screen');
  await open({ kind: 'markdown', path: 'docs/plot3d.md' });
  await chartsDone();
  assert.equal(await page.locator('script[src="plotly-gl3d.min.js"]').count(), 1);
  assert.equal(await page.locator('.chart-plot canvas').count() > 0, true, 'drawn with WebGL');
  await page.waitForSelector('.chart-shield', { timeout: 5000 });
  const shieldEl = page.locator('.chart-shield');
  assert.equal(await shieldEl.isVisible(), true, 'covered');
  await shot('12c-chart-3d');
  await shieldEl.tap();
  assert.equal(await page.locator('.chart-block.chart-live').count(), 1);
  assert.equal(await shieldEl.isVisible(), false, 'tapped: the chart takes the drag');
  await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight));
  await page.waitForFunction(() => !document.querySelector('.chart-block.chart-live'), null, { timeout: 5000 });
  await page.evaluate(() => window.scrollTo(0, 0));
  assert.equal(await shieldEl.isVisible(), true, 'covered again');
  const html = await exported();
  assert.match(html, /<img class="chart-img" alt="" src="data:image\/png;base64,/);
  assert.doesNotMatch(html, /class="chart-shield/);
});

// ───────── الملاحظات السريعة (P4.21) ─────────
const FIXED = 'فقرة ثابتة فيها كلمة مهمة وكلمة مهمة أخرى.';
const WAS = 'فقرة ستتغيّر: النص القديم هنا، والعبارة الباقية فيها.';
const DELETED = 'فقرة ستُحذف كلها مع عبارتها الخاصة.';
// كما يرسلها التطبيق لملاحظات كُتبت على النسخة القديمة، بمواضع NotePlacement في النسخة الجديدة
const NOTES = [
  { id: 'n1', line: 5, lineEnd: 5, phrase: 'كلمة مهمة', occurrence: 1, context: FIXED },
  { id: 'n2', from: 6, to: 7, phrase: 'والعبارة الباقية فيها', occurrence: 0, context: WAS },
  { id: 'n3', from: 6, to: 7, phrase: 'عبارتها الخاصة', occurrence: 0, context: DELETED },
  { id: 'n4', from: 6, to: 7, phrase: 'النص القديم', occurrence: 0, context: WAS },
  { id: 'n5', line: 9, lineEnd: 9, phrase: 'فقرة أخيرة', occurrence: 0, context: 'فقرة أخيرة.' },
  // نسختها غير موجودة: تُطلب في المستند كله
  { id: 'n6', phrase: 'سطر جديد في الأعلى', occurrence: 0, context: 'سطر جديد في الأعلى.' },
  { id: 'n7', phrase: 'عبارة لم تكن هنا أبداً', occurrence: 0, context: 'عبارة لم تكن هنا أبداً.' },
];
/** يحدّد نصاً كما يفعل المستخدم بإصبعه: الظهور [nth] (من 0) لـ [text] في الصفحة. */
async function selectText(text, nth = 0) {
  await page.evaluate(([text, nth]) => {
    const walker = document.createTreeWalker(document.getElementById('content'), NodeFilter.SHOW_TEXT);
    let seen = 0;
    for (let n = walker.nextNode(); n; n = walker.nextNode()) {
      for (let i = n.nodeValue.indexOf(text); i >= 0; i = n.nodeValue.indexOf(text, i + 1)) {
        if (seen++ < nth) continue;
        const r = document.createRange();
        r.setStart(n, i);
        r.setEnd(n, i + text.length);
        const s = window.getSelection();
        s.removeAllRanges();
        s.addRange(r);
        return;
      }
    }
    throw new Error(`no text ${text}`);
  }, [text, nth]);
}
async function noteSelect(after) {
  await page.waitForFunction((n) => window.__msgs.filter((m) => m.type === 'noteSelect').length > n, after, { timeout: 3000 });
  return last('noteSelect');
}
const noteMarks = () => page.evaluate(() => Array.from(document.querySelectorAll('mark.nt-mark')).map((m) => `${m.dataset.ids}:${m.className.replace('nt-mark ', '')}:${m.textContent}`));
const noteBadges = () => page.evaluate(() => Array.from(document.querySelectorAll('.nt-badge')).map((b) => `${b.dataset.ids}:${b.className.replace('nt-badge ', '')}:${b.closest('[data-line]')?.dataset.line ?? '-'}`));
async function setNotes(list, filter) {
  await clear();
  await page.evaluate(([l, f]) => window.viewer.setNotes(l, f), [list, filter]);
  return (await last('noteStates')).states;
}

await open({ kind: 'markdown', path: 'docs/notes.md' });
// موضع علامة في نص فقرتها
await page.evaluate(() => {
  window.offsetIn = (m) => {
    const r = document.createRange();
    r.setStart(m.parentElement, 0);
    r.setEndBefore(m);
    return r.toString().length;
  };
});

await check('a phrase highlighted outside comment mode is sent with its element, which of its repeats it is, and the element as read', async () => {
  const before = (await msgs('noteSelect')).length;
  await selectText('كلمة مهمة', 1);
  assert.deepEqual(await noteSelect(before), { type: 'noteSelect', line: 5, lineEnd: 5, phrase: 'كلمة مهمة', occurrence: 1, context: FIXED });
  // من فقرة إلى أخرى: لا عنصر واحد يحملها
  await page.evaluate(() => {
    const ps = document.querySelectorAll('#content p');
    const r = document.createRange();
    r.setStart(ps[0].firstChild, 2);
    r.setEnd(ps[1].firstChild, 4);
    window.getSelection().removeAllRanges();
    window.getSelection().addRange(r);
  });
  assert.deepEqual(await noteSelect(before + 1), { type: 'noteSelect' });
  // في وضع التعليق يُحدَّد النص لجملة التعليق، لا لملاحظة
  await page.evaluate(() => window.viewer.setCommentMode(true));
  const inMode = (await msgs('noteSelect')).length;
  await selectText('فقرة أخيرة');
  await page.waitForTimeout(500);
  assert.equal((await msgs('noteSelect')).length, inMode);
  await page.evaluate(() => { window.viewer.setCommentMode(false); window.getSelection().removeAllRanges(); });
  await page.waitForTimeout(400);
});

await check('while a note is written its phrase stays marked; another phrase highlighted then is sent, kept under its own name, and can be dropped alone', async () => {
  await selectText('كلمة مهمة', 1);
  await page.waitForTimeout(400);
  const text = await page.evaluate(() => document.getElementById('content').textContent);
  await page.evaluate(() => window.viewer.holdNoteSelection('k0'));
  const pending = () => page.evaluate(() => Array.from(document.querySelectorAll('mark.nt-pending')).map((m) => `${m.dataset.key}:${m.textContent}`));
  const held = await page.evaluate(() => ({
    before: offsetIn(document.querySelector('mark.nt-pending')),
    selection: window.getSelection().toString(),
  }));
  assert.deepEqual(await pending(), ['k0:كلمة مهمة']);
  assert.equal(held.before, FIXED.lastIndexOf('كلمة مهمة'), 'the second repeat is marked');
  assert.equal(held.selection, '');
  // التحديد زال: لا عبارة محدَّدة الآن، والعبارة باقية مظلَّلة
  await page.waitForTimeout(400);
  assert.deepEqual(await last('noteSelect'), { type: 'noteSelect' });
  // عبارة أخرى تُحدَّد والملاحظة تُكتب: تُبلَّغ لتُضاف إليها، وتُظلَّل باسمها
  const n = (await msgs('noteSelect')).length;
  await selectText('فقرة أخيرة');
  const second = await noteSelect(n);
  assert.equal(second.phrase, 'فقرة أخيرة');
  assert.equal(second.line, 9);
  await page.evaluate(() => window.viewer.holdNoteSelection('k1'));
  assert.deepEqual(await pending(), ['k0:كلمة مهمة', 'k1:فقرة أخيرة']);
  await page.evaluate(() => window.viewer.dropNoteSelection('k1'));
  assert.deepEqual(await pending(), ['k0:كلمة مهمة'], 'only the dropped phrase goes');
  await page.evaluate(() => window.viewer.releaseNoteSelection());
  assert.equal(await page.locator('mark.nt-pending').count(), 0);
  assert.equal(await page.evaluate(() => document.getElementById('content').textContent), text);
  await page.waitForTimeout(400);
  assert.deepEqual(await last('noteSelect'), { type: 'noteSelect' });
});

await check("notes written on an older version, on the file as it is now: each on its phrase with what became of its element", async () => {
  const text = await page.evaluate(() => document.getElementById('content').textContent);
  const states = await setNotes(NOTES, 'both');
  assert.deepEqual(states, { n1: 'same', n2: 'changed', n3: 'gone', n4: 'changed', n5: 'same', n6: 'changed', n7: 'gone' });
  assert.deepEqual(await noteMarks(), [
    'n6:nt-changed:سطر جديد في الأعلى',
    'n1:nt-same:كلمة مهمة',
    'n2:nt-changed:والعبارة الباقية فيها',
    'n5:nt-same:فقرة أخيرة',
  ]);
  // الثانية من «كلمة مهمة»
  assert.equal(await page.evaluate(() => offsetIn(document.querySelector('mark[data-ids="n1"]'))), FIXED.lastIndexOf('كلمة مهمة'));
  // العبارة لم تبقَ والعنصر يشبه ما كان: عليه كله (n4)؛ وما حُذف: علامة صغيرة حيث كان (n3)؛ ولا موضع لـ n7
  assert.deepEqual(await noteBadges(), ['n6:nt-changed:2', 'n1:nt-same:4', 'n2:nt-changed:6', 'n3:nt-gone:6', 'n4:nt-changed:6', 'n5:nt-same:8']);
  assert.equal(await page.locator('p.nt-elem[data-line="6"]').count(), 1);
  await shot('notes-file');
  await clear();
  await page.locator('.nt-badge.nt-gone').tap();
  assert.deepEqual((await last('notes')).ids, ['n3']);
  await page.locator('mark[data-ids="n2"]').tap();
  assert.deepEqual((await last('notes')).ids, ['n2']);
  // الحالية: ما بقي نصه كما كان؛ السابقة: ما تغيّر أو حُذف. والحال تُبلَّغ للكل
  assert.deepEqual(Object.keys(await setNotes(NOTES, 'current')).length, 7);
  assert.deepEqual((await noteMarks()).map((m) => m.split(':')[0]), ['n1', 'n5']);
  assert.equal(await page.locator('.nt-badge').count(), 2);
  await setNotes(NOTES, 'previous');
  assert.deepEqual((await noteBadges()).map((b) => b.split(':')[0]), ['n6', 'n2', 'n3', 'n4']);
  await setNotes([], 'both');
  assert.equal(await page.locator('mark.nt-mark, .nt-badge, .nt-elem').count(), 0);
  assert.equal(await page.evaluate(() => document.getElementById('content').textContent), text, 'the text is as it was');
});

await check('in a comparison of the two versions, notes of the old one are found in what changed and in what was deleted, inline and side by side', async () => {
  for (const layout of ['inline', 'split']) {
    await open({ kind: 'mdDiff', path: 'docs/notes.md', baseRev: 'old', basePath: 'docs/notes.md', style: diffStyle(layout) });
    const states = await setNotes(NOTES.slice(0, 5), 'both');
    // ما حُذف يُرى في المقارنة: العبارة عليه، لا علامة صغيرة
    assert.deepEqual(states, { n1: 'same', n2: 'changed', n3: 'removed', n4: 'removed', n5: 'same' }, layout);
    // عبارة قد تقطعها حدود المحذوف: أجزاؤها معاً، وold إن كان منها شيء في المحذوف وحده
    const where = await page.evaluate(() => {
      const out = {};
      for (const m of document.querySelectorAll('mark.nt-mark')) {
        const [text, side] = (out[m.dataset.ids] ?? '|new').split('|');
        out[m.dataset.ids] = `${text}${m.textContent}|${side === 'old' || m.closest('del, .diff-removed, .sbs-old') ? 'old' : 'new'}`;
      }
      return out;
    });
    assert.deepEqual(where, {
      n1: 'كلمة مهمة|new', n2: 'والعبارة الباقية فيها|new', n3: 'عبارتها الخاصة|old', n4: 'النص القديم|old', n5: 'فقرة أخيرة|new',
    }, layout);
    await shot(`notes-diff-${layout}`);
  }
});

await check('a note on two phrases: each drawn with its order, a tap on one brings out both, and each phrase has its own state', async () => {
  await open({ kind: 'markdown', path: 'docs/notes.md' });
  // الأولى على فقرة باقية، والثانية على فقرة حُذفت؛ وملاحظة أخرى بعبارة واحدة
  const list = [
    { ...NOTES[0], id: 'm1', part: 0, parts: 2 },
    { ...NOTES[2], id: 'm1', part: 1, parts: 2 },
    { ...NOTES[4] },
  ];
  await clear();
  await page.evaluate((l) => window.viewer.setNotes(l, 'both'), list);
  const msg = await last('noteStates');
  assert.deepEqual(msg.states, { m1: 'changed', n5: 'same' }, 'a note whose phrases differ reads as changed');
  assert.deepEqual(msg.parts, { m1: ['same', 'gone'], n5: ['same'] });
  const badges = () => page.evaluate(() => Array.from(document.querySelectorAll('.nt-badge')).map((b) => `${b.dataset.ids}:${b.textContent}`).sort());
  assert.deepEqual(await badges(), ['m1:📝1/2', 'm1:📝2/2', 'n5:📝']);
  await page.locator('mark.nt-mark[data-ids="m1"]').first().tap();
  assert.deepEqual((await last('notes')).ids, ['m1']);
  const focused = () => page.evaluate(() => Array.from(document.querySelectorAll('.nt-focus')).map((e) => `${e.tagName}:${e.dataset.ids}`).sort());
  assert.deepEqual(await focused(), ['MARK:m1', 'SPAN:m1', 'SPAN:m1'], 'its phrase and both of its marks');
  await shot('notes-two-phrases');
  await page.locator('h1').first().tap();
  assert.deepEqual(await focused(), [], 'a tap elsewhere puts it out');
  // الحالية: العبارة الباقية وحدها من الملاحظة
  await page.evaluate((l) => window.viewer.setNotes(l, 'current'), list);
  assert.deepEqual(await badges(), ['m1:📝1/2', 'n5:📝']);
  await page.evaluate(() => window.viewer.focusNotes(['m1']));
  assert.deepEqual(await focused(), ['MARK:m1', 'SPAN:m1']);
  await page.evaluate(() => window.viewer.focusNotes([]));
});

await check('go to a note: the viewer says which notes it drew, and goes to one of them in the middle of the screen, marked', async () => {
  await page.setViewportSize({ width: 400, height: 260 });
  await open({ kind: 'markdown', path: 'docs/notes.md' });
  await clear();
  await page.evaluate((l) => window.viewer.setNotes(l, 'both'), NOTES);
  const both = await last('noteStates');
  assert.ok(both.drawn.includes('n1') && both.drawn.includes('n5'), both.drawn.join());
  assert.ok(!both.drawn.includes('n7'), 'a note with no place is not drawn');
  await page.evaluate(() => window.scrollTo(0, 0));
  assert.equal(await page.evaluate(() => window.viewer.revealNote('n5')), true);
  const at = await page.evaluate(() => {
    const m = document.querySelector('mark.nt-mark[data-ids="n5"]').getBoundingClientRect();
    return { mid: m.top + m.height / 2, h: window.innerHeight, y: window.scrollY };
  });
  assert.ok(at.y > 0, 'it scrolled');
  assert.ok(Math.abs(at.mid - at.h / 2) < at.h / 4, JSON.stringify(at));
  const focused = () => page.evaluate(() => Array.from(document.querySelectorAll('.nt-focus')).map((e) => e.dataset.ids).sort());
  assert.deepEqual(await focused(), ['n5', 'n5'], 'its phrase and its mark');
  await shot('notes-go-to');
  assert.equal(await page.evaluate(() => window.viewer.revealNote('n7')), false);
  // الحالية وحدها: ما تغيّر نصه لم يُرسم، فلا يُنتقل إليه
  await page.evaluate((l) => window.viewer.setNotes(l, 'current'), NOTES);
  const current = await last('noteStates');
  const hidden = Object.keys(current.states).filter((id) => current.states[id] !== 'same');
  assert.ok(hidden.length > 0);
  for (const id of hidden) {
    assert.ok(!current.drawn.includes(id), id);
    assert.equal(await page.evaluate((i) => window.viewer.revealNote(i), id), false, id);
  }
  await page.evaluate(() => window.viewer.focusNotes([]));
  await page.setViewportSize({ width: 400, height: 760 });
});

await check('an exported page leaves the notes out and keeps their text', async () => {
  await open({ kind: 'markdown', path: 'docs/notes.md' });
  await setNotes(NOTES, 'both');
  const html = await exported();
  // الصفحة تحمل viewer.css كله وفيه أصناف الملاحظات؛ المستند نفسه بلا علامة منها
  assert.doesNotMatch(html, /class="[^"]*\bnt-(mark|badge|elem|pending)|📝/);
  assert.match(html, /وكلمة مهمة أخرى/);
});

// ───────── جدول تغيّر تنسيق كلماته ─────────
await check('a table row whose changed words went into bold: one table, the old row and the new one right under it', async () => {
  await page.setViewportSize({ width: 400, height: 760 });
  await open({ kind: 'mdDiff', path: 'docs/terms.md', baseRev: 'old', basePath: 'docs/terms.md', style: diffStyle('inline') });
  assert.equal(await page.locator('table').count(), 1, 'one table, not the old and the new');
  assert.equal(await page.locator('.diff-modified-split').count(), 0);
  const rows = await page.locator('table tr').evaluateAll((trs) => trs.map((tr) => `${tr.className.replace('code-line', '').trim()}:${tr.textContent.replace(/\s+/g, ' ').trim()}`));
  assert.deepEqual(rows.map((r) => r.split(':')[0]), ['', 'diff-removed', 'diff-added', '', 'diff-mod']);
  assert.match(rows[1], /كملحق أ للعقد/);
  assert.match(rows[2], /كملحق أ للعقد/, 'the new row reads as written, its bold drawn');
  // في الجديد: «ك» و«ملحق» مضافتان، و«ملحق أ» بخط غامق
  const added = page.locator('tr.diff-added');
  assert.deepEqual(await added.locator('ins').allTextContents(), ['ك', 'ملحق']);
  assert.equal(await added.locator('strong').last().textContent(), 'ملحق أ');
  assert.deepEqual(await page.locator('tr.diff-removed del').allTextContents(), ['كملحق']);
  // القديم لا يُختار للتعليق، والجديد على سطره
  await page.evaluate(() => window.viewer.setCommentMode(true));
  await clear();
  await page.locator('tr.diff-removed').tap();
  assert.equal(await last('select'), undefined);
  await added.tap();
  assert.deepEqual(await last('select'), { type: 'select', line: 5, lineEnd: 5 });
  await page.evaluate(() => window.viewer.setCommentMode(false));
  await shot('8-table-bold-inline');
});

await check('side by side, that row is marked in each table instead of the two whole tables', async () => {
  await page.setViewportSize({ width: 1000, height: 760 });
  await open({ kind: 'mdDiff', path: 'docs/terms.md', baseRev: 'old', basePath: 'docs/terms.md', style: diffStyle('split') });
  const row = page.locator('.sbs-row.sbs-modified');
  assert.equal(await row.count(), 1);
  assert.deepEqual(await row.locator('.sbs-old del').allTextContents(), ['كملحق', 'لها']);
  assert.deepEqual(await row.locator('.sbs-new ins').allTextContents(), ['ك', 'ملحق', 'للمشروع']);
  assert.equal(await row.locator('.sbs-new tr.diff-mod').count(), 2);
  await shot('8-table-bold-split');
  await page.setViewportSize({ width: 400, height: 760 });
});

// ───────── التنقل إلى التغيير التفصيلي، ونقاط التغييرات بجانب شريط التمرير ─────────
const stops = () => page.evaluate(() => window.viewer._changes());
const flashed = () => page.evaluate(() => Array.from(document.querySelectorAll('#content .flash')).map((e) => `${e.tagName.toLowerCase()}:${e.textContent.replace(/\s+/g, ' ').trim()}`));
const dots = () => page.evaluate(() => Array.from(document.querySelectorAll('#change-strip .cs-dot')).map((d) => d.className.replace('cs-dot ', '')));
const navTo = (d) => page.evaluate((d) => window.viewer.gotoChange(d), d);

await check('the arrows stop at each detailed change (the words themselves, an added sub-item), not at the whole block', async () => {
  await page.setViewportSize({ width: 400, height: 760 });
  await open({ kind: 'mdDiff', path: 'docs/nav.md', baseRev: 'old', basePath: 'docs/nav.md', style: diffStyle('inline') });
  assert.equal(await page.locator('.diff-block').count(), 4, 'the list, the paragraph, the added one and the removed one');
  await clear();
  const first = await navTo(1);
  assert.equal(first.total, 5);
  assert.deepEqual((await stops()).map((s) => [s.kind, s.tags.join('+')]), [
    ['add', 'li'], //           the added sub-item, whole
    ['add', 'ins'], //          the words added to the edited sub-item
    ['mod', 'del+ins'], //      a word replaced: the removed one and the added one
    ['add', 'div'], //          an added paragraph
    ['del', 'div'], //          a removed paragraph
  ]);
  assert.deepEqual(first, { index: 0, total: 5 });
  assert.deepEqual(await last('change'), { type: 'change', index: 0, total: 5 });
  assert.deepEqual(await flashed(), ['li:تصدير صفحة في ملف واحد.']);
  await navTo(1);
  assert.deepEqual(await flashed(), ['ins:ومن القائمة.'], 'the added words, not their item or the list');
  await navTo(1);
  assert.deepEqual(await flashed(), ['del:قديمة', 'ins:جديدة']);
  // التغيير في وسط الشاشة
  await page.waitForTimeout(700);
  const mid = await page.evaluate(() => { const r = document.querySelector('#content del.flash').getBoundingClientRect(); return (r.top + r.bottom) / 2 / window.innerHeight; });
  assert.ok(mid > 0.3 && mid < 0.7, `centred (${mid})`);
  assert.deepEqual((await navTo(-1)).index, 1);
  assert.deepEqual((await navTo(-1)).index, 0);
  assert.deepEqual((await navTo(-1)).index, 4, 'before the first, the last');
});

await check('a strip beside the scrollbar holds a dot for each change in its colour; a click on one goes to it', async () => {
  await open({ kind: 'mdDiff', path: 'docs/nav.md', baseRev: 'old', basePath: 'docs/nav.md', style: diffStyle('inline') });
  await page.waitForFunction(() => document.querySelectorAll('#change-strip .cs-dot').length > 0);
  assert.deepEqual(await dots(), ['cs-add', 'cs-add', 'cs-mod', 'cs-add', 'cs-del']);
  const strip = await page.evaluate(() => { const r = document.getElementById('change-strip').getBoundingClientRect(); return { right: Math.round(window.innerWidth - r.right), width: r.width, height: r.height }; });
  assert.deepEqual(strip, { right: 0, width: 8, height: 760 }, 'along the right edge, the whole height');
  // الألوان من ألوان المقارنة
  const colours = await page.evaluate(() => Array.from(document.querySelectorAll('#change-strip .cs-dot')).map((d) => getComputedStyle(d).backgroundColor));
  assert.equal(new Set(colours).size, 3);
  await clear();
  await page.locator('#change-strip .cs-dot').nth(4).click();
  assert.deepEqual(await last('change'), { type: 'change', index: 4, total: 5 });
  assert.deepEqual(await flashed(), ['div:فقرة ستُحذف من الملف.']);
  assert.equal(await page.locator('#change-strip .cs-current').count(), 1);
  await shot('9-change-strip');
  // ملف بلا مقارنة: لا شريط
  await open({ kind: 'markdown', path: 'docs/nav.md' });
  await page.waitForTimeout(300);
  assert.equal(await page.locator('#change-strip').count(), 0);
});

await check('after scrolling by hand the next change is the first from the top of the view; F7 and Shift+F7 move too', async () => {
  await open({ kind: 'mdDiff', path: 'docs/nav.md', baseRev: 'old', basePath: 'docs/nav.md', style: diffStyle('inline') });
  await navTo(1);
  await page.waitForTimeout(700);
  await page.mouse.move(200, 300);
  await page.mouse.wheel(0, 5000);
  await page.waitForTimeout(500);
  const y = await page.evaluate(() => window.scrollY);
  const expected = (await stops()).findIndex((s) => s.top >= y);
  assert.ok(expected >= 2, `a change below the view (${expected})`);
  assert.equal((await navTo(1)).index, expected);
  await clear();
  await page.locator('#content h1').click();
  await page.keyboard.press('F7');
  assert.equal((await last('change')).index, (expected + 1) % 5);
  await page.keyboard.press('Shift+F7');
  assert.equal((await last('change')).index, expected);
});

await check('a code comparison stops at each group of changed lines', async () => {
  await open({ ...codeDiff, style: diffStyle('inline') });
  const r = await navTo(1);
  assert.equal(r.total, await page.locator('table.code-diff tr.chg').count());
  assert.ok((await flashed()).every((f) => f.startsWith('tr:')));
});

await check('an issue or pull request page is drawn from the text it is given, not read from the repository; its links open in the app', async () => {
  const text = [
    '# إصلاح العنوان \\#3', '',
    '**مفتوح** · #12 · @ana · 2026-12-15 · `docs`', '',
    'انظر [#5](https://github.com/team/handbook/issues/5) والسطر [هنا](https://github.com/team/handbook/blob/abc123/docs/guide.md#L6).', '',
    '---', '',
    '**@bob** · 2026-12-15 · ✅ موافقة', '',
    'Looks good to me.', '',
  ].join('\n');
  await open({ kind: 'markdown', path: '#12', text, repo: { host: 'github.com', owner: 'team', name: 'handbook' } });
  assert.equal(await page.locator('#content h1').textContent(), 'إصلاح العنوان #3');
  assert.equal(await page.locator('#content').getAttribute('dir'), 'rtl');
  // فقرة بالإنجليزية تبقى من اليسار داخل الصفحة العربية
  assert.equal(await page.getByText('Looks good to me.').evaluate((e) => getComputedStyle(e).direction), 'ltr');
  await clear();
  await page.getByText('#5', { exact: true }).tap();
  assert.deepEqual((await last('link')).target, { kind: 'external', url: 'https://github.com/team/handbook/issues/5' });
  await clear();
  await page.getByText('هنا', { exact: true }).tap();
  const t2 = (await last('link')).target;
  assert.equal(t2.kind, 'repo');
  assert.equal(t2.path, 'docs/guide.md');
  assert.equal(t2.line, 6);
  await shot('10-issue-page');
});

// ───────── الموحّدة تحت السطر (P4.29) ─────────
await check('inline under the line: each changed row is the old row and the new one under it, and the layout is reported', async () => {
  await page.setViewportSize({ width: 400, height: 760 });
  await open({ kind: 'mdDiff', path: 'docs/terms.md', baseRev: 'old', basePath: 'docs/terms.md', style: { ...diffStyle('inline'), diffInline: 'under' } });
  assert.equal((await last('rendered')).layout, 'under');
  assert.equal(await page.locator('table').count(), 1, 'one table');
  const kinds = await page.locator('table tr').evaluateAll((trs) => trs.map((tr) => tr.className.replace('code-line', '').trim()));
  // الصف الذي كان يُدمج في السطر صار القديم ثم الجديد تحته
  assert.deepEqual(kinds, ['', 'diff-removed', 'diff-added', '', 'diff-removed', 'diff-added']);
  assert.deepEqual(await page.locator('tr.diff-removed').last().locator('del').allTextContents(), ['لها']);
  assert.deepEqual(await page.locator('tr.diff-added').last().locator('ins').allTextContents(), ['للمشروع']);
  // التلقائي في صفحة ضيقة موحّد، فيأخذ الشكل نفسه
  await open({ kind: 'mdDiff', path: 'docs/terms.md', baseRev: 'old', basePath: 'docs/terms.md', style: { ...diffStyle('auto'), diffInline: 'under' } });
  assert.equal((await last('rendered')).layout, 'under');
  await shot('11-under-table');
});

await check('a long comparison under the line: every changed paragraph old then new; exported in either inline layout from the other', async () => {
  const req = { kind: 'mdDiff', path: 'samples/10-compare.md', baseRev: 'old', basePath: 'samples/10-compare.md' };
  const count = () => page.evaluate(() => ({
    split: document.querySelectorAll('#content .diff-modified-split').length,
  }));
  await open({ ...req, style: diffStyle('inline') });
  const inline = await count();
  await open({ ...req, style: { ...diffStyle('inline'), diffInline: 'under' } });
  const under = await count();
  assert.ok(under.split > inline.split, `more blocks old then new: ${JSON.stringify({ inline, under })}`);
  // تصدير «في السطر» من المعروض تحته: يُرسم في نسخة مخفية، والمعروض لا يتغيّر
  const lineHtml = await exported({ layout: 'inline' });
  const underHtml = await exported({ layout: 'under' });
  const splits = (h) => (h.match(/diff-modified-split/g) || []).length;
  assert.ok(splits(underHtml) > splits(lineHtml), `${splits(underHtml)} > ${splits(lineHtml)}`);
  assert.deepEqual(await count(), under, 'the page shown did not change');
});

await check('the removed text is struck through unless the setting asks for its colour alone, in the page and in its export', async () => {
  const req = { kind: 'mdDiff', path: 'docs/guide.md', baseRev: 'old', basePath: 'docs/guide.md' };
  const lines = () => page.evaluate(() => Array.from(document.querySelectorAll('#content del.diff-del, #content .diff-block.diff-removed'))
    .map((el) => getComputedStyle(el).textDecorationLine));
  await open({ ...req, style: diffStyle('inline') });
  const struck = await lines();
  assert.ok(struck.length > 0 && struck.every((l) => l === 'line-through'), `struck: ${struck}`);
  await open({ ...req, style: { ...diffStyle('inline'), strike: false } });
  const plain = await lines();
  assert.equal(plain.length, struck.length);
  assert.ok(plain.every((l) => l === 'none'), `colour alone: ${plain}`);
  assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('#content del.diff-del')).backgroundColor === 'rgba(0, 0, 0, 0)'), false, 'its colour stays');
  assert.match(await exported(), /<body class="[^"]*\bno-strike\b/, 'the export keeps it');
  await open({ ...req, style: diffStyle('split') });
  assert.equal(await page.evaluate(() => document.body.classList.contains('no-strike')), false, 'back to struck when the setting is not sent');
});

await check('in the dark theme code and table headers inside a change take its colour, with no dark box in the middle', async () => {
  // جدول مضاف كله، وكود داخل السطر في فقرة مضافة وفي كلمة مضافة
  FILES['old/docs/code.md'] = ['# كود', '', 'شغّل `npm test` الآن.', ''].join('\n');
  FILES['docs/code.md'] = ['# كود', '', 'شغّل `npm run build` ثم `npm test` الآن.', '', 'فقرة مضافة فيها `inline code` وحده.', '',
    '| العمود | القيمة |', '|---|---|', '| أ | 1 |', ''].join('\n');
  await open({ kind: 'mdDiff', path: 'docs/code.md', baseRev: 'old', basePath: 'docs/code.md', style: { ...diffStyle('inline'), theme: 'dark' } });
  const seen = await page.evaluate(() => {
    // اللون الظاهر فعلاً: الخلفيات الشفافة مركّبة فوق بعضها حتى الصفحة
    const parse = (c) => (c.match(/[\d.]+/g) ?? []).map(Number);
    const shown = (el) => {
      const layers = [];
      for (let e = el; e; e = e.parentElement) {
        const [r, g, b, a = 1] = parse(getComputedStyle(e).backgroundColor);
        if (a > 0) layers.push([r, g, b, a]);
        if (a === 1) break;
      }
      let rgb = [0, 0, 0];
      for (const [r, g, b, a] of layers.reverse()) rgb = [r * a + rgb[0] * (1 - a), g * a + rgb[1] * (1 - a), b * a + rgb[2] * (1 - a)];
      return rgb.map(Math.round);
    };
    // لا يكون أدكن من الكتلة المضافة حوله، ويبقى الأخضر غالباً على لونه
    const lum = ([r, g, b]) => 0.2126 * r + 0.7152 * g + 0.0722 * b;
    const block = (el) => el.closest('.diff-added');
    const greenish = (el) => { const c = shown(el); return lum(c) >= lum(shown(block(el))) - 1 && c[1] > c[0] + 12; };
    const inIns = document.querySelector('#content ins.diff-ins code') ?? document.querySelector('#content code:has(> ins.diff-ins)');
    const inAdded = document.querySelector('#content .diff-block.diff-added p code');
    const th = document.querySelector('#content .diff-block.diff-added th');
    return {
      inIns: inIns && { bg: getComputedStyle(inIns).backgroundColor, green: greenish(inIns) },
      inAdded: inAdded && greenish(inAdded),
      th: th && greenish(th),
    };
  });
  assert.ok(seen.inIns, 'a word of code was added');
  assert.equal(seen.inIns.bg, 'rgba(0, 0, 0, 0)', 'code with an added word has no box of its own around it');
  assert.ok(seen.inIns.green, 'and shows the green of the word');
  assert.equal(seen.inAdded, true, 'code in an added paragraph is not darker than it, and keeps its green');
  assert.equal(seen.th, true, 'the header of an added table is not darker than it, and keeps its green');
  await shot('9-dark-code-in-change');
});

await check('back to a page with diagrams returns to where it was, after the diagrams that are drawn late grow it', async () => {
  const doc = { kind: 'markdown', path: 'samples/03-diagrams.md' };
  const drawn = () => page.waitForFunction(() => {
    const all = document.querySelectorAll('.mermaid-block').length;
    return all > 0 && all === document.querySelectorAll('.mermaid-block .mermaid-svg, .mermaid-block .mermaid-error, .mermaid-failed').length;
  }, null, { timeout: 30000 });
  await open(doc);
  await drawn();
  const was = await page.evaluate(() => {
    const hs = Array.from(document.querySelectorAll('#content h2'));
    const h = hs[Math.floor(hs.length * 0.7)];
    window.scrollTo(0, h.getBoundingClientRect().top + window.scrollY);
    return { y: Math.round(window.scrollY), heading: h.textContent };
  });
  assert.ok(was.y > 2000, `far down: ${was.y}`);
  await open({ kind: 'markdown', path: 'docs/guide.md' });
  await open({ ...doc, scrollY: was.y });
  // قبل رسم المخططات تكون الصفحة أقصر، فيُعاد الموضع كلما طالت
  await drawn();
  await page.waitForTimeout(500);
  const now = await page.evaluate(() => {
    const top = Array.from(document.querySelectorAll('#content h2')).find((h) => Math.abs(h.getBoundingClientRect().top) < 30);
    return { y: Math.round(window.scrollY), heading: top?.textContent };
  });
  assert.deepEqual(now, was);
  // تمرير المستخدم يوقف الإعادة
  await page.mouse.wheel(0, -400);
  await page.waitForTimeout(300);
  assert.ok(await page.evaluate(() => window.scrollY) < was.y - 200, 'the user scrolls freely');
});

assert.deepEqual(errors, [], 'page errors');
console.log(`${passed} checks passed`);
await browser.close();
server.close();
