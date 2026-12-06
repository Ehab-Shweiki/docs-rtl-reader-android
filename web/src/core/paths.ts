/**
 * فهم الروابط داخل ملفات التوثيق وتحويلها إلى هدف داخل المستودع أو خارجه.
 * بلا أي اعتماد على المتصفح أو أندرويد حتى يمكن اختبارها.
 */

export interface RepoIdentity {
  /** مثل github.com */
  host?: string;
  owner?: string;
  name?: string;
}

export type LinkTarget =
  | { kind: 'external'; url: string }
  | { kind: 'anchor'; anchor: string }
  | { kind: 'repo'; path: string; anchor?: string; line?: number; lineEnd?: number; ref?: string }
  | { kind: 'ignore' };

/** يطبّع مساراً داخل المستودع: يحل «.» و«..» ويحذف الشرطات الزائدة. لا يخرج من جذر المستودع. */
export function normalizePath(path: string): string {
  const out: string[] = [];
  for (const part of path.split('/')) {
    if (!part || part === '.') continue;
    if (part === '..') out.pop();
    else out.push(part);
  }
  return out.join('/');
}

/** المجلد الذي يحوي الملف (بلا شرطة في آخره)، و"" للجذر. */
export function dirname(path: string): string {
  const i = path.lastIndexOf('/');
  return i < 0 ? '' : path.slice(0, i);
}

function safeDecode(s: string): string {
  try {
    return decodeURIComponent(s);
  } catch {
    return s;
  }
}

/** يفسّر جزء #L10 أو #L10-L20 أو #10 */
function parseLineFragment(fragment: string): { line?: number; lineEnd?: number } {
  const m = /^L?(\d+)(?:C\d+)?(?:-L?(\d+)(?:C\d+)?)?$/.exec(fragment);
  if (!m) return {};
  return m[2] ? { line: Number(m[1]), lineEnd: Number(m[2]) } : { line: Number(m[1]) };
}

function withFragment(path: string, fragment: string | undefined, ref?: string): LinkTarget {
  const base: { kind: 'repo'; path: string; ref?: string } = { kind: 'repo', path, ...(ref ? { ref } : {}) };
  if (!fragment) return base;
  const lines = parseLineFragment(fragment);
  if (lines.line !== undefined) return { ...base, ...lines };
  return { ...base, anchor: safeDecode(fragment) };
}

/**
 * يحوّل رابطاً مكتوباً في ملف إلى هدف.
 * @param href الرابط كما كُتب في الملف
 * @param currentPath مسار الملف الحالي داخل المستودع (مثل docs/guide/intro.md)
 * @param repo هوية المستودع، لفتح روابط github.com/owner/name/blob/... داخلياً
 */
export function resolveLink(href: string, currentPath: string, repo: RepoIdentity = {}): LinkTarget {
  href = href.trim();
  if (!href) return { kind: 'ignore' };
  if (href.startsWith('#')) {
    const frag = href.slice(1);
    if (!frag) return { kind: 'ignore' };
    const lines = parseLineFragment(frag);
    if (lines.line !== undefined) return { kind: 'repo', path: currentPath, ...lines };
    return { kind: 'anchor', anchor: safeDecode(frag) };
  }

  // روابط مطلقة إلى المستودع نفسه على المنصة تُفتح داخلياً
  const abs = /^https?:\/\/([^/]+)\/([^/]+)\/([^/#?]+)\/(?:-\/)?(blob|tree|raw)\/([^/#?]+)\/?([^#?]*)(?:\?[^#]*)?(?:#(.*))?$/i.exec(href);
  if (abs && repo.owner && repo.name) {
    const [, host, owner, name, , ref, rest, frag] = abs;
    const sameHost = !repo.host || host.toLowerCase() === repo.host.toLowerCase();
    if (sameHost && owner.toLowerCase() === repo.owner.toLowerCase() && name.replace(/\.git$/, '').toLowerCase() === repo.name.toLowerCase()) {
      return withFragment(normalizePath(safeDecode(rest)), frag, ref);
    }
  }
  if (/^(https?|mailto|tel):/i.test(href)) return { kind: 'external', url: href };
  if (/^[a-z][a-z0-9+.-]*:/i.test(href) || href.startsWith('//')) return { kind: 'ignore' }; // مخططات أخرى لا تُفتح لأسباب أمنية

  const hashAt = href.indexOf('#');
  let pathPart = hashAt >= 0 ? href.slice(0, hashAt) : href;
  const fragment = hashAt >= 0 ? href.slice(hashAt + 1) : undefined;
  const q = pathPart.indexOf('?');
  if (q >= 0) pathPart = pathPart.slice(0, q);
  pathPart = safeDecode(pathPart);
  const resolved = pathPart.startsWith('/') ? normalizePath(pathPart) : normalizePath(`${dirname(currentPath)}/${pathPart}`);
  return withFragment(resolved, fragment || undefined);
}

/** يقسم المسار إلى مكوّنات URL مع الترميز (لطلب ملف من المستودع داخل الـ WebView). */
export function encodePath(path: string): string {
  return path.split('/').map(encodeURIComponent).join('/');
}

const MARKDOWN_EXT = /\.(md|markdown|mdown|mkd|mkdn|mdx)$/i;
export function isMarkdown(path: string): boolean {
  return MARKDOWN_EXT.test(path);
}
