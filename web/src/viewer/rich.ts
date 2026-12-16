/**
 * رسم المعادلات (KaTeX) والمخططات (Mermaid) بعد عرض المستند. لا تُحمَّل المكتبتان إلا حين يكون
 * في المستند ما يحتاجهما، ومن ملفات العارض نفسه (لا شبكة). إن تعذّر الرسم يبقى النص ظاهراً.
 *
 * لـ Mermaid نسختان: المصغّرة (mermaid.tiny.js) تكفي أغلب المخططات، والكاملة (mermaid.min.js)
 * أكبر منها بنحو الضعف وفيها ما ليس في المصغّرة: الخريطة الذهنية، ومخطط المعمارية، وتخطيط ELK،
 * والمعادلات داخل المخطط. لا تُحمَّل الكاملة إلا لمستند فيه ما يحتاجها.
 */

import { drawCharts } from './charts';

interface Katex {
  render(tex: string, el: HTMLElement, opts: Record<string, unknown>): void;
}
interface Mermaid {
  initialize(opts: Record<string, unknown>): void;
  render(id: string, src: string): Promise<{ svg: string }>;
}

declare global {
  interface Window {
    katex?: Katex;
    mermaid?: Mermaid;
  }
}

const loaded = new Map<string, Promise<void>>();

/** يحمّل ملفاً من ملفات العارض مرة واحدة (سكربت أو ورقة أنماط). */
function load(file: string): Promise<void> {
  let p = loaded.get(file);
  if (!p) {
    p = new Promise<void>((resolve, reject) => {
      const css = file.endsWith('.css');
      const el = document.createElement(css ? 'link' : 'script') as HTMLLinkElement & HTMLScriptElement;
      if (css) {
        el.rel = 'stylesheet';
        el.href = file;
      } else el.src = file;
      el.onload = () => resolve();
      el.onerror = () => {
        loaded.delete(file);
        reject(new Error(`${file} could not be loaded`));
      };
      document.head.appendChild(el);
    });
    loaded.set(file, p);
  }
  return p;
}

let diagrams = 0;

export const MERMAID_TINY = 'mermaid.tiny.js';
export const MERMAID_FULL = 'mermaid.min.js';

/** أنواع المخططات التي ليست في النسخة المصغّرة (بعد الترويسة والتعليقات). */
const FULL_ONLY = /^(?:mindmap|architecture|flowchart-elk)\b/;

/**
 * هل يحتاج المخطط النسخة الكاملة؟ نوعه أول كلمة بعد ترويسة YAML والتعليقات (`%%`)؛ وتخطيط ELK
 * يُختار في الترويسة أو في `%%{init}%%`؛ والمعادلة في نص المخطط بين `$$`.
 */
export function needsFullMermaid(src: string): boolean {
  if (/\$\$[^]*?\$\$/.test(src)) return true;
  let body = src.replace(/^\uFEFF/, '');
  const front = /^\s*---[ \t]*\r?\n([^]*?)\r?\n[ \t]*---[ \t]*(?:\r?\n|$)/.exec(body);
  if (front) {
    if (/\blayout\s*:\s*['"]?elk/.test(front[1])) return true;
    body = body.slice(front[0].length);
  }
  if (/%%\{[^]*?['"]?layout['"]?\s*:\s*['"]elk/.test(body)) return true;
  const first = body.split(/\r?\n/).map((l) => l.trim()).find((l) => l && !l.startsWith('%%'));
  return !!first && FULL_ONLY.test(first);
}

const builds = new Map<string, Promise<Mermaid>>();

/**
 * يحمّل نسخة من Mermaid ويحفظ مرجعها: النسختان تكتبان `window.mermaid` نفسه، فيؤخذ المرجع بعد
 * تنفيذ الملف مباشرة، ولا يضيع إن حُمّلت الأخرى بعده.
 */
function mermaidBuild(file: string): Promise<Mermaid> {
  let p = builds.get(file);
  if (!p) {
    p = load(file).then(() => {
      const m = window.mermaid;
      if (!m) throw new Error('mermaid did not start');
      return m;
    });
    p.catch(() => builds.delete(file));
    builds.set(file, p);
  }
  return p;
}

/** لم يعرف Mermaid نوع المخطط: نوع ليس في النسخة المصغّرة، تُجرَّب له الكاملة. */
function unknownType(e: unknown): boolean {
  return /No diagram type detected|UnknownDiagramError/i.test(String((e as Error)?.message ?? e) + String((e as Error)?.name ?? ''));
}

/** أصغر ما يُصغَّر إليه مخطط ليسع العرض؛ ما كان أعرض من ذلك يُمرَّر أفقياً كي لا يضيع نصه. */
export const MIN_DIAGRAM_SCALE = 0.5;

/** يمنع المخطط من أن يصغر عن نصف حجمه: حدٌّ أدنى للعرض من مربع الرسم نفسه، فلا يتغير بتدوير الشاشة. */
function keepReadable(svg: SVGSVGElement | null): void {
  const width = svg?.viewBox?.baseVal?.width;
  if (svg && width) svg.style.minWidth = `${Math.round(width * MIN_DIAGRAM_SCALE)}px`;
}

/**
 * ألوان شجرة الملفات (`treeView-beta`) في السمة الداكنة. Mermaid 12.4 يكتب أسماءها وخطوطها بالأسود في كل
 * سمة، وهي مرسومة على الصفحة مباشرة بلا خلفية، فتغيب في الصفحة الداكنة. ملفٌّ يختار ألوانها بنفسه يبقى له ذلك.
 */
export const DARK_TREE_VIEW = { labelColor: '#e6edf3', lineColor: '#9198a1', iconColor: '#9fb3bd', descriptionColor: '#7ec699' };

/** لون النص والخطوط في الصفحة الداكنة، لما يرسمه Mermaid بلون ثابت لا يتبع السمة. */
const DARK_INK = '#c9d1d9';
const DARK_LINE = '#9198a1';

/**
 * ما يكتبه Mermaid 12.4 بلون ثابت داكن في كل سمة، فيغيب في الصفحة الداكنة:
 * - اسم المرساة في خريطة وردلي (`wardley-beta`) بالأسود: يأخذ لون أسماء المكوّنات في الخريطة نفسها (لون
 *   السمة)، أو لون النص إن لم يكن فيها غير المراسي.
 * - علاقات C4 وأسماء حدوده بالرمادي `#444444` (نصاً وخطاً ورأس سهم): تأخذ لوني النص والخطوط. لون اختاره
 *   الملف نفسه (`UpdateRelStyle` مثلاً) لا يُمسّ.
 */
function lightenFixedInk(svg: SVGSVGElement | null): void {
  if (!svg) return;
  const labels = Array.from(svg.querySelectorAll<SVGTextElement>('text.wardley-node-label'));
  const anchors = labels.filter((t) => t.getAttribute('fill') === '#000');
  if (anchors.length) {
    const colour = labels.find((t) => !anchors.includes(t) && t.getAttribute('font-weight') !== 'bold')?.getAttribute('fill') ?? DARK_INK;
    for (const t of anchors) t.setAttribute('fill', colour);
  }
  if (svg.getAttribute('aria-roledescription') === 'c4') {
    for (const el of Array.from(svg.querySelectorAll('[fill="#444444"]'))) el.setAttribute('fill', el.tagName === 'text' ? DARK_INK : DARK_LINE);
    for (const el of Array.from(svg.querySelectorAll('[stroke="#444444"]'))) el.setAttribute('stroke', DARK_LINE);
  }
}

/** سطر الخطأ، ثم تفصيله كما كتبه Mermaid (موضع الخطأ والسهم تحته) بخط ثابت العرض. */
function diagramError(message: string, label: (k: string, f: string) => string): HTMLElement {
  const [first, ...rest] = message.split('\n');
  const note = document.createElement('div');
  note.className = 'notice error mermaid-error';
  note.textContent = `${label('diagramError', 'The diagram could not be drawn')}: ${first}`;
  const detail = rest.join('\n').trim();
  if (detail) {
    const pre = document.createElement('pre');
    pre.className = 'mermaid-error-detail';
    pre.dir = 'ltr';
    pre.textContent = detail;
    note.appendChild(pre);
  }
  return note;
}

/** يرسم معادلات العنصر ومخططاته ورسومه البيانية. `stillCurrent` يوقف الرسم إن فُتح مستند آخر في أثنائه. */
export async function enhance(root: HTMLElement, theme: 'light' | 'dark', stillCurrent: () => boolean, label: (k: string, f: string) => string): Promise<void> {
  const math = Array.from(root.querySelectorAll<HTMLElement>('.math[data-tex]'));
  const charts = Array.from(root.querySelectorAll<HTMLElement>('.mermaid-block'));
  const plots = Array.from(root.querySelectorAll<HTMLElement>('.chart-block'));
  const jobs: Promise<void>[] = [];
  if (plots.length) jobs.push(drawCharts(root, plots, theme, stillCurrent, label).catch(() => plots.forEach((el) => el.classList.add('chart-failed'))));

  if (math.length) {
    jobs.push(
      Promise.all([load('katex.min.js'), load('katex.min.css')])
        .then(() => {
          const katex = window.katex;
          if (!katex || !stillCurrent()) return;
          for (const el of math) {
            const display = el.classList.contains('math-display');
            // كتلة المعادلة: يُستبدل نصها الظاهر وحده، فتبقى شارة تعليق أُضيفت إلى الكتلة
            const target = display ? (el.querySelector<HTMLElement>('.math-src') ?? el) : el;
            const box = display ? document.createElement('div') : target;
            katex.render(el.dataset.tex ?? '', box, { displayMode: display, throwOnError: false });
            if (box !== target) target.replaceWith(box);
            el.classList.add('math-done');
          }
        })
        .catch(() => math.forEach((el) => el.classList.add('math-failed'))),
    );
  }

  if (charts.length) {
    const sources = charts.map((el) => el.querySelector<HTMLElement>('.mermaid-src')?.textContent ?? '');
    // الكاملة إن احتاجها مخطط في المستند، أو كانت قد حُمّلت من قبل (تكفي لكل شيء)؛ وإلا المصغّرة
    let file = sources.some(needsFullMermaid) || builds.has(MERMAID_FULL) ? MERMAID_FULL : MERMAID_TINY;
    const start = (m: Mermaid): Mermaid => {
      m.initialize({
        startOnLoad: false, securityLevel: 'strict', theme: theme === 'dark' ? 'dark' : 'default', fontFamily: 'inherit',
        ...(theme === 'dark' ? { themeVariables: { treeView: DARK_TREE_VIEW } } : {}),
      });
      return m;
    };
    // معادلة داخل مخطط: KaTeX في النسخة الكاملة يحتاج أنماطه وخطوطه
    if (file === MERMAID_FULL && sources.some((s) => s.includes('$$'))) jobs.push(load('katex.min.css').catch(() => undefined));
    jobs.push(
      mermaidBuild(file)
        .then(async (first) => {
          let mermaid = start(first);
          for (const el of charts) {
            if (!stillCurrent()) return;
            const src = el.querySelector<HTMLElement>('.mermaid-src');
            if (!src) continue;
            try {
              let svg: string;
              try {
                svg = (await mermaid.render(`mmd-${++diagrams}`, src.textContent ?? '')).svg;
              } catch (e) {
                // نوع لا تعرفه المصغّرة: تُحمَّل الكاملة ويُعاد رسمه بها، وتبقى لما بعده
                if (file !== MERMAID_TINY || !unknownType(e)) throw e;
                document.getElementById(`dmmd-${diagrams}`)?.remove();
                file = MERMAID_FULL;
                mermaid = start(await mermaidBuild(file));
                if (!stillCurrent()) return;
                svg = (await mermaid.render(`mmd-${++diagrams}`, src.textContent ?? '')).svg;
              }
              if (!stillCurrent()) return;
              const box = document.createElement('div');
              box.className = 'mermaid-svg';
              box.innerHTML = svg;
              keepReadable(box.querySelector('svg'));
              if (theme === 'dark') lightenFixedInk(box.querySelector('svg'));
              src.replaceWith(box);
            } catch (e) {
              // Mermaid يترك عنصر الخطأ في الصفحة: يُزال، ويبقى النص مع سطر يقول لماذا
              document.getElementById(`dmmd-${diagrams}`)?.remove();
              el.appendChild(diagramError(String((e as Error)?.message ?? e), label));
            }
          }
        })
        .catch(() => charts.forEach((el) => el.classList.add('mermaid-failed'))),
    );
  }
  await Promise.all(jobs);
}
