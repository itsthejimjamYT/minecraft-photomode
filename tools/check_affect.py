"""python tools/check_affect.py <p_AFFECT folder>: did Lights > LIGHTS tell the characters from the scene (exit 1: no)?
Characters Only must differ from Characters + Scene on the wall, Scene Only on the husk; the 2x (tiled) photo as the 1x."""
import sys
from PIL import Image, ImageChops, ImageStat
d = sys.argv[1] + '/'
im = {n: Image.open(d + f'aff_{n}.png').convert('RGB') for n in ('both', 'chars', 'scene', 'chars_2x')}
im['chars_2x'] = im['chars_2x'].resize(im['both'].size, Image.BOX)
diff = lambda a, b: sum(ImageStat.Stat(ImageChops.difference(im[a], im[b])).mean) / 3
c, s, t = diff('both', 'chars'), diff('both', 'scene'), diff('chars', 'chars_2x')
ok = c > 20 and s > 10 and t < c / 4
print(f'both-chars {c:.1f} both-scene {s:.1f} chars-tiled {t:.1f}', 'LIGHTS ROW PASSES' if ok else 'LIGHTS ROW FAILS')
sys.exit(not ok)
