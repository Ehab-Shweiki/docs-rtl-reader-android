import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { chunks, cleanDataUrl, exportCsp, exportDocument, FOLD_SCRIPT, FOLD_SCRIPT_HASH, fontFaces, inlineFonts, statsHtml, webLink, normalizeWeight } from '../src/core/export';

const KATEX = [
  '.katex{font:normal 1.21em KaTeX_Main,Times New Roman,serif}',
  '@font-face{font-display:block;font-family:KaTeX_AMS;font-style:normal;font-weight:400;src:url(fonts/KaTeX_AMS-Regular.woff2) format("woff2"),url(fonts/KaTeX_AMS-Regular.woff) format("woff"),url(fonts/KaTeX_AMS-Regular.ttf) format("truetype")}',
  '@font-face{font-display:block;font-family:KaTeX_Main;font-style:normal;font-weight:700;src:url(fonts/KaTeX_Main-Bold.woff2) format("woff2"),url(fonts/KaTeX_Main-Bold.woff) format("woff")}',
  '@font-face{font-display:block;font-family:KaTeX_Main;font-style:italic;font-weight:400;src:url(fonts/KaTeX_Main-Italic.woff2) format("woff2")}',
  '.katex .mord{color:inherit}',
].join('');

test('the font faces of the KaTeX styles: family, weight, style and the woff2 file', () => {
  const faces = fontFaces(KATEX);
  assert.deepEqual(
    faces.map((f) => [f.family, f.weight, f.style, f.file]),
    [
      ['KaTeX_AMS', '400', 'normal', 'fonts/KaTeX_AMS-Regular.woff2'],
      ['KaTeX_Main', '700', 'normal', 'fonts/KaTeX_Main-Bold.woff2'],
      ['KaTeX_Main', '400', 'italic', 'fonts/KaTeX_Main-Italic.woff2'],
    ],
  );
  assert.equal(normalizeWeight('bold'), '700');
  assert.equal(normalizeWeight('normal'), '400');
});

test('only the fonts drawn with are put inside the styles, each as its woff2 data', () => {
  const css = inlineFonts(KATEX, { 'fonts/KaTeX_Main-Bold.woff2': 'data:font/woff2;base64,AAAA' });
  assert.match(css, /font-family:KaTeX_Main;font-style:normal;font-weight:700;src:url\("data:font\/woff2;base64,AAAA"\) format\("woff2"\)\}/);
  assert.doesNotMatch(css, /KaTeX_AMS/);
  assert.doesNotMatch(css, /Italic/);
  assert.doesNotMatch(css, /\.woff\)|\.ttf\)|fonts\//, 'no file outside the page is asked for');
  // باقي الأنماط كما هي
  assert.match(css, /^\.katex\{font:normal 1\.21em KaTeX_Main/);
  assert.match(css, /\.katex \.mord\{color:inherit\}$/);
});

test('the page: its own styles, a header in the language of the app, the content in its own direction', () => {
  const html = exportDocument({
    head: { title: 'README.md <x>', lines: ['المستودع: docs', 'قورن بـ a1b2c3d'], footer: 'صُدّرت من التطبيق', lang: 'ar', dir: 'rtl' },
    theme: 'dark',
    css: '.v{}',
    bodyClass: 'wrap',
    kind: 'mdDiff',
    contentClass: 'markdown-body diff-mode',
    contentDir: 'ltr',
    html: '<p>نص <ins class="diff-ins">جديد</ins></p>',
    stats: statsHtml({ added: 3, removed: 1, modified: 2 }, { added: 'أضيف', removed: 'حُذف', modified: 'عُدّل' }),
  });
  assert.match(html, /^<!DOCTYPE html>\n<html lang="ar" data-theme="dark">/);
  assert.match(html, /<title>README\.md &lt;x&gt;<\/title>/);
  assert.match(html, /<style>\n\.v\{\}\n[\s\S]*\.export-head[\s\S]*<\/style>/);
  assert.match(html, /<body class="wrap" data-kind="mdDiff">/);
  assert.match(html, /<header class="export-head" dir="rtl"><h1>README\.md &lt;x&gt;<\/h1><p>المستودع: docs<\/p><p>قورن بـ a1b2c3d<\/p><p class="export-stats">/);
  assert.match(html, /<span class="a">\+3 أضيف<\/span> · <span class="m">~2 عُدّل<\/span> · <span class="r">−1 حُذف<\/span>/);
  assert.match(html, /<main id="content" class="markdown-body diff-mode" dir="ltr"><p>نص <ins class="diff-ins">جديد<\/ins><\/p><\/main>/);
  assert.match(html, /<footer class="export-foot" dir="rtl">صُدّرت من التطبيق<\/footer>/);
  assert.doesNotMatch(html, /<script/, 'no script when nothing is folded');
  assert.doesNotMatch(html, /<link|src="http/, 'nothing loaded from outside');
  // سياسة الصفحة أول ما في رأسها بعد الترميز، ولا سكربت فيها
  assert.match(html, /<head>\n<meta charset="utf-8">\n<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'none'; /);
});

test("the page's policy lets only the fold script run, by its hash", () => {
  assert.equal(FOLD_SCRIPT_HASH, `sha256-${createHash('sha256').update(FOLD_SCRIPT).digest('base64')}`, 'the hash is the script\'s');
  const csp = exportCsp(true);
  assert.match(csp, new RegExp(`script-src '${FOLD_SCRIPT_HASH.replace(/[+/]/g, '\\$&')}';`));
  assert.doesNotMatch(csp.split('; ').find((d) => d.startsWith('script-src')) ?? '', /unsafe|\*/, 'no inline script or handler');
  for (const d of ["default-src 'none'", "base-uri 'none'", "form-action 'none'", 'font-src data:']) assert.ok(csp.includes(d), d);
  const html = exportDocument({ head: { title: 'a.ts' }, theme: 'light', css: '', contentClass: 'code-view', html: '', folds: true });
  assert.ok(html.includes(`<script>${FOLD_SCRIPT}</script>`), 'the script is written exactly as hashed');
});

test('folded code lines open with a small script; side by side stacks on a narrow screen', () => {
  const html = exportDocument({ head: { title: 'a.ts' }, theme: 'light', css: '', contentClass: 'code-view diff-mode', html: '<table></table>', folds: true });
  assert.match(html, /<script>document\.addEventListener\('click'[\s\S]*tr\.fold[\s\S]*<\/script>\n<\/body>/);
  assert.match(html, /@media \(max-width: 599px\) \{\n  \.sbs-row \{ grid-template-columns: minmax\(0, 1fr\); \}/);
  assert.match(html, /\.sbs-row\[data-diff="eq"\] > \.sbs-old \{ display: none; \}/);
  assert.match(html, /@media print \{[\s\S]*\.code-diff tr\.folded \{ display: table-row; \}/);
});

test('links to files of the repository go to the platform, at the version shown', () => {
  const gh = { host: 'github.com', owner: 'o', name: 'docs' };
  assert.equal(webLink(gh, 'a'.repeat(40), 'docs/دليل.md'), `https://github.com/o/docs/blob/${'a'.repeat(40)}/docs/%D8%AF%D9%84%D9%8A%D9%84.md`);
  assert.equal(webLink(gh, 'main', 'src/x.ts', { line: 3, lineEnd: 9 }), 'https://github.com/o/docs/blob/main/src/x.ts#L3-L9');
  assert.equal(webLink(gh, 'main', 'src/x.ts', { line: 3 }), 'https://github.com/o/docs/blob/main/src/x.ts#L3');
  assert.equal(webLink(gh, 'main', 'a.md', { anchor: 'مقدمة' }), 'https://github.com/o/docs/blob/main/a.md#%D9%85%D9%82%D8%AF%D9%85%D8%A9');
  assert.equal(webLink({ host: 'gitlab.com', owner: 'g/sub', name: 'n' }, 'v1', 'a.md'), 'https://gitlab.com/g/sub/n/-/blob/v1/a.md');
  assert.equal(webLink({}, 'main', 'a.md'), undefined);
  assert.equal(webLink(undefined, 'main', 'a.md'), undefined);
});

test('a long page is sent in parts that join back to it', () => {
  const s = 'أ'.repeat(10) + 'b'.repeat(7);
  const parts = chunks(s, 5);
  assert.equal(parts.length, 4);
  assert.equal(parts.join(''), s);
  assert.deepEqual(chunks('', 5), ['']);
});

test('a data address keeps its type alone, without the parameters a server added', () => {
  // نوع بمعامل فيه مسافة يكسر url() في الأنماط فيُسقط الخط كله
  assert.equal(cleanDataUrl('data:font/woff2; charset=utf-8;base64,d09G'), 'data:font/woff2;base64,d09G');
  assert.equal(cleanDataUrl('data:application/octet-stream;base64,d09G', 'font/woff2'), 'data:font/woff2;base64,d09G');
  assert.equal(cleanDataUrl('data:image/png;base64,iVBO'), 'data:image/png;base64,iVBO');
  assert.equal(cleanDataUrl('data:;base64,AA'), 'data:application/octet-stream;base64,AA');
  assert.equal(cleanDataUrl('https://x/y.png'), 'https://x/y.png');
});
