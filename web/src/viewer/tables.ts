/**
 * الجداول في الصفحة: قياس أعمدتها، وملاءمتها لعرض الشاشة (أو لمضاعف منه) بتقصير الأطول أولاً،
 * وتغيير عرض عمود بالضغط المطوّل على رأسه (أو بالنقر الأيمن بالفأرة).
 * الحساب نفسه في core/tables؛ هنا ما يخص DOM وحده.
 */
import { ColumnSize, TableFit, clampWidth, fitColumns, fitTarget, stepWidth } from '../core/tables';

export interface TablesHost {
  post(msg: Record<string, unknown>): void;
  /** وضع التعليق يأخذ اللمسات: لا يبدأ فيه تغيير العرض. */
  blocked(): boolean;
  label(key: string, fallback: string): string;
}

/** عروض ثبّتها المستخدم لجداول ملف، بمضاعفات حجم الخط: المفتاح v0 (عرض) أو d0 (مقارنة). */
export type SavedWidths = Record<string, (number | null)[]>;

interface Active {
  table: HTMLTableElement;
  col: number;
  key: string;
  path: string;
  changed: boolean;
  bar: HTMLElement;
  handle: HTMLElement;
}

/** الحشو الأفقي للخلية في الوضع العادي وفي وضع الملاءمة (viewer.css)، والفرق لكل عمود. */
const PAD_DELTA = 2 * (12 - 8);
const LONG_PRESS_MS = 550;

export function createTables(content: HTMLElement, host: TablesHost) {
  let fit: TableFit = 'screen';
  let factor = 1.5;
  let saved: SavedWidths = {};
  let prefix = 'v';
  let path = '';
  const measures = new WeakMap<HTMLTableElement, { cols: ColumnSize[]; tight: boolean; available: number; fs: number }>();
  let active: Active | undefined;

  // ───────── أي الجداول ─────────

  /** جداول المستند المنتظمة: صفوف بعدد خلايا واحد، بلا دمج ولا جدول داخل جدول، وليست جداول الشيفرة. */
  function candidates(): HTMLTableElement[] {
    if (!content.classList.contains('markdown-body')) return [];
    return Array.from(content.querySelectorAll('table')).filter((t) => {
      if (t.classList.contains('code') || t.parentElement?.closest('table') || t.querySelector('table')) return false;
      const rows = Array.from(t.rows);
      const n = rows[0]?.cells.length ?? 0;
      return n > 0 && rows.every((r) => r.cells.length === n && Array.from(r.cells).every((c) => c.colSpan === 1 && c.rowSpan === 1));
    });
  }

  const fontSizeOf = (t: Element): number => parseFloat(getComputedStyle(t).fontSize) || 16;

  function availableWidth(t: HTMLElement): number {
    const p = t.parentElement;
    if (!p) return 0;
    const cs = getComputedStyle(p);
    return p.clientWidth - (parseFloat(cs.paddingLeft) || 0) - (parseFloat(cs.paddingRight) || 0);
  }

  const cellWidths = (t: HTMLTableElement): number[] => Array.from(t.rows[0].cells).map((c) => c.getBoundingClientRect().width);

  function clearWidths(t: HTMLTableElement): void {
    if (t.classList.contains('tw-sized')) {
      for (const c of Array.from(t.rows[0].cells)) {
        c.style.width = '';
        c.style.minWidth = '';
      }
    }
    t.classList.remove('tw-break', 'tw-sized');
  }

  // ───────── القياس والتطبيق ─────────

  /** يقيس الجداول (كلها أو واحداً) ثم يطبّق العروض. القراءة مجمّعة: تخطيطان للصفحة كلها. */
  function layout(only?: HTMLTableElement): void {
    const all = candidates();
    all.forEach((t, i) => (t.dataset.tw = prefix + i));
    const tables = only ? all.filter((t) => t === only) : all;
    if (!tables.length) return;
    const tight = fit !== 'off';
    for (const t of tables) {
      clearWidths(t);
      t.classList.toggle('tw-fit', tight);
      t.style.maxWidth = 'none';
      t.style.width = 'max-content';
    }
    const natural = tables.map(cellWidths);
    // العرض المتاح وحجم الخط يُقرآن مع القياس، لا بين كتابة وأخرى (تخطيط لكل جدول)
    const available = tables.map(availableWidth);
    const fonts = tables.map(fontSizeOf);
    tables.forEach((t) => (t.style.width = 'min-content'));
    const min = tables.map(cellWidths);
    tables.forEach((t, i) => {
      t.style.width = '';
      t.style.maxWidth = '';
      const cols = natural[i].map((n, j) => ({ natural: n, min: min[i][j] }));
      if (cols.every((c) => c.natural === 0)) {
        // جدول مخفي (داخل details مغلقة): يُقاس حين يظهر
        t.classList.remove('tw-fit');
        measures.delete(t);
        return;
      }
      measures.set(t, { cols, tight, available: available[i], fs: fonts[i] });
      apply(t);
    });
  }

  /** يطبّق العروض من آخر قياس، دون قياس جديد: يُستدعى مع كل حركة سحب. */
  function apply(t: HTMLTableElement): void {
    const m = measures.get(t);
    if (!m) return;
    clearWidths(t);
    const fs = m.fs;
    const n = m.cols.length;
    const ems = saved[t.dataset.tw ?? ''];
    const fixed = ems?.length === n ? ems.map((e) => (typeof e === 'number' && e > 0 ? e * fs : undefined)) : undefined;
    // هامش لحدود الخلايا وكسور البكسل، حتى لا يظهر شريط تمرير لبكسل أو اثنين
    const target = fitTarget(m.available, fit, factor) - (n + 2);
    const r = fitColumns(m.cols, { target, floor: 4 * fs, fixed });
    if (!r.widths) {
      const naturalSum = m.cols.reduce((s, c) => s + c.natural, 0);
      // يتسع بالحشو العادي؟ يبقى كما كان تماماً
      if (!m.tight || naturalSum + n * PAD_DELTA <= target) t.classList.remove('tw-fit');
      return;
    }
    // العرض على خلايا الصف الأول: width وحده يُقصّ إن ضاق الجدول عن مجموع الأعمدة،
    // وmin-width يُبقيه حين يكون الجدول أعرض من الشاشة (الملاءمة بمعامل، أو عمود وسّعه المستخدم)
    const cells = Array.from(t.rows[0].cells);
    r.widths.forEach((w, i) => {
      const px = `${Math.round(w * 100) / 100}px`;
      cells[i].style.width = px;
      cells[i].style.minWidth = px;
    });
    t.classList.add('tw-sized');
    t.classList.toggle('tw-break', r.breakWords);
  }

  // ───────── تغيير عرض عمود ─────────

  function columnWidth(a: Active): number {
    return a.table.rows[0].cells[a.col]?.getBoundingClientRect().width ?? 0;
  }

  function setWidth(a: Active, px: number | null): void {
    const n = a.table.rows[0].cells.length;
    const fs = fontSizeOf(a.table);
    const row = saved[a.key]?.length === n ? saved[a.key].slice() : Array<number | null>(n).fill(null);
    row[a.col] = px === null ? null : Math.round((clampWidth(px, fs) / fs) * 10) / 10;
    if (row.every((e) => e === null)) delete saved[a.key];
    else saved[a.key] = row;
    a.changed = true;
    apply(a.table);
  }

  function resetTable(a: Active): void {
    delete saved[a.key];
    a.changed = true;
    apply(a.table);
  }

  function button(text: string, aria: string, onClick: () => void): HTMLButtonElement {
    const b = document.createElement('button');
    b.type = 'button';
    b.textContent = text;
    b.setAttribute('aria-label', aria);
    b.title = aria;
    b.addEventListener('click', (e) => {
      e.preventDefault();
      e.stopPropagation();
      onClick();
    });
    return b;
  }

  function start(cell: HTMLTableCellElement): void {
    const table = cell.closest('table') as HTMLTableElement | null;
    if (!table?.dataset.tw) return;
    end();
    if (!measures.has(table)) layout(table);
    const col = cell.cellIndex;
    const handle = document.createElement('span');
    handle.className = 'tw-handle';
    handle.setAttribute('role', 'separator');
    handle.setAttribute('aria-orientation', 'vertical');
    // inset-inline-end غير معروفة في WebView القديم: الحافة تُحدَّد من اتجاه الجدول
    handle.style[getComputedStyle(table).direction === 'rtl' ? 'left' : 'right'] = '0';
    const bar = document.createElement('div');
    bar.className = 'tw-bar';
    bar.setAttribute('role', 'toolbar');
    bar.dir = content.getAttribute('dir') ?? 'auto';
    const a: Active = { table, col, key: table.dataset.tw, path, changed: false, bar, handle };
    const fs = fontSizeOf(table);
    bar.append(
      button('−', host.label('colNarrower', 'Narrower'), () => setWidth(a, stepWidth(columnWidth(a), -1, fs))),
      button('+', host.label('colWider', 'Wider'), () => setWidth(a, stepWidth(columnWidth(a), 1, fs))),
      button(host.label('colAuto', 'Auto'), host.label('colAutoHint', 'This column follows the table again'), () => setWidth(a, null)),
      button(host.label('tableReset', 'Reset table'), host.label('tableReset', 'Reset table'), () => resetTable(a)),
      button('✓', host.label('done', 'Done'), () => end()),
    );
    Array.from(table.rows).forEach((r) => r.cells[col]?.classList.add('tw-col'));
    cell.classList.add('tw-host');
    cell.appendChild(handle);
    document.body.appendChild(bar);
    drag(a);
    active = a;
  }

  /** سحب المقبض على حافة العمود: يميناً في الجدول من اليسار إلى اليمين يوسّع، ويساراً في جدول عربي. */
  function drag(a: Active): void {
    let from: { x: number; w: number; rtl: boolean } | undefined;
    a.handle.addEventListener('pointerdown', (e) => {
      e.preventDefault();
      e.stopPropagation();
      a.handle.setPointerCapture?.(e.pointerId);
      from = { x: e.clientX, w: columnWidth(a), rtl: getComputedStyle(a.table).direction === 'rtl' };
    });
    a.handle.addEventListener('pointermove', (e) => {
      if (!from) return;
      const dx = e.clientX - from.x;
      setWidth(a, from.w + (from.rtl ? -dx : dx));
    });
    const stop = () => (from = undefined);
    a.handle.addEventListener('pointerup', stop);
    a.handle.addEventListener('pointercancel', stop);
    a.handle.addEventListener('click', (e) => e.stopPropagation());
  }

  /** يُنهي تغيير العرض، ويبلّغ التطبيق بالعروض ليحفظها إن تغيّرت. */
  function end(): void {
    const a = active;
    if (!a) return;
    active = undefined;
    a.bar.remove();
    a.handle.remove();
    a.table.querySelectorAll('.tw-col, .tw-host').forEach((c) => c.classList.remove('tw-col', 'tw-host'));
    if (a.changed) host.post({ type: 'tableWidths', path: a.path, key: a.key, widths: saved[a.key] ?? [] });
  }

  // ───────── الضغط المطوّل والنقر الأيمن ─────────

  /** خلية في الصف الأول من جدول منتظم: رأس العمود. */
  function headerCell(target: EventTarget | null): HTMLTableCellElement | undefined {
    const cell = (target as Element | null)?.closest?.('th, td') as HTMLTableCellElement | null;
    const table = cell?.closest('table') as HTMLTableElement | null;
    if (!cell || !table?.dataset.tw || cell.parentElement !== table.rows[0]) return undefined;
    // الرابط في الرأس له ضغطه المطوّل: فتحه في تبويب جديد
    if ((target as Element).closest('a[href]')) return undefined;
    return cell;
  }

  let timer: number | undefined;
  let pressAt: { x: number; y: number } | undefined;
  let firedAt = 0;
  let firedOn: Element | undefined;
  const fire = (cell: HTMLTableCellElement) => {
    firedAt = Date.now();
    firedOn = cell;
    start(cell);
  };

  content.addEventListener(
    'touchstart',
    (e) => {
      clearTimeout(timer);
      if (host.blocked() || e.touches.length !== 1) return;
      const cell = headerCell(e.target);
      if (!cell) return;
      pressAt = { x: e.touches[0].clientX, y: e.touches[0].clientY };
      timer = window.setTimeout(() => fire(cell), LONG_PRESS_MS);
    },
    { passive: true },
  );
  content.addEventListener(
    'touchmove',
    (e) => {
      const t = e.touches[0];
      if (pressAt && t && Math.hypot(t.clientX - pressAt.x, t.clientY - pressAt.y) > 10) clearTimeout(timer);
    },
    { passive: true },
  );
  for (const ev of ['touchend', 'touchcancel']) content.addEventListener(ev, () => clearTimeout(timer), { passive: true });
  content.addEventListener('contextmenu', (e) => {
    const cell = headerCell(e.target);
    if (!cell || host.blocked()) return;
    e.preventDefault();
    clearTimeout(timer);
    // الضغط المطوّل في أندرويد قد يرسل contextmenu بعد أن فتح المؤقّت الأدوات على الخلية نفسها
    if (!(firedOn === cell && Date.now() - firedAt < 800)) fire(cell);
  });
  // النقرة التي تلي الضغط المطوّل لا تُحسب، والنقر خارج العمود يُنهي تغيير العرض
  document.addEventListener(
    'click',
    (e) => {
      const el = e.target as Element;
      if (Date.now() - firedAt < 800 && firedOn?.contains(el)) {
        e.stopImmediatePropagation();
        e.preventDefault();
        return;
      }
      if (active && !active.bar.contains(el) && !active.handle.contains(el)) end();
    },
    true,
  );
  document.addEventListener('keydown', (e) => {
    const a = active;
    if (!a) return;
    const fs = fontSizeOf(a.table);
    const rtl = getComputedStyle(a.table).direction === 'rtl';
    const wider = (d: 1 | -1) => setWidth(a, stepWidth(columnWidth(a), d, fs));
    switch (e.key) {
      case 'ArrowRight': wider(rtl ? -1 : 1); break;
      case 'ArrowLeft': wider(rtl ? 1 : -1); break;
      case '+': case '=': wider(1); break;
      case '-': wider(-1); break;
      case '0': setWidth(a, null); break;
      case 'Escape': case 'Enter': end(); break;
      default: return;
    }
    e.preventDefault();
  });

  // ───────── إعادة القياس ─────────

  let again: number | undefined;
  const later = (only?: HTMLTableElement) => {
    clearTimeout(again);
    again = window.setTimeout(() => layout(only), 120);
  };
  window.addEventListener('resize', () => later());
  content.addEventListener('toggle', () => later(), true);
  content.addEventListener(
    'load',
    (e) => {
      const t = (e.target as Element).closest?.('table') as HTMLTableElement | null;
      if (t?.dataset.tw) later();
    },
    true,
  );

  return {
    /** مستند جديد: طريقة الملاءمة، ومفتاح الجداول، وما حفظه التطبيق من عروض. */
    setDocument(o: { kind: string; path: string; widths?: SavedWidths }): void {
      end();
      prefix = o.kind === 'mdDiff' ? 'd' : 'v';
      path = o.path;
      saved = {};
      for (const [k, v] of Object.entries(o.widths ?? {})) {
        if (/^[vd]\d{1,4}$/.test(k) && Array.isArray(v)) saved[k] = v.map((x) => (typeof x === 'number' && x > 0 ? x : null));
      }
    },
    setFit(f: TableFit | undefined, k: number | undefined): void {
      fit = f === 'off' || f === 'factor' ? f : 'screen';
      factor = Number(k) || 1.5;
    },
    layout,
    end,
    /** للاختبار: حالة تغيير العرض. */
    _active: () => (active ? { key: active.key, col: active.col } : null),
  };
}
