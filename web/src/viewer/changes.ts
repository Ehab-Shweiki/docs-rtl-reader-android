/**
 * التنقل بين التغييرات في المقارنة المعروضة، وشريط بجانب شريط التمرير فيه نقطة لكل تغيير بلونه.
 * التغيير هو التفصيلي: الكلمات المضافة أو المحذوفة نفسها (ins وdel) لا الكتلة كلها، وما أُضيف أو
 * حُذف كله (كتلة أو بند أو صف) تغيير واحد، وكل مجموعة أسطر متغيرة في مقارنة الشيفرة تغيير واحد.
 * ما يبدأ منها على سطر واحد موضع واحد ([groupStops]).
 */
import { ChangeKind, ChangeMark, ChangeStop, StripDot, groupStops, joinKind, nextStop, stopAt, stripDots } from '../core/stops';

export interface ChangesHost {
  post(msg: unknown): void;
}

/** ما أُضيف أو حُذف كله: تغيير واحد، لا كلماته. */
const WHOLE = '.diff-block.diff-added, .diff-block.diff-removed, li.diff-added, li.diff-removed, div.sbs-row.sbs-added, div.sbs-row.sbs-removed';
const MARK = 'ins.diff-ins, del.diff-del';
/** كتلة معدَّلة: إن لم يكن فيها تغيير مما سبق (معادلة أو مخطط تغيّر كله) فهي التغيير. */
const BLOCK = '.diff-block, div.sbs-row.sbs-chg';
/** أسطر مقارنة الشيفرة المتغيرة: كل مجموعة متصلة منها تبدأ بصف chg. */
const CODE_ROW = 'table.code-diff tr.ln-add, table.code-diff tr.ln-del, table.code-diff tr.sbs-chg';
const ALL = [WHOLE, MARK, BLOCK, CODE_ROW].join(', ');

interface Change {
  els: HTMLElement[];
  kind: ChangeKind;
  code?: boolean;
}

const kindOf = (el: Element): ChangeKind => {
  if (el.matches('ins, .diff-added, .sbs-added, .ln-add')) return 'add';
  if (el.matches('del, .diff-removed, .sbs-removed, .ln-del')) return 'del';
  if (el.matches('tr.sbs-chg')) {
    const add = !!el.querySelector('td.src.add');
    const del = !!el.querySelector('td.src.del');
    return add && !del ? 'add' : del && !add ? 'del' : 'mod';
  }
  return 'mod';
};

/** العنصر التالي بعد [el] متجاوزاً المسافات: المحذوف ثم المضاف مكانه تغيير واحد. */
function nextElement(el: Element): Element | null {
  let n = el.nextSibling;
  while (n && n.nodeType === Node.TEXT_NODE && !n.nodeValue?.trim()) n = n.nextSibling;
  return n && n.nodeType === Node.ELEMENT_NODE ? (n as Element) : null;
}

export function createChanges(content: HTMLElement, host: ChangesHost) {
  let index = -1;
  /** مرّر المستخدم بعد آخر تنقل: يبدأ التالي من أعلى ما يُرى لا من الموضع السابق. */
  let away = true;
  /** حتى هذا الوقت التمرير من التنقل نفسه (التمرير الناعم يطلق أحداث scroll). */
  let navUntil = 0;
  let stops: ChangeStop[] = [];
  let changes: Change[] = [];
  let strip: HTMLElement | undefined;
  let timer: number | undefined;

  function collect(): Change[] {
    const out: Change[] = [];
    for (const el of Array.from(content.querySelectorAll<HTMLElement>(ALL))) {
      if (el.matches(WHOLE)) {
        if (!el.parentElement?.closest(WHOLE)) out.push({ els: [el], kind: kindOf(el) });
        continue;
      }
      if (el.matches(MARK)) {
        if (el.parentElement?.closest(`${WHOLE}, ${MARK}`)) continue;
        const prev = out[out.length - 1];
        const last = prev?.els[prev.els.length - 1];
        if (prev && !prev.code && last?.matches(MARK) && nextElement(last) === el) {
          prev.els.push(el);
          prev.kind = joinKind(prev.kind, kindOf(el));
        } else out.push({ els: [el], kind: kindOf(el) });
        continue;
      }
      if (el.matches(CODE_ROW)) {
        const prev = out[out.length - 1];
        if (!el.classList.contains('chg') && prev?.code) {
          prev.els.push(el);
          prev.kind = joinKind(prev.kind, kindOf(el));
        } else out.push({ els: [el], kind: kindOf(el), code: true });
        continue;
      }
      // كتلة معدَّلة لم يُعلَّم فيها شيء
      if (!el.parentElement?.closest(WHOLE) && !el.querySelector(`${WHOLE}, ${MARK}, tr.chg`)) out.push({ els: [el], kind: kindOf(el) });
    }
    return out;
  }

  /** مستطيل العنصر، أو أقرب ما يحويه مما يُرسم (صف مطوي، أو تفاصيل مغلقة). */
  function rect(el: HTMLElement): DOMRect | undefined {
    for (let e: HTMLElement | null = el; e && e !== content.parentElement; e = e.parentElement) {
      if (e.getClientRects().length) return e.getBoundingClientRect();
    }
    return undefined;
  }

  function measure(): void {
    changes = collect();
    const y = window.scrollY;
    const marks: ChangeMark[] = [];
    changes.forEach((c, i) => {
      let top = Infinity;
      let bottom = -Infinity;
      for (const el of c.els) {
        const r = rect(el);
        if (!r) continue;
        top = Math.min(top, r.top + y);
        bottom = Math.max(bottom, r.bottom + y);
      }
      if (top !== Infinity) marks.push({ top, bottom, kind: c.kind, index: i });
    });
    stops = groupStops(marks);
  }

  function elementsOf(stop: ChangeStop): HTMLElement[] {
    return stop.members.flatMap((i) => changes[i]?.els ?? []);
  }

  /** ما أُبرز آخر مرة: يُنزع إبرازه حين يُبرز غيره. */
  let flashed: HTMLElement[] = [];
  function flash(els: HTMLElement[]): void {
    for (const el of flashed) el.classList.remove('flash');
    flashed = els;
    for (const el of els) {
      el.classList.remove('flash');
      void el.offsetWidth;
      el.classList.add('flash');
    }
  }

  /** أقرب موضع إلى [top] بعد إعادة القياس (قد يتحرك ما تحته إن تغيّر طول ما قبله). */
  function nearest(top: number): number {
    let best = -1;
    let d = Infinity;
    stops.forEach((s, i) => {
      const x = Math.abs(s.top - top);
      if (x < d) {
        d = x;
        best = i;
      }
    });
    return best;
  }

  /** الموضع الحالي كما بقي من آخر تنقل، أو -1 إن مرّر المستخدم بعده. */
  const currentStop = () => (!away && lastTop !== undefined ? nearest(lastTop) : -1);

  function show(i: number): { index: number; total: number } {
    index = i;
    if (i >= 0 && stops[i]) {
      const stop = stops[i];
      const els = elementsOf(stop);
      const first = els.find((e) => rect(e)) ?? els[0];
      const tall = stop.bottom - stop.top > window.innerHeight * 0.7;
      navUntil = Date.now() + 1500;
      away = false;
      lastTop = stop.top;
      first?.scrollIntoView({ block: tall ? 'start' : 'center', inline: 'nearest', behavior: 'smooth' });
      flash(els);
    }
    drawStrip();
    const r = { index, total: stops.length };
    host.post({ type: 'change', ...r });
    return r;
  }

  /** ينتقل إلى التغيير التالي (1) أو السابق (-1)، ويبلّغ التطبيق بترتيبه وعدد المواضع. */
  function go(delta: number): { index: number; total: number } {
    measure();
    return show(nextStop(stops, currentStop(), delta, window.scrollY));
  }

  let lastTop: number | undefined;
  /** النقاط المرسومة الآن، لنقرة بينها. */
  let dots: StripDot[] = [];

  function drawStrip(): void {
    if (!stops.length) {
      strip?.remove();
      strip = undefined;
      return;
    }
    if (!strip) {
      strip = document.createElement('div');
      strip.id = 'change-strip';
      strip.setAttribute('aria-hidden', 'true');
      // النقر في أي موضع من الشريط يذهب إلى أقرب تغيير إليه (P5.10)، لا على النقطة الدقيقة وحدها
      strip.addEventListener('click', (e) => {
        e.stopPropagation();
        e.preventDefault();
        const dot = (e.target as Element).closest<HTMLElement>('.cs-dot');
        const top = strip!.getBoundingClientRect().top;
        const i = dot ? Number(dot.dataset.stop) : stopAt(dots, e.clientY - top);
        if (i >= 0) show(i);
      });
      // لا يبدأ تحديد نص ولا وضع تعليق من الشريط
      strip.addEventListener('mousedown', (e) => e.stopPropagation());
      document.body.appendChild(strip);
    }
    const height = strip.clientHeight || window.innerHeight;
    const doc = Math.max(document.documentElement.scrollHeight, 1);
    strip.textContent = '';
    dots = stripDots(stops, doc, height);
    for (const d of dots) {
      const dot = document.createElement('div');
      dot.className = `cs-dot cs-${d.kind}${d.stop === index ? ' cs-current' : ''}`;
      dot.style.top = `${d.top}px`;
      dot.style.height = `${d.height}px`;
      dot.dataset.stop = String(d.stop);
      strip.appendChild(dot);
    }
  }

  /** يعيد قياس المواضع ورسم الشريط بعد تغيّر طول المستند (صور، معادلات، طيّ، تغيير حجم). */
  function refresh(): void {
    clearTimeout(timer);
    timer = window.setTimeout(() => {
      measure();
      if (lastTop !== undefined) {
        index = nearest(lastTop);
        lastTop = stops[index]?.top;
      }
      drawStrip();
    }, 120);
  }

  const markAway = () => {
    away = true;
  };
  window.addEventListener('wheel', markAway, { passive: true });
  window.addEventListener('touchmove', markAway, { passive: true });
  window.addEventListener(
    'scroll',
    () => {
      if (Date.now() > navUntil) away = true;
    },
    { passive: true },
  );
  window.addEventListener('resize', refresh);
  if (typeof ResizeObserver !== 'undefined') new ResizeObserver(refresh).observe(content);

  return {
    go,
    refresh,
    /** صفحة جديدة: لا موضع حالي، ويُمحى الشريط حتى يُقاس المعروض الجديد. */
    reset(): void {
      index = -1;
      away = true;
      lastTop = undefined;
      stops = [];
      changes = [];
      strip?.remove();
      strip = undefined;
    },
    /** للاختبار: المواضع كما قيست آخر مرة. */
    _stops: () => stops.map((s) => ({ top: Math.round(s.top), kind: s.kind, n: elementsOf(s).length, tags: elementsOf(s).map((e) => e.tagName.toLowerCase()) })),
  };
}
