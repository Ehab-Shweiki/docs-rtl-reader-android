import { test } from 'node:test';
import assert from 'node:assert/strict';
import { findNote, foldPhrase, foldText, likeness, occurrenceNear, occurrences } from '../src/core/notes';

test('a phrase is read as shown: spaces run together, no diacritics or tatweel', () => {
  assert.equal(foldPhrase('  الكلمة \n  الْمُهِمّة  '), 'الكلمة المهمة');
  const f = foldText('أ  بـــ\nج');
  assert.equal(f.text, 'أ ب ج');
  // كل حرف مطويّ يشير إلى موضعه في الأصل
  assert.deepEqual(f.map, [0, 1, 3, 7, 8]);
});

test('which of a repeated phrase was highlighted, from where the selection started', () => {
  const text = 'كلمة مهمة وكلمة مهمة أخرى';
  assert.deepEqual(occurrences(text, 'كلمة مهمة'), [0, 11]);
  assert.equal(occurrenceNear(text, 'كلمة مهمة', 0), 0);
  assert.equal(occurrenceNear(text, 'كلمة مهمة', 12), 1);
  assert.equal(occurrenceNear(text, 'كلمة مهمة', 10), 1);
  assert.deepEqual(occurrences(text, ''), []);
});

test('likeness counts the words two texts share', () => {
  assert.equal(likeness('فقرة أولى', 'فقرة أولى'), 1);
  assert.equal(likeness('a b c d', 'e f g h'), 0);
  const changed = likeness('فقرة ستتغيّر: النص القديم هنا، والعبارة الباقية فيها.', 'فقرة تغيّرت: النص الجديد هنا، والعبارة الباقية فيها.');
  assert.ok(changed >= 0.7 && changed < 1, String(changed));
  assert.equal(likeness('', ''), 1);
  assert.equal(likeness('', 'x'), 0);
});

const note = (phrase: string, context: string, occurrence = 0) => ({ phrase, context, occurrence });

test('a note on an element as it was: the same occurrence of its phrase', () => {
  const text = 'فقرة ثابتة فيها كلمة مهمة وكلمة مهمة أخرى.';
  const hit = findNote(['عنوان', text], note('كلمة مهمة', text, 1))!;
  assert.equal(hit.index, 1);
  assert.equal(hit.unchanged, true);
  assert.equal(text.slice(...hit.range!), 'كلمة مهمة');
  assert.equal(hit.range![0], text.lastIndexOf('كلمة مهمة'));
});

test('the phrase is found across formatting and diacritics, and its range is in the text as shown', () => {
  const shown = 'الكتاب  الْأَوَّل هنا';
  const hit = findNote([shown], note('الكتاب الأول', 'الكتاب الأول هنا'))!;
  assert.equal(shown.slice(...hit.range!), 'الكتاب  الْأَوَّل');
  // النص المعروض فيه تشكيل لم يكن: يبقى «كما كان» بعد الطيّ
  assert.equal(hit.unchanged, true);
});

test('an element that changed but kept the phrase; an element like what it was; nothing left', () => {
  const was = 'فقرة ستتغيّر: النص القديم هنا، والعبارة الباقية فيها.';
  const now = 'فقرة تغيّرت: النص الجديد هنا، والعبارة الباقية فيها.';
  const kept = findNote([now], note('والعبارة الباقية فيها', was))!;
  assert.equal(kept.unchanged, false);
  assert.equal(now.slice(...kept.range!), 'والعبارة الباقية فيها');
  // العبارة لم تبقَ، والعنصر يشبه ما كان: الملاحظة عليه كله
  assert.deepEqual(findNote([now], note('النص القديم', was)), { index: 0, unchanged: false });
  // أو العبارة وحدها: لا شيء
  assert.equal(findNote([now], note('النص القديم', was), false), undefined);
  // لا العبارة ولا عنصر يشبهه
  assert.equal(findNote([now, 'فقرة أخيرة.'], note('عبارتها الخاصة', 'فقرة ستُحذف كلها مع عبارتها الخاصة.')), undefined);
});

test('a phrase in two elements goes to the one most like what it was on; a lost occurrence takes the last', () => {
  const a = 'مقدّمة فيها العبارة نفسها.';
  const b = 'فقرة الملاحظة وفيها العبارة نفسها أيضاً.';
  assert.equal(findNote([a, b], note('العبارة نفسها', b))!.index, 1);
  const hit = findNote(['العبارة نفسها مرة واحدة'], note('العبارة نفسها', 'العبارة نفسها ثم العبارة نفسها', 1))!;
  assert.equal(hit.range![0], 0);
});
