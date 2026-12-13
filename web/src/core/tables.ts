/**
 * ملاءمة الجداول لعرض الشاشة: حساب عرض كل عمود دون DOM، ليُختبر وحده ويُستعمل في أي واجهة.
 *
 * القاعدة: إن زاد عرض الجدول الطبيعي على العرض المستهدف قُصّرت الأعمدة الأطول أولاً
 * حتى تبلغ طول ما يليها، ثم قُصّرت معاً، وهكذا («ملء الماء» من الأعلى)، فلا يُمسّ عمود قصير
 * ما دام في تقصير الطويل كفاية.
 */

/** طريقة الملاءمة: بلا ملاءمة (تمرير أفقي كما كان)، عرض الشاشة، أو عرض الشاشة مضروباً في معامل. */
export type TableFit = 'off' | 'screen' | 'factor';

/** قياس عمود بالبكسل ومعه الحشو: عرضه بلا التفاف، وأدنى عرض له دون كسر كلمة. */
export interface ColumnSize {
  natural: number;
  min: number;
}

export interface FitOptions {
  /** العرض المستهدف للجدول كله؛ Infinity حين تكون الملاءمة معطّلة. */
  target: number;
  /** أدنى عرض لعمود حين لا يتسع الجدول إلا بكسر الكلمات الطويلة. */
  floor: number;
  /** عروض ثبّتها المستخدم لأعمدة بعينها؛ undefined للعمود الذي يتبع الجدول. */
  fixed?: (number | undefined)[];
}

export interface FitResult {
  /** عرض كل عمود؛ undefined حين يبقى الجدول على عرضه الطبيعي. */
  widths?: number[];
  /** هل يلزم كسر الكلمات الطويلة داخل الخلايا (عمود أضيق من أطول كلمة فيه). */
  breakWords: boolean;
  /** هل يتسع الجدول في العرض المستهدف. */
  fits: boolean;
}

const sum = (a: number[]): number => a.reduce((s, x) => s + x, 0);

/**
 * يقصّ الأعمدة من الأطول إلى ما دونه حتى يصير مجموعها `target`، ولا ينزل عمود عن حدّه الأدنى.
 * إن لم يبلغ المجموع الهدف حتى بالحدود الدنيا أعادها.
 */
export function capWidths(natural: number[], mins: number[], target: number): number[] {
  const m = natural.map((n, i) => Math.min(n, Math.max(0, mins[i] ?? 0)));
  if (sum(natural) <= target) return natural.slice();
  if (sum(m) >= target) return m;
  const at = (c: number): number[] => natural.map((n, i) => Math.min(n, Math.max(m[i], c)));
  // المجموع يزيد مع السقف: بحث ثنائي عن السقف الذي يعطي الهدف
  let lo = 0;
  let hi = Math.max(...natural);
  for (let k = 0; k < 48; k++) {
    const c = (lo + hi) / 2;
    if (sum(at(c)) > target) hi = c;
    else lo = c;
  }
  return at(lo);
}

/** يحسب عروض أعمدة جدول للعرض المستهدف، مع ما ثبّته المستخدم. */
export function fitColumns(cols: ColumnSize[], o: FitOptions): FitResult {
  const fixed = cols.map((_, i) => {
    const f = o.fixed?.[i];
    return typeof f === 'number' && f > 0 && isFinite(f) ? f : undefined;
  });
  const anyFixed = fixed.some((f) => f !== undefined);
  const natural = cols.map((c) => Math.max(0, c.natural));
  if (!anyFixed && sum(natural) <= o.target) return { breakWords: false, fits: true };

  const free = cols.map((_, i) => i).filter((i) => fixed[i] === undefined);
  const room = o.target - sum(fixed.map((f) => f ?? 0));
  const freeNatural = free.map((i) => natural[i]);
  const wordMins = free.map((i) => Math.min(natural[i], Math.max(0, cols[i].min)));
  const floorMins = free.map((i, k) => Math.min(wordMins[k], o.floor));

  // الأولى: دون كسر كلمة. الثانية: كسر الكلمات حتى الحد الأدنى. وإلا: الحد الأدنى ويبقى التمرير
  let freeWidths: number[];
  let fits = true;
  if (sum(wordMins) <= room) freeWidths = capWidths(freeNatural, wordMins, room);
  else if (sum(floorMins) <= room) freeWidths = capWidths(freeNatural, floorMins, room);
  else {
    freeWidths = floorMins;
    fits = false;
  }

  const widths = fixed.map((f) => f ?? 0);
  free.forEach((i, k) => (widths[i] = freeWidths[k]));
  if (sum(widths) > o.target + 0.5) fits = false;
  const breakWords = widths.some((w, i) => w + 0.5 < Math.min(natural[i], cols[i].min));
  return { widths, breakWords, fits };
}

/** العرض المستهدف لجدول من العرض المتاح وطريقة الملاءمة. */
export function fitTarget(available: number, fit: TableFit, factor: number): number {
  if (fit === 'off' || !(available > 0)) return Infinity;
  if (fit === 'screen') return available;
  const f = Number(factor);
  return available * (isFinite(f) ? Math.min(Math.max(f, 1), 5) : 1.5);
}

/** أدنى عرض لعمود وأعلاه حين يغيّره المستخدم، بمضاعفات حجم الخط. */
export const COLUMN_MIN_EM = 2;
export const COLUMN_MAX_EM = 120;

/** عرض جديد لعمود بعد خطوة تضييق أو توسيع: عُشر العرض، ولا تقل الخطوة عن حجم خط واحد. */
export function stepWidth(width: number, direction: 1 | -1, fontSize: number): number {
  const step = Math.max(fontSize, width * 0.1);
  return clampWidth(width + direction * step, fontSize);
}

export function clampWidth(width: number, fontSize: number): number {
  return Math.min(COLUMN_MAX_EM * fontSize, Math.max(COLUMN_MIN_EM * fontSize, width));
}
