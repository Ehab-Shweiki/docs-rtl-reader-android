import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRenderer } from '../src/core/renderer';
import { Block, innermostAt, nextBlock, trimBlock, within } from '../src/core/blocks';

const SRC = [
  '# عنوان', //            0
  '', //                   1
  'فقرة أولى', //          2
  'تكملتها', //            3
  '', //                   4
  '- بند أ', //            5
  '- بند ب', //            6
  '  - بند داخلي', //      7
  '', //                   8
  '```js', //              9
  'let x = 1;', //         10
  '```', //                11
  '', //                   12
  '| أ | ب |', //          13
  '|---|---|', //          14
  '| 1 | 2 |', //          15
].join('\n');

/** الكتل بترتيب المستند كما يقرؤها العارض من سمات العناصر. */
function blocksOf(html: string): (Block & { tag: string })[] {
  const out: (Block & { tag: string })[] = [];
  const re = /<(\w+)[^>]*?data-line="(\d+)"[^>]*?data-line-end="(\d+)"/g;
  for (let m = re.exec(html); m; m = re.exec(html)) out.push({ tag: m[1], start: Number(m[2]), end: Number(m[3]) });
  return out;
}

test('every block carries its first line and the line after its last', () => {
  const html = createRenderer({ allowHtml: true }).render(SRC, { direction: 'auto' });
  const blocks = blocksOf(html);
  const find = (tag: string, start: number) => blocks.find((b) => b.tag === tag && b.start === start);
  assert.deepEqual(find('h1', 0), { tag: 'h1', start: 0, end: 1 });
  assert.deepEqual(find('p', 2), { tag: 'p', start: 2, end: 4 });
  assert.deepEqual(find('li', 5), { tag: 'li', start: 5, end: 6 });
  // المحلّل يضمّ السطر الفارغ (8) إلى آخر بند: يقصّه trimBlock
  assert.deepEqual(find('li', 6), { tag: 'li', start: 6, end: 9 });
  assert.deepEqual(find('li', 7), { tag: 'li', start: 7, end: 9 });
  const lines = SRC.split('\n');
  assert.deepEqual(trimBlock(find('li', 7)!, lines), { start: 7, end: 8 });
  assert.deepEqual(trimBlock(find('li', 6)!, lines), { start: 6, end: 8 });
  assert.deepEqual(trimBlock(find('p', 2)!, lines), { start: 2, end: 4 });
  assert.deepEqual(trimBlock({ start: 4, end: 5 }, lines), { start: 4, end: 5 }); // لا تُقصّ إلى ما دون سطر واحد
  assert.deepEqual(trimBlock(find('pre', 9)!, undefined), { tag: 'pre', start: 9, end: 12 });
  assert.deepEqual(find('pre', 9), { tag: 'pre', start: 9, end: 12 });
  assert.deepEqual(find('tr', 15), { tag: 'tr', start: 15, end: 16 });
});

test('a tap picks the innermost block; extending adds the next one', () => {
  const html = createRenderer({ allowHtml: true }).render(SRC, { direction: 'auto' });
  const blocks = blocksOf(html);
  const at = (line: number) => blocks[innermostAt(blocks, line)];
  // السطر 7 داخل القائمة والبند ب والبند الداخلي: الأعمق هو البند الداخلي
  assert.deepEqual({ ...at(7) }, { tag: 'li', start: 7, end: 9 });
  assert.equal(at(3).tag, 'p');
  assert.equal(innermostAt(blocks, 4), -1); // سطر فارغ بين كتلتين
  assert.equal(innermostAt(blocks, 99), -1);

  // بعد الفقرة (تنتهي عند 4) تأتي القائمة وبندها الأول من السطر 5: يُختار البند لا القائمة كلها
  const next = blocks[nextBlock(blocks, 4)];
  assert.deepEqual({ ...next }, { tag: 'li', start: 5, end: 6 });
  assert.deepEqual({ ...blocks[nextBlock(blocks, 6)] }, { tag: 'li', start: 6, end: 9 });
  assert.equal(blocks[nextBlock(blocks, 8)].tag, 'pre');
  assert.equal(nextBlock(blocks, 16), -1);

  assert.equal(within({ start: 5, end: 6 }, 2, 6), true);
  assert.equal(within({ start: 5, end: 8 }, 2, 6), false);
});

test('blocks of a diff keep the line numbers of the new file', async () => {
  const { renderDiff } = await import('../src/core/diff');
  const md = createRenderer({ allowHtml: true });
  const oldText = 'أ\n\nب\n\nج\n';
  const newText = 'أ\n\nجديد\n\nب معدّل\n\nج\n';
  const { html } = renderDiff(md, oldText, newText, { direction: 'auto' }, 'word');
  const p = blocksOf(html).filter((b) => b.tag === 'p');
  assert.deepEqual(p.map((b) => [b.start, b.end]), [[0, 1], [2, 3], [4, 5], [6, 7]]);
});
