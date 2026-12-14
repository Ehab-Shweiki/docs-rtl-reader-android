/**
 * الملاحظات السريعة: مطابقة العبارة المظلَّلة بنص العناصر، نقية بلا DOM كي تُختبر في Node.
 * المطابقة تتجاهل التشكيل والتطويل، وتعدّ المسافات المتتالية مسافة واحدة: العبارة كما يقرؤها
 * المستخدم، لا كما كُتبت في المصدر.
 */
import { isMark } from './find';

/** نص مطويّ للمطابقة، و[map] موضع كل حرف منه في النص الأصلي. */
export interface Folded {
  text: string;
  map: number[];
}

const SPACE = /\s/;

export function foldText(raw: string): Folded {
  let text = '';
  const map: number[] = [];
  let space = false;
  for (let i = 0; i < raw.length; i++) {
    const c = raw[i];
    if (SPACE.test(c)) {
      if (!space) {
        text += ' ';
        map.push(i);
        space = true;
      }
      continue;
    }
    if (isMark(c)) continue;
    space = false;
    text += c;
    map.push(i);
  }
  return { text, map };
}

/** العبارة كما تُحفظ وتُطابَق: مطويّة بلا مسافات في طرفيها. */
export function foldPhrase(raw: string): string {
  return foldText(raw).text.trim();
}

/** بدايات كل ظهور لـ [phrase] في [text] (قد تتداخل). */
export function occurrences(text: string, phrase: string): number[] {
  const out: number[] = [];
  if (!phrase) return out;
  for (let i = text.indexOf(phrase); i >= 0; i = text.indexOf(phrase, i + 1)) out.push(i);
  return out;
}

/** أي ظهور للعبارة يبدأ أقرب إلى [at] في النص المطويّ: به يُعرف أيّ تكرار ظلّله المستخدم. */
export function occurrenceNear(text: string, phrase: string, at: number): number {
  const starts = occurrences(text, phrase);
  let best = 0;
  for (let i = 1; i < starts.length; i++) if (Math.abs(starts[i] - at) < Math.abs(starts[best] - at)) best = i;
  return best;
}

function words(s: string): string[] {
  return foldText(s).text.toLowerCase().split(/[^\p{L}\p{N}]+/u).filter(Boolean);
}

/** تشابه نصين من 0 إلى 1: كلماتهما المشتركة (بتكرارها) إلى مجموعهما (Dice). */
export function likeness(a: string, b: string): number {
  const wa = words(a);
  const wb = words(b);
  if (!wa.length || !wb.length) return wa.length === wb.length ? 1 : 0;
  const count = new Map<string, number>();
  for (const w of wa) count.set(w, (count.get(w) ?? 0) + 1);
  let common = 0;
  for (const w of wb) {
    const n = count.get(w) ?? 0;
    if (n > 0) {
      common++;
      count.set(w, n - 1);
    }
  }
  return (2 * common) / (wa.length + wb.length);
}

/** أقل تشابه يُعدّ به العنصر هو نفسه بعد تغيّره، إن لم تبقَ العبارة فيه. */
export const SAME_ELEMENT = 0.5;

export interface NoteText {
  phrase: string;
  occurrence: number;
  context: string;
}

export interface NoteHit {
  /** رقم النص في القائمة المعطاة. */
  index: number;
  /** موضع العبارة في النص الأصلي (النهاية خارجة)؛ undefined إن لم تبقَ العبارة وبقي العنصر يشبه ما كان. */
  range?: [number, number];
  /** نص العنصر كما كان حين كُتبت الملاحظة. */
  unchanged: boolean;
}

/**
 * أين الملاحظة بين نصوص عناصر مرشّحة: أول ما فيه العبارة (وإن كانت في أكثر من عنصر فأشبهها بما
 * كان)، وفيه الظهور نفسه إن بقي، وإلا الأخير. وإن لم تبقَ العبارة في أيّها: أشبهها بما كان إن بلغ
 * [SAME_ELEMENT] ([alike] false: العبارة وحدها). undefined إن لم يبقَ شيء.
 */
export function findNote(texts: string[], note: NoteText, alike = true): NoteHit | undefined {
  const phrase = foldPhrase(note.phrase);
  const context = foldText(note.context).text.trim();
  const folded = texts.map(foldText);
  let best: { index: number; score: number } | undefined;
  folded.forEach((f, index) => {
    if (!phrase || !f.text.includes(phrase)) return;
    const score = likeness(f.text, context);
    if (!best || score > best.score) best = { index, score };
  });
  if (best) {
    const f = folded[best.index];
    const starts = occurrences(f.text, phrase);
    const start = starts[Math.min(note.occurrence, starts.length - 1)];
    const end = f.map[start + phrase.length - 1] + 1;
    return { index: best.index, range: [f.map[start], end], unchanged: f.text.trim() === context };
  }
  if (!alike) return undefined;
  let like: { index: number; score: number } | undefined;
  folded.forEach((f, index) => {
    const score = likeness(f.text, context);
    if (score >= SAME_ELEMENT && (!like || score > like.score)) like = { index, score };
  });
  return like ? { index: like.index, unchanged: false } : undefined;
}
