"""Live against playback pictures of the PM_LOOK test: mean difference, share of changed pixels, and a side by side.
Run: python look_diff.py <pmtest folder> <out.png>"""
import glob, os, sys
from PIL import Image, ImageChops, ImageDraw

d, out = sys.argv[1], sys.argv[2]
rows = []
for live in sorted(glob.glob(os.path.join(d, "*_live.png"))):
    a = Image.open(live).convert("RGB")
    for kind in ("jump", "play"):
        p = live.replace("_live.png", "_%s.png" % kind)
        if not os.path.exists(p):
            continue
        b = Image.open(p).convert("RGB")
        x = ImageChops.difference(a, b)
        g = x.convert("L")
        h = g.histogram()
        n = sum(h)
        print("%-28s %s mean %.3f  over16 %.3f%%  box %s" % (os.path.basename(live)[:-9], kind, sum(i * c for i, c in enumerate(h)) / n,
              100.0 * sum(h[17:]) / n, g.point(lambda v: 255 if v > 16 else 0).getbbox()))
        if kind == "play":
            rows.append((os.path.basename(live)[:-9], a, b, g.point(lambda v: min(255, v * 4)).convert("RGB")))
if rows:
    w, h = rows[0][1].size
    s = Image.new("RGB", (w * 3, (h + 14) * len(rows)))
    q = ImageDraw.Draw(s)
    for i, (n, a, b, x) in enumerate(rows):
        y = i * (h + 14)
        q.text((4, y + 1), n + "    live | playback | difference x4", fill="white")
        for k, im in enumerate((a, b, x)):
            s.paste(im, (k * w, y + 14))
    s.save(out)
