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

export function createComments(content: HTMLElement, post: Post) {
  let mode = false;
  let anchor: Block | undefined;
  /** نهايات التحديد المتتالية: «توسيع» يضيف نهاية، و«تقليص» يحذف الأخيرة. */
  let ends: number[] = [];
  /** سطور المصدر المعروض (لملفات Markdown): لقصّ الأسطر الفارغة من آخر الكتل. */
  let source: string[] | undefined;

  /** العناصر التي يُعلَّق عليها: لها سطور في النسخة المعروضة (لا الكتل المحذوفة في المقارنة). */
  function elements(): HTMLElement[] {
    return Array.from(content.querySelectorAll<HTMLElement>('[data-line]')).filter(
      (el) => !el.classList.contains('diff-block') && !el.closest('.diff-removed'),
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
    if (!anchor) return;
    const end = ends[ends.length - 1];
    paint('cm-sel', elements(), anchor.start, end);
    post({ type: 'select', line: anchor.start + 1, lineEnd: end });
  }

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
  function tap(target: Element): boolean {
    if (!mode) return false;
    // ما حُذف (كتلة أو صف جدول) لا سطر له في النسخة المعروضة، فلا يُلتقط ما يحويه من كتلة
    if (target.closest('.diff-removed')) return true;
    const el = target.closest<HTMLElement>('[data-line]');
    if (!el) return true;
    const picked = el.classList.contains('diff-block') ? el.querySelector<HTMLElement>('[data-line]') : el;
    // سطر فارغ في ملف شيفرة: لا نص يُعلَّق عليه
    if (!picked || !(picked.textContent ?? '').trim()) return true;
    anchor = blockOf(picked);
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
    content.querySelectorAll('.cm-sel').forEach((e) => e.classList.remove('cm-sel'));
  }

  function setMode(on: boolean): void {
    mode = !!on;
    document.body.classList.toggle('commenting', mode);
    if (!mode) clearSelection();
  }

  /** يضع الشارة حيث تُرى: آخر سطر الفقرة أو البند، أو آخر خانة في سطر جدول أو شيفرة، أو بعد الكتلة. */
  function placeBadge(el: HTMLElement, badge: HTMLElement): void {
    if (el.tagName === 'TR') {
      (el.lastElementChild ?? el).appendChild(badge);
    } else if (/^(P|H[1-6]|LI|TD|TH|DD|DT)$/.test(el.tagName)) {
      const nested = Array.from(el.children).find((c) => /^(UL|OL)$/.test(c.tagName));
      if (nested) el.insertBefore(badge, nested);
      else el.appendChild(badge);
    } else {
      const row = document.createElement('div');
      row.className = 'cm-badge-row';
      row.appendChild(badge);
      el.parentNode?.insertBefore(row, el.nextSibling);
    }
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

  return { tap, tapBadge, extendSelection, clearSelection, setMode, setComments, setSource, reset, get mode() { return mode; } };
}
