/**
 * مواضع التغييرات في المقارنة المعروضة: التنقل بينها بالأسهم، ونقاطها بجانب شريط التمرير.
 * الحساب هنا بلا صفحة (يُختبر في Node)، وجمع العناصر وقياسها في viewer/changes.ts.
 */

export type ChangeKind = 'add' | 'del' | 'mod';

/** تغيير واحد في الصفحة: موضعه من أعلى المستند (بالبكسل) ونوعه، و index ترتيبه بين العناصر. */
export interface ChangeMark {
  top: number;
  bottom: number;
  kind: ChangeKind;
  index: number;
}

/** موضع يتوقف عنده التنقل: ما بدأ من التغييرات على سطر واحد. */
export interface ChangeStop {
  top: number;
  bottom: number;
  kind: ChangeKind;
  /** ترتيب عناصره بين العناصر الممرَّرة */
  members: number[];
}

/** نوع ما اجتمع من تغييرات: إضافة كله، أو حذف كله، أو تعديل. */
export const joinKind = (a: ChangeKind, b: ChangeKind): ChangeKind => (a === b ? a : 'mod');

/**
 * يرتّب التغييرات بموضعها في الصفحة ويجمع ما يبدأ منها على سطر واحد (فرق بدايتها عن أول تغيير في
 * الموضع أقل من [tol]) في موضع واحد: الكلمة المحذوفة والمضافة مكانها، أو جهتا المقارنة جنباً إلى جنب.
 */
export function groupStops(marks: ChangeMark[], tol = 6): ChangeStop[] {
  const sorted = [...marks].sort((a, b) => a.top - b.top || a.index - b.index);
  const out: ChangeStop[] = [];
  for (const m of sorted) {
    const last = out[out.length - 1];
    if (last && m.top - last.top < tol) {
      last.bottom = Math.max(last.bottom, m.bottom);
      last.kind = joinKind(last.kind, m.kind);
      last.members.push(m.index);
    } else out.push({ top: m.top, bottom: m.bottom, kind: m.kind, members: [m.index] });
  }
  return out;
}

/**
 * الموضع التالي (delta = 1) أو السابق (-1). [current] الموضع الحالي إن بقي المعروض حيث تركه التنقل؛
 * وإلا (أول مرة، أو مرّر المستخدم بعدها) فالتالي أول موضع من أعلى ما يُرى ([viewTop]) فما بعده،
 * والسابق آخر موضع قبله. يدور من الآخر إلى الأول وبالعكس.
 */
export function nextStop(stops: ChangeStop[], current: number, delta: number, viewTop: number): number {
  const n = stops.length;
  if (!n) return -1;
  if (current >= 0 && current < n) return (((current + delta) % n) + n) % n;
  if (delta > 0) {
    const i = stops.findIndex((s) => s.top >= viewTop);
    return i < 0 ? 0 : i;
  }
  for (let i = n - 1; i >= 0; i--) if (stops[i].top < viewTop) return i;
  return n - 1;
}

/** نقطة في شريط التغييرات: موضعها وطولها بالبكسل داخل الشريط، ونوعها، والموضع الذي تنقل إليه. */
export interface StripDot {
  top: number;
  height: number;
  kind: ChangeKind;
  stop: number;
}

/**
 * نقاط الشريط بجانب شريط التمرير: كل موضع في مكانه نسبةً إلى طول المستند، بطول لا يقل عن [min].
 * ما وقع من نوع واحد في البكسل نفسه نقطة واحدة، فلا يثقل الشريط في مقارنة كبيرة.
 */
/**
 * الموضع الأقرب إلى نقرة على الشريط عند [y] من أعلاه (P5.10): النقر في أي مكان من الشريط يذهب إلى أقرب نقطة،
 * لا على النقطة نفسها وحدها (بضع نقاط ارتفاعاً). -1 إن لم تكن نقاط.
 */
export function stopAt(dots: StripDot[], y: number): number {
  let best = -1;
  let d = Infinity;
  for (const dot of dots) {
    const x = y < dot.top ? dot.top - y : y > dot.top + dot.height ? y - dot.top - dot.height : 0;
    if (x < d) {
      d = x;
      best = dot.stop;
    }
  }
  return best;
}

export function stripDots(stops: ChangeStop[], docHeight: number, height: number, min = 3): StripDot[] {
  if (!stops.length || docHeight <= 0 || height <= 0) return [];
  const scale = height / docHeight;
  const out: StripDot[] = [];
  const seen = new Set<string>();
  stops.forEach((s, stop) => {
    const h = Math.max(min, (s.bottom - s.top) * scale);
    const top = Math.min(Math.max(0, height - h), Math.max(0, s.top * scale));
    const key = `${Math.round(top)}:${s.kind}`;
    if (seen.has(key)) return;
    seen.add(key);
    out.push({ top, height: h, kind: s.kind, stop });
  });
  return out;
}
