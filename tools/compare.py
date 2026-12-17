"""python tools/compare.py <version-loader> [iris]: a version's test results (tools/suite.sh) next to 26.2-fabric's.
Text: the same lines must come, numbers may differ a little (file names, times and speeds are left out).
Pictures: same order within a part; mean difference, brightness, and a contact sheet of the worst in build/suite/cmp_<part>.jpg."""
import sys, os, re, glob
from PIL import Image, ImageDraw
import numpy as np
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/versions/'
v = sys.argv[1]; s = 'suite_iris' if 'iris' in sys.argv[2:] else 'suite'
s += '_' + os.environ['PM_GFX'] if os.environ.get('PM_GFX') else ''
base = os.environ.get('PM_BASE', R + '26.2-fabric/build/' + s); cur = R + v + '/build/' + s
num = re.compile(r'-?\d+(?:\.\d+)?')
DROP = re.compile(r'\bfps\b|\d ms\b|frames \d+, longest|\d{4}-\d\d-\d\d|\bMB\b')

def key(l): return num.sub('#', re.sub(r'\S+\.(png|mp4|jpg|json)', 'FILE', l))
NOISE = re.compile(r'@[0-9a-f]{6,8}\b|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|game tick \d+')
def lines(p): return [NOISE.sub('ID', l.rstrip('\n')) for l in open(p, encoding='utf-8', errors='replace')]
def name(f): return re.sub(r"\d{8}_\d{6}|\d{4}-\d\d-\d\d_[\d.]+", "T", os.path.basename(f))
def pics(d): return {name(f) + "#" + str(i): f for i, f in seq(d)}
def seq(d):
    n = {}; out = []
    for f in sorted(glob.glob(d + '/*.png')):
        k = re.sub(r'\d{8}_\d{6}|\d{4}-\d\d-\d\d_[\d.]+', 'T', os.path.basename(f)); n[k] = n.get(k, 0) + 1; out.append((n[k], f))
    return out
def load(f, size=None):
    a = Image.open(f)
    a = Image.fromarray((np.asarray(a) >> 8).astype('uint8')) if a.mode.startswith('I') else a.convert('RGB')
    a = a.convert('RGB'); return a.resize(size or (480, max(1, 480 * a.height // a.width)), Image.BOX)

for rb in sorted(glob.glob(base + '/r_*.txt')):
    x = os.path.basename(rb)[2:-4]; rc = cur + '/r_' + x + '.txt'
    if not os.path.exists(rc): print('==', x, 'NOT RUN'); continue
    a, b = lines(rb), lines(rc); ka = {}; miss = []; far = []
    for l in b: ka.setdefault(key(l), []).append(l)
    for l in a:
        o = ka.get(key(l))
        if not o: miss.append(l); continue
        m = o.pop(0)
        if DROP.search(l): continue
        p, q = [float(n) for n in num.findall(l)], [float(n) for n in num.findall(m)]
        if any(abs(i - j) > max(0.25, 0.1 * max(abs(i), abs(j))) for i, j in zip(p, q)): far.append((l, m))
    extra = [l for o in ka.values() for l in o]
    print(f'== {x}: {len(a)} lines in 26.2, {len(b)} here; only in 26.2 {len(miss)}, only here {len(extra)}, numbers differ {len(far)}')
    for l in miss[:12]: print('   - ' + l[:230])
    for l in extra[:12]: print('   + ' + l[:230])
    for l, m in far[:12]: print('   26.2: ' + l[:230] + '\n   here: ' + m[:230])
    pa, pb = pics(base + '/p_' + x), pics(cur + '/p_' + x); res = []
    for k in pa:
        if k not in pb: print('   picture missing:', k); continue
        sa, sb = Image.open(pa[k]).size, Image.open(pb[k]).size
        if sa != sb: print('   picture size', k, sa, sb)
        i = load(pa[k]); j = load(pb[k], i.size); d = np.abs(np.asarray(i, float) - np.asarray(j, float)).mean()
        res.append((d, np.asarray(i, float).mean(), np.asarray(j, float).mean(), k, i, j))
    res.sort(key=lambda r: -r[0])
    print(f'   pictures: {len(pa)} / {len(pb)}; mean difference over 6: {sum(r[0] > 6 for r in res)}')
    for r in res[:8]: print(f'     {r[0]:6.1f}  brightness {r[1]:.0f} / {r[2]:.0f}  {r[3]}')
    if res:
        W = Image.new('RGB', (964, sum(max(r[4].height, 60) + 16 for r in res[:8]))); D = ImageDraw.Draw(W); y = 0
        for r in res[:8]:
            D.text((4, y + 2), f'{r[3]}   26.2 | {v}   difference {r[0]:.1f}', fill='white'); y += 16
            W.paste(r[4], (0, y)); W.paste(r[5], (484, y)); y += max(r[4].height, 60)
        W.save(cur + '/cmp_' + x + '.jpg', quality=85)
