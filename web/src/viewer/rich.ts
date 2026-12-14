/**
 * رسم المعادلات (KaTeX) والمخططات (Mermaid) بعد عرض المستند. لا تُحمَّل المكتبتان إلا حين يكون
 * في المستند ما يحتاجهما، ومن ملفات العارض نفسه (لا شبكة). إن تعذّر الرسم يبقى النص ظاهراً.
 */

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

/** أصغر ما يُصغَّر إليه مخطط ليسع العرض؛ ما كان أعرض من ذلك يُمرَّر أفقياً كي لا يضيع نصه. */
export const MIN_DIAGRAM_SCALE = 0.5;

/** يمنع المخطط من أن يصغر عن نصف حجمه: حدٌّ أدنى للعرض من مربع الرسم نفسه، فلا يتغير بتدوير الشاشة. */
function keepReadable(svg: SVGSVGElement | null): void {
  const width = svg?.viewBox?.baseVal?.width;
  if (svg && width) svg.style.minWidth = `${Math.round(width * MIN_DIAGRAM_SCALE)}px`;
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

/** يرسم معادلات العنصر ومخططاته. `stillCurrent` يوقف الرسم إن فُتح مستند آخر في أثنائه. */
export async function enhance(root: HTMLElement, theme: 'light' | 'dark', stillCurrent: () => boolean, label: (k: string, f: string) => string): Promise<void> {
  const math = Array.from(root.querySelectorAll<HTMLElement>('.math[data-tex]'));
  const charts = Array.from(root.querySelectorAll<HTMLElement>('.mermaid-block'));
  const jobs: Promise<void>[] = [];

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
    jobs.push(
      load('mermaid.tiny.js')
        .then(async () => {
          const mermaid = window.mermaid;
          if (!mermaid) throw new Error('mermaid did not start');
          mermaid.initialize({ startOnLoad: false, securityLevel: 'strict', theme: theme === 'dark' ? 'dark' : 'default', fontFamily: 'inherit' });
          for (const el of charts) {
            if (!stillCurrent()) return;
            const src = el.querySelector<HTMLElement>('.mermaid-src');
            if (!src) continue;
            try {
              const { svg } = await mermaid.render(`mmd-${++diagrams}`, src.textContent ?? '');
              if (!stillCurrent()) return;
              const box = document.createElement('div');
              box.className = 'mermaid-svg';
              box.innerHTML = svg;
              keepReadable(box.querySelector('svg'));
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
