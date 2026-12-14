#!/usr/bin/env python3
"""Checks that every relative link in the repository's Markdown files points to a file that
exists, and that a #anchor into another Markdown file names a heading or an <a id> there.

A line that ends with <!-- check-links: broken on purpose --> is skipped.

Usage: python3 tools/check-links.py   (from the repository root; exit code 1 on a broken link)
"""
import os, re, sys, unicodedata

SKIP_DIRS = {'.git', 'node_modules', 'build', '.gradle', '.kotlin', 'dist-test'}
LINK = re.compile(r'(?<!\!)\[[^\]]*\]\(([^)\s]+)\)|!\[[^\]]*\]\(([^)\s]+)\)')


def slug(text):
    # GitHub's rule: lower case, drop everything but letters, digits, marks, '-', '_' and spaces
    text = re.sub(r'`|\*|\[([^\]]*)\]\([^)]*\)', lambda m: m.group(1) or '', text).strip().lower()
    out = ''.join(c for c in text if c in '-_ ' or unicodedata.category(c)[0] in 'LNM')
    return out.replace(' ', '-')


def anchors(path):
    found, counts, fence = set(), {}, False
    for line in open(path, encoding='utf-8'):
        if line.lstrip().startswith('```'):
            fence = not fence
        if fence:
            continue
        for m in re.finditer(r'<a id="([^"]+)"', line):
            found.add(m.group(1))
        m = re.match(r'#{1,6}\s+(.*?)\s*#*\s*$', line)
        if m:
            s = slug(m.group(1))
            n = counts.get(s, 0)
            counts[s] = n + 1
            found.add(s if n == 0 else f'{s}-{n}')
    return found


def main():
    broken = []
    for root, dirs, files in os.walk('.'):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for name in files:
            if not name.endswith('.md'):
                continue
            src = os.path.join(root, name)
            fence = False
            for no, line in enumerate(open(src, encoding='utf-8'), 1):
                if line.lstrip().startswith('```'):
                    fence = not fence
                if fence:
                    continue
                if '<!-- check-links: broken on purpose -->' in line:
                    continue  # samples/06-links-images.md: links that test how the app reports a broken link
                for m in LINK.finditer(re.sub(r'`[^`]*`', '', line)):
                    href = m.group(1) or m.group(2)
                    if re.match(r'[a-z][a-z0-9+.-]*:', href):
                        continue
                    target, _, frag = href.partition('#')
                    dest = os.path.normpath(os.path.join(root, target)) if target else src
                    if dest.startswith('..'):
                        continue  # GitHub pages such as ../../releases
                    if not os.path.exists(dest):
                        broken.append(f'{src}:{no}: {href} (no such file)')
                    elif frag and dest.endswith('.md') and not re.match(r'L\d+', frag):
                        from urllib.parse import unquote
                        if unquote(frag) not in anchors(dest):
                            broken.append(f'{src}:{no}: {href} (no such heading)')
    print('\n'.join(broken) if broken else 'links ok')
    return 1 if broken else 0


if __name__ == '__main__':
    sys.exit(main())
