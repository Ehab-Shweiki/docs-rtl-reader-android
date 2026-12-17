import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRenderer } from '../src/core/renderer';
import { renderDiff } from '../src/core/diff';

const md = () => createRenderer({ allowHtml: true });
const OLD = 'https://github.com/Ehab-Shweiki/docs-rtl-reader-android/blob/HEAD';
const NEW = 'https://github.com/Ehab-Shweiki/repo-lens-rtl/blob/HEAD';

// ───────── ما تغيّر مصدره ولم يتغيّر ما يُرى منه (P4.46) ─────────

test('a link whose address alone changed is not marked, and its new address is kept', () => {
  const o = ['# عنوان', '', `التفاصيل في [ADR-0011](${OLD}/docs/adr/0011-app-name.md).`, '', 'فقرة أخرى.', ''].join('\n');
  const n = o.replace(OLD, NEW);
  for (const layout of ['inline', 'under', 'split'] as const) {
    const { html, stats } = renderDiff(md(), o, n, { direction: 'rtl' }, 'word', layout);
    assert.deepEqual(stats, { added: 0, removed: 0, modified: 0, unseen: 1 }, layout);
    assert.doesNotMatch(html, /<ins|<del|diff-(?:added|removed|modified)|sbs-chg/, layout);
    assert.match(html, /repo-lens-rtl\/blob\/HEAD\/docs\/adr\/0011-app-name\.md/, layout);
    // جنباً إلى جنب: القديم بعنوانه القديم في جهته
    if (layout !== 'split') assert.doesNotMatch(html, /docs-rtl-reader-android/, layout);
  }
});

test('lines wrapped again, or one emphasis mark for another, are not changes', () => {
  const o = ['فقرة طويلة تُكتب على سطرين', 'ثم تُكمل هنا *بتأكيد*.', ''].join('\n');
  const n = ['فقرة طويلة تُكتب', 'على سطرين ثم تُكمل هنا _بتأكيد_.', ''].join('\n');
  const { html, stats } = renderDiff(md(), o, n, { direction: 'rtl' });
  assert.equal(stats.modified, 0);
  assert.equal(stats.unseen, 1);
  assert.doesNotMatch(html, /<ins|<del|diff-/);
});

test('in a list, an item whose link alone changed is not marked, and a changed item still is', () => {
  const o = ['- [الدليل](https://a.example/one) كما هو', '- بند تغيّر نصه', ''].join('\n');
  const n = ['- [الدليل](https://b.example/two) كما هو', '- بند تغيّر نصه كثيراً', ''].join('\n');
  const { html, stats } = renderDiff(md(), o, n, { direction: 'rtl' });
  assert.equal(stats.modified, 1);
  const items = html.match(/<li[^>]*>[\s\S]*?<\/li>/g) ?? [];
  assert.equal(items.length, 2);
  assert.doesNotMatch(items[0], /<ins|<del|diff-/);
  assert.match(items[0], /https:\/\/b\.example\/two/);
  assert.match(items[1], /<ins class="diff-ins">/);
});

test('a link whose words changed, or an image whose file changed, is still a change', () => {
  const words = renderDiff(md(), '[القديم](https://a.example)\n', '[الجديد](https://a.example)\n', { direction: 'rtl' });
  assert.equal(words.stats.modified, 1);
  assert.equal(words.stats.unseen, undefined);
  const image = renderDiff(md(), '![شكل](one.png)\n', '![شكل](two.png)\n', { direction: 'rtl' });
  assert.equal(image.stats.modified, 1);
});
