import { test } from 'node:test';
import assert from 'node:assert/strict';
import { resolveLink, normalizePath, isMarkdown } from '../src/core/paths';
import { languageFor, highlightLines, markRanges, renderCodeDiff, intraLineRanges, renderCode } from '../src/core/code';
import { githubSlug, createRenderer } from '../src/core/renderer';

const repo = { host: 'github.com', owner: 'Owner', name: 'Docs' };

test('relative links resolve against the current file', () => {
  assert.deepEqual(resolveLink('../api/ref.md', 'docs/guide/intro.md'), { kind: 'repo', path: 'docs/api/ref.md' });
  assert.deepEqual(resolveLink('./b.md#الإعداد-الأولي', 'docs/a.md'), { kind: 'repo', path: 'docs/b.md', anchor: 'الإعداد-الأولي' });
  assert.deepEqual(resolveLink('%D8%AF%D9%84%D9%8A%D9%84.md', 'a.md'), { kind: 'repo', path: 'دليل.md' });
  assert.deepEqual(resolveLink('/src/main.kt#L10-L20', 'docs/a.md'), { kind: 'repo', path: 'src/main.kt', line: 10, lineEnd: 20 });
  assert.deepEqual(resolveLink('img/x.png?raw=true', 'docs/a.md'), { kind: 'repo', path: 'docs/img/x.png' });
  assert.deepEqual(resolveLink('../../../../x.md', 'a/b.md'), { kind: 'repo', path: 'x.md' });
  assert.deepEqual(resolveLink('sub/', 'docs/a.md'), { kind: 'repo', path: 'docs/sub' });
});

test('anchors, externals and unsafe schemes', () => {
  assert.deepEqual(resolveLink('#مقدمة', 'a.md'), { kind: 'anchor', anchor: 'مقدمة' });
  assert.deepEqual(resolveLink('#L5', 'src/x.ts'), { kind: 'repo', path: 'src/x.ts', line: 5 });
  assert.deepEqual(resolveLink('https://example.com/x', 'a.md'), { kind: 'external', url: 'https://example.com/x' });
  assert.deepEqual(resolveLink('javascript:alert(1)', 'a.md'), { kind: 'ignore' });
  assert.deepEqual(resolveLink('', 'a.md'), { kind: 'ignore' });
});

test('links to the same repository on github open internally', () => {
  assert.deepEqual(resolveLink('https://github.com/owner/docs/blob/main/docs/x.md#intro', 'a.md', repo), {
    kind: 'repo', path: 'docs/x.md', anchor: 'intro', ref: 'main',
  });
  assert.deepEqual(resolveLink('https://github.com/Owner/Docs/tree/dev/src', 'a.md', repo), { kind: 'repo', path: 'src', ref: 'dev' });
  assert.equal(resolveLink('https://github.com/other/docs/blob/main/x.md', 'a.md', repo).kind, 'external');
});

test('normalize and markdown detection', () => {
  assert.equal(normalizePath('a/./b/../c//d'), 'a/c/d');
  assert.ok(isMarkdown('README.MD'));
  assert.ok(!isMarkdown('main.kt'));
});

test('github-compatible heading slugs', () => {
  assert.equal(githubSlug('الإعداد الأولي للمشروع'), 'الإعداد-الأولي-للمشروع');
  assert.equal(githubSlug('Hello, World! (v2)'), 'hello-world-v2');
  assert.equal(githubSlug('snake_case  name'), 'snake_case--name');
  const html = createRenderer({ allowHtml: false }).render('## مُقدّمة: البداية\n');
  assert.match(html, /id="مُقدّمة-البداية"/);
});

test('language detection', () => {
  assert.equal(languageFor('src/App.kt'), 'kotlin');
  assert.equal(languageFor('a/b.ts'), 'ts');
  assert.equal(languageFor('Dockerfile'), 'dockerfile');
  assert.equal(languageFor('x.yml'), 'yaml');
  assert.equal(languageFor('notes.txt'), undefined);
  assert.equal(languageFor('LICENSE'), undefined);
});

test('highlighted lines keep spans balanced across line breaks', () => {
  const lines = highlightLines('/* a\n b */\nlet x = 1;\n', 'javascript');
  assert.equal(lines.length, 3);
  for (const l of lines) {
    assert.equal((l.match(/<span/g) || []).length, (l.match(/<\/span>/g) || []).length, l);
  }
  assert.match(lines[1], /^<span class="hljs-comment">/);
});

test('markRanges wraps text ranges without breaking tags or entities', () => {
  const html = '<span class="k">let</span> a &lt; b';
  assert.equal(markRanges(html, [[2, 6]], 'm'), '<span class="k">le<span class="m">t</span></span><span class="m"> a </span>&lt; b');
  assert.equal(markRanges('a &amp; b', [[2, 3]], 'm'), 'a <span class="m">&amp;</span> b');
});

test('intra-line ranges by word, including Arabic', () => {
  const r = intraLineRanges('// تعليق قديم هنا', '// تعليق جديد هنا');
  assert.deepEqual(r.del, [[9, 13]]);
  assert.deepEqual(r.ins, [[9, 13]]);
});

test('code diff: modified, added, folded', () => {
  const old = Array.from({ length: 30 }, (_, i) => `line ${i}`).join('\n') + '\n';
  const neu = old.replace('line 15', 'line fifteen') + 'line 30\n';
  const { html, stats } = renderCodeDiff(old, neu, 'x.txt', { context: 2 });
  assert.deepEqual(stats, { added: 2, removed: 1, modified: 1 });
  assert.match(html, /class="x-del">15</);
  assert.match(html, /class="x-ins">fifteen</);
  assert.match(html, /class="fold" data-fold="0"/);
  assert.match(html, /13 unchanged lines/);
  assert.equal((html.match(/class="ln-del chg"/g) || []).length, 1);
});

test('code view has linkable line numbers', () => {
  const html = renderCode('a\nb\n', 'x.py');
  assert.match(html, /<tr id="L2" data-line="1">/);
});
