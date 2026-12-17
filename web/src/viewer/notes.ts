/**
 * الملاحظات السريعة داخل العارض: العبارة التي يظلّلها المستخدم بإصبعه تُبلَّغ للتطبيق (عنصرها
 * وسطوره، والعبارة، وأي ظهور لها فيه، ونص العنصر)، والملاحظات المحفوظة تُرسم على عباراتها.
 * ملاحظة كُتبت على نسخة أخرى تُطلب حيث يقول التطبيق إن سطورها صارت؛ وحالها ما يُوجد منها:
 *   same     العنصر كما كان والعبارة فيه
 *   changed  العنصر تغيّر وبقيت العبارة فيه أو بقي يشبه ما كان
 *   removed  العبارة في نص محذوف تعرضه المقارنة
 *   gone     لا العبارة ولا العنصر: علامة صغيرة حيث كان
 * ملاحظة على عدة عبارات تصل كل عبارة منها وحدها، بـ part ترتيبها وparts عددها: تُرسم كل عبارة بشارة
 * فيها ترتيبها (1/3)، ولمسة على إحداها تُبرز عباراتها كلها.
 * الحفظ ونص الملاحظة عند التطبيق؛ العارض يعرف المواضع فقط.
 */
import { Block, trimBlock } from '../core/blocks';
import { findNote, foldPhrase, foldText, NoteText, occurrenceNear } from '../core/notes';
import { placeBadge } from './comments';

export interface NotePlace extends NoteText {
  id: string;
  /** ترتيب العبارة في ملاحظتها (من 0) وعدد عباراتها؛ غائبان: عبارة واحدة. */
  part?: number;
  parts?: number;
  /** سطور العنصر في المعروض إن لم تتغيّر (line من 1، والنهاية داخلة). */
  line?: number;
  lineEnd?: number;
  /** وإلا السطور التي حلّت محلها (من 0، والنهاية خارجة). كلاهما غائب: موضعها لا يُعرف. */
  from?: number;
  to?: number;
}

export type NoteState = 'same' | 'changed' | 'removed' | 'gone';
/** current: ما كُتب على نص بقي كما هو؛ previous: ما تغيّر نصه أو حُذف؛ both: الكل. */
export type NoteFilter = 'current' | 'previous' | 'both';

type Post = (msg: Record<string, unknown>) => void;
type View = 'new' | 'old';

/** نص لا يُقرأ: الرسوم والمعادلات المرسومة والشارات. */
const SKIP = 'script,style,svg,.katex,.chart-plot,.chart-shield,.math-done .math-src,.cm-badge,.cm-badge-row,.nt-badge,.nt-badge-row,.tw-bar,.tw-handle';
/** ما في النسخة القديمة وحدها من المقارنة، وما في الجديدة وحدها. */
const OLD_ONLY = 'del,.diff-removed,.sbs-old,tr.ln-del,[data-side="old"]';
const NEW_ONLY = 'ins,.diff-added,.sbs-new,tr.ln-add,[data-side="new"]';
/** الكتل التي يُقرأ نص كل منها وحده، كما في البحث داخل الملف. */
const BLOCK = 'p,li,td,th,h1,h2,h3,h4,h5,h6,pre,blockquote,dt,dd,summary,caption,figcaption,div';
/** أقصى طول لعبارة: ما هو أطول تحديدٌ لنص كبير، لا عبارة. */
const MAX_PHRASE = 1000;
/** عبارة لم تُوجد حيث صارت سطورها تُطلب في المستند كله إن طالت إلى هذا وظهرت فيه مرة واحدة (نُقلت). */
const MOVED_MIN = 12;

function textNodes(root: Node, view: View, scope?: Range): Text[] {
  const out: Text[] = [];
  const other = view === 'new' ? OLD_ONLY : NEW_ONLY;
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
    acceptNode: (n) => {
      const p = n.parentElement;
      if (!p || !n.nodeValue || p.closest(SKIP) || p.closest(other)) return NodeFilter.FILTER_REJECT;
      if (scope && !scope.intersectsNode(n)) return NodeFilter.FILTER_REJECT;
      return NodeFilter.FILTER_ACCEPT;
    },
  });
  for (let n = walker.nextNode(); n; n = walker.nextNode()) out.push(n as Text);
  return out;
}

/** نصوص مجمّعة بكتلها، بترتيب الصفحة. */
function groups(nodes: Text[]): Text[][] {
  const out: Text[][] = [];
  let block: Element | null | undefined;
  let group: Text[] = [];
  for (const n of nodes) {
    const b = n.parentElement!.closest(BLOCK);
    if (b !== block) {
      if (group.length) out.push(group);
      group = [];
      block = b;
    }
    group.push(n);
  }
  if (group.length) out.push(group);
  return out;
}

/** يلفّ [a]..[b] من نص [group] المتصل بعناصر mark، كل عقدة نص على حدة. */
function wrap(group: Text[], a: number, b: number, make: () => HTMLElement): HTMLElement[] {
  const marks: HTMLElement[] = [];
  let at = 0;
  const parts: Array<{ node: Text; s: number; e: number }> = [];
  for (const n of group) {
    const len = n.nodeValue!.length;
    const s = Math.max(a, at);
    const e = Math.min(b, at + len);
    if (e > s) parts.push({ node: n, s: s - at, e: e - at });
    at += len;
  }
  for (const { node, s, e } of parts) {
    const r = document.createRange();
    r.setStart(node, s);
    r.setEnd(node, e);
    const m = make();
    r.surroundContents(m);
    marks.push(m);
  }
  return marks;
}

function unwrap(selector: string, root: HTMLElement): void {
  const parents = new Set<Node>();
  root.querySelectorAll(selector).forEach((m) => {
    const p = m.parentNode;
    if (!p) return;
    while (m.firstChild) p.insertBefore(m.firstChild, m);
    p.removeChild(m);
    parents.add(p);
  });
  parents.forEach((p) => p.normalize());
}

const collapse = (s: string): string => s.replace(/\s+/g, ' ').trim();

export function createNotes(content: HTMLElement, post: Post, blocked: () => boolean) {
  let source: string[] | undefined;
  let last = '';
  let timer: number | undefined;

  /** العناصر التي لها سطور في النسخة المعروضة. */
  function elements(): HTMLElement[] {
    return Array.from(content.querySelectorAll<HTMLElement>('[data-line]')).filter(
      (el) => !el.classList.contains('diff-block') && !el.closest(OLD_ONLY),
    );
  }

  function blockOf(el: HTMLElement): Block {
    const start = Number(el.dataset.line);
    const end = el.dataset.lineEnd ? Number(el.dataset.lineEnd) : start + 1;
    return trimBlock({ start, end }, source);
  }

  /** نص [el] (أو ما يقع منه في [scope]) في نسخة المعروض. */
  function viewText(el: Node, scope?: Range): string {
    const nodes = textNodes(el, 'new', scope);
    if (!scope) return nodes.map((n) => n.nodeValue).join('');
    return nodes
      .map((n) => {
        const v = n.nodeValue!;
        const s = n === scope.startContainer ? scope.startOffset : 0;
        const e = n === scope.endContainer ? scope.endOffset : v.length;
        return v.slice(s, e);
      })
      .join('');
  }

  // ───── العبارة المحدَّدة ─────

  /** العبارة التي حدّدها المستخدم الآن وعنصرها، أو undefined. */
  function selected(): Record<string, unknown> | undefined {
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed || !sel.rangeCount) return undefined;
    const r = sel.getRangeAt(0);
    const node = r.commonAncestorContainer;
    const host = node.nodeType === Node.ELEMENT_NODE ? (node as Element) : node.parentElement;
    if (!host || !content.contains(host) || host.closest(OLD_ONLY) || host.closest(SKIP)) return undefined;
    const el = host.closest<HTMLElement>('[data-line]');
    if (!el || el.classList.contains('diff-block') || el.closest(OLD_ONLY)) return undefined;
    const phrase = collapse(viewText(el, r));
    if (!phrase || phrase.length > MAX_PHRASE) return undefined;
    const before = document.createRange();
    before.setStart(el, 0);
    before.setEnd(r.startContainer, r.startOffset);
    const all = viewText(el);
    const at = foldText(viewText(el, before)).text.length;
    const b = blockOf(el);
    return {
      line: b.start + 1,
      lineEnd: b.end,
      phrase,
      occurrence: occurrenceNear(foldText(all).text, foldPhrase(phrase), at),
      context: collapse(all),
    };
  }

  // تحديد بالفأرة وCtrl مضغوط (P5.10): العبارة تُضاف إلى الملاحظة التي تُكتب دون زرّ
  let ctrl = false;
  const track = (e: MouseEvent): void => { ctrl = e.ctrlKey || e.metaKey; };
  document.addEventListener('mousedown', track, true);
  document.addEventListener('mouseup', track, true);

  // أثناء كتابة ملاحظة يُبلَّغ التحديد أيضاً: عبارة أخرى تُضاف إليها
  function report(): void {
    if (blocked()) return;
    const s = selected();
    const msg = { type: 'noteSelect', ...(s ?? {}), ...(s && ctrl ? { add: true } : {}) };
    const key = JSON.stringify(msg);
    if (key === last) return;
    last = key;
    post(msg);
  }

  document.addEventListener('selectionchange', () => {
    clearTimeout(timer);
    timer = window.setTimeout(report, 250);
  });

  /**
   * تُكتب ملاحظة على العبارة المحدَّدة: تُظلَّل بعلامة تبقى بعد زوال تحديد المتصفح (لوحة الكتابة
   * تأخذ التركيز)، حتى [release]. [key] يسمّي العبارة لتُزال وحدها بـ [drop] إن أُزيلت من الملاحظة.
   */
  function hold(key = ''): void {
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed || !sel.rangeCount) return;
    const r = sel.getRangeAt(0);
    const nodes = textNodes(content, 'new', r);
    for (const n of nodes) {
      const s = n === r.startContainer ? r.startOffset : 0;
      const e = n === r.endContainer ? r.endOffset : n.nodeValue!.length;
      if (e <= s) continue;
      wrap([n], s, e, () => {
        const m = document.createElement('mark');
        m.className = 'nt-pending';
        m.dataset.key = key;
        return m;
      });
    }
    sel.removeAllRanges();
  }

  /** عبارة أُزيلت من الملاحظة قبل حفظها: يزول تظليلها وحدها. */
  function drop(key: string): void {
    unwrap(`mark.nt-pending[data-key="${CSS.escape(key)}"]`, content);
  }

  function release(): void {
    unwrap('mark.nt-pending', content);
    window.getSelection()?.removeAllRanges();
    last = '';
    report();
  }

  // ───── رسم الملاحظات ─────

  interface Scope {
    range: Range;
    /** آخر عنصر قبل المدى، وآخر عنصر فيه. */
    prev?: HTMLElement;
    inside?: HTMLElement;
    next?: HTMLElement;
  }

  /** المدى [from, to) من سطور المعروض في الصفحة: بعد آخر عنصر قبله، وقبل أول عنصر بعده. */
  function scopeOf(from: number, to: number): Scope {
    let prev: HTMLElement | undefined;
    let inside: HTMLElement | undefined;
    let next: HTMLElement | undefined;
    for (const el of elements()) {
      const b = blockOf(el);
      if (b.end <= b.start) continue;
      if (b.end <= from) prev = el;
      else if (b.start >= to) next ??= el;
      else if (b.start >= from && b.end <= to) inside = el;
    }
    const range = document.createRange();
    if (prev) range.setStartAfter(prev);
    else range.setStart(content, 0);
    if (next && (!prev || prev.compareDocumentPosition(next) & Node.DOCUMENT_POSITION_FOLLOWING)) range.setEndBefore(next);
    else range.setEnd(content, content.childNodes.length);
    return { range, prev, inside, next };
  }

  interface Found {
    state: NoteState;
    group?: Text[];
    range?: [number, number];
    /** عنصر يشبه ما كان (بلا العبارة)، أو موضع العلامة الصغيرة. */
    at?: HTMLElement;
  }

  const joined = (g: Text[]): string => g.map((t) => t.nodeValue).join('');

  /** [alike]: إن لم تُوجد العبارة، فالعنصر الذي يشبه ما كُتبت عليه. */
  function search(n: NotePlace, scope: Range | undefined, view: View, lineSame: boolean, alike: boolean): Found | undefined {
    const gs = groups(textNodes(content, view, scope));
    if (!gs.length) return undefined;
    const hit = findNote(gs.map(joined), n, alike);
    if (!hit) return undefined;
    const group = gs[hit.index];
    if (!hit.range) {
      const p = group[0].parentElement!;
      return { state: 'changed', at: p.closest<HTMLElement>('[data-line]') ?? p.closest<HTMLElement>(BLOCK) ?? undefined };
    }
    if (view === 'old') return { state: 'removed', group, range: hit.range };
    return { state: hit.unchanged && lineSame ? 'same' : 'changed', group, range: hit.range };
  }

  /** نُقلت العبارة: تظهر في المستند كله مرة واحدة. */
  function moved(n: NotePlace): Found | undefined {
    const phrase = foldPhrase(n.phrase);
    if (phrase.length < MOVED_MIN) return undefined;
    const gs = groups(textNodes(content, 'new'));
    const texts = gs.map((g) => foldText(joined(g)).text);
    const count = texts.reduce((c, t) => c + t.split(phrase).length - 1, 0);
    if (count !== 1) return undefined;
    const i = texts.findIndex((t) => t.includes(phrase));
    const hit = findNote([joined(gs[i])], n, false);
    return hit?.range ? { state: 'changed', group: gs[i], range: hit.range } : undefined;
  }

  /** أين تقع ملاحظة في المعروض، وحالها. */
  function locate(n: NotePlace): Found {
    const lineSame = n.line !== undefined && n.lineEnd !== undefined;
    const known = lineSame || (n.from !== undefined && n.to !== undefined);
    const scope = lineSame ? scopeOf(n.line! - 1, n.lineEnd!) : known ? scopeOf(n.from!, n.to!) : undefined;
    // العبارة في النسخة المعروضة، ثم في نص محذوف تعرضه المقارنة، ثم عنصر يشبه ما كان، ثم في المستند كله
    const found =
      (scope &&
        (search(n, scope.range, 'new', lineSame, false) ??
          search(n, scope.range, 'old', false, false) ??
          search(n, scope.range, 'new', lineSame, true))) ??
      moved(n);
    if (found) return found;
    // العلامة الصغيرة: في آخر ما حلّ محله، أو في آخر عنصر قبله، أو في أول عنصر بعده
    return { state: 'gone', at: scope && (scope.inside ?? scope.prev ?? scope.next) };
  }

  function badgeFor(state: NoteState): HTMLElement {
    const b = document.createElement('span');
    b.className = `nt-badge nt-${state}`;
    b.setAttribute('role', 'button');
    b.dataset.ids = '';
    return b;
  }


  /**
   * تُضاف إلى الشارة ملاحظة (أو عبارة منها). شارة لعبارة واحدة من ملاحظة متعددة العبارات تُظهر
   * ترتيبها (1/3)؛ وشارة تجمع أكثر من ملاحظة تُظهر عددها.
   */
  function addId(badge: HTMLElement, n: NotePlace): void {
    const ids = [...(badge.dataset.ids ?? '').split(','), n.id].filter(Boolean);
    badge.dataset.ids = ids.join(',');
    const unique = new Set(ids);
    if (unique.size > 1) {
      badge.textContent = `📝 ${unique.size}`;
      delete badge.dataset.part;
      return;
    }
    badge.textContent = '📝';
    if ((n.parts ?? 1) > 1) {
      badge.dataset.part = String(n.part ?? 0);
      const of = document.createElement('span');
      of.className = 'nt-of';
      of.dir = 'ltr';
      of.textContent = `${(n.part ?? 0) + 1}/${n.parts}`;
      badge.append(of);
    }
  }

  function clear(): void {
    content.querySelectorAll('.nt-badge-row, .nt-badge').forEach((e) => e.remove());
    content.querySelectorAll('.nt-elem').forEach((e) => e.classList.remove('nt-elem'));
    unwrap('mark.nt-mark', content);
  }

  /** تُبرز عبارات الملاحظات [ids] كلها وشاراتها (ما يربط عبارات ملاحظة واحدة)، وتُطفأ غيرها. */
  function focus(ids: string[]): void {
    content.querySelectorAll('.nt-focus').forEach((e) => e.classList.remove('nt-focus'));
    if (!ids.length) return;
    const want = new Set(ids);
    content.querySelectorAll<HTMLElement>('mark.nt-mark, .nt-badge').forEach((e) => {
      if ((e.dataset.ids ?? '').split(',').some((i) => want.has(i))) e.classList.add('nt-focus');
    });
  }

  /**
   * يرسم الملاحظات ويبلّغ حال كل منها (noteStates)، ما رُسم منها وما لم يُرسم. [filter] يختار ما يُرسم.
   * يُستدعى بعد كل عرض وكلما تغيّرت الملاحظات أو الاختيار.
   */
  function setNotes(notes: NotePlace[], filter: NoteFilter = 'both'): void {
    clear();
    // حال كل عبارة، ثم حال الملاحظة: حال عباراتها إن اتفقت، وإلا «تغيّرت»
    const parts: Record<string, NoteState[]> = {};
    // شارة واحدة لكل عنصر ولكل حال، تعدّ ملاحظاتها
    const onElement = new Map<HTMLElement, Map<NoteState, HTMLElement>>();
    // ما رُسم منها: إليه وحده ينتقل «الانتقال إليها»
    const drawn = new Set<string>();
    for (const n of notes) {
      const f = locate(n);
      (parts[n.id] ??= [])[n.part ?? 0] = f.state;
      const draw = filter === 'both' || (filter === 'current') === (f.state === 'same');
      if (!draw) continue;
      if (f.group && f.range) {
        const marks = wrap(f.group, f.range[0], f.range[1], () => {
          const m = document.createElement('mark');
          m.className = `nt-mark nt-${f.state}`;
          m.dataset.ids = n.id;
          if ((n.parts ?? 1) > 1) m.dataset.part = String(n.part ?? 0);
          return m;
        });
        const lastMark = marks[marks.length - 1];
        if (!lastMark) continue;
        drawn.add(n.id);
        // عبارتان تنتهيان معاً: شارة واحدة
        const after = lastMark.nextSibling as HTMLElement | null;
        if (after?.classList?.contains(`nt-${f.state}`) && after.classList.contains('nt-badge')) {
          addId(after, n);
        } else {
          const badge = badgeFor(f.state);
          addId(badge, n);
          lastMark.parentNode?.insertBefore(badge, lastMark.nextSibling);
        }
      } else if (f.at) {
        if (f.state === 'changed') f.at.classList.add('nt-elem');
        const byState = onElement.get(f.at) ?? new Map<NoteState, HTMLElement>();
        onElement.set(f.at, byState);
        let badge = byState.get(f.state);
        if (!badge) {
          badge = badgeFor(f.state);
          byState.set(f.state, badge);
          placeBadge(f.at, badge, 'nt-badge-row');
        }
        addId(badge, n);
        drawn.add(n.id);
      }
    }
    const states: Record<string, NoteState> = {};
    for (const [id, list] of Object.entries(parts)) {
      const known = list.filter(Boolean);
      states[id] = known.every((x) => x === known[0]) ? known[0] : 'changed';
    }
    post({ type: 'noteStates', states, parts, drawn: Array.from(drawn) });
  }

  /**
   * «الانتقال إليها»: يمرّر إلى أول عبارة مرسومة من الملاحظة [id] (وإلا شارتها) ويبرزها.
   * false إن لم تُرسم.
   */
  function reveal(id: string): boolean {
    const has = (e: HTMLElement) => (e.dataset.ids ?? '').split(',').includes(id);
    const marks = Array.from(content.querySelectorAll<HTMLElement>('mark.nt-mark'));
    const el = marks.find(has) ?? Array.from(content.querySelectorAll<HTMLElement>('.nt-badge')).find(has);
    if (!el) return false;
    focus([id]);
    el.scrollIntoView({ block: 'center' });
    return true;
  }

  /** لمسة على شارة ملاحظة أو على عبارة عليها ملاحظة (لا داخل رابط): يفتح التطبيق ملاحظاتها. */
  function tap(target: Element): boolean {
    if (!target.closest) return false;
    const badge = target.closest<HTMLElement>('.nt-badge');
    const mark = badge ? undefined : target.closest<HTMLElement>('mark.nt-mark');
    if (!badge && (!mark || mark.closest('a[href]'))) return false;
    const ids = new Set<string>();
    if (badge) (badge.dataset.ids ?? '').split(',').forEach((i) => i && ids.add(i));
    else {
      // عبارات متداخلة: كل ملاحظة على النص الملموس
      for (let m: HTMLElement | null = mark!; m; m = m.parentElement?.closest<HTMLElement>('mark.nt-mark') ?? null) ids.add(m.dataset.ids ?? '');
    }
    const list = Array.from(ids).filter(Boolean);
    focus(list);
    post({ type: 'notes', ids: list });
    return true;
  }

  function setSource(text: string | undefined): void {
    source = text === undefined ? undefined : text.split('\n');
  }

  function reset(): void {
    source = undefined;
    if (last) {
      last = '';
      post({ type: 'noteSelect' });
    }
  }

  return {
    setNotes,
    tap,
    focus,
    reveal,
    hold,
    drop,
    release,
    setSource,
    reset,
    clearSelection: () => window.getSelection()?.removeAllRanges(),
  };
}
