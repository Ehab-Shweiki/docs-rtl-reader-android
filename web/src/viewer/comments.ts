/**
 * التعليقات داخل العارض: اختيار كتلة أو سطر باللمس في «وضع التعليق»، وتمييز الكتل التي عليها
 * تعليقات بشارة تُفتح باللمس. العارض يعرف السطور فقط؛ نص التعليق وحفظه عند التطبيق.
 */
import { Block, innermostAt, nextBlock, trimBlock, within } from '../core/blocks';

export interface CommentMark {
  id: string;
  /** سطور المصدر، تبدأ من 1 والنهاية داخلة. */
  line: number;
  lineEnd: number;
  /** نوع تعليق المستخدم (note, question, suggestion, error)، أو remote لنقاش قُرئ من GitHub. */
  type: string;
}

type Post = (msg: Record<string, unknown>) => void;

/**
 * يضع الشارة حيث تُرى: آخر سطر الفقرة أو البند، أو آخر خانة في سطر جدول أو شيفرة، أو بعد الكتلة
 * في سطر صنفه [rowClass]. للتعليقات وللملاحظات.
 */
export function placeBadge(el: HTMLElement, badge: HTMLElement, rowClass = 'cm-badge-row'): void {
  if (el.tagName === 'TR') {
    (el.lastElementChild ?? el).appendChild(badge);
  } else if (/^(P|H[1-6]|LI|TD|TH|DD|DT)$/.test(el.tagName)) {
    const nested = Array.from(el.children).find((c) => /^(UL|OL)$/.test(c.tagName));
    if (nested) el.insertBefore(badge, nested);
    else el.appendChild(badge);
  } else {
    const row = document.createElement('div');
    row.className = rowClass;
    row.appendChild(badge);
    el.parentNode?.insertBefore(row, el.nextSibling);
  }
}

export function createComments(content: HTMLElement, post: Post) {
  let mode = false;
  let anchor: Block | undefined;
  /** عناصر أخرى اختارها المستخدم للتعليق نفسه (قبل العنصر الجاري اختياره). */
  let extras: Block[] = [];
  /** نهايات التحديد المتتالية: «توسيع» يضيف نهاية، و«تقليص» يحذف الأخيرة. */
  let ends: number[] = [];
  /** سطور المصدر المعروض (لملفات Markdown): لقصّ الأسطر الفارغة من آخر الكتل. */
  let source: string[] | undefined;

  /** العناصر التي يُعلَّق عليها: لها سطور في النسخة المعروضة (لا الكتل المحذوفة في المقارنة). */
  function elements(): HTMLElement[] {
    return Array.from(content.querySelectorAll<HTMLElement>('[data-line]')).filter(
      (el) => !el.classList.contains('diff-block') && !el.closest('.diff-removed, .sbs-old'),
    );
  }

  function blockOf(el: HTMLElement): Block {
    const start = Number(el.dataset.line);
    const end = el.dataset.lineEnd ? Number(el.dataset.lineEnd) : start + 1;
    return trimBlock({ start, end }, source);
  }

  /** يلوّن العناصر الواقعة كلها داخل المدى، دون تكرار اللون على عنصر داخل عنصر ملوَّن. */
  function paint(cls: string, els: HTMLElement[], start: number, end: number): HTMLElement | undefined {
    let first: HTMLElement | undefined;
    for (const el of els) {
      if (!within(blockOf(el), start, end)) continue;
      if (el.parentElement?.closest(`.${cls}`)) continue;
      el.classList.add(cls);
      first ??= el;
    }
    return first;
  }

  function showSelection(): void {
    content.querySelectorAll('.cm-sel').forEach((e) => e.classList.remove('cm-sel'));
    const all: Block[] = [...extras, ...(anchor ? [{ start: anchor.start, end: ends[ends.length - 1] }] : [])].sort((a, b) => a.start - b.start);
    const els = elements();
    for (const b of all) paint('cm-sel', els, b.start, b.end);
    const [first, ...rest] = all;
    // الأول بترتيب المستند هو موضع التعليق، والبقية عناصره الأخرى. adding: ينتظر عنصراً جديداً
    post(first
      ? {
          type: 'select', line: first.start + 1, lineEnd: first.end,
          ...(rest.length ? { extras: rest.map((b) => ({ line: b.start + 1, lineEnd: b.end })) } : {}),
          ...(anchor ? {} : { adding: true }),
        }
      : { type: 'select', line: 0, lineEnd: 0 });
    reportText();
  }

  /** يبقي ما اختير ويطلب عنصراً آخر للتعليق نفسه. */
  function addSelection(): void {
    if (!anchor) return;
    extras.push({ start: anchor.start, end: ends[ends.length - 1] });
    anchor = undefined;
    ends = [];
    showSelection();
  }

  /**
   * يتراجع عن «إضافة عنصر»: آخر عنصر أُضيف يعود هو المختار الجاري، فيُوسَّع أو يُقلَّص كما كان.
   * يعمل ما دام التطبيق ينتظر عنصراً جديداً فقط.
   */
  function undoAdd(): void {
    if (anchor) return;
    const last = extras.pop();
    if (!last) return;
    anchor = last;
    ends = [last.end];
    showSelection();
  }

  /**
   * يزيل من التعليق عنصراً بسطوره كما أبلغ بها التطبيق ([line] من 1 و[lineEnd] داخلة): أحد العناصر الأخرى،
   * أو الجاري اختياره. إزالة الجاري تجعل آخر ما أُضيف هو الجاري فلا يبقى التطبيق منتظراً؛
   * ولا يبقى شيء مختاراً إن كان العنصر الوحيد. سطور لا تطابق عنصراً مختاراً لا تفعل شيئاً.
   */
  function removeElement(line: number, lineEnd: number): void {
    const start = line - 1;
    const i = extras.findIndex((b) => b.start === start && b.end === lineEnd);
    if (i >= 0) {
      extras.splice(i, 1);
    } else if (anchor && anchor.start === start && ends[ends.length - 1] === lineEnd) {
      anchor = undefined;
      ends = [];
      const last = extras.pop();
      if (last) {
        anchor = last;
        ends = [last.end];
      }
    } else {
      return;
    }
    showSelection();
  }

  /** النص الذي حدّده المستخدم بإصبعه داخل العناصر المختارة: يُعلَّق عليه وحده إن شاء. */
  let lastText = '';
  function reportText(): void {
    const sel = window.getSelection();
    let text = '';
    if (mode && sel && !sel.isCollapsed) {
      const node = sel.getRangeAt(0).commonAncestorContainer;
      const host = node.nodeType === Node.ELEMENT_NODE ? (node as Element) : node.parentElement;
      if (host?.closest('.cm-sel')) text = sel.toString().replace(/\s+/g, ' ').trim();
    }
    if (text !== lastText) {
      lastText = text;
      post({ type: 'text', text });
    }
  }
  document.addEventListener('selectionchange', reportText);

  /** يمرّر عمودياً فقط: scrollIntoView يزيح أسطر الشيفرة الطويلة أفقياً أيضاً. */
  function keepSelectionVisible(): void {
    const els = content.querySelectorAll<HTMLElement>('.cm-sel');
    const el = els[els.length - 1];
    if (!el) return;
    const r = el.getBoundingClientRect();
    const margin = 8;
    if (r.bottom > window.innerHeight) {
      window.scrollBy(0, Math.max(0, Math.min(r.bottom - window.innerHeight + margin, r.top - margin)));
    } else if (r.top < 0) {
      window.scrollBy(0, r.top - margin);
    }
  }

  /** لمسة في وضع التعليق: تختار أعمق كتلة تحت الإصبع. */
  /**
   * نقرة في وضع التعليق تختار كتلتها. [add] (نقرة مع Ctrl، P5.10): تُضاف الكتلة عنصراً آخر للتعليق نفسه دون
   * «إضافة عنصر آخر»، ونقرة كهذه على عنصر مختار تُخرجه منه.
   */
  function tap(target: Element, add = false): boolean {
    if (!mode) return false;
    // ما حُذف (كتلة أو صف جدول) لا سطر له في النسخة المعروضة، فلا يُلتقط ما يحويه من كتلة
    // وفي العرض جنباً إلى جنب: الجهة القديمة كلها
    if (target.closest('.diff-removed, .sbs-old, .src.void')) return true;
    const el = target.closest<HTMLElement>('[data-line]');
    if (!el) return true;
    const picked = el.classList.contains('diff-block') ? el.querySelector<HTMLElement>('[data-line]') : el;
    // سطر فارغ في ملف شيفرة: لا نص يُعلَّق عليه
    if (!picked || !(picked.textContent ?? '').trim()) return true;
    const block = blockOf(picked);
    if (add && (anchor || extras.length)) {
      const i = extras.findIndex((x) => x.start <= block.start && block.end <= x.end);
      if (i >= 0) {
        extras.splice(i, 1);
        showSelection();
      } else if (anchor && anchor.start <= block.start && block.end <= ends[ends.length - 1]) {
        removeElement(anchor.start + 1, ends[ends.length - 1]);
      } else {
        if (anchor) extras.push({ start: anchor.start, end: ends[ends.length - 1] });
        anchor = block;
        ends = [anchor.end];
        showSelection();
      }
      return true;
    }
    // لمسة على عنصر اختير من قبل لهذا التعليق تُخرجه منه
    const already = extras.findIndex((x) => x.start <= block.start && block.end <= x.end);
    if (!anchor && already >= 0) {
      extras.splice(already, 1);
      showSelection();
      return true;
    }
    anchor = block;
    ends = [anchor.end];
    showSelection();
    return true;
  }

  function extendSelection(delta: number): void {
    if (!anchor) return;
    if (delta > 0) {
      const els = elements();
      const blocks = els.map(blockOf);
      const i = nextBlock(blocks, ends[ends.length - 1]);
      if (i < 0) return;
      ends.push(blocks[i].end);
    } else if (ends.length > 1) {
      ends.pop();
    } else {
      return;
    }
    showSelection();
    keepSelectionVisible();
  }

  function clearSelection(): void {
    anchor = undefined;
    ends = [];
    extras = [];
    lastText = '';
    content.querySelectorAll('.cm-sel').forEach((e) => e.classList.remove('cm-sel'));
  }

  function setMode(on: boolean): void {
    mode = !!on;
    document.body.classList.toggle('commenting', mode);
    if (!mode) clearSelection();
  }

  /** يرسم علامات التعليقات المحفوظة. يُستدعى بعد كل عرض وكلما تغيّرت التعليقات. */
  function setComments(marks: CommentMark[]): void {
    content.querySelectorAll('.cm-badge-row, .cm-badge').forEach((e) => e.remove());
    content.querySelectorAll('.cm-has').forEach((e) => e.classList.remove('cm-has'));
    const els = elements();
    const blocks = els.map(blockOf);
    const byElement = new Map<HTMLElement, CommentMark[]>();
    for (const m of marks) {
      const start = m.line - 1;
      const first = paint('cm-has', els, start, m.lineEnd);
      let i = innermostAt(blocks, start);
      if (i < 0) i = first ? els.indexOf(first) : nextBlock(blocks, start);
      if (i < 0) continue;
      const el = els[i];
      // لا يُلوَّن عنصر داخل عنصر ملوَّن: اللون الشفاف يتراكم
      if (!el.closest('.cm-has')) el.classList.add('cm-has');
      byElement.set(el, [...(byElement.get(el) ?? []), m]);
    }
    byElement.forEach((list, el) => {
      const badge = document.createElement('span');
      // نقاش من GitHub ينتظر القراءة أو الردّ: لونه يغلب على لون تعليقات المستخدم في الكتلة نفسها
      const type = list.some((m) => m.type === 'remote') ? 'remote' : list[0].type;
      badge.className = `cm-badge cm-${type}`;
      badge.setAttribute('role', 'button');
      badge.dataset.ids = list.map((m) => m.id).join(',');
      badge.textContent = list.length > 1 ? `💬 ${list.length}` : '💬';
      placeBadge(el, badge);
    });
  }

  /** لمسة على شارة: يفتح التطبيق تعليقات تلك الكتلة. */
  function tapBadge(target: Element): boolean {
    const badge = target.closest<HTMLElement>('.cm-badge');
    if (!badge) return false;
    post({ type: 'comments', ids: (badge.dataset.ids ?? '').split(',').filter(Boolean) });
    return true;
  }

  function reset(): void {
    setMode(false);
    source = undefined;
  }

  function setSource(text: string | undefined): void {
    source = text === undefined ? undefined : text.split('\n');
  }

  // لوحة الكتابة تصغّر العارض: الكتلة المختارة تبقى ظاهرة فوقها
  window.addEventListener('resize', () => {
    if (anchor) keepSelectionVisible();
  });

  return { tap, tapBadge, extendSelection, addSelection, undoAdd, removeElement, clearSelection, setMode, setComments, setSource, reset, get mode() { return mode; } };
}
