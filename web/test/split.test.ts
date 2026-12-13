import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRenderer } from '../src/core/renderer';
import { markSide, renderDiff } from '../src/core/diff';
import { renderCodeDiff } from '../src/core/code';

const md = () => createRenderer({ allowHtml: true });
const MARK = /[-]/g;
/** الصفوف بجهتيها: نص كل جهة كما يُعرض، وهل هي فارغة. */
function rowsOf(html: string): { kind: string; old: string; new: string; oldVoid: boolean; newVoid: boolean; oldHtml: string; newHtml: string }[] {
  const out = [];
  const re = /<div class="sbs-row[^"]*" data-diff="(\w+)"[^>]*><div class="sbs-old([^"]*)">([\s\S]*?)<\/div><div class="sbs-new([^"]*)">([\s\S]*?)<\/div><\/div>/g;
  for (let m = re.exec(html); m; m = re.exec(html)) {
    const t = (h: string) => h.replace(/<[^>]*>/g, '').replace(/\s+/g, ' ').trim();
    out.push({ kind: m[1], oldVoid: m[2].includes('sbs-void'), old: t(m[3]), oldHtml: m[3], newVoid: m[4].includes('sbs-void'), new: t(m[5]), newHtml: m[5] });
  }
  return out;
}

const OLD = ['# الدليل', '', 'الفقرة الأولى كما كانت.', '', 'فقرة ستُحذف.', '', '| الاسم | الدور |', '| --- | --- |', '| أحمد | مطوّر |', '| سلمى | مصممة |', ''].join('\n');
const NEW = ['# الدليل', '', 'الفقرة الأولى بعد التعديل.', '', '| الاسم | الدور |', '| --- | --- |', '| أحمد | مطوّر أول |', '| خالد | مدير |', '', 'فقرة جديدة.', ''].join('\n');

test('each side keeps its own text exactly, with only its own changes marked', () => {
  const o = 'الفقرة الأولى كما كانت.\n- بند';
  const n = 'الفقرة الأولى بعد التعديل.\n- بند\n- بند ثانٍ';
  const left = markSide(o, n, 'old');
  const right = markSide(o, n, 'new');
  assert.equal(left.replace(MARK, ''), o);
  assert.equal(right.replace(MARK, ''), n);
  assert.doesNotMatch(left, /[]/, 'no insertion marks on the old side');
  assert.doesNotMatch(right, /[]/, 'no deletion marks on the new side');
});

test('side by side: one row per block, the old on one side and the new on the other', () => {
  const inline = renderDiff(md(), OLD, NEW, { direction: 'rtl' });
  const { html, stats } = renderDiff(md(), OLD, NEW, { direction: 'rtl' }, 'word', 'split');
  assert.deepEqual(stats, inline.stats, 'the same changes are counted');
  const rows = rowsOf(html);
  assert.deepEqual(rows.map((r) => r.kind), ['eq', 'modified', 'removed', 'modified', 'added']);
  // كتلة لم تتغيّر: الجهتان سواء
  assert.equal(rows[0].old, 'الدليل');
  assert.equal(rows[0].new, 'الدليل');
  // فقرة معدّلة: المحذوف في القديمة وحدها، والمضاف في الجديدة وحدها
  assert.match(rows[1].oldHtml, /<del class="diff-del">كما كانت<\/del>/);
  assert.doesNotMatch(rows[1].oldHtml, /<ins/);
  assert.match(rows[1].newHtml, /<ins class="diff-ins">بعد التعديل<\/ins>/);
  assert.doesNotMatch(rows[1].newHtml, /<del/);
  // المحذوفة: جهة جديدة فارغة. المضافة: جهة قديمة فارغة
  assert.equal(rows[2].old, 'فقرة ستُحذف.');
  assert.ok(rows[2].newVoid);
  assert.ok(rows[4].oldVoid);
  assert.equal(rows[4].new, 'فقرة جديدة.');
});

test('only the new side carries source lines, so only it can be picked for a comment', () => {
  const { html } = renderDiff(md(), OLD, NEW, { direction: 'rtl' }, 'word', 'split');
  for (const r of rowsOf(html)) {
    assert.doesNotMatch(r.oldHtml, /data-line=/, `old side of a ${r.kind} row`);
    if (!r.newVoid) assert.match(r.newHtml, /data-line=/, `new side of a ${r.kind} row`);
  }
});

test('a changed table is two tables: the removed row on the old side, the added on the new', () => {
  const rows = rowsOf(renderDiff(md(), OLD, NEW, { direction: 'rtl' }, 'word', 'split').html);
  const t = rows[3];
  assert.match(t.oldHtml, /<tr[^>]*class="[^"]*diff-removed"[^>]*>[\s\S]*?سلمى/);
  assert.doesNotMatch(t.oldHtml, /خالد/);
  assert.match(t.newHtml, /<tr[^>]*class="[^"]*diff-added"[^>]*>[\s\S]*?خالد/);
  assert.doesNotMatch(t.newHtml, /سلمى/);
  // الصف المعدَّل في الجهتين، والكلمة المضافة في الجديدة وحدها
  assert.match(t.newHtml, /<ins class="diff-ins">أول<\/ins>/);
  assert.doesNotMatch(t.oldHtml, /<ins|أول/);
});

test('a code diff side by side: a changed line and its new form in one row, an added line beside an empty cell', () => {
  const oldCode = ['a', 'b', 'val x = 1', 'c', ''].join('\n');
  const newCode = ['a', 'b', 'val x = 2', 'c', 'd', ''].join('\n');
  const unified = renderCodeDiff(oldCode, newCode, 'x.kt');
  const { html, stats } = renderCodeDiff(oldCode, newCode, 'x.kt', { split: true });
  assert.deepEqual(stats, unified.stats);
  assert.match(html, /class="code code-diff code-split"/);
  const rows = html.match(/<tr[^>]*>[\s\S]*?<\/tr>/g)!;
  const changed = rows.find((r) => r.includes('x-del'))!;
  assert.match(changed, /x-ins/, 'the old and the new line are in the same row');
  assert.match(changed, /data-n="3"[\s\S]*data-n="3"/);
  const added = rows.find((r) => r.includes('>d<') || /data-n="5"/.test(r))!;
  assert.match(added, /class="src void"/);
  assert.match(added, /data-line="4"/);
  // سطر محذوف بلا مقابل: لا يُختار للتعليق
  const del = renderCodeDiff('a\nb\n', 'a\n', 'x.kt', { split: true }).html.match(/<tr[^>]*>[\s\S]*?<\/tr>/g)!.find((r) => r.includes('del'))!;
  assert.doesNotMatch(del.match(/<tr[^>]*>/)![0], /data-line/);
});

test('unchanged lines far from a change are folded across all four columns', () => {
  const lines = Array.from({ length: 30 }, (_, i) => `line ${i}`);
  const changed = lines.map((l, i) => (i === 15 ? 'changed' : l));
  const { html } = renderCodeDiff(lines.join('\n'), changed.join('\n'), 'x.txt', { split: true });
  assert.equal((html.match(/<tr class="fold"[^>]*><td colspan="4">/g) || []).length, 2);
});
