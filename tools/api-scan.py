#!/usr/bin/env python3
"""Lists references in an APK's dex files to Java/Android APIs newer than a minimum API level.

Usage: python3 tools/api-scan.py <sdk>/platforms/android-36/data/api-versions.xml 26 app-release.apk

R8 does not report calls to methods that are missing on old Android versions, and JGit is
built for Java 11, so this is the check that the app can run on minSdk
(docs/testing/README.md#api-level-scan lists the references that are known and guarded).
StringBuilder methods reported as MISSING are inherited from a class the file does not list.
"""
import sys, struct, zipfile, xml.etree.ElementTree as ET, collections
root = ET.parse(sys.argv[1]).getroot(); MIN = int(sys.argv[2])
classes = {}
for c in root.iter('class'):
    since = int(c.get('since', '1'))
    methods = {m.get('name'): int(m.get('since', since)) for m in c.findall('method')}
    supers = [e.get('name') for e in c.findall('extends')] + [e.get('name') for e in c.findall('implements')]
    classes[c.get('name')] = (since, methods, supers)
def find(cls, sig, seen=None):
    seen = seen if seen is not None else set()
    if cls in seen or cls not in classes: return None
    seen.add(cls); s, m, sup = classes[cls]
    if sig in m: return m[sig]
    for x in sup:
        r = find(x, sig, seen)
        if r is not None: return r
    return None
def uleb(b, o):
    r = 0; sh = 0
    while True:
        x = b[o]; o += 1; r |= (x & 0x7f) << sh; sh += 7
        if x < 0x80: return r, o
def dex(b):
    h = struct.unpack_from('<20I', b, 0x38)
    ssz, soff, tsz, toff, psz, poff, fsz, foff, msz, moff = h[0], h[1], h[2], h[3], h[4], h[5], h[6], h[7], h[8], h[9]
    def s(i):
        o = struct.unpack_from('<I', b, soff + 4*i)[0]; _, o = uleb(b, o); e = b.index(0, o); return b[o:e].decode('utf-8', 'replace')
    types = [s(struct.unpack_from('<I', b, toff + 4*i)[0]) for i in range(tsz)]
    protos = []
    for i in range(psz):
        _, ret, par = struct.unpack_from('<III', b, poff + 12*i)
        ps = []
        if par:
            n = struct.unpack_from('<I', b, par)[0]
            ps = [types[struct.unpack_from('<H', b, par + 4 + 2*k)[0]] for k in range(n)]
        protos.append('(' + ''.join(ps) + ')' + types[ret])
    for i in range(msz):
        c, p, n = struct.unpack_from('<HHI', b, moff + 8*i)
        yield types[c], s(n), protos[p]
bad = collections.defaultdict(int)
z = zipfile.ZipFile(sys.argv[3])
for n in z.namelist():
    if not (n.startswith('classes') and n.endswith('.dex')): continue
    for cls, name, desc in dex(z.read(n)):
        if not cls.startswith('Ljava/') and not cls.startswith('Ljavax/'): continue
        c = cls[1:-1]
        if c not in classes: print('MISSING CLASS', c, name); continue
        if classes[c][0] > MIN: print('CLASS', c, classes[c][0], name); continue
        r = find(c, name + desc)
        if r is None: print('MISSING', c, name + desc)
        elif r > MIN: print('SINCE', r, c, name + desc)
