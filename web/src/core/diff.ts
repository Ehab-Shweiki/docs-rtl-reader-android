/**
 * عرض الفروقات «المنسّقة»: يقارن المستند الحالي بنسخة أساس (git HEAD أو الملف المحفوظ)
 * على مستوى كتل Markdown، ثم على مستوى الكلمات داخل الكتل المعدّلة، ويُخرج HTML معروضاً
 * (وليس نصاً خاماً) تظهر فيه الإضافات والحذوفات مضمّنة في مكانها.
 */
import type MarkdownIt from 'markdown-it';
import { diffArrays } from 'diff';
import { RenderEnv } from './renderer';

export interface Block {
  type: string;
  /** أول سطر (يبدأ من 0) */
  start: number;
  /** السطر التالي لآخر سطر */
  end: number;
  src: string;
}

export interface DiffStats {
  added: number;
  removed: number;
  modified: number;
}

export type Granularity = 'word' | 'block';

/** موحّد: التغييرات في مكانها من المستند الجديد. جنباً إلى جنب: القديم في عمود والجديد في آخر. */
export type DiffLayout = 'inline' | 'split';

// محارف من «منطقة الاستخدام الخاص» في يونيكود تُستعمل علامات مؤقتة داخل نص Markdown.
const INS_S = '';
const INS_E = '';
const DEL_S = '';
const DEL_E = '';
const MARKERS = /[-]/g;

/** يقسم المستند إلى كتل المستوى الأعلى (فقرة، عنوان، قائمة كاملة، جدول، كتلة شيفرة...). */
export function splitBlocks(md: MarkdownIt, text: string, env: RenderEnv = {}): Block[] {
  const lines = text.split(/\r?\n/);
  const tokens = md.parse(text, { ...env });
  const blocks: Block[] = [];
  for (const t of tokens) {
    if (t.level !== 0 || !t.map || t.nesting === -1) continue;
    const [start, end] = t.map;
    blocks.push({ type: t.type.replace(/_open$/, ''), start, end, src: lines.slice(start, end).join('\n') });
  }
  return blocks;
}

function normalize(src: string): string {
  return src.replace(/[ \t]+$/gm, '');
}

/** بادئة صياغة الكتلة في أول السطر (قائمة، عنوان، اقتباس، مربع مهمة) يجب ألا تُلفّ بالعلامات. */
const LINE_PREFIX = /^[ \t]*(?:(?:[-*+]|\d{1,9}[.)])[ \t]+|#{1,6}[ \t]+|>[ \t]?)*(?:\[[ xX]\][ \t]+)?/;

/**
 * يلفّ مقطعاً من النص بعلامتي البداية والنهاية، سطراً سطراً، مع إبقاء بادئات الصياغة خارج العلامات
 * حتى لا تنكسر بنية القوائم والعناوين.
 */
function wrap(text: string, s: string, e: string, atLineStart: boolean): string {
  const parts = text.split('\n');
  return parts
    .map((line, i) => {
      if (!line) return line;
      let prefix = '';
      if (i > 0 || atLineStart) {
        const m = LINE_PREFIX.exec(line);
        if (m) {
          prefix = m[0];
          line = line.slice(prefix.length);
        }
      }
      if (!line.trim()) return prefix + line;
      // المسافات الطرفية تبقى خارج العلامات حتى لا تُفسد قواعد التأكيد (** و _)
      const lead = /^\s*/.exec(line)![0];
      const trail = /\s*$/.exec(line)![0];
      const core = line.slice(lead.length, line.length - trail.length);
      return prefix + lead + s + core + e + trail;
    })
    .join('\n');
}

/** يبني نص Markdown مدمجاً تُعلَّم فيه الكلمات المضافة والمحذوفة. */
/**
 * تقسيم إلى كلمات يدعم كل لغات يونيكود (العربية والعبرية وغيرهما) بما فيها علامات التشكيل،
 * على عكس مقسّم مكتبة diff الذي يعامل الحروف غير اللاتينية كعلامات ترقيم منفصلة.
 */
// المعادلة داخل السطر ($...$ و $`...`$) كلمة واحدة: تغيير فيها يستبدلها كلها، فلا تقع علامة داخلها
const WORD_RE = /\$`[^`\n]*`\$|\$(?=[^\s$])(?:[^$\n]*?[^\s\\$])?\$(?!\d)|[\p{L}\p{N}\p{M}_\u200C\u200D]+|\n|[^\S\n]+|[^\p{L}\p{N}\p{M}\s]/gu;
export function tokenize(s: string): string[] {
  return s.match(WORD_RE) ?? [];
}

/** أجزاء المقارنة بين نصين كلمةً كلمة، مع دمج المسافة المنفردة بين تغييرين ليظهرا عبارة واحدة. */
function changeParts(oldSrc: string, newSrc: string): { added?: boolean; removed?: boolean; value: string }[] {
  const parts = diffArrays(tokenize(oldSrc), tokenize(newSrc));
  // دمج المسافات المنفردة المتساوية بين تغييرين متتاليين حتى يظهر التغيير كعبارة واحدة
  const merged: { added?: boolean; removed?: boolean; value: string }[] = [];
  for (let i = 0; i < parts.length; i++) {
    const p = parts[i];
    const value = p.value.join('');
    const prev = parts[i - 1];
    const next = parts[i + 1];
    if (!p.added && !p.removed && /^[^\S\n]+$/.test(value) && prev && next && (prev.added || prev.removed) && (next.added || next.removed)) {
      merged.push({ removed: true, value }, { added: true, value });
      continue;
    }
    merged.push({ added: p.added, removed: p.removed, value });
  }
  return merged;
}

export function mergeWithMarkers(oldSrc: string, newSrc: string): string {
  const merged = changeParts(oldSrc, newSrc);
  // ترتيب كل سلسلة تغييرات: المحذوف أولاً ثم المضاف
  let out = '';
  for (let i = 0; i < merged.length; ) {
    if (!merged[i].added && !merged[i].removed) {
      out += merged[i++].value;
      continue;
    }
    let del = '';
    let ins = '';
    while (i < merged.length && (merged[i].added || merged[i].removed)) {
      if (merged[i].removed) del += merged[i].value;
      else ins += merged[i].value;
      i++;
    }
    if (del) out += wrap(del, DEL_S, DEL_E, out === '' || out.endsWith('\n'));
    if (ins) out += wrap(ins, INS_S, INS_E, out === '' || out.endsWith('\n'));
  }
  return out;
}

/**
 * نص جهة واحدة للعرض جنباً إلى جنب: القديم بكلماته المحذوفة معلَّمةً، أو الجديد بالمضافة.
 * النص هو نص تلك الجهة نفسه حرفاً بحرف، فلا تنكسر بنية قائمة أو فقرة.
 */
export function markSide(oldSrc: string, newSrc: string, side: 'old' | 'new'): string {
  const [s, e] = side === 'old' ? [DEL_S, DEL_E] : [INS_S, INS_E];
  let out = '';
  // سلسلة التغيير كلها تُعلَّم مرة واحدة، فتظهر العبارة المحذوفة (أو المضافة) وسماً واحداً
  let run = '';
  const flush = () => {
    if (run) out += wrap(run, s, e, out === '' || out.endsWith('\n'));
    run = '';
  };
  for (const p of changeParts(oldSrc, newSrc)) {
    if (!p.added && !p.removed) {
      flush();
      out += p.value;
    } else if (side === 'old' ? p.removed : p.added) run += p.value;
  }
  flush();
  return out;
}

const VOID_TAGS = new Set(['br', 'hr', 'img', 'input', 'wbr', 'col', 'area', 'source']);

/**
 * يستبدل العلامات بوسوم <ins>/<del> بعد العرض. يعيد undefined إذا تقاطعت علامة مع حدود وسم HTML
 * (أي أن الدمج كسر البنية) ليُستعمل حينها العرض على مستوى الكتلة.
 */
export function markersToHtml(html: string): string | undefined {
  const re = /[-]|<\/?([a-zA-Z][\w-]*)[^>]*?(\/?)>/g;
  let open: string | undefined;
  let stack: string[] = [];
  let m: RegExpExecArray | null;
  while ((m = re.exec(html))) {
    const tok = m[0];
    if (tok === INS_S || tok === DEL_S) {
      if (open) return undefined;
      open = tok;
      stack = [];
    } else if (tok === INS_E || tok === DEL_E) {
      if (!open || (tok === INS_E) !== (open === INS_S) || stack.length) return undefined;
      open = undefined;
    } else if (open) {
      const name = m[1].toLowerCase();
      if (VOID_TAGS.has(name) || m[2] === '/') continue;
      if (tok.startsWith('</')) {
        if (stack.pop() !== name) return undefined;
      } else stack.push(name);
    }
  }
  if (open) return undefined;
  // العلامات داخل الوسوم (مثل نص alt لصورة تغيّر وصفها) تُحذف: تحويلها إلى <ins> يكسر الخاصية
  const markers = new RegExp(`[${INS_S}${INS_E}${DEL_S}${DEL_E}]`, 'g');
  const tags: Record<string, string> = {
    [INS_S]: '<ins class="diff-ins">',
    [INS_E]: '</ins>',
    [DEL_S]: '<del class="diff-del">',
    [DEL_E]: '</del>',
  };
  return html.replace(new RegExp(`<[^>]*>|${markers.source}`, 'g'), (tok) =>
    tok.length > 1 ? tok.replace(markers, '') : tags[tok],
  );
}


// ───────── الجداول: مقارنة صفاً بصف وخلية بخلية ─────────

/** خلايا صف جدول (بلا الشرطتين الخارجيتين)؛ الشرطة المهرّبة \| تبقى داخل خليتها. */
function splitRow(line: string): string[] {
  let t = line.trim();
  if (t.startsWith('|')) t = t.slice(1);
  if (t.endsWith('|') && !t.endsWith('\\|')) t = t.slice(0, -1);
  const cells: string[] = [];
  let cur = '';
  for (let i = 0; i < t.length; i++) {
    const c = t[i];
    if (c === '\\' && i + 1 < t.length) {
      cur += c + t[i + 1];
      i++;
    } else if (c === '|') {
      cells.push(cur.trim());
      cur = '';
    } else cur += c;
  }
  cells.push(cur.trim());
  return cells;
}

/** هل الصفان صف واحد عُدِّل؟ نصف خلاياهما على الأقل متطابق، أو خليتهما الأولى (المفتاح) متطابقة. */
function sameRow(a: string[], b: string[]): boolean {
  if (a.length !== b.length) return false;
  let eq = 0;
  for (let i = 0; i < a.length; i++) if (a[i] === b[i]) eq++;
  return eq > 0 && (eq * 2 >= a.length || (a[0] === b[0] && a[0] !== ''));
}

type RowKind = 'eq' | 'mod' | 'added' | 'removed';
interface MergedRow {
  cells: string[];
  /** خلايا الصف القديم لصف معدَّل (والرأس)، لتُعلَّم الكلمات المتغيرة في أي جهة. */
  old?: string[];
  kind: RowKind;
  /** رقم السطر داخل الجدول الجديد؛ undefined للصف المحذوف (لا وجود له فيه). */
  line?: number;
}

const wrapCell = (cell: string, s: string, e: string) => (cell ? wrap(cell, s, e, false) : cell);

/**
 * يدمج جدولين في جدول واحد: الصف الذي لم يتغيّر يبقى كما هو، والصف المعدَّل يُعرض مرة واحدة
 * وتُعلَّم فيه الكلمات المتغيرة وحدها، والصف المحذوف يبقى في مكانه (تحت الصف الذي قبله)
 * لا في آخر الجدول، والمضاف يُعلَّم. يعيد undefined إن اختلف عدد الأعمدة أو انكسرت البنية
 * فيُعرض الجدولان كاملين كما كان.
 */
function renderTableDiff(
  md: MarkdownIt,
  o: Block,
  n: Block,
  env: RenderEnv,
  refs: RenderEnv['references'],
  words: boolean,
  side?: 'old' | 'new',
): string | undefined {
  const oLines = o.src.split('\n');
  const nLines = n.src.split('\n');
  if (oLines.length < 2 || nLines.length < 2) return undefined;
  const oHead = splitRow(oLines[0]);
  const nHead = splitRow(nLines[0]);
  if (oHead.length !== nHead.length) return undefined;
  const cols = nHead.length;

  const rows: MergedRow[] = [];
  // خلايا صف معدَّل كما تُعرض: مدمجة في العرض الموحّد، أو جهة واحدة جنباً إلى جنب
  const mergeCells = (a: string[], b: string[]) =>
    (side === 'old' ? a : b).map((cell, i) =>
      a[i] === b[i] || !words ? cell : side ? markSide(a[i] ?? '', b[i] ?? '', side) : mergeWithMarkers(a[i], b[i]),
    );
  const header = nHead.some((c, i) => c !== oHead[i]);
  rows.push({ cells: nHead, old: oHead, kind: header ? 'mod' : 'eq', line: 0 });

  const oBody = oLines.slice(2).map((l) => normalize(l.trim()));
  const nBody = nLines.slice(2).map((l) => normalize(l.trim()));
  const changes = diffArrays(oBody, nBody);
  let oi = 0;
  let ni = 0;
  for (let c = 0; c < changes.length; c++) {
    const ch = changes[c];
    const count = ch.count ?? ch.value.length;
    if (!ch.added && !ch.removed) {
      for (let k = 0; k < count; k++, ni++) rows.push({ cells: splitRow(nLines[2 + ni]), kind: 'eq', line: 2 + ni });
      oi += count;
      continue;
    }
    const removed: string[][] = [];
    const added: { cells: string[]; line: number }[] = [];
    while (c < changes.length && (changes[c].added || changes[c].removed)) {
      const cc = changes[c];
      const k = cc.count ?? cc.value.length;
      for (let i = 0; i < k; i++) {
        if (cc.removed) removed.push(splitRow(oLines[2 + oi++]));
        else {
          added.push({ cells: splitRow(nLines[2 + ni]), line: 2 + ni });
          ni++;
        }
      }
      c++;
    }
    c--;
    // الصف المضاف يُزاوَج بأول صف محذوف يشبهه؛ ما قبله من المحذوفات يبقى في مكانه فوقه
    let r = 0;
    for (const a of added) {
      const j = removed.findIndex((old, idx) => idx >= r && sameRow(old, a.cells));
      if (j === -1) {
        rows.push({ cells: a.cells, kind: 'added', line: a.line });
        continue;
      }
      while (r < j) rows.push({ cells: removed[r++], kind: 'removed' });
      rows.push({ cells: a.cells, old: removed[r++], kind: 'mod', line: a.line });
    }
    while (r < removed.length) rows.push({ cells: removed[r++], kind: 'removed' });
  }

  // جنباً إلى جنب: الجهة القديمة بلا الصفوف المضافة، والجديدة بلا المحذوفة
  const shown = rows.filter((r, i) => i === 0 || !(side === 'old' && r.kind === 'added') && !(side === 'new' && r.kind === 'removed'));
  const cellsOf = (r: MergedRow) => (r.kind === 'mod' || (r.kind === 'eq' && r.old) ? mergeCells(r.old!, r.cells) : r.cells);
  // نص Markdown المدمج: الصف المحذوف كل خلاياه بعلامة الحذف، والمضاف كل خلاياه بعلامة الإضافة
  const src = [
    '| ' + cellsOf(rows[0]).join(' | ') + ' |',
    side === 'old' ? oLines[1] : nLines[1],
    ...shown.slice(1).map((r) => {
      const cells = cellsOf(r).slice(0, cols);
      while (cells.length < cols) cells.push('');
      const text = r.kind === 'removed' ? cells.map((x) => wrapCell(x, DEL_S, DEL_E)) : r.kind === 'added' && words ? cells.map((x) => wrapCell(x, INS_S, INS_E)) : cells;
      return '| ' + text.join(' | ') + ' |';
    }),
  ].join('\n');
  const html = markersToHtml(
    md.render(src, { ...env, references: { ...(refs || {}) }, lineOffset: n.start, noLines: side === 'old' }),
  );
  if (html === undefined) return undefined;
  if (side === 'old') {
    let k = 0;
    return html.replace(/<tr([^>]*)>/g, (m, attrs: string) => {
      const row = shown[k++];
      const cls = row?.kind === 'removed' ? 'diff-removed' : row?.kind === 'mod' ? 'diff-mod' : '';
      if (!cls) return m;
      return /\sclass="/.test(attrs) ? `<tr${attrs.replace(/\sclass="([^"]*)"/, (_c, x: string) => ` class="${x} ${cls}"`)}>` : `<tr${attrs} class="${cls}">`;
    });
  }

  // صفوف <tr> بالترتيب: الرأس ثم الأجسام. تُصحَّح أرقام أسطرها وتُوسَم بما حدث لها
  let k = 0;
  const fixed = html.replace(/<tr([^>]*)>/g, (_m, attrs: string) => {
    const row = shown[k++];
    if (!row) return _m;
    let a = attrs.replace(/\sdata-line(?:-end)?="\d+"/g, '').replace(/\sclass="([^"]*)"/, (_c, cls: string) => ` class="${cls}"`);
    const cls = row.kind === 'removed' ? 'diff-removed' : row.kind === 'added' ? 'diff-added' : row.kind === 'mod' ? 'diff-mod' : '';
    if (cls) a = /\sclass="/.test(a) ? a.replace(/\sclass="([^"]*)"/, (_c, x: string) => ` class="${x} ${cls}"`) : `${a} class="${cls}"`;
    if (row.line !== undefined) a += ` data-line="${n.start + row.line}" data-line-end="${n.start + row.line + 1}"`;
    return `<tr${a}>`;
  });
  // نهاية الجدول كما في المستند الجديد (الصفوف المحذوفة لا تحسب)
  return fixed.replace(/(<table[^>]*?)data-line-end="\d+"/, `$1data-line-end="${n.end}"`);
}

const BLOCK_LEVEL_ONLY = /^(table|html_block|hr|math_block)$/;
/** كتلة معادلة أو مخطط: تُقارَن كاملةً (القديمة والجديدة)، لا كلمةً كلمة داخل نصها. */
const RICH_FENCE = /^\s*(?:`{3,}|~{3,})\s*(?:math|mermaid)\b/;
const wholeBlock = (b: Block): boolean => BLOCK_LEVEL_ONLY.test(b.type) || (b.type === 'fence' && RICH_FENCE.test(b.src));

export interface DiffRenderResult {
  html: string;
  stats: DiffStats;
}

/**
 * يعرض المستند الحالي مع إبراز الفروقات مقارنةً بالأساس.
 * @param env بيئة العرض (الاتجاه، تعريفات الروابط المرجعية...)
 */
export function renderDiff(
  md: MarkdownIt,
  oldText: string,
  newText: string,
  env: RenderEnv,
  granularity: Granularity = 'word',
  layout: DiffLayout = 'inline',
): DiffRenderResult {
  if (layout === 'split') return renderSplit(md, oldText, newText, env, granularity);
  // نحلل المستندين كاملين أولاً لجمع تعريفات الروابط المرجعية
  const oldEnv: RenderEnv = { ...env };
  md.parse(oldText, oldEnv);
  const newEnv: RenderEnv = { ...env };
  md.parse(newText, newEnv);

  const oldBlocks = splitBlocks(md, oldText, env);
  const newBlocks = splitBlocks(md, newText, env);

  const renderBlock = (b: Block, refs: RenderEnv['references'], extra: Partial<RenderEnv> = {}) =>
    md.render(b.src, { ...env, references: { ...(refs || {}) }, lineOffset: b.start, ...extra });

  const changes = diffArrays(
    oldBlocks.map((b) => normalize(b.src)),
    newBlocks.map((b) => normalize(b.src)),
  );

  const stats: DiffStats = { added: 0, removed: 0, modified: 0 };
  const out: string[] = [];
  let oi = 0;
  let ni = 0;

  const emitRemoved = (b: Block) => {
    stats.removed++;
    out.push(`<div class="diff-block diff-removed" data-diff="removed">${renderBlock(b, oldEnv.references, { noLines: true })}</div>`);
  };
  const emitAdded = (b: Block) => {
    stats.added++;
    out.push(`<div class="diff-block diff-added" data-diff="added" data-line="${b.start}">${renderBlock(b, newEnv.references)}</div>`);
  };
  const emitModified = (o: Block, n: Block) => {
    stats.modified++;
    // جدول: صفاً بصف، فلا يُحذف ويُضاف ما لم يتغيّر
    if (o.type === 'table' && n.type === 'table') {
      const refs = { ...(oldEnv.references || {}), ...(newEnv.references || {}) };
      const table = renderTableDiff(md, o, n, env, refs, granularity === 'word');
      if (table !== undefined) {
        out.push(`<div class="diff-block diff-modified" data-diff="modified" data-line="${n.start}">${table}</div>`);
        return;
      }
    }
    if (granularity === 'word' && o.type === n.type && !wholeBlock(n)) {
      const merged = mergeWithMarkers(o.src, n.src);
      const html = md.render(merged, {
        ...env,
        references: { ...(oldEnv.references || {}), ...(newEnv.references || {}) },
        lineOffset: n.start,
      });
      const withTags = markersToHtml(html);
      if (withTags !== undefined) {
        out.push(`<div class="diff-block diff-modified" data-diff="modified" data-line="${n.start}">${withTags}</div>`);
        return;
      }
    }
    // احتياطي: عرض الكتلة القديمة محذوفة ثم الجديدة مضافة
    out.push(
      `<div class="diff-block diff-modified diff-modified-split" data-diff="modified" data-line="${n.start}">` +
        `<div class="diff-removed">${renderBlock(o, oldEnv.references, { noLines: true })}</div>` +
        `<div class="diff-added">${renderBlock(n, newEnv.references)}</div></div>`,
    );
  };

  for (let c = 0; c < changes.length; c++) {
    const ch = changes[c];
    const count = ch.count ?? ch.value.length;
    if (!ch.added && !ch.removed) {
      for (let k = 0; k < count; k++) out.push(renderBlock(newBlocks[ni++], newEnv.references));
      oi += count;
      continue;
    }
    // نجمع سلسلة حذف/إضافة متجاورة ونزاوج عناصرها ككتل «معدّلة»
    const removed: Block[] = [];
    const added: Block[] = [];
    while (c < changes.length && (changes[c].added || changes[c].removed)) {
      const cc = changes[c];
      const n = cc.count ?? cc.value.length;
      for (let k = 0; k < n; k++) {
        if (cc.removed) removed.push(oldBlocks[oi++]);
        else added.push(newBlocks[ni++]);
      }
      c++;
    }
    c--;
    // مزاوجة الكتل من النوع نفسه بالترتيب؛ ما تبقّى يُعرض حذفاً أو إضافةً
    let r = 0;
    for (const a of added) {
      const j = removed.findIndex((o, idx) => idx >= r && o.type === a.type);
      if (j === -1) {
        emitAdded(a);
        continue;
      }
      while (r < j) emitRemoved(removed[r++]);
      emitModified(removed[r++], a);
    }
    while (r < removed.length) emitRemoved(removed[r++]);
  }

  return { html: out.join('\n').replace(MARKERS, ''), stats };
}

// ───────── جنباً إلى جنب ─────────

/** صف من عمودين: الجهة القديمة (بلا أرقام أسطر، فلا تُختار للتعليق) والجديدة. */
function sbsRow(kind: 'eq' | 'added' | 'removed' | 'modified', oldHtml?: string, newHtml?: string, newLine?: number): string {
  const cell = (cls: string, html: string | undefined, mark: string) =>
    html === undefined ? `<div class="${cls} sbs-void"></div>` : `<div class="${cls}${mark}">${html}</div>`;
  const chg = kind === 'eq' ? '' : ` sbs-chg sbs-${kind}`;
  const line = newLine !== undefined ? ` data-sbs-line="${newLine}"` : '';
  return (
    `<div class="sbs-row${chg}" data-diff="${kind}"${line}>` +
    cell('sbs-old', oldHtml, kind === 'eq' ? '' : ' sbs-del') +
    cell('sbs-new', newHtml, kind === 'eq' ? '' : ' sbs-add') +
    '</div>'
  );
}

/**
 * المقارنة جنباً إلى جنب: الكتل بالمطابقة نفسها، كل كتلة صف؛ في الكتلة المعدّلة تُعلَّم الكلمات
 * المحذوفة في جهتها القديمة والمضافة في الجديدة، والجدول المعدَّل جدولان يُعلَّم في كلٍّ صفوفه.
 */
function renderSplit(md: MarkdownIt, oldText: string, newText: string, env: RenderEnv, granularity: Granularity): DiffRenderResult {
  const oldEnv: RenderEnv = { ...env };
  md.parse(oldText, oldEnv);
  const newEnv: RenderEnv = { ...env };
  md.parse(newText, newEnv);
  const oldBlocks = splitBlocks(md, oldText, env);
  const newBlocks = splitBlocks(md, newText, env);
  const both = { ...(oldEnv.references || {}), ...(newEnv.references || {}) };
  const render = (src: string, refs: RenderEnv['references'], extra: Partial<RenderEnv>) =>
    md.render(src, { ...env, references: { ...(refs || {}) }, ...extra });
  const oldHtml = (b: Block) => render(b.src, oldEnv.references, { lineOffset: b.start, noLines: true });
  const newHtml = (b: Block) => render(b.src, newEnv.references, { lineOffset: b.start });

  const stats: DiffStats = { added: 0, removed: 0, modified: 0 };
  const out: string[] = [];
  const modified = (o: Block, n: Block) => {
    stats.modified++;
    const words = granularity === 'word';
    if (o.type === 'table' && n.type === 'table') {
      const left = renderTableDiff(md, o, n, env, both, words, 'old');
      const right = renderTableDiff(md, o, n, env, both, words, 'new');
      if (left !== undefined && right !== undefined) return out.push(sbsRow('modified', left, right, n.start));
    }
    if (words && o.type === n.type && !wholeBlock(n)) {
      const left = markersToHtml(render(markSide(o.src, n.src, 'old'), both, { lineOffset: o.start, noLines: true }));
      const right = markersToHtml(render(markSide(o.src, n.src, 'new'), both, { lineOffset: n.start }));
      if (left !== undefined && right !== undefined) return out.push(sbsRow('modified', left, right, n.start));
    }
    out.push(sbsRow('modified', oldHtml(o), newHtml(n), n.start));
  };

  const changes = diffArrays(oldBlocks.map((b) => normalize(b.src)), newBlocks.map((b) => normalize(b.src)));
  let oi = 0;
  let ni = 0;
  for (let c = 0; c < changes.length; c++) {
    const ch = changes[c];
    const count = ch.count ?? ch.value.length;
    if (!ch.added && !ch.removed) {
      for (let k = 0; k < count; k++) out.push(sbsRow('eq', oldHtml(oldBlocks[oi++]), newHtml(newBlocks[ni++])));
      continue;
    }
    const removed: Block[] = [];
    const added: Block[] = [];
    while (c < changes.length && (changes[c].added || changes[c].removed)) {
      const cc = changes[c];
      const k = cc.count ?? cc.value.length;
      for (let i = 0; i < k; i++) {
        if (cc.removed) removed.push(oldBlocks[oi++]);
        else added.push(newBlocks[ni++]);
      }
      c++;
    }
    c--;
    let r = 0;
    for (const a of added) {
      const j = removed.findIndex((o, idx) => idx >= r && o.type === a.type);
      if (j === -1) {
        stats.added++;
        out.push(sbsRow('added', undefined, newHtml(a), a.start));
        continue;
      }
      while (r < j) {
        stats.removed++;
        out.push(sbsRow('removed', oldHtml(removed[r++])));
      }
      modified(removed[r++], a);
    }
    while (r < removed.length) {
      stats.removed++;
      out.push(sbsRow('removed', oldHtml(removed[r++])));
    }
  }
  return { html: `<div class="sbs">${out.join('\n').replace(MARKERS, '')}</div>`, stats };
}
