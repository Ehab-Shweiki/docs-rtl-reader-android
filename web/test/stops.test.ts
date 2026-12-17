import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ChangeMark, groupStops, nextStop, stopAt, stripDots } from '../src/core/stops';

const m = (index: number, top: number, kind: ChangeMark['kind'], bottom = top + 20): ChangeMark => ({ index, top, bottom, kind });

test('changes that start on one line are one stop, in the order of the page', () => {
  // الكلمة المحذوفة والمضافة مكانها على سطر واحد، وجهتا المقارنة جنباً إلى جنب على ارتفاع واحد
  const stops = groupStops([m(0, 300, 'del'), m(1, 302, 'add'), m(2, 100, 'add', 400), m(3, 900, 'del'), m(4, 903, 'del')]);
  assert.deepEqual(
    stops.map((s) => [s.top, s.bottom, s.kind, s.members]),
    [
      [100, 400, 'add', [2]],
      [300, 322, 'mod', [0, 1]],
      [900, 923, 'del', [3, 4]],
    ],
  );
});

test('the next stop follows the current one and wraps; without one it starts from the top of the view', () => {
  const stops = groupStops([m(0, 100, 'add'), m(1, 500, 'del'), m(2, 900, 'mod')]);
  assert.equal(nextStop(stops, 0, 1, 0), 1);
  assert.equal(nextStop(stops, 2, 1, 0), 0, 'after the last, the first');
  assert.equal(nextStop(stops, 0, -1, 0), 2, 'before the first, the last');
  // أول مرة، أو بعد أن مرّر المستخدم: التالي أول تغيير من أعلى ما يُرى، والسابق آخر تغيير قبله
  assert.equal(nextStop(stops, -1, 1, 0), 0);
  assert.equal(nextStop(stops, -1, -1, 0), 2);
  assert.equal(nextStop(stops, -1, 1, 450), 1);
  assert.equal(nextStop(stops, -1, -1, 450), 0);
  assert.equal(nextStop(stops, -1, 1, 950), 0, 'nothing below: back to the first');
  assert.equal(nextStop([], -1, 1, 0), -1);
});

test('each stop is a dot in its place along the strip, at least a few pixels tall, one per pixel and kind', () => {
  const stops = groupStops([m(0, 0, 'add', 10), m(1, 5000, 'del', 7000), m(2, 9990, 'mod', 10000), m(3, 5004, 'del', 5020)]);
  const dots = stripDots(stops, 10000, 500);
  assert.deepEqual(
    dots.map((d) => [Math.round(d.top), Math.round(d.height), d.kind, d.stop]),
    [
      [0, 3, 'add', 0],
      [250, 100, 'del', 1],
      [497, 3, 'mod', 2],
    ],
  );
  // تغييران من نوع واحد في البكسل نفسه نقطة واحدة
  const close = groupStops([m(0, 1000, 'add'), m(1, 1010, 'add'), m(2, 1020, 'del')]);
  assert.deepEqual(stripDots(close, 100000, 500).map((d) => [d.kind, d.stop]), [['add', 0], ['del', 2]]);
  assert.deepEqual(stripDots([], 1000, 500), []);
});

test('a click anywhere on the strip goes to the nearest change (P5.10)', () => {
  const dots = [
    { top: 10, height: 3, kind: 'add' as const, stop: 0 },
    { top: 100, height: 20, kind: 'mod' as const, stop: 1 },
    { top: 300, height: 3, kind: 'del' as const, stop: 2 },
  ];
  assert.equal(stopAt(dots, 0), 0);
  assert.equal(stopAt(dots, 50), 0);
  assert.equal(stopAt(dots, 110), 1);
  assert.equal(stopAt(dots, 200), 1);
  assert.equal(stopAt(dots, 250), 2);
  assert.equal(stopAt(dots, 900), 2);
  assert.equal(stopAt([], 10), -1);
});
