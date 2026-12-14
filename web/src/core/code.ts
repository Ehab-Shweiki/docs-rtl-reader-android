/**
 * عرض الملفات البرمجية: تلوين بـ highlight.js، أرقام أسطر، ومقارنة سطراً بسطر مع إبراز الفروقات داخل السطر.
 * يعمل على النصوص فقط (بلا DOM) حتى يمكن اختباره في Node.
 */
import { diffArrays } from 'diff';
import hljs from './hl';
import { tokenize } from './diff';
import { escapeHtml } from './renderer';

const NAME_LANG: Record<string, string> = {
  dockerfile: 'dockerfile',
  makefile: 'makefile',
  gnumakefile: 'makefile',
  'cmakelists.txt': 'cmake',
  gemfile: 'ruby',
  rakefile: 'ruby',
  podfile: 'ruby',
  jenkinsfile: 'groovy',
  '.gitignore': 'bash',
  '.gitattributes': 'bash',
  '.editorconfig': 'ini',
  '.env': 'bash',
  'cargo.lock': 'toml',
};

const EXT_LANG: Record<string, string> = {
  kt: 'kotlin',
  kts: 'kotlin',
  gradle: 'groovy',
  csproj: 'xml',
  props: 'xml',
  targets: 'xml',
  xaml: 'xml',
  svg: 'xml',
  vue: 'xml',
  razor: 'cshtml',
  cshtml: 'xml',
  mjs: 'javascript',
  cjs: 'javascript',
  jsonc: 'json',
  json5: 'json',
  yml: 'yaml',
  ps1: 'powershell',
  psm1: 'powershell',
  sln: 'ini',
  toml: 'ini',
  lock: 'yaml',
  txt: 'plaintext',
  log: 'plaintext',
  csv: 'plaintext',
};

/** لغة highlight.js المناسبة لمسار الملف، أو undefined للنص العادي. */
export function languageFor(path: string): string | undefined {
  const base = path.slice(path.lastIndexOf('/') + 1).toLowerCase();
  if (NAME_LANG[base]) return NAME_LANG[base];
  if (base.startsWith('dockerfile')) return 'dockerfile';
  const dot = base.lastIndexOf('.');
  if (dot < 0) return undefined;
  const ext = base.slice(dot + 1);
  const mapped = EXT_LANG[ext] ?? ext;
  if (mapped === 'plaintext') return undefined;
  return hljs.getLanguage(mapped) ? mapped : undefined;
}

/** يقسم النص إلى أسطر (السطر الأخير الفارغ بعد آخر \n لا يُحتسب). */
export function splitLines(text: string): string[] {
  if (!text) return [];
  const lines = text.split(/\r?\n/);
  if (lines[lines.length - 1] === '') lines.pop();
  return lines;
}

/**
 * يلوّن النص كاملاً (حتى تُفهم التعليقات والنصوص الممتدة على عدة أسطر) ثم يقسمه إلى أسطر HTML سليمة:
 * الوسوم المفتوحة عند نهاية سطر تُغلق وتُفتح من جديد في السطر التالي.
 */
export function highlightLines(text: string, lang: string | undefined): string[] {
  const lines = splitLines(text);
  if (!lines.length) return [];
  const src = lines.join('\n');
  let html: string;
  if (lang) {
    try {
      html = hljs.highlight(src, { language: lang, ignoreIllegals: true }).value;
    } catch {
      html = escapeHtml(src);
    }
  } else html = escapeHtml(src);

  const out: string[] = [];
  const stack: string[] = [];
  let cur = '';
  const re = /<span[^>]*>|<\/span>|\n/g;
  let last = 0;
  let m: RegExpExecArray | null;
  while ((m = re.exec(html))) {
    cur += html.slice(last, m.index);
    last = m.index + m[0].length;
    if (m[0] === '\n') {
      out.push(cur + '</span>'.repeat(stack.length));
      cur = stack.join('');
    } else if (m[0] === '</span>') {
      stack.pop();
      cur += m[0];
    } else {
      stack.push(m[0]);
      cur += m[0];
    }
  }
  cur += html.slice(last);
  out.push(cur + '</span>'.repeat(stack.length));
  return out;
}

/**
 * يلفّ مدى من أحرف النص (لا من HTML) بوسم span، مع احترام الوسوم والكيانات الموجودة:
 * يُغلق الإبراز قبل كل وسم ويُفتح بعده حتى يبقى HTML سليماً.
 */
export function markRanges(html: string, ranges: [number, number][], cls: string): string {
  if (!ranges.length) return html;
  const open = `<span class="${cls}">`;
  let out = '';
  let pos = 0; // موضع الحرف في النص
  let inMark = false;
  let r = 0;
  const inRange = (p: number) => {
    while (r < ranges.length && ranges[r][1] <= p) r++;
    return r < ranges.length && ranges[r][0] <= p && p < ranges[r][1];
  };
  for (let i = 0; i < html.length; ) {
    if (html[i] === '<') {
      const end = html.indexOf('>', i);
      const tag = html.slice(i, end + 1);
      if (inMark) out += '</span>';
      out += tag;
      if (inMark) out += open;
      i = end + 1;
      continue;
    }
    let ch = html[i];
    if (ch === '&') {
      const end = html.indexOf(';', i);
      if (end > i && end - i < 10) ch = html.slice(i, end + 1);
    }
    const want = inRange(pos);
    if (want && !inMark) {
      out += open;
      inMark = true;
    } else if (!want && inMark) {
      out += '</span>';
      inMark = false;
    }
    out += ch;
    i += ch.length;
    pos++;
  }
  if (inMark) out += '</span>';
  return out.replace(new RegExp(`<span class="${cls}"></span>`, 'g'), '');
}

/** مدى الأحرف المتغيرة في كل من السطرين القديم والجديد، على مستوى الكلمات. */
export function intraLineRanges(oldLine: string, newLine: string): { del: [number, number][]; ins: [number, number][]; ratio: number } {
  const parts = diffArrays(tokenize(oldLine), tokenize(newLine));
  const del: [number, number][] = [];
  const ins: [number, number][] = [];
  let o = 0;
  let n = 0;
  let same = 0;
  for (const p of parts) {
    const len = p.value.join('').length;
    if (p.removed) {
      del.push([o, o + len]);
      o += len;
    } else if (p.added) {
      ins.push([n, n + len]);
      n += len;
    } else {
      o += len;
      n += len;
      if (p.value.join('').trim()) same += len;
    }
  }
  const total = Math.max(oldLine.trim().length, newLine.trim().length, 1);
  return { del, ins, ratio: same / total };
}

export interface CodeOptions {
  /** عدد أسطر السياق حول كل تغيير قبل طيّ الأسطر غير المعدّلة. */
  context?: number;
  labels?: { folded?: (n: number) => string };
  /** جنباً إلى جنب: القديم في عمودين (الرقم والسطر) والجديد في عمودين، والسطر المعدَّل في صف واحد. */
  split?: boolean;
}

/** عرض ملف برمجي كامل بأرقام أسطر قابلة للربط (#L10). */
export function renderCode(text: string, path: string): string {
  const lines = highlightLines(text, languageFor(path));
  const rows = lines.map((l, i) => `<tr id="L${i + 1}" data-line="${i}"><td class="no" data-n="${i + 1}"></td><td class="src">${l || ' '}</td></tr>`);
  return `<table class="code" dir="ltr"><tbody>${rows.join('')}</tbody></table>`;
}

export interface CodeDiffResult {
  html: string;
  stats: { added: number; removed: number; modified: number };
}

interface Row {
  kind: 'ctx' | 'del' | 'add';
  oldNo?: number;
  newNo?: number;
  html: string;
  /** أول سطر في سلسلة تغيير (للتنقل ↑↓) */
  first?: boolean;
}

/** صف في العرض جنباً إلى جنب: جهة قديمة وجهة جديدة، وإحداهما قد تكون فارغة. */
interface SplitRow {
  kind: 'ctx' | 'chg';
  old?: { no: number; html: string };
  new?: { no: number; html: string };
  first?: boolean;
}

/** مقارنة ملفين برمجيين: عرض موحّد مع إبراز الكلمات المتغيرة داخل السطر وطيّ ما لم يتغير. */
export function renderCodeDiff(oldText: string, newText: string, path: string, opts: CodeOptions = {}): CodeDiffResult {
  const context = opts.context ?? 3;
  const folded = opts.labels?.folded ?? ((n: number) => `${n} unchanged lines`);
  const lang = languageFor(path);
  const oldLines = splitLines(oldText);
  const newLines = splitLines(newText);
  const oldHl = highlightLines(oldText, lang);
  const newHl = highlightLines(newText, lang);
  const parts = diffArrays(oldLines, newLines);

  const rows: Row[] = [];
  const split: SplitRow[] = [];
  const stats = { added: 0, removed: 0, modified: 0 };
  let oi = 0;
  let ni = 0;
  for (let c = 0; c < parts.length; c++) {
    const p = parts[c];
    if (!p.added && !p.removed) {
      for (let k = 0; k < p.value.length; k++) {
        split.push({ kind: 'ctx', old: { no: oi + 1, html: oldHl[oi] }, new: { no: ni + 1, html: newHl[ni] } });
        rows.push({ kind: 'ctx', oldNo: oi + 1, newNo: ni + 1, html: newHl[ni++] });
        oi++;
      }
      continue;
    }
    const removed: number[] = [];
    const added: number[] = [];
    while (c < parts.length && (parts[c].added || parts[c].removed)) {
      for (let k = 0; k < parts[c].value.length; k++) {
        if (parts[c].removed) removed.push(oi++);
        else added.push(ni++);
      }
      c++;
    }
    c--;
    // مزاوجة السطور المعدّلة بالترتيب لإبراز الكلمات المتغيرة داخلها
    const delHtml = removed.map((i) => oldHl[i]);
    const addHtml = added.map((i) => newHl[i]);
    const pairs = Math.min(removed.length, added.length);
    for (let k = 0; k < pairs; k++) {
      const r = intraLineRanges(oldLines[removed[k]], newLines[added[k]]);
      if (r.ratio >= 0.3) {
        delHtml[k] = markRanges(delHtml[k], r.del, 'x-del');
        addHtml[k] = markRanges(addHtml[k], r.ins, 'x-ins');
        stats.modified++;
      }
    }
    stats.removed += removed.length;
    stats.added += added.length;
    for (let k = 0; k < Math.max(removed.length, added.length); k++) {
      split.push({
        kind: 'chg',
        old: k < removed.length ? { no: removed[k] + 1, html: delHtml[k] } : undefined,
        new: k < added.length ? { no: added[k] + 1, html: addHtml[k] } : undefined,
        first: k === 0,
      });
    }
    removed.forEach((i, k) => rows.push({ kind: 'del', oldNo: i + 1, html: delHtml[k], first: k === 0 }));
    added.forEach((i, k) => rows.push({ kind: 'add', newNo: i + 1, html: addHtml[k], first: k === 0 && !removed.length }));
  }

  if (opts.split) {
    const body = foldRows(split, context, 4, folded, splitRowHtml);
    const cols = '<colgroup><col class="no"><col><col class="no"><col></colgroup>';
    return { html: `<table class="code code-diff code-split" dir="ltr">${cols}<tbody>${body}</tbody></table>`, stats };
  }
  return { html: `<table class="code code-diff" dir="ltr"><tbody>${foldRows(rows, context, 3, folded, rowHtml)}</tbody></table>`, stats };
}

/** الأسطر غير المعدّلة البعيدة عن أي تغيير تُطوى خلف صف يفتحها. */
function foldRows<R extends { kind: string }>(
  rows: R[],
  context: number,
  span: number,
  folded: (n: number) => string,
  html: (r: R, extra: string) => string,
): string {
  const near = new Array(rows.length).fill(false);
  rows.forEach((row, i) => {
    if (row.kind === 'ctx') return;
    for (let j = Math.max(0, i - context); j <= Math.min(rows.length - 1, i + context); j++) near[j] = true;
  });
  const out: string[] = [];
  let foldId = 0;
  for (let i = 0; i < rows.length; ) {
    if (rows[i].kind === 'ctx' && !near[i]) {
      let j = i;
      while (j < rows.length && rows[j].kind === 'ctx' && !near[j]) j++;
      const id = foldId++;
      out.push(`<tr class="fold" data-fold="${id}"><td colspan="${span}">⋯ ${escapeHtml(folded(j - i))}</td></tr>`);
      for (let k = i; k < j; k++) out.push(html(rows[k], ` folded f${id}`));
      i = j;
      continue;
    }
    out.push(html(rows[i], ''));
    i++;
  }
  return out.join('');
}

function splitRowHtml(r: SplitRow, extra: string): string {
  // data-side: أي جهة هذا النص، فتُقرأ كل نسخة وحدها (عبارات الملاحظات)
  const side = (s: SplitRow['old'], mark: string, which: string) =>
    s ? `<td class="no" data-n="${s.no}"></td><td class="src${r.kind === 'chg' ? ` ${mark}` : ''}" data-side="${which}">${s.html || ' '}</td>` : '<td class="no"></td><td class="src void"></td>';
  const line = r.new ? ` data-line="${r.new.no - 1}"` : '';
  return `<tr class="sbs-${r.kind}${r.first ? ' chg' : ''}${extra}"${line}>${side(r.old, 'del', 'old')}${side(r.new, 'add', 'new')}</tr>`;
}

function rowHtml(r: Row, extra: string): string {
  const cls = `ln-${r.kind}${r.first ? ' chg' : ''}${extra}`;
  const line = r.newNo !== undefined ? ` data-line="${r.newNo - 1}"` : '';
  return (
    `<tr class="${cls}"${line}><td class="no" data-n="${r.oldNo ?? ''}"></td><td class="no" data-n="${r.newNo ?? ''}"></td>` +
    `<td class="src">${r.html || ' '}</td></tr>`
  );
}
