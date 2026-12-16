import { test } from 'node:test';
import assert from 'node:assert/strict';
import { needsFullMermaid } from '../src/viewer/rich';

// P4.30: النسخة الكاملة من Mermaid لا تُحمَّل إلا لمخطط يحتاجها

test('a mind map, an architecture diagram and an ELK flowchart need the full build', () => {
  assert.equal(needsFullMermaid('mindmap\n  root((العارض))\n    المخططات'), true);
  assert.equal(needsFullMermaid('architecture-beta\n  service db(database)[Database]'), true);
  assert.equal(needsFullMermaid('flowchart-elk TD\n  A --> B'), true);
  // بعد مسافات أول السطر وتعليقات Mermaid
  assert.equal(needsFullMermaid('\n%% خريطة المشروع\n  mindmap\n  root'), true);
});

test('the layout ELK chosen in the front matter or an init directive needs the full build', () => {
  assert.equal(needsFullMermaid('---\nconfig:\n  layout: elk\n---\nflowchart LR\n  A --> B'), true);
  assert.equal(needsFullMermaid("%%{init: {'layout': 'elk'}}%%\nflowchart LR\n  A --> B"), true);
  // ترويسة لا تختار ELK: النوع بعدها هو الذي يقرّر
  assert.equal(needsFullMermaid('---\ntitle: مخطط\n---\nflowchart LR\n  A --> B'), false);
  assert.equal(needsFullMermaid('---\ntitle: خريطة\n---\nmindmap\n  root'), true);
});

test('a formula inside a diagram needs the full build', () => {
  assert.equal(needsFullMermaid('flowchart LR\n  A["$$x^2$$"] --> B'), true);
  // علامة دولار واحدة ليست معادلة
  assert.equal(needsFullMermaid('flowchart LR\n  A["السعر $5"] --> B'), false);
});

test('every other diagram stays with the tiny build', () => {
  for (const src of [
    'flowchart LR\n  A --> B',
    'graph TD\n  A --> B',
    'sequenceDiagram\n  A->>B: hi',
    'pie\n  "a": 1',
    'kanban\n  todo[To do]',
    'treemap-beta\n  "a": 1',
    'venn-beta\n  set A',
    // كلمة تبدأ بـ mindmap ليست النوع نفسه
    'flowchart LR\n  mindmap --> B',
    '',
  ]) {
    assert.equal(needsFullMermaid(src), false, src);
  }
});
