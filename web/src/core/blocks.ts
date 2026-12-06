/**
 * كتل المستند كما يراها التعليق: كل عنصر معروض يحمل سطور مصدره.
 * الترقيم يبدأ من 0 والنهاية خارجة، كما في محلّل Markdown. القائمة بترتيب المستند،
 * فالعنصر الداخلي يأتي بعد حاويه.
 */
export interface Block {
  start: number;
  end: number;
}

/** أعمق كتلة تحوي السطر (فقرة داخل بند داخل قائمة تعطي الفقرة)، أو -1. */
export function innermostAt(blocks: Block[], line: number): number {
  let found = -1;
  for (let i = 0; i < blocks.length; i++) {
    const b = blocks[i];
    if (b.start <= line && line < b.end && (found < 0 || b.start >= blocks[found].start)) found = i;
  }
  return found;
}

/** أول كتلة تبدأ عند السطر أو بعده، وأعمقها إن بدأت عدة كتل من السطر نفسه. -1 إن لم توجد. */
export function nextBlock(blocks: Block[], from: number): number {
  let found = -1;
  for (let i = 0; i < blocks.length; i++) {
    const b = blocks[i];
    if (b.start < from) continue;
    if (found < 0 || b.start < blocks[found].start || b.start === blocks[found].start) found = i;
  }
  return found;
}

/** هل تقع الكتلة كلها داخل المدى؟ */
export function within(b: Block, start: number, end: number): boolean {
  return b.start >= start && b.end <= end;
}

/**
 * محلّل Markdown يضمّ إلى بند القائمة السطر الفارغ الذي يليه: نقصّ الأسطر الفارغة من آخر الكتلة
 * حتى تطابق سطور التعليق ما يراه القارئ.
 */
export function trimBlock(b: Block, lines: string[] | undefined): Block {
  if (!lines) return b;
  let end = Math.min(b.end, lines.length);
  while (end - 1 > b.start && lines[end - 1].trim() === '') end--;
  return { start: b.start, end };
}
