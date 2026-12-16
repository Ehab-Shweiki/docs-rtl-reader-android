import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRenderer } from '../src/core/renderer';
import { renderDiff } from '../src/core/diff';

// P4.29: المقارنة الموحّدة «تحت السطر»: القديم ثم الجديد تحته مباشرة، سطراً بسطر وبنداً ببند وصفاً بصف

const md = () => createRenderer({ allowHtml: true });
const text = (h: string) => h.replace(/<[^>]*>/g, '').replace(/\s+/g, ' ').trim();
const itemsOf = (html = ''): string[] => html.match(/<li[^>]*>[\s\S]*?<\/li>/g) ?? [];

test('a changed paragraph is the old one, then the new one right under it, each with its own changed words', () => {
  const oldText = 'مقدمة لا تتغيّر.\n\nهذا نص **قديم** في الفقرة.\n';
  const newText = 'مقدمة لا تتغيّر.\n\nهذا نص **جديد** في الفقرة.\n';
  const inline = renderDiff(md(), oldText, newText, { direction: 'rtl' }, 'word', 'inline').html;
  const { html, stats } = renderDiff(md(), oldText, newText, { direction: 'rtl' }, 'word', 'under');
  assert.deepEqual(stats, { added: 0, removed: 0, modified: 1 });
  // في السطر: فقرة واحدة فيها المحذوف والمضاف معاً
  assert.doesNotMatch(inline, /diff-modified-split/);
  // تحته: القديمة في كتلة المحذوف، والجديدة تحتها في كتلة المضاف
  const block = /<div class="diff-block diff-modified diff-modified-split"[^>]*>([\s\S]*)<\/div>/.exec(html)?.[1] ?? '';
  const [old, neu] = [/<div class="diff-removed">([\s\S]*?)<\/div>/.exec(block)?.[1] ?? '', /<div class="diff-added">([\s\S]*?)<\/div>/.exec(block)?.[1] ?? ''];
  assert.equal(text(old), 'هذا نص قديم في الفقرة.');
  assert.match(old, /<del class="diff-del">قديم<\/del>/);
  assert.doesNotMatch(old, /<ins/);
  assert.equal(text(neu), 'هذا نص جديد في الفقرة.');
  assert.match(neu, /<ins class="diff-ins">جديد<\/ins>/);
  assert.doesNotMatch(neu, /<del/);
  assert.ok(block.indexOf('diff-removed') < block.indexOf('diff-added'), 'the old one first');
  // الجديدة وحدها تحمل سطرها في الملف
  assert.match(neu, /data-line="2"/);
  assert.doesNotMatch(old, /data-line/);
});

test('a changed list item is the old item, then the new item under it; unchanged items once', () => {
  const oldText = ['- بند يبقى', '- بند فيه كلمة قديمة', '  - فرع لا يتغيّر', '- بند آخر يبقى', ''].join('\n');
  const newText = ['- بند يبقى', '- بند فيه كلمة جديدة', '  - فرع لا يتغيّر', '- بند آخر يبقى', ''].join('\n');
  const { html } = renderDiff(md(), oldText, newText, { direction: 'rtl' }, 'word', 'under');
  assert.equal((html.match(/<ul/g) || []).length, 2, 'one list and its branch, not the old and the new lists');
  const top = itemsOf(html).map(text);
  assert.deepEqual(top.filter((t) => t.startsWith('بند فيه')).length, 2, 'the changed item twice: old then new');
  const flat = text(html);
  assert.ok(flat.indexOf('كلمة قديمة') < flat.indexOf('كلمة جديدة'), 'old above new');
  assert.equal(flat.split('بند يبقى').length - 1, 1, 'an unchanged item once');
  assert.equal(flat.split('فرع لا يتغيّر').length - 1, 1, 'its unchanged branch once, under the new item');
  assert.match(html, /<li[^>]*class="[^"]*diff-removed[^"]*"[^>]*>[^]*?<del class="diff-del">قديمة<\/del>/);
  assert.match(html, /<ins class="diff-ins">جديدة<\/ins>/);
  // البند المعدَّل في السطر كان بنداً واحداً
  const inline = renderDiff(md(), oldText, newText, { direction: 'rtl' }, 'word', 'inline').html;
  assert.equal(text(inline).split('بند فيه').length - 1, 1);
});

test('a changed table row is the old row, then the new row under it; the others once', () => {
  const oldText = ['| البند | القيمة |', '|---|---|', '| أ | 1 |', '| ب | 2 |', '| ج | 3 |', ''].join('\n');
  const newText = ['| البند | القيمة |', '|---|---|', '| أ | 1 |', '| ب | 20 |', '| ج | 3 |', ''].join('\n');
  const { html } = renderDiff(md(), oldText, newText, { direction: 'rtl' }, 'word', 'under');
  const rows = html.match(/<tr[^>]*>[\s\S]*?<\/tr>/g) ?? [];
  assert.deepEqual(rows.map(text), ['البند القيمة', 'أ 1', 'ب 2', 'ب 20', 'ج 3']);
  assert.match(rows[2], /class="[^"]*diff-removed/);
  assert.match(rows[3], /class="[^"]*diff-added/);
  assert.match(rows[3], /data-line="3"/);
  const inline = renderDiff(md(), oldText, newText, { direction: 'rtl' }, 'word', 'inline').html;
  assert.equal((inline.match(/<tr/g) || []).length, 4, 'in the line: one row for the changed one');
});

test('a changed line of code is the old line, then the new line under it', () => {
  const oldText = ['```kotlin', 'val a = 1', 'val b = 2', '```', ''].join('\n');
  const newText = ['```kotlin', 'val a = 1', 'val b = 3', '```', ''].join('\n');
  const { html } = renderDiff(md(), oldText, newText, { direction: 'ltr' }, 'word', 'under');
  const code = text(html);
  assert.ok(code.indexOf('val b = 2') >= 0 && code.indexOf('val b = 2') < code.indexOf('val b = 3'), code);
  assert.equal(code.split('val a = 1').length - 1, 1, 'an unchanged line once');
  // القديم كله محذوف (بتلوين الشيفرة داخله)، وفي الجديد ما تغيّر وحده
  assert.equal(text(/<del class="diff-del">([\s\S]*?)<\/del>/.exec(html)?.[1] ?? ''), 'val b = 2');
  assert.equal(text(/<ins class="diff-ins">([\s\S]*?)<\/ins>/.exec(html)?.[1] ?? ''), '3');
});

test('added and removed blocks, and the side by side layout, are the same as before', () => {
  const oldText = 'فقرة تبقى.\n\nفقرة تُحذف كلها.\n';
  const newText = 'فقرة تبقى.\n\nفقرة جديدة كلها هنا.\n\nوأخرى أيضاً.\n';
  const a = renderDiff(md(), oldText, newText, { direction: 'rtl' }, 'word', 'inline');
  const b = renderDiff(md(), oldText, newText, { direction: 'rtl' }, 'word', 'under');
  assert.deepEqual(b.stats, a.stats);
  // الشكل لا يبقى بعد الرسم: المقارنة التالية في السطر كما كانت
  const after = renderDiff(md(), 'هذا نص **قديم**.\n', 'هذا نص **جديد**.\n', { direction: 'rtl' });
  assert.doesNotMatch(after.html, /diff-modified-split/);
});
