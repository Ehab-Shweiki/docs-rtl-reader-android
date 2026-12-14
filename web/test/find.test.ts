import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createMatcher, FindOptions } from '../src/core/find';

/** كل التطابقات نصوصاً من السطر نفسه. */
const all = (line: string, q: string, o: FindOptions = {}): string[] => createMatcher(q, o).findAll(line).map(([a, b]) => line.slice(a, b));

test('every match, case ignored, as the search in files finds them', () => {
  assert.deepEqual(all('Hello hello HELLO', 'hello'), ['Hello', 'hello', 'HELLO']);
  assert.deepEqual(all('aaaa', 'aa'), ['aa', 'aa'], 'matches do not overlap');
  assert.deepEqual(all('nothing', 'x'), []);
  assert.equal(createMatcher('   ').empty, true);
});

test('Arabic diacritics and tatweel never matter, and the match keeps them', () => {
  assert.deepEqual(all('هذا الْكِتَابُ وذاك الكتاب', 'الكتاب'), ['الْكِتَابُ', 'الكتاب']);
  assert.deepEqual(all('الكـــتاب', 'الْكِتَاب'), ['الكـــتاب']);
});

test('match case, whole word and a regular expression, as in core', () => {
  assert.deepEqual(all('hello Hello', 'Hello', { matchCase: true }), ['Hello']);
  assert.deepEqual(all('concatcat cat (cat) cat_x', 'cat', { wholeWord: true }), ['cat', 'cat']);
  assert.deepEqual(all('الكتاب كتابٌ', 'كتاب', { wholeWord: true }), ['كتابٌ']);
  assert.deepEqual(all('took 120 ms, then 7 ms', '\\d+ ms', { regex: true }), ['120 ms', '7 ms']);
  assert.deepEqual(all('an ERROR and an error', 'error', { regex: true, matchCase: true }), ['error']);
  assert.deepEqual(all('هذا الْكِتَابُ والمكتبة', 'ال(كتاب|مكتبة)', { regex: true }), ['الْكِتَابُ', 'المكتبة']);
  assert.deepEqual(all('abc xx', 'x*', { regex: true }), ['xx'], 'an empty match is skipped');
  assert.deepEqual(all('a.c abc', 'a.c'), ['a.c'], 'without regex a dot is a dot');
});

test('an invalid expression says why and finds nothing; a lenient one still works', () => {
  const m = createMatcher('a(b', { regex: true });
  assert.ok(m.error);
  assert.equal(m.empty, true);
  assert.deepEqual(m.findAll('a(b'), []);
  // \- خارج الأقواس يرفضه وضع u ويقبله الوضع العادي (كما يقبله Java)
  assert.deepEqual(all('a-b', 'a\\-b', { regex: true }), ['a-b']);
});

test('a limit stops early', () => {
  assert.equal(createMatcher('a').findAll('aaaaa', 3).length, 3);
});
