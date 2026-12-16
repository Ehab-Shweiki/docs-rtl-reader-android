/**
 * البحث داخل المستند المعروض: يُعلِّم كل تطابق بعنصر mark، والحالي منها بلون آخر، ويتنقل بينها.
 * يُطابَق نص كل كتلة (فقرة، خلية، سطر شيفرة) متصلاً وإن قسّمته عناصر التنسيق، فيوجد «a **b**» بـ «a b».
 * لا يُبحث في نص المعادلات المرسومة ولا المخططات ولا شارات التعليقات والملاحظات.
 */
import { createMatcher, FindOptions } from '../core/find';

export interface FindQuery extends FindOptions {
  query: string;
}

export interface FindHost {
  post(msg: unknown): void;
}

/** أقصى عدد من التطابقات يُعلَّم: ما بعده يُعدّ ولا يُعلَّم، كي لا تثقل الصفحة. */
const MAX_HITS = 2000;
const BLOCK = 'p,li,td,th,h1,h2,h3,h4,h5,h6,pre,blockquote,dt,dd,summary,caption,figcaption,div';
const SKIP = 'script,style,svg,.katex,.chart-plot,.chart-shield,.math-done .math-src,.cm-badge,.cm-badge-row,.nt-badge,.nt-badge-row,.tw-bar,.find-skip';

export function createFind(content: HTMLElement, host: FindHost) {
  let hits: HTMLElement[][] = [];
  let index = -1;
  let total = 0;
  let state: FindQuery | undefined;

  function clearMarks(): void {
    const parents = new Set<Node>();
    content.querySelectorAll('mark.find-hit').forEach((m) => {
      const p = m.parentNode;
      if (!p) return;
      while (m.firstChild) p.insertBefore(m.firstChild, m);
      p.removeChild(m);
      parents.add(p);
    });
    parents.forEach((p) => p.normalize());
    hits = [];
    index = -1;
    total = 0;
  }

  /** نصوص المستند مجمّعة بكتلها، بترتيب الصفحة. */
  function groups(): Text[][] {
    const out: Text[][] = [];
    let block: Element | null = null;
    let group: Text[] = [];
    const walker = document.createTreeWalker(content, NodeFilter.SHOW_TEXT, {
      acceptNode: (n) => {
        const p = n.parentElement;
        if (!p || !n.nodeValue || p.closest(SKIP)) return NodeFilter.FILTER_REJECT;
        return NodeFilter.FILTER_ACCEPT;
      },
    });
    for (let n = walker.nextNode() as Text | null; n; n = walker.nextNode() as Text | null) {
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

  /** يعلّم التطابقات ويرجع عددها. */
  function mark(q: FindQuery): number {
    const matcher = createMatcher(q.query, q);
    if (matcher.empty) return 0;
    // كل التطابقات أولاً (مقاطع داخل عُقد النص)، ثم تُلفّ من الآخر إلى الأول فتبقى الإزاحات صالحة
    const segments: Array<{ node: Text; a: number; b: number; hit: number }> = [];
    let count = 0;
    for (const group of groups()) {
      const text = group.map((n) => n.nodeValue).join('');
      const found = matcher.findAll(text, MAX_HITS - count);
      if (!found.length) continue;
      const starts: number[] = [];
      let at = 0;
      for (const n of group) {
        starts.push(at);
        at += n.nodeValue!.length;
      }
      for (const [a, b] of found) {
        group.forEach((n, i) => {
          const s = Math.max(a, starts[i]);
          const e = Math.min(b, starts[i] + n.nodeValue!.length);
          if (e > s) segments.push({ node: n, a: s - starts[i], b: e - starts[i], hit: count });
        });
        count++;
      }
      if (count >= MAX_HITS) break;
    }
    hits = Array.from({ length: count }, () => [] as HTMLElement[]);
    for (let i = segments.length - 1; i >= 0; i--) {
      const { node, a, b, hit } = segments[i];
      const range = document.createRange();
      range.setStart(node, a);
      range.setEnd(node, b);
      const m = document.createElement('mark');
      m.className = 'find-hit';
      m.dataset.hit = String(hit);
      range.surroundContents(m);
      hits[hit].unshift(m);
    }
    return count;
  }

  function setCurrent(i: number, scroll: boolean): void {
    hits[index]?.forEach((m) => m.classList.remove('find-current'));
    index = hits.length ? ((i % hits.length) + hits.length) % hits.length : -1;
    const cur = hits[index];
    cur?.forEach((m) => m.classList.add('find-current'));
    if (scroll) cur?.[0]?.scrollIntoView({ block: 'center' });
  }

  /** أول تطابق في كتلة السطر [line] (يبدأ من 1) أو بعدها، وإلا الأول. */
  function nearLine(line: number): number {
    const target = line - 1;
    let after = -1;
    for (let i = 0; i < hits.length; i++) {
      const el = hits[i][0]?.closest<HTMLElement>('[data-line]');
      if (!el) continue;
      const l = Number(el.dataset.line);
      const end = Number(el.dataset.lineEnd ?? l + 1);
      if (l <= target && target < Math.max(end, l + 1)) return i;
      if (after < 0 && l > target) after = i;
    }
    return Math.max(0, after);
  }

  function report(): void {
    host.post({ type: 'found', query: state?.query ?? '', count: total, index, error: state ? createMatcher(state.query, state).error : undefined });
  }

  return {
    /**
     * يبحث ويعلّم. [near]: سطر يُختار التطابق الأول فيه أو بعده (فتح نتيجة من البحث في الملفات)؛
     * [scroll]: يُمرَّر إلى التطابق الحالي.
     */
    find(q: FindQuery, near?: number, scroll = true): void {
      const keep = state && state.query === q.query && index >= 0 ? index : -1;
      clearMarks();
      state = q.query ? q : undefined;
      if (state) total = mark(state);
      const start = near !== undefined ? nearLine(near) : keep >= 0 ? Math.min(keep, hits.length - 1) : 0;
      setCurrent(start, scroll);
      report();
    },
    /** التطابق التالي (1) أو السابق (-1)، بالالتفاف. */
    step(delta: number): void {
      if (!hits.length) return;
      setCurrent(index + delta, true);
      report();
    },
    clear(): void {
      clearMarks();
      state = undefined;
    },
    /** بعد إعادة عرض المستند: يُعاد البحث نفسه دون تمرير. */
    reapply(): void {
      if (state) this.find(state, undefined, false);
    },
    get active(): FindQuery | undefined {
      return state;
    },
  };
}
