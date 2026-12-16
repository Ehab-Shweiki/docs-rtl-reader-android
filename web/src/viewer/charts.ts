/**
 * الرسوم البيانية داخل Markdown: كتلة ```plotly فيها JSON بصيغة Plotly، أي `data` (قائمة الرسوم)
 * و`layout` و`config` اختياريان. وهي الصيغة نفسها التي يكتبها Plotly في Python وR وJavaScript
 * (`fig.to_json()`)، فيُنسخ ناتجها كما هو.
 *
 * المكتبة لا تُحمَّل إلا لمستند فيه رسم، ومن ملفات العارض نفسه (لا شبكة)، وفي جزأين: المسطّح
 * (1.4 MB: النقاط والخطوط والأعمدة والصناديق والخرائط الحرارية والمدرجات والكمان والكنتور والدائري)،
 * والثلاثي الأبعاد (1.8 MB: النقاط والسطوح والشبكات في ثلاثة أبعاد). لا يُحمَّل الثاني إلا لرسم فيه
 * بُعد ثالث. ADR-0010 يشرح الاختيار.
 */

interface PlotlyApi {
  newPlot(el: HTMLElement, data: unknown[], layout: object, config: object): Promise<unknown>;
  toImage(el: HTMLElement, opts: { format: 'svg' | 'png'; width?: number; height?: number }): Promise<string>;
  PlotSchema: { get(): { traces: Record<string, unknown> } };
}

declare global {
  interface Window {
    Plotly?: PlotlyApi;
  }
}

export const PLOTLY_2D = 'plotly-cartesian.min.js';
export const PLOTLY_3D = 'plotly-gl3d.min.js';

/** أنواع الرسوم الثلاثية الأبعاد: في الجزء الثاني وحده. */
const THREE_D = new Set(['scatter3d', 'surface', 'mesh3d', 'cone', 'streamtube', 'volume', 'isosurface']);

type Obj = Record<string, unknown>;

export interface ChartSpec {
  data: Obj[];
  layout: Obj;
  config: Obj;
}

const isObj = (v: unknown): v is Obj => !!v && typeof v === 'object' && !Array.isArray(v);

/** يقرأ نص الكتلة؛ خطؤه جملة يفهمها كاتب الملف. قائمة وحدها هي `data`. */
export function parseChart(src: string): ChartSpec {
  let v: unknown;
  try {
    v = JSON.parse(src);
  } catch (e) {
    throw new Error(`JSON: ${(e as Error).message}`);
  }
  if (Array.isArray(v)) v = { data: v };
  if (!isObj(v)) throw new Error('expected an object with "data"');
  const { data, layout = {}, config = {} } = v;
  if (!Array.isArray(data) || data.length === 0 || !data.every(isObj)) throw new Error('"data" must be a list of traces');
  if (!isObj(layout)) throw new Error('"layout" must be an object');
  if (!isObj(config)) throw new Error('"config" must be an object');
  return { data, layout, config };
}

/** أنواع رسوم الكتلة (الافتراضي في Plotly النقاط `scatter`). */
export function traceTypes(spec: ChartSpec): string[] {
  return Array.from(new Set(spec.data.map((t) => (typeof t.type === 'string' && t.type ? t.type : 'scatter'))));
}

/** أيّ جزأي المكتبة يرسمها. */
export function chartBuild(spec: ChartSpec): string {
  return traceTypes(spec).some((t) => THREE_D.has(t)) ? PLOTLY_3D : PLOTLY_2D;
}

/** هل الرسم ثلاثي الأبعاد؟ */
export const isThreeD = (spec: ChartSpec): boolean => chartBuild(spec) === PLOTLY_3D;

/**
 * ألوان الرسم من سمة العارض، قالباً (`template`) يكمّل ما لم يكتبه الملف ولا يغلبه: خلفية شفافة،
 * ولون النص وخطه من الصفحة، وخطوط شبكة تُرى في السمتين. شريط أدوات الرسم أعلاه (ظاهر دائماً في
 * شاشة اللمس) شفاف، والعنوان تحته مباشرة فوق الرسم فلا يغطيه. وفي شاشة اللمس لا يأخذ الرسم المسطّح
 * سحب الإصبع (`dragmode: false`) فتبقى الصفحة تُمرَّر فوقه؛ والتكبير من شريط الأدوات.
 */
export function chartLayout(spec: ChartSpec, theme: 'light' | 'dark', page: { color: string; font: string }, touch: boolean): Obj {
  const dark = theme === 'dark';
  const grid = dark ? 'rgba(255,255,255,0.14)' : 'rgba(0,0,0,0.1)';
  const line = dark ? 'rgba(255,255,255,0.35)' : 'rgba(0,0,0,0.3)';
  const clear = 'rgba(0,0,0,0)';
  const axis = { gridcolor: grid, zerolinecolor: line, linecolor: line };
  const axis3d = { ...axis, backgroundcolor: clear };
  const template = {
    layout: {
      paper_bgcolor: clear,
      plot_bgcolor: clear,
      font: { color: page.color, family: page.font },
      xaxis: axis,
      yaxis: axis,
      scene: { xaxis: axis3d, yaxis: axis3d, zaxis: axis3d },
      ternary: { bgcolor: clear, aaxis: axis, baxis: axis, caxis: axis },
      legend: { bgcolor: clear },
      margin: { l: 48, r: 16, t: 36, b: 40 },
      title: { y: 1, yref: 'paper', yanchor: 'bottom', pad: { b: 14 } },
      modebar: { bgcolor: clear, color: dark ? 'rgba(255,255,255,0.45)' : 'rgba(0,0,0,0.35)', activecolor: dark ? 'rgba(255,255,255,0.9)' : 'rgba(0,0,0,0.8)' },
    },
  };
  const own = spec.layout;
  template.layout.margin.t = own.title ? 76 : 36;
  const out: Obj = { autosize: true };
  if (own.template === undefined) out.template = template;
  if (touch && own.dragmode === undefined && !isThreeD(spec)) out.dragmode = false;
  return { ...out, ...own };
}

/** أزرار ترفع الرسم وبياناته إلى خدمة Plotly على الشبكة: تُزال دائماً، ولا يعيدها الملف. */
const CLOUD_BUTTONS = ['sendChartToCloud', 'sendDataToCloud', 'editInChartStudio'];
/**
 * أزرار أخرى تُزال ما لم يختر الملف غير ذلك: تنزيل الصورة (لا يعمل داخل التطبيق)، والتحديد
 * بالمستطيل والحبل، وأنماط التمرير؛ يبقى التكبير والتحريك والإرجاع، فيتسع الشريط في الهاتف.
 */
const LESS_BUTTONS = ['toImage', 'select2d', 'lasso2d', 'autoScale2d', 'toggleSpikelines', 'hoverClosestCartesian', 'hoverCompareCartesian', 'hoverClosestPie'];

/**
 * إعدادات الرسم: ما يكتبه الملف يغلب، إلا ما يرسل الرسم إلى الشبكة فلا يُفتح أبداً. لا عجلة
 * تكبّر (تبقى للصفحة).
 */
export function chartConfig(spec: ChartSpec): Obj {
  const own = spec.config;
  const remove = Array.isArray(own.modeBarButtonsToRemove) ? own.modeBarButtonsToRemove : LESS_BUTTONS;
  return {
    responsive: true,
    displaylogo: false,
    scrollZoom: false,
    ...own,
    modeBarButtonsToRemove: [...remove, ...CLOUD_BUTTONS],
    showSendToCloud: false,
    showEditInChartStudio: false,
    showLink: false,
    plotlyServerURL: '',
  };
}

const loaded = new Map<string, Promise<PlotlyApi>>();

/**
 * يحمّل جزءاً من المكتبة مرة واحدة ويحفظ مرجعه: الجزآن يكتبان `window.Plotly` نفسه، فيؤخذ المرجع
 * بعد تنفيذ الملف مباشرة.
 */
function plotlyBuild(file: string): Promise<PlotlyApi> {
  let p = loaded.get(file);
  if (!p) {
    p = new Promise<PlotlyApi>((resolve, reject) => {
      const s = document.createElement('script');
      s.src = file;
      s.onload = () => (window.Plotly ? resolve(window.Plotly) : reject(new Error('plotly did not start')));
      s.onerror = () => reject(new Error(`${file} could not be loaded`));
      document.head.appendChild(s);
    });
    p.catch(() => loaded.delete(file));
    loaded.set(file, p);
  }
  return p;
}

/** كل رسم مرسوم ومكتبته: يحتاجهما التصدير ليحوّله صورة. */
const drawn = new WeakMap<HTMLElement, PlotlyApi>();

function chartError(message: string, label: (k: string, f: string) => string): HTMLElement {
  const note = document.createElement('div');
  note.className = 'notice error chart-error';
  note.textContent = `${label('chartError', 'The chart could not be drawn')}: ${message}`;
  return note;
}

/**
 * غطاء الرسم الثلاثي الأبعاد في شاشة اللمس: الرسم يأخذ كل سحب عليه (للتدوير)، فلا تُمرَّر الصفحة
 * فوقه. الغطاء يترك السحب للصفحة، ولمسة عليه تُطلق الرسم؛ ويعود الغطاء حين يخرج الرسم من الشاشة.
 * في وضع التعليق لا يُطلق: اللمسة تختار الكتلة.
 */
function shield(block: HTMLElement, text: string): void {
  const s = document.createElement('button');
  s.type = 'button';
  s.className = 'chart-shield';
  const hint = document.createElement('span');
  hint.textContent = text;
  s.appendChild(hint);
  s.addEventListener('click', (e) => {
    if (document.body.classList.contains('commenting')) return;
    e.stopPropagation();
    block.classList.add('chart-live');
  });
  block.appendChild(s);
  if (typeof IntersectionObserver !== 'undefined') {
    new IntersectionObserver((seen) => {
      if (seen.some((x) => !x.isIntersecting)) block.classList.remove('chart-live');
    }).observe(block);
  }
}

/** يرسم كتل الرسوم في العنصر. `stillCurrent` يوقف الرسم إن فُتح مستند آخر في أثنائه. */
export async function drawCharts(
  root: HTMLElement,
  blocks: HTMLElement[],
  theme: 'light' | 'dark',
  stillCurrent: () => boolean,
  label: (k: string, f: string) => string,
): Promise<void> {
  const specs = blocks.map((el) => {
    try {
      return parseChart(el.querySelector('.chart-src')?.textContent ?? '');
    } catch (e) {
      return e as Error;
    }
  });
  const files = new Set(specs.flatMap((s) => (s instanceof Error ? [] : [chartBuild(s)])));
  const libs = new Map<string, PlotlyApi | Error>();
  await Promise.all(
    Array.from(files).map((f) =>
      plotlyBuild(f).then(
        (lib) => libs.set(f, lib),
        (e: Error) => libs.set(f, e),
      ),
    ),
  );
  if (!stillCurrent()) return;
  const style = getComputedStyle(root);
  const page = { color: style.color, font: style.fontFamily };
  const touch = typeof matchMedia === 'function' && matchMedia('(pointer: coarse)').matches;
  for (let i = 0; i < blocks.length; i++) {
    if (!stillCurrent()) return;
    const el = blocks[i];
    const spec = specs[i];
    const src = el.querySelector<HTMLElement>('.chart-src');
    if (!src) continue;
    if (spec instanceof Error) {
      el.appendChild(chartError(spec.message, label));
      continue;
    }
    const lib = libs.get(chartBuild(spec));
    if (!lib || lib instanceof Error) {
      el.classList.add('chart-failed');
      continue;
    }
    // نوع ليس في الجزء المحمَّل (خريطة جغرافية مثلاً): جملة تسمّيه، ولا يُرسم ناقصاً
    const known = lib.PlotSchema.get().traces;
    const missing = traceTypes(spec).filter((t) => !(t in known));
    if (missing.length) {
      el.appendChild(chartError(`${missing.map((t) => `"${t}"`).join(', ')}: not in the app's chart library`, label));
      continue;
    }
    const plot = document.createElement('div');
    plot.className = 'chart-plot';
    src.before(plot);
    try {
      await lib.newPlot(plot, spec.data, chartLayout(spec, theme, page, touch), chartConfig(spec));
      if (!stillCurrent()) return;
      drawn.set(plot, lib);
      if (isThreeD(spec)) plot.dataset.dim = '3d';
      src.remove();
      el.classList.add('chart-done');
      if (touch && isThreeD(spec)) shield(el, label('chartTouch', 'Tap to rotate the chart'));
    } catch (e) {
      plot.remove();
      el.appendChild(chartError(String((e as Error)?.message ?? e), label));
    }
  }
}

/**
 * صور الرسوم المرسومة في العنصر، بترتيبها: الصفحة المصدَّرة لا تحمل المكتبة، فيصير كل رسم صورة
 * (SVG للمسطّح، PNG للثلاثي الأبعاد الذي يُرسم بـ WebGL) بحجمه في الصفحة.
 */
export async function chartImages(root: HTMLElement): Promise<(string | undefined)[]> {
  return Promise.all(
    Array.from(root.querySelectorAll<HTMLElement>('.chart-block')).map(async (block) => {
      const plot = block.querySelector<HTMLElement>('.chart-plot');
      const lib = plot && drawn.get(plot);
      if (!plot || !lib) return undefined;
      const three = plot.dataset.dim === '3d';
      try {
        return await lib.toImage(plot, { format: three ? 'png' : 'svg', width: plot.clientWidth || undefined, height: plot.clientHeight || undefined });
      } catch {
        return undefined;
      }
    }),
  );
}
