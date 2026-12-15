import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRenderer } from '../src/core/renderer';
import { alignSteps, likeness, renderDiff } from '../src/core/diff';

const md = () => createRenderer({ allowHtml: true });
const itemsOf = (html = ''): string[] => html.match(/<li[^>]*>[\s\S]*?<\/li>/g) ?? [];
const text = (h: string) => h.replace(/<[^>]*>/g, '').replace(/\s+/g, ' ').trim();

// ───────── القائمة بنداً ببند ─────────

const OLD_LIST = ['- بند يبقى كما هو', '- بند سيُحذف في النسخة التالية', '- بند آخر يبقى', ''].join('\n');
const NEW_LIST = ['- بند يبقى كما هو', '- بند آخر يبقى', '- بند أُضيف في النسخة الثانية', ''].join('\n');

test('a removed item and an added item read as such, not as words changed across the items', () => {
  const { html, stats } = renderDiff(md(), OLD_LIST, NEW_LIST, { direction: 'rtl' });
  assert.deepEqual(stats, { added: 0, removed: 0, modified: 1 }, 'one list, changed');
  assert.equal((html.match(/<ul/g) || []).length, 1, 'one list, not the old and the new');
  const items = itemsOf(html);
  assert.deepEqual(items.map(text), ['بند يبقى كما هو', 'بند سيُحذف في النسخة التالية', 'بند آخر يبقى', 'بند أُضيف في النسخة الثانية']);
  // البند المحذوف في مكانه، كله محذوف، بلا رقم سطر في الملف الجديد
  assert.match(items[1], /class="[^"]*diff-removed/);
  assert.match(items[1], /<del class="diff-del">بند سيُحذف في النسخة التالية<\/del>/);
  assert.doesNotMatch(items[1], /data-line/);
  // البند المضاف كله مضاف، برقم سطره
  assert.match(items[3], /class="[^"]*diff-added/);
  assert.match(items[3], /<ins class="diff-ins">بند أُضيف في النسخة الثانية<\/ins>/);
  assert.match(items[3], /data-line="2"/);
  // ما لم يتغيّر لا علامة فيه، والبند بعد المحذوف يحمل سطره في الملف الجديد
  for (const i of [0, 2]) assert.doesNotMatch(items[i], /<ins|<del|diff-/);
  assert.match(items[2], /data-line="1" data-line-end="2"/);
});

test('an item edited a little is one item with only its changed words marked', () => {
  const next = OLD_LIST.replace('سيُحذف في النسخة التالية', 'سيُحذف في النسخة الثالثة');
  const { html } = renderDiff(md(), OLD_LIST, next, { direction: 'rtl' });
  const items = itemsOf(html);
  assert.equal(items.length, 3);
  assert.match(items[1], /class="[^"]*diff-mod/);
  assert.match(items[1], /<del class="diff-del">التالية<\/del><ins class="diff-ins">الثالثة<\/ins>/);
  assert.doesNotMatch(items[1], /<del class="diff-del">بند/);
});

test('an item replaced by one not like it shows the new item and the old one under it', () => {
  const next = OLD_LIST.replace('بند سيُحذف في النسخة التالية', 'شيء مختلف تماماً');
  const { html } = renderDiff(md(), OLD_LIST, next, { direction: 'rtl' });
  const items = itemsOf(html);
  assert.deepEqual(items.map(text), ['بند يبقى كما هو', 'شيء مختلف تماماً', 'بند سيُحذف في النسخة التالية', 'بند آخر يبقى']);
  assert.match(items[1], /diff-added/);
  assert.match(items[2], /diff-removed/);
});

test('a numbered list keeps the new numbers, and a removed item its old number', () => {
  const { html } = renderDiff(md(), '1. a\n2. b\n3. c\n', '1. a\n2. c\n3. d new\n', {});
  const items = itemsOf(html);
  assert.deepEqual(items.map((i) => /value="(\d+)"/.exec(i)?.[1]), ['1', '2', '2', '3']);
  assert.match(items[1], /diff-removed/);
  assert.match(items[3], /diff-added/);
  assert.equal((html.match(/<ol/g) || []).length, 1);
});

test('an item with a list inside it: its nested items stay nested and only the changed word is marked', () => {
  const o = '- item\n  - nested a\n  - nested b\n- last\n';
  const n = '- item\n  - nested a\n  - nested c\n- last\n';
  const { html } = renderDiff(md(), o, n, {});
  assert.equal((html.match(/<ul/g) || []).length, 2, 'the list and its nested list');
  assert.match(html, /<li[^>]*diff-mod[^>]*>item\s*<ul/);
  assert.match(html, /nested <del class="diff-del">b<\/del><ins class="diff-ins">c<\/ins>/);
  // البند المتداخل يحمل سطره في الملف الجديد
  assert.match(html, /<li[^>]*data-line="2" data-line-end="3"[^>]*>nested/);
});

test('a task checked: the new side shows it checked, the old side unchecked', () => {
  const o = '- [ ] task one\n- other\n';
  const n = '- [x] task one\n- other\n';
  const inline = renderDiff(md(), o, n, {}).html;
  assert.match(itemsOf(inline)[0], /diff-mod/);
  assert.match(itemsOf(inline)[0], /checked/);
  const split = renderDiff(md(), o, n, {}, 'word', 'split').html;
  const [oldSide, newSide] = split.split('<div class="sbs-new');
  assert.doesNotMatch(itemsOf(oldSide)[0], /checked/);
  assert.match(itemsOf(newSide)[0], /checked/);
});

test('bullets written with another sign are the same items', () => {
  const { html } = renderDiff(md(), '- one\n- two\n', '* one\n* two\n* three\n', {});
  const items = itemsOf(html);
  assert.equal(items.length, 3);
  assert.equal(items.filter((i) => /diff-/.test(i)).length, 1, 'only the added item is marked');
  assert.equal((html.match(/<ul/g) || []).length, 1);
});

test('a loose list stays loose, its items as paragraphs', () => {
  const { html } = renderDiff(md(), '- one\n\n- two\n', '- one\n\n- two\n\n- three\n', {});
  assert.equal((html.match(/<li[^>]*>\s*<p/g) || []).length, 3);
});

test('side by side: the removed item only on the old side, the added only on the new', () => {
  const { html } = renderDiff(md(), OLD_LIST, NEW_LIST, { direction: 'rtl' }, 'word', 'split');
  const [oldSide, newSide] = html.split('<div class="sbs-new');
  assert.deepEqual(itemsOf(oldSide).map(text), ['بند يبقى كما هو', 'بند سيُحذف في النسخة التالية', 'بند آخر يبقى']);
  assert.deepEqual(itemsOf(newSide).map(text), ['بند يبقى كما هو', 'بند آخر يبقى', 'بند أُضيف في النسخة الثانية']);
  assert.match(itemsOf(oldSide)[1], /diff-removed/);
  assert.match(itemsOf(newSide)[2], /diff-added/);
  assert.doesNotMatch(oldSide, /data-line=/, 'the old side has no line to comment on');
  assert.match(itemsOf(newSide)[2], /data-line="2"/);
});

test('with margin bars the items are barred and no words are marked', () => {
  const { html } = renderDiff(md(), OLD_LIST, NEW_LIST, { direction: 'rtl' }, 'block');
  assert.doesNotMatch(html, /<ins|<del/);
  const items = itemsOf(html);
  assert.equal(items.length, 4);
  assert.match(items[1], /diff-removed/);
  assert.match(items[3], /diff-added/);
});

test('an item holding a code fence is barred whole, its fence not broken by the marks', () => {
  const o = '- one\n';
  const n = '- one\n- code:\n\n  ```\n  x = 1\n  ```\n';
  const { html } = renderDiff(md(), o, n, {});
  assert.match(html, /<li[^>]*diff-added[^>]*>[\s\S]*<pre/);
  assert.doesNotMatch(html, /```/);
});

// ───────── الكتلة تُزاوَج بأشبه كتلة ─────────

test('likeness counts the words two texts share', () => {
  assert.equal(likeness('عنوان سيتغيّر اسمه', 'عنوان تغيّر اسمه'), 2 / 3);
  assert.equal(likeness('## فقرة ستُحذف', '## عنوان تغيّر اسمه'), 0, 'the heading signs are not words');
  assert.equal(likeness('', 'x'), 0);
});

test('a heading renamed after a removed section reads as renamed, and the section as removed', () => {
  const o = ['## فقرة ستُحذف', '', 'هذه الفقرة كلها ستُحذف في النسخة التالية.', '', '## عنوان سيتغيّر اسمه', '', 'نص تحت العنوان.', ''].join('\n');
  const n = ['## عنوان تغيّر اسمه', '', 'نص تحت العنوان.', ''].join('\n');
  for (const layout of ['inline', 'split'] as const) {
    const { html, stats } = renderDiff(md(), o, n, { direction: 'rtl' }, 'word', layout);
    assert.deepEqual(stats, { added: 0, removed: 2, modified: 1 }, layout);
    assert.match(html, /عنوان <del class="diff-del">سيتغيّر<\/del>/, `${layout}: the heading's changed word marked`);
    assert.doesNotMatch(html, /<del class="diff-del">فقرة/, `${layout}: the removed heading is not read as renamed`);
  }
});

test('a heading renamed with no word in common, alone in its place, still reads as renamed', () => {
  const { stats, html } = renderDiff(md(), '# Intro\n\ntext\n', '# Overview\n\ntext\n', {});
  assert.deepEqual(stats, { added: 0, removed: 0, modified: 1 });
  assert.match(html, /<del class="diff-del">Intro<\/del><ins class="diff-ins">Overview<\/ins>/);
});

test('pairs keep the order of both documents', () => {
  const side = (texts: string[]) => ({ keys: texts, texts, kinds: texts.map(() => 'p') });
  // «b» يشبه «b2» و«a» يشبه «a2» لكن بترتيب معكوس: لا يُزاوَج إلا ما لا يتقاطع
  const steps = alignSteps(side(['alpha one', 'beta two']), side(['beta two x', 'alpha one y']), false);
  const pairs = steps.filter((s) => s.kind === 'pair');
  assert.equal(pairs.length, 1);
  assert.equal(steps.length, 3);
});

// ───────── القائمة المتداخلة بنداً ببند إلى أي عمق، والسياج سطراً بسطر (P4.24) ─────────

const OLD_NESTED = [
  '- **المقارنة**',
  '  - بند فرعي لم يتغيّر',
  '  - **المقارنة جنباً إلى جنب** في الشاشة العريضة.',
  '- **السجلّ**',
  '  - بند فرعي آخر لم يتغيّر',
  '',
].join('\n');
const NEW_NESTED = [
  '- **المقارنة**',
  '  - بند فرعي لم يتغيّر',
  '  - **تصدير صفحة HTML** للمشاركة في ملف واحد.',
  '  - **المقارنة جنباً إلى جنب** في الشاشة العريضة. ومن القائمة أيضاً.',
  '- **السجلّ**',
  '  - بند فرعي آخر لم يتغيّر',
  '',
].join('\n');
/** البنود كلها (بالتداخل) بأصنافها وأول سطر من نصها. */
const allItems = (html: string) =>
  [...html.matchAll(/<li([^>]*)>([\s\S]*?)(?=<li|<\/li>|<ul|<ol)/g)].map((m) => ({
    cls: /diff-(removed|added|mod)/.exec(m[1])?.[1] ?? '',
    line: /data-line="(\d+)"/.exec(m[1])?.[1],
    text: text(m[2]),
    html: m[2],
  }));

test('a nested list is merged item by item: its unchanged sub-items show once, not the whole list twice', () => {
  const { html, stats } = renderDiff(md(), OLD_NESTED, NEW_NESTED, { direction: 'rtl' });
  assert.deepEqual(stats, { added: 0, removed: 0, modified: 1 });
  assert.doesNotMatch(html, /diff-modified-split/, 'not the old list then the new one');
  for (const t of ['بند فرعي لم يتغيّر', 'بند فرعي آخر لم يتغيّر', 'السجلّ']) assert.equal(html.split(t).length - 1, 1, `${t} once`);
  const items = allItems(html);
  assert.deepEqual(
    items.map((i) => [i.cls, i.line]),
    [
      ['mod', '0'],
      ['', '1'],
      ['added', '2'],
      ['mod', '3'],
      ['', '4'],
      ['', '5'],
    ],
  );
  // البند الفرعي المعدَّل: كلماته المضافة وحدها، وتنسيقه الغامق كما هو
  assert.match(items[3].html, /<strong>المقارنة جنباً إلى جنب<\/strong> في الشاشة العريضة\.\s*<ins class="diff-ins">ومن القائمة أيضاً\.<\/ins>/);
  assert.match(items[2].html, /<ins class="diff-ins"><strong>تصدير صفحة HTML<\/strong> للمشاركة في ملف واحد\.<\/ins>/);
});

test('an item whose text cannot be merged in the line shows its old text above, and its sub-items once under the new', () => {
  const { html } = renderDiff(md(), '- البحث في **الأسماء** والنصوص\n  - فرعي يبقى\n', '- **البحث في الأسماء** والنصوص\n  - فرعي يبقى\n', {});
  assert.doesNotMatch(html, /diff-modified-split/);
  assert.equal(html.split('فرعي يبقى').length - 1, 1, 'the sub-item once');
  const items = allItems(html);
  assert.deepEqual(
    items.map((i) => [i.cls, i.text, i.line]),
    [
      ['removed', 'البحث في الأسماء والنصوص', undefined],
      ['mod', 'البحث في الأسماء والنصوص', '0'],
      ['', 'فرعي يبقى', '1'],
    ],
  );
  assert.match(items[0].html, /في <strong>الأسماء<\/strong>/, 'the old text in its own formatting');
  assert.match(items[1].html, /<strong>البحث في الأسماء<\/strong>/, 'the new text in its own formatting');
});

test('a changed code fence is compared line by line: unchanged lines once, the added and removed lines marked', () => {
  const fence = (lines: string[]) => ['# البناء', '', '```sh', ...lines, '```', ''].join('\n');
  // تعليقات الشيفرة وسوم (hljs-comment): دمج كلماته عبر الأسطر كان يكسرها فيُعرض السياج القديم ثم الجديد كاملين
  const old = fence(['./gradlew :app:assembleDebug        # يبني العارض ثم APK', './gradlew :core:test                # اختبارات طبقة git', 'npm test --old      # اختبارات العارض']);
  const neu = fence([
    './gradlew :app:assembleDebug        # يبني العارض ثم APK',
    './gradlew :core:test                # اختبارات طبقة git',
    './gradlew :desktop:run              # تطبيق سطح المكتب (يبني العارض أولاً)',
    'npm test --new      # اختبارات العارض',
  ]);
  const { html, stats } = renderDiff(md(), old, neu, {});
  assert.deepEqual(stats, { added: 0, removed: 0, modified: 1 });
  assert.doesNotMatch(html, /diff-modified-split/);
  assert.equal(html.split(':app:assembleDebug').length - 1, 1, 'an unchanged line once');
  assert.equal((html.match(/<pre/g) || []).length, 1, 'one code block');
  assert.match(text(html), /:desktop:run/);
  assert.match(html, /<ins class="diff-ins">\.\/gradlew :desktop:run/, 'the added line marked from its start');
  assert.match(html, /<del class="diff-del">old<\/del><ins class="diff-ins">new<\/ins>/, 'a changed line: its changed word');
  assert.match(html, /<pre[^>]*data-line="2" data-line-end="8"/, 'the lines of the new fence');
});

test('side by side, a nested list keeps its sub-items in place on each side', () => {
  const { html } = renderDiff(md(), OLD_NESTED, NEW_NESTED, { direction: 'rtl' }, 'word', 'split');
  assert.equal((html.match(/class="sbs-row/g) || []).length, 1, 'one row: the list');
  const [left, right] = html.split('<div class="sbs-new');
  assert.doesNotMatch(left, /تصدير صفحة/, 'the old side has no added sub-item');
  assert.match(right, /<li class="diff-added"[^>]*>|<li[^>]*diff-added/, 'the new side marks it added');
  for (const side of [left, right]) assert.equal(side.split('بند فرعي لم يتغيّر').length - 1, 1);
});
