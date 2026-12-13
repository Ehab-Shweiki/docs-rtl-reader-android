import { test } from 'node:test';
import assert from 'node:assert/strict';
import { capWidths, fitColumns, fitTarget, stepWidth, clampWidth } from '../src/core/tables';

const round = (a: number[] | undefined): number[] | undefined => a?.map((x) => Math.round(x));
const total = (a: number[] | undefined): number => Math.round((a ?? []).reduce((s, x) => s + x, 0));

test('the widest column is cut first, down to the next one, then both together', () => {
  // 400 + 200 + 100 = 700 → 500: الأول وحده ينزل إلى 200 (المجموع 500)
  assert.deepEqual(round(capWidths([400, 200, 100], [0, 0, 0], 500)), [200, 200, 100]);
  // إلى 400: الأول والثاني معاً إلى 150، والقصير لا يُمس
  assert.deepEqual(round(capWidths([400, 200, 100], [0, 0, 0], 400)), [150, 150, 100]);
  // إلى 240: الثلاثة معاً
  assert.deepEqual(round(capWidths([400, 200, 100], [0, 0, 0], 240)), [80, 80, 80]);
});

test('no column goes under its own minimum; the rest give more', () => {
  assert.deepEqual(round(capWidths([400, 200, 100], [0, 180, 0], 400)), [120, 180, 100]);
  // الحدود الدنيا وحدها أكبر من الهدف: تُعاد كما هي
  assert.deepEqual(capWidths([400, 200], [300, 150], 300), [300, 150]);
  // جدول يتسع: لا تغيير
  assert.deepEqual(capWidths([100, 50], [0, 0], 400), [100, 50]);
});

test('a table that fits keeps its natural widths', () => {
  const r = fitColumns([{ natural: 100, min: 60 }, { natural: 80, min: 40 }], { target: 300, floor: 64 });
  assert.deepEqual(r, { breakWords: false, fits: true });
});

test('words are kept whole when that is enough', () => {
  const cols = [{ natural: 70, min: 70 }, { natural: 520, min: 115 }, { natural: 300, min: 300 }];
  const r = fitColumns(cols, { target: 500, floor: 64 });
  assert.equal(r.fits, true);
  assert.equal(r.breakWords, false);
  assert.equal(total(r.widths), 500);
  // العمود الطويل وحده يقصر، والقصيران على حالهما
  assert.deepEqual(round(r.widths), [70, 130, 300]);
});

test('long words are broken when the width needs it, the longest columns first', () => {
  // كما في هاتف بعرض 328: مسار طويل لا ينكسر إلا بكسر الكلمة
  const cols = [{ natural: 70, min: 70 }, { natural: 520, min: 115 }, { natural: 300, min: 300 }];
  const r = fitColumns(cols, { target: 328, floor: 64 });
  assert.equal(r.fits, true);
  assert.equal(r.breakWords, true);
  assert.equal(total(r.widths), 328);
  assert.deepEqual(round(r.widths), [70, 129, 129]);
});

test('a table too wide even at the floor keeps the floor and scrolls', () => {
  const cols = Array.from({ length: 8 }, () => ({ natural: 200, min: 120 }));
  const r = fitColumns(cols, { target: 328, floor: 64 });
  assert.equal(r.fits, false);
  assert.deepEqual(r.widths, Array(8).fill(64));
});

test('a width fixed by the user is kept, the other columns share what is left', () => {
  const cols = [{ natural: 70, min: 70 }, { natural: 520, min: 115 }, { natural: 300, min: 120 }];
  const r = fitColumns(cols, { target: 500, floor: 64, fixed: [undefined, 300, undefined] });
  assert.equal(r.widths![1], 300);
  assert.equal(total(r.widths), 500);
  assert.deepEqual(round(r.widths), [70, 300, 130]);
  // بلا ملاءمة: العمود المثبّت وحده يتغيّر
  const off = fitColumns(cols, { target: Infinity, floor: 64, fixed: [undefined, 90, undefined] });
  assert.deepEqual(off.widths, [70, 90, 300]);
  assert.equal(off.breakWords, true, '90 is narrower than the longest word of the column (115)');
});

test('the target follows the chosen fit', () => {
  assert.equal(fitTarget(328, 'off', 1.5), Infinity);
  assert.equal(fitTarget(328, 'screen', 1.5), 328);
  assert.equal(fitTarget(328, 'factor', 1.5), 492);
  assert.equal(fitTarget(328, 'factor', 0.5), 328);
  assert.equal(fitTarget(0, 'screen', 1), Infinity, 'a hidden table is left alone');
});

test('a step is a tenth of the width, at least one font size, within bounds', () => {
  assert.equal(stepWidth(300, 1, 16), 330);
  assert.equal(stepWidth(100, -1, 16), 84);
  assert.equal(stepWidth(40, -1, 16), 32, 'not under two font sizes');
  assert.equal(clampWidth(10_000, 16), 1920);
});
