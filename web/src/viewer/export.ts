/**
 * تصدير المعروض صفحةً واحدة: نسخة مما في الصفحة الآن (المقارنة بشكلها، المعادلات والمخططات
 * مرسومة)، بلا ما يخص التطبيق (علامات التعليق، تطابقات البحث، أدوات الجداول)، والصور وخطوط
 * المعادلات داخل الملف، وروابط ملفات المستودع إلى المنصة.
 */
import { cleanDataUrl, ExportHead, exportDocument, fontFaces, inlineFonts, LOCAL_REV, MAX_IMAGE_BYTES, normalizeWeight, statsHtml, webLink } from '../core/export';
import { resolveLink, RepoIdentity } from '../core/paths';
import { chartImages } from './charts';

export interface ExportRequest {
  head: ExportHead;
  /** أسماء ما تغيّر بلغة التطبيق؛ بدونها لا يُكتب سطر ما تغيّر. */
  statLabels?: { added: string; removed: string; modified: string };
  /** شكل المقارنة في الصفحة؛ بدونه كما تُعرض. */
  layout?: 'inline' | 'under' | 'split';
  /**
   * تفاصيل المستودع: روابط ملفاته إلى صفحاتها على المنصة. false: تبقى نصوص الروابط بلا عنوان
   * ولا مسار، فلا يظهر من أي مستودع هي (الرأس يكتبه التطبيق بلا تفاصيل أيضاً). الافتراض true.
   */
  details?: boolean;
}

export interface ExportSource {
  content: HTMLElement;
  /** الملف المعروض ونسخته (لروابطه)، وهوية المستودع على منصته. */
  path: string;
  rev: string;
  repo?: RepoIdentity;
  theme: 'light' | 'dark';
  /** أنماط حجم الخط والمسافات التي اختارها المستخدم. */
  userCss: string;
  stats?: { added: number; removed: number; modified: number };
}

/** ما يُزال من النسخة: شارات التعليق والملاحظات وأدوات الجداول. */
const DROP = '.cm-badge, .cm-badge-row, .nt-badge, .nt-badge-row, .tw-handle, .tw-bar, .chart-shield';
/**
 * ما قد يعمل في الصفحة المصدَّرة دون إذن، أو يذهب بها إلى غيرها: يُزال، وسياسة الصفحة
 * ([exportCsp]) تمنعه أيضاً. في العارض تمنعه سياسة صفحته.
 */
const UNSAFE = 'script, meta, base, link, iframe, frame, frameset, object, embed, form';
/** سمات عناوين لا يُقبل فيها `javascript:` وما شابهه. */
const URL_ATTRS = new Set(['href', 'xlink:href', 'src', 'action', 'formaction', 'data', 'poster', 'background']);
/** فئات حالة في العارض لا معنى لها في صفحة ثابتة. */
const STATE_CLASSES = ['cm-has', 'cm-sel', 'line-hl', 'flash', 'tw-col', 'tw-host', 'tw-fit', 'tw-sized', 'tw-break', 'find-current', 'nt-elem'];

export async function buildExport(src: ExportSource, req: ExportRequest): Promise<string> {
  const charts = await chartImages(src.content);
  const clone = src.content.cloneNode(true) as HTMLElement;
  chartsAsImages(clone, charts);
  clean(clone);
  rewriteLinks(clone, req.details === false ? { ...src, repo: undefined, hidePaths: true } : src);
  await inlineImages(clone);
  const css = [await text('viewer.css'), src.userCss];
  if (clone.querySelector('.katex')) css.push(await katexCss());
  const body = Array.from(document.body.classList).filter((c) => c !== 'commenting').join(' ');
  return exportDocument({
    head: req.head,
    theme: src.theme,
    css: css.join('\n'),
    bodyClass: body,
    kind: document.body.dataset.kind,
    contentClass: clone.className,
    contentDir: clone.getAttribute('dir') ?? undefined,
    html: clone.innerHTML,
    stats: src.stats && req.statLabels ? statsHtml(src.stats, req.statLabels) : undefined,
    folds: !!clone.querySelector('tr.fold'),
  });
}

/**
 * الرسوم البيانية صور في الصفحة المصدَّرة: لا تحمل المكتبة، وسياستها تمنع السكربت. رسم لم تُؤخذ
 * صورته يبقى بما رُسم منه.
 */
function chartsAsImages(root: HTMLElement, images: (string | undefined)[]): void {
  root.querySelectorAll<HTMLElement>('.chart-block').forEach((block, i) => {
    const plot = block.querySelector('.chart-plot');
    const src = images[i];
    if (!plot || !src) return;
    const img = document.createElement('img');
    img.className = 'chart-img';
    img.alt = '';
    img.src = src;
    plot.replaceWith(img);
  });
}

function clean(root: HTMLElement): void {
  root.querySelectorAll(DROP).forEach((el) => el.remove());
  root.querySelectorAll(UNSAFE).forEach((el) => el.remove());
  root.querySelectorAll('*').forEach((el) => {
    for (const a of Array.from(el.attributes)) {
      const n = a.name.toLowerCase();
      const script = URL_ATTRS.has(n) && /^(javascript|vbscript|data:text\/html)/i.test(a.value.replace(/[\u0000-\u0020]/g, ''));
      if (n.startsWith('on') || n === 'srcdoc' || script) el.removeAttribute(a.name);
    }
  });
  // تطابقات البحث وعبارات الملاحظات: يبقى نصها في مكانه
  root.querySelectorAll('mark.find-hit, mark.nt-mark, mark.nt-pending').forEach((m) => {
    const parent = m.parentNode;
    if (!parent) return;
    while (m.firstChild) parent.insertBefore(m.firstChild, m);
    parent.removeChild(m);
  });
  // عروض الأعمدة حُسبت لشاشة هذا الجهاز: الصفحة تُفتح على غيرها، فيعود الجدول إلى عرضه الطبيعي
  root.querySelectorAll<HTMLTableElement>('table.tw-sized').forEach((t) => {
    Array.from(t.rows[0]?.cells ?? []).forEach((c) => {
      c.style.width = '';
      c.style.minWidth = '';
      if (!c.getAttribute('style')) c.removeAttribute('style');
    });
  });
  for (const cls of STATE_CLASSES) {
    root.querySelectorAll(`.${cls}`).forEach((el) => {
      el.classList.remove(cls);
      if (!el.getAttribute('class')) el.removeAttribute('class');
    });
  }
  root.normalize();
}

/**
 * روابط المستند: إلى عنوان في الصفحة نفسها تبقى، والخارجية تُفتح في نافذة أخرى، وروابط ملفات
 * المستودع تصير روابطها على المنصة بنسخة المعروض. ملف محلي أو مستودع بلا منصة معروفة: يبقى نص
 * الرابط بلا عنوان، ومساره في تلميحه.
 */
function rewriteLinks(root: HTMLElement, src: ExportSource & { hidePaths?: boolean }): void {
  root.querySelectorAll<HTMLAnchorElement>('a[href]').forEach((a) => {
    const t = resolveLink(a.getAttribute('href') ?? '', src.path, src.repo);
    if (t.kind === 'anchor') return;
    if (t.kind === 'external') {
      a.setAttribute('target', '_blank');
      a.setAttribute('rel', 'noopener noreferrer');
      return;
    }
    if (t.kind === 'repo' && t.path === src.path && !t.ref && t.anchor && t.line === undefined) {
      a.setAttribute('href', `#${t.anchor}`);
      return;
    }
    const rev = t.kind === 'repo' ? t.ref ?? src.rev : src.rev;
    const url = t.kind === 'repo' && rev !== LOCAL_REV ? webLink(src.repo, rev, t.path, t) : undefined;
    if (url) {
      a.setAttribute('href', url);
      a.setAttribute('target', '_blank');
      a.setAttribute('rel', 'noopener noreferrer');
    } else {
      a.removeAttribute('href');
      if (t.kind === 'repo' && !src.hidePaths) a.setAttribute('title', t.path);
    }
  });
}

/** صور المستودع (عناوين التطبيق) تُضمَّن في الملف؛ الصور الخارجية تبقى روابطها. */
async function inlineImages(root: HTMLElement): Promise<void> {
  const own = (u: string): boolean => u.startsWith(`${location.origin}/`);
  // مصادر <picture> البديلة بعناوين التطبيق لا تُفتح خارجه: تبقى الصورة الأساسية وحدها
  root.querySelectorAll('source[srcset]').forEach((s) => {
    if ((s as HTMLSourceElement).srcset.split(',').some((p) => own(new URL(p.trim().split(/\s+/)[0], location.href).href))) s.remove();
  });
  const cache = new Map<string, Promise<string | undefined>>();
  await Promise.all(
    Array.from(root.querySelectorAll<HTMLImageElement>('img[src]')).map(async (img) => {
      img.removeAttribute('srcset');
      const url = img.src;
      if (!own(url)) return;
      let p = cache.get(url);
      if (!p) cache.set(url, (p = dataUrl(url)));
      const data = await p;
      if (data) img.setAttribute('src', data);
      else img.removeAttribute('src');
    }),
  );
}

async function dataUrl(url: string): Promise<string | undefined> {
  try {
    const res = await fetch(url);
    if (!res.ok) return undefined;
    const blob = await res.blob();
    if (blob.size > MAX_IMAGE_BYTES) return undefined;
    return await new Promise<string | undefined>((resolve) => {
      const r = new FileReader();
      r.onload = () => resolve(typeof r.result === 'string' ? cleanDataUrl(r.result) : undefined);
      r.onerror = () => resolve(undefined);
      r.readAsDataURL(blob);
    });
  } catch {
    return undefined;
  }
}

async function text(file: string): Promise<string> {
  const res = await fetch(file);
  if (!res.ok) throw new Error(`${file}: ${res.status}`);
  return res.text();
}

/**
 * أنماط KaTeX بالخطوط التي رُسمت بها معادلات الصفحة وحدها (يعرفها المتصفح: لا يحمّل خطاً
 * لم يُرسم به شيء)، كل خط داخل الأنماط. إن لم تُعرف الخطوط المحمّلة تُضمَّن كلها.
 */
async function katexCss(): Promise<string> {
  const css = await text('katex.min.css');
  const used = new Set<string>();
  const fonts = (document as Document & { fonts?: FontFaceSet }).fonts;
  fonts?.forEach((f) => {
    if (f.status === 'loaded') used.add(`${f.family.replace(/^["']|["']$/g, '')}|${normalizeWeight(f.weight)}|${f.style}`);
  });
  const data: Record<string, string> = {};
  for (const face of fontFaces(css)) {
    if (!face.file) continue;
    if (fonts && !used.has(`${face.family}|${face.weight}|${face.style}`)) continue;
    const url = await dataUrl(face.file);
    if (url) data[face.file] = cleanDataUrl(url, 'font/woff2');
  }
  return inlineFonts(css, data);
}
