/**
 * البحث داخل الملف المفتوح: مطابِق نص نقي بمعنى `TextMatcher` في core نفسه، كي يجد البحث داخل الملف
 * ما وجده البحث في الملفات. يتجاهل تشكيل العربية والتطويل دائماً، وحالة الأحرف إلا مع matchCase؛
 * الكلمة الكاملة لا تكون جزءاً من كلمة أطول في أي لغة؛ والتعبير النمطي يُطبَّق على النص بعد حذف تشكيله.
 */

export interface FindOptions {
  regex?: boolean;
  wholeWord?: boolean;
  matchCase?: boolean;
}

export interface Matcher {
  /** سبب رفض التعبير النمطي. */
  error?: string;
  /** لا شيء يُبحث عنه (نص فارغ أو تعبير غير صالح). */
  empty: boolean;
  /** كل التطابقات غير المتداخلة وغير الفارغة في [text]، بإزاحات النص الأصلي، حتى [limit]. */
  findAll(text: string, limit?: number): Array<[number, number]>;
}

/** التشكيل والتطويل: يُحذف قبل المطابقة (المجموعة نفسها في core). */
export function isMark(c: string): boolean {
  const n = c.charCodeAt(0);
  return (n >= 0x064b && n <= 0x065f) || n === 0x0670 || n === 0x0640 || (n >= 0x06d6 && n <= 0x06ed);
}

const WORD_CHAR = /[\p{L}\p{N}_]/u;
const isWordChar = (c: string | undefined): boolean => c !== undefined && WORD_CHAR.test(c);

/** يصغّر حرفاً واحداً دون أن يغيّر الطول (كـ Character.toLowerCase). */
function lowerChar(c: string): string {
  const l = c.toLowerCase();
  return l.length === c.length ? l : c;
}

function fold(s: string, lower: boolean): string {
  let out = '';
  for (const c of s) if (!isMark(c)) out += lower ? lowerChar(c) : c;
  return out;
}

export function createMatcher(query: string, options: FindOptions = {}): Matcher {
  const lower = !options.matchCase;
  const needle = fold(query.trim(), lower && !options.regex);
  let pattern: RegExp | undefined;
  let error: string | undefined;
  if (options.regex && needle) {
    const flags = 'g' + (lower ? 'i' : '');
    try {
      pattern = new RegExp(needle, flags + 'u');
    } catch (e) {
      // تعبير مكتوب لمحرك أقل صرامة (مثل \- خارج الأقواس): يُقبل بلا u إن صلح
      try {
        pattern = new RegExp(needle, flags);
      } catch {
        error = String((e as Error)?.message ?? e);
      }
    }
  }
  const empty = !needle || error !== undefined;

  const wordOk = (t: string, a: number, e: number): boolean => !options.wholeWord || (!isWordChar(t[a - 1]) && !isWordChar(t[e]));

  function findAll(line: string, limit = Infinity): Array<[number, number]> {
    if (empty) return [];
    // نسخة بلا تشكيل (وبأحرف صغيرة في البحث العادي) مع موضع كل حرف منها في الأصل
    const plainLower = lower && !pattern;
    let text = line;
    let origin: number[] | undefined;
    let hasMarks = false;
    for (let i = 0; i < line.length; i++) if (isMark(line[i])) { hasMarks = true; break; }
    if (hasMarks || plainLower) {
      text = '';
      origin = hasMarks ? [] : undefined;
      for (let i = 0; i < line.length; i++) {
        const c = line[i];
        if (isMark(c)) continue;
        origin?.push(i);
        text += plainLower ? lowerChar(c) : c;
      }
    }
    const back = (a: number, b: number): [number, number] => {
      if (!origin) return [a, b];
      let end = origin[b - 1] + 1;
      while (end < line.length && isMark(line[end])) end++;
      return [origin[a], end];
    };
    const out: Array<[number, number]> = [];
    if (pattern) {
      pattern.lastIndex = 0;
      let m: RegExpExecArray | null;
      while (out.length < limit && (m = pattern.exec(text))) {
        const a = m.index;
        const e = a + m[0].length;
        if (e === a) {
          pattern.lastIndex = a + 1;
          continue;
        }
        if (wordOk(text, a, e)) out.push(back(a, e));
        else pattern.lastIndex = a + 1;
      }
    } else {
      let from = 0;
      while (out.length < limit) {
        const i = text.indexOf(needle, from);
        if (i < 0) break;
        const e = i + needle.length;
        if (wordOk(text, i, e)) {
          out.push(back(i, e));
          from = e;
        } else from = i + 1;
      }
    }
    return out;
  }

  return { error, empty, findAll };
}
