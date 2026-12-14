/**
 * تصدير المعروض صفحةً واحدة تُفتح في أي متصفح بلا التطبيق: ألوان المقارنة وخطوط الحذف وشكلها
 * كما تُرى، والأنماط والصور والخطوط داخل الملف نفسه. هنا ما لا يحتاج إلى متصفح (يُختبر في Node)؛
 * أخذ المعروض من الصفحة وتنظيفه في viewer/export.ts.
 */
import { encodePath, RepoIdentity } from './paths';

/** رأس الصفحة المصدَّرة: يكتبه التطبيق بلغته (اسم الملف، المستودع، الجهتان، ما تغيّر). */
export interface ExportHead {
  title: string;
  lines?: string[];
  /** سطر في آخر الصفحة: من أين صُدّرت ومتى. */
  footer?: string;
  /** لغة الرأس واتجاهه (لغة التطبيق)، لا اتجاه المستند. */
  lang?: string;
  dir?: 'rtl' | 'ltr';
}

export interface ExportParts {
  head: ExportHead;
  theme: 'light' | 'dark';
  /** أنماط العارض كلها، ثم ما يخص الصفحة المصدَّرة. */
  css: string;
  /** فئات body في العارض (التفاف الأسطر مثلاً) ونوع المعروض. */
  bodyClass?: string;
  kind?: string;
  /** فئات حاوية المعروض واتجاهها، وما فيها. */
  contentClass: string;
  contentDir?: string;
  html: string;
  /** سطر ما تغيّر (HTML من statsHtml)، تحت سطور الرأس. */
  stats?: string;
  /** سطور الشيفرة المطوية تُفتح باللمس (سكربت صغير؛ بدونه تبقى مطوية ويبقى الباقي كما هو). */
  folds?: boolean;
}

export function escapeHtml(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

/**
 * ما تختلف به الصفحة المصدَّرة عن العارض: لا فراغ في آخرها للتمرير، ورأس بخط النظام،
 * والمقارنة جنباً إلى جنب تصير جهة تحت جهة في شاشة ضيقة (من يفتحها على هاتف)، وما لم يتغيّر
 * يظهر مرة واحدة.
 */
export const EXPORT_CSS = `
.markdown-body { padding-bottom: 24px; }
.code-view { padding-bottom: 24px; }
.export-head { max-width: 980px; margin: 0 auto; padding: 14px 16px 10px; border-bottom: 1px solid var(--border); font: 14px/1.6 system-ui, -apple-system, "Segoe UI", "Noto Sans Arabic", Roboto, sans-serif; }
.export-head h1 { margin: 0 0 4px; font-size: 1.25em; font-weight: 600; overflow-wrap: anywhere; }
.export-head p { margin: 0; color: var(--muted); overflow-wrap: anywhere; }
.export-head .export-stats { margin-top: 6px; color: var(--fg); }
.export-stats .a { color: var(--diff-added-line); }
.export-stats .r { color: var(--diff-removed-line); }
.export-stats .m { color: var(--diff-modified-line); }
.export-foot { max-width: 980px; margin: 0 auto; padding: 10px 16px 18px; border-top: 1px solid var(--border); color: var(--muted); font: 12px/1.6 system-ui, -apple-system, "Segoe UI", "Noto Sans Arabic", Roboto, sans-serif; }
@media (max-width: 599px) {
  .sbs-row { grid-template-columns: minmax(0, 1fr); }
  .sbs-old { border-inline-end: 0; }
  .sbs-chg .sbs-old + .sbs-new { border-top: 1px dashed var(--border); }
  .sbs-void, .sbs-row[data-diff="eq"] > .sbs-old { display: none; }
}
@media print {
  .markdown-body, .code-view { padding-bottom: 0; }
  .code-diff tr.folded { display: table-row; }
  .code-diff tr.fold { display: none; }
}
`;

/** يفتح السطور المطوية في مقارنة الشيفرة عند لمس سطرها، كما في العارض. */
export const FOLD_SCRIPT =
  "document.addEventListener('click',function(e){var f=e.target.closest&&e.target.closest('tr.fold');if(!f)return;" +
  "var r=document.querySelectorAll('.f'+f.getAttribute('data-fold'));for(var i=0;i<r.length;i++)r[i].classList.remove('folded');f.parentNode.removeChild(f);});";

/** بصمة FOLD_SCRIPT في سياسة الصفحة. اختبار يحسبها من نصه، فتغيير السكربت دونها يُكشف. */
export const FOLD_SCRIPT_HASH = 'sha256-Vq809QrYZrK3Ggthp+mZzP4NT1/MJfFS+qUyI6XqikA=';

/**
 * سياسة أمان الصفحة المصدَّرة. المستند من مستودع لا يُوثق به، والعارض لا ينظّف HTML الخام بل
 * تمنع سياسة صفحته السكربتات. والصفحة المصدَّرة تُفتح في متصفح بلا تلك السياسة، فتحمل سياستها
 * معها: لا سكربت إلا سكربت الطي ببصمته، ولا إطارات ولا نماذج، والأنماط والخطوط من داخلها، والصور
 * من داخلها أو من روابطها الخارجية كما في العارض.
 */
export function exportCsp(folds: boolean): string {
  return [
    "default-src 'none'",
    `script-src ${folds ? `'${FOLD_SCRIPT_HASH}'` : "'none'"}`,
    "style-src 'unsafe-inline'",
    'img-src * data:',
    'media-src *',
    'font-src data:',
    "base-uri 'none'",
    "form-action 'none'",
  ].join('; ');
}

/** الصفحة كلها: لا تحمّل شيئاً من خارجها إلا الصور التي كانت روابط خارجية في المستند نفسه. */
export function exportDocument(p: ExportParts): string {
  const h = p.head;
  const lang = h.lang ? ` lang="${escapeHtml(h.lang)}"` : '';
  const headDir = h.dir ? ` dir="${h.dir}"` : '';
  const lines = (h.lines ?? []).map((l) => `<p>${escapeHtml(l)}</p>`).join('');
  const contentDir = p.contentDir ? ` dir="${escapeHtml(p.contentDir)}"` : '';
  const foot = h.footer ? `<footer class="export-foot"${headDir}>${escapeHtml(h.footer)}</footer>` : '';
  return (
    '<!DOCTYPE html>\n' +
    `<html${lang} data-theme="${p.theme}">\n<head>\n<meta charset="utf-8">\n` +
    `<meta http-equiv="Content-Security-Policy" content="${exportCsp(!!p.folds)}">\n` +
    '<meta name="viewport" content="width=device-width, initial-scale=1">\n' +
    '<meta name="generator" content="Docs RTL Reader">\n' +
    `<title>${escapeHtml(h.title)}</title>\n` +
    `<style>\n${p.css}\n${EXPORT_CSS}</style>\n</head>\n` +
    `<body class="${escapeHtml(p.bodyClass ?? '')}" data-kind="${escapeHtml(p.kind ?? '')}">\n` +
    `<header class="export-head"${headDir}><h1>${escapeHtml(h.title)}</h1>${lines}${p.stats ?? ''}</header>\n` +
    `<main id="content" class="${escapeHtml(p.contentClass)}"${contentDir}>${p.html}</main>\n` +
    foot +
    (p.folds ? `\n<script>${FOLD_SCRIPT}</script>` : '') +
    '\n</body>\n</html>\n'
  );
}

/** سطر ما تغيّر في رأس الصفحة، بألوان المقارنة وترتيبها في التطبيق: «+3 ~2 −1» مع أسمائها كما يكتبها. */
export function statsHtml(stats: { added: number; removed: number; modified: number }, labels: { added: string; removed: string; modified: string }): string {
  return (
    `<p class="export-stats"><span class="a">+${stats.added} ${escapeHtml(labels.added)}</span> · ` +
    `<span class="m">~${stats.modified} ${escapeHtml(labels.modified)}</span> · ` +
    `<span class="r">−${stats.removed} ${escapeHtml(labels.removed)}</span></p>`
  );
}

/** قاعدة @font-face في أنماط KaTeX: الخط واسمه ووزنه، وملف woff2 الذي يُضمَّن إن استُعمل. */
export interface FontFaceRule {
  family: string;
  weight: string;
  style: string;
  /** مسار ملف woff2 كما في الأنماط (fonts/KaTeX_Main-Regular.woff2). */
  file?: string;
  /** نص القاعدة كاملاً كما في الأنماط، لاستبداله. */
  rule: string;
}

const FONT_FACE = /@font-face\s*\{[^}]*\}/g;

export function fontFaces(css: string): FontFaceRule[] {
  const out: FontFaceRule[] = [];
  for (const m of css.match(FONT_FACE) ?? []) {
    const prop = (name: string): string | undefined => new RegExp(`${name}\\s*:\\s*([^;}]+)`).exec(m)?.[1].trim();
    const family = (prop('font-family') ?? '').replace(/^["']|["']$/g, '');
    const file = /url\(\s*["']?([^)"']+\.woff2)["']?\s*\)/.exec(m)?.[1];
    out.push({ family, weight: normalizeWeight(prop('font-weight') ?? '400'), style: prop('font-style') ?? 'normal', file, rule: m });
  }
  return out;
}

/** الوزن كما يكتبه المتصفح في FontFace (normal = 400، bold = 700). */
export function normalizeWeight(w: string): string {
  const v = w.trim().toLowerCase();
  return v === 'normal' ? '400' : v === 'bold' ? '700' : v;
}

/**
 * يضمّن الخطوط المستعملة في الأنماط نفسها ويحذف ما لم يُستعمل: [data] من مسار ملف woff2 إلى
 * عنوانه data:. قاعدة خط ليس له عنوان تُحذف (لم يُرسم به شيء، والمتصفح يستعمل غيره إن احتاج).
 */
export function inlineFonts(css: string, data: Record<string, string>): string {
  return css.replace(FONT_FACE, (rule) => {
    const file = /url\(\s*["']?([^)"']+\.woff2)["']?\s*\)/.exec(rule)?.[1];
    const url = file ? data[file] : undefined;
    if (!url) return '';
    return rule.replace(/src\s*:[^;}]+/, `src:url("${url}") format("woff2")`);
  });
}

/**
 * عنوان data: كما يصنعه FileReader، بنوعه وحده: «data:font/woff2; charset=utf-8;base64,...» (نوع
 * أرسله الخادم بمعامل) يصير «data:font/woff2;base64,...». [type] يحلّ محل النوع إن أُعطي.
 */
export function cleanDataUrl(url: string, type?: string): string {
  const m = /^data:([^,]*?);base64,/.exec(url);
  if (!m) return url;
  const t = type ?? (m[1].split(';')[0].trim() || 'application/octet-stream');
  return `data:${t};base64,${url.slice(m[0].length)}`;
}

/** يقسم نصاً طويلاً إلى أجزاء يُرسل كل منها إلى التطبيق في رسالة. */
export function chunks(s: string, size: number): string[] {
  if (s.length === 0) return [''];
  const out: string[] = [];
  for (let i = 0; i < s.length; i += size) out.push(s.slice(i, i + size));
  return out;
}

/**
 * رابط ملف من المستودع على منصته، لروابط المستند في الصفحة المصدَّرة (من يفتحها لا يملك
 * المستودع على جهازه). كرابط «مشاركة» في التطبيق: GitLab بـ «/-/blob/»، وغيره بـ «/blob/».
 * بلا هوية للمستودع: undefined، ويبقى نص الرابط بلا عنوان.
 */
export function webLink(
  repo: RepoIdentity | undefined,
  rev: string,
  path: string,
  at?: { anchor?: string; line?: number; lineEnd?: number },
): string | undefined {
  if (!repo?.host || !repo.owner || !repo.name) return undefined;
  const sep = repo.host.includes('gitlab') ? '/-/blob/' : '/blob/';
  let url = `https://${repo.host}/${repo.owner}/${repo.name}${sep}${encodeURIComponent(rev)}/${encodePath(path)}`;
  if (at?.line !== undefined) url += `#L${at.line}` + (at.lineEnd !== undefined && at.lineEnd !== at.line ? `-L${at.lineEnd}` : '');
  else if (at?.anchor) url += `#${encodeURIComponent(at.anchor)}`;
  return url;
}

/** نسخة الملف المحلي المضاف باليد خارج git (LocalFiles.REV في core): لا رابط له على المنصة. */
export const LOCAL_REV = '~local';

/** الصور تُضمَّن بهذا الحد للصورة الواحدة؛ الأكبر يبقى نصه البديل (فلا يصير الملف ضخماً بصورة واحدة). */
export const MAX_IMAGE_BYTES = 8 * 1024 * 1024;
