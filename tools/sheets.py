# Contact sheets + measurements of a background test run's pictures (run inside the pmtest folder).
from PIL import Image
import numpy as np, re, os
def sheet(names, out, w=800):
    ims = [Image.open(n + '.png').convert('RGB') for n in names if os.path.exists(n + '.png')]
    if not ims: return
    h = int(w * ims[0].height / ims[0].width)
    rows = (len(ims) + 1) // 2
    c = Image.new('RGB', (w * 2, h * rows))
    for i, im in enumerate(ims): c.paste(im.resize((w, h)), ((i % 2) * w, (i // 2) * h))
    c.save(out, quality=88)
sheet(['1_f1.4', '2_f22', '3_day_off', '4_day_on'], 's1.jpg')
sheet(['5_night_off', '6_night_on', '6b_night_on_noshadow', '7_night_place'], 's2.jpg')
sheet(['8_night_blue_spot', '10_night_panel_light'], 's3.jpg')
Image.open('9_panel_lights.png').convert('RGB').save('s4.jpg')
L = lambda n: np.asarray(Image.open(n + '.png').convert('RGB')).astype(float)
for a, b in (('4_day_on', '3_day_off'), ('6_night_on', '5_night_off')):
    d = L(a) - L(b); print(a, '-', b, 'max', d.max(), 'min', d.min(), 'mean %.2f' % d.mean())
d = (L('7_night_place') - L('5_night_off')).sum(2); h, w = d.shape
ys, xs = np.nonzero(d >= d.max() * 0.97)
print('7_night_place: brightest added light at uv %.4f, %.4f (peak %.0f, %d px)' % (xs.mean() / w, 1 - ys.mean() / h, d.max(), len(xs)))
sheet(['f1_free_high', 'f2_free_roll30', 'f3_free_behind_wall'], 's5.jpg')
sheet(['m_camera', 'm_recipes', 'm_shot', 'm_lights'], 's6.jpg')
sheet(['m_display', 'm_advanced_settings', 'm_clean_view', 'm_viewfinder'], 's7.jpg')
sheet(['m_photo_with_menu_open'], 's8.jpg')
sheet(['9a_lights_empty', '9b_lights_dragging'], 's9.jpg')
for n in ('p_4k_lights', 'p_4k_camera', 'p_4k_viewfinder'):
    if os.path.exists(n + '.png'): Image.open(n + '.png').convert('RGB').save(n + '.jpg', quality=90)
sheet(['st1_empty', 'st2_added', 'st3_joints', 'st4_scene_list'], 's10.jpg')
sheet(['st5_photo', 'st6_night_rain'], 's11.jpg')
