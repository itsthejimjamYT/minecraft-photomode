"""Every control of photo mode used as a player would, in a game started by tools/play.sh with a world open.
python tools/tour.py [-p PORT] OUTDIR part part ...   (parts: the functions named p_... below)
Lines: PASS / FAIL / NOTE; pictures in OUTDIR."""
import os, subprocess, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from play import Game

ARG = sys.argv[1:]
PORT = 25591
if ARG and ARG[0] == '-p':
    PORT = int(ARG[1]); ARG = ARG[2:]
OUT = ARG[0]; os.makedirs(OUT, exist_ok=True)
g = Game(PORT)
bad = 0
OLD_CREATE = ((735, 330), (735, 1000)) if os.environ.get('PM_OLD_CREATE') else None   # before 1.19.4: no tabs


def check(ok, what):
    global bad
    bad += not ok
    print(('PASS ' if ok else 'FAIL ') + what, flush=True)
    return ok


def note(s):
    print('NOTE ' + s, flush=True)


def shot(n):
    g.shot(f'{OUT}/{n}.jpg')


def active():
    return g.call('FilterSession', 'isActive') == 'true'


def menu():
    return 'SettingsPanel' in g.call('Mc', 'screen')


def open_menu(tab=None):
    if not active():
        g.key('P'); time.sleep(1.0)
    if not menu():
        g.key('TAB'); time.sleep(0.5)
    if g.call('Keys', 'isOpen') == 'true':
        g.key('ESC'); time.sleep(0.2)
    if tab:
        g.at(tab); time.sleep(0.3)


STRIP = ['Camera', 'Recipes', 'Shot', 'Save Scene', 'Display', 'Advanced Settings']
# these open a file window of the system, or are actions with their own part
LEAVE = {'Scene', 'Camera Placement', 'Save / Export Recipe', 'Import Recipe', 'Save To', 'Double Exposure', 'Save Scene', 'Load Scene', 'Delete Scene',
         'Save Camera Placement', 'Load Camera Placement', 'Delete Camera Placement'}


def cell(label):
    return next((c for c in g.cells() if c['label'] == label), None)


def pages():
    """Goes through the open tab's pages with the > block; yields the cells of each."""
    first = None
    for _ in range(9):
        cs = [c['label'] for c in g.cells()]
        if not cs or cs == first:
            return
        first = first or cs
        yield cs
        if g.cells()[0]['x'] < 170 and len(cs) < 8 and cs == first:
            return
        g.click(1892, 1030); time.sleep(0.15)


def p_strip():
    """Every cell of every strip tab: wheel, middle click (back to the default), the list and Esc."""
    for tab in STRIP:
        open_menu(tab)
        for cs in pages():
            shot(f'strip_{tab.split()[0]}_{cs[0].replace(" ", "")}'.replace('/', ''))
            for lab in cs:
                c = cell(lab)
                if lab in LEAVE or c is None:
                    continue
                start = c['value']
                g.move(c['x'], c['y']); time.sleep(0.04)
                seen = {start}
                for d in ('1', '-1', '-1'):
                    g.raw('wheel ' + d); time.sleep(0.07)
                    q = cell(lab)
                    if q:
                        seen.add(q['value'])
                if '·' in start or start == '-':
                    note(f'{tab} / {lab}: set by the mode ({start})')
                    continue
                check(len(seen) > 1, f'{tab} / {lab}: wheel changes it {sorted(seen)}')
                q = cell(lab)
                if q:
                    g.click(q['x'], q['y'], 2); time.sleep(0.05)
                    mid = cell(lab)
                    if mid and mid['value'] != start:
                        note(f'{tab} / {lab}: was {start}, middle click = {mid["value"]}')
                q = cell(lab)
                if q:   # a click opens the list (or flips a two-way cell); clicking again closes / flips back
                    g.click(q['x'], q['y']); time.sleep(0.05); g.click(q['x'], q['y']); time.sleep(0.05)
        check(menu(), f'{tab}: menu still open')
    g.at('Camera')


def walk(win, sections=None):
    """Every row of the open side window: slider by wheel, arrow key, drag, middle click; choices by wheel; checks by click."""
    done = set()
    for r in list(g.rows()):
        lab = r['label']
        if lab in done or lab.startswith('@'):
            continue
        done.add(lab)
        try:
            r = g.row(lab)
        except RuntimeError as e:
            note(f'{win} / {lab}: {e}'); continue
        if not r['enabled']:
            note(f'{win} / {lab}: off now'); continue
        x = (r['vx0'] + r['vx1']) / 2
        if r['kind'] in SLIDERS:
            v0, t0 = r['value'], r['t']
            g.click(r['vx0'] + (r['vx1'] - r['vx0']) * 0.75, r['y'])
            a = g.row(lab)
            check(0.6 < a['t'] < 0.83, f'{win} / {lab}: click at 3/4: {v0} -> {a["value"]} (t {a["t"]:.2f})')
            g.move(x, a['y']); g.raw('wheel 1'); time.sleep(0.06)
            b = g.row(lab)
            if all(q['seen'] for q in g.rows()):   # in a longer list the wheel scrolls
                check(b['value'] != a['value'] or b['t'] != a['t'], f'{win} / {lab}: wheel {a["value"]} -> {b["value"]}')
            b = g.row(lab)
            for _ in range(80):   # the arrow keys work on the row picked with Up / Down
                i = int(g.selected())
                if i >= 0 and g.rows()[i]['label'] == lab:
                    break
                g.raw('press 264'); g.raw('release 264')
            g.key('LEFT', 0.03)
            c = g.row(lab)
            check(c['t'] != b['t'], f'{win} / {lab}: left arrow {b["value"]} -> {c["value"]}')
            g.click(x, c['y'], 2)
            d = g.row(lab)
            if d['value'] != v0:
                note(f'{win} / {lab}: was {v0}, middle click = {d["value"]}')
        elif r['options'] > 1:
            v0 = r['value']; seen = {v0}
            g.move(x, r['y'])
            for d in ('1', '-1', '-1'):
                g.raw('wheel ' + d); time.sleep(0.07)
                q = [q for q in g.rows() if q['label'] == lab]
                if q:
                    seen.add(q[0]['value'])
            note(f'{win} / {lab}: list of {r["options"]}, wheel shows {sorted(seen)[:4]}')
            q = [q for q in g.rows() if q['label'] == lab]
            if q:
                g.click(x, q[0]['y'], 2)


SLIDERS = set()


def kinds():
    global SLIDERS
    for i in range(90):   # Forge 1.18.2 shows its window before the mod is loaded
        try:
            g.get('SideWindow', 'SLIDER'); break
        except RuntimeError as e:
            if 'ClassNotFound' not in str(e) or i == 89:
                raise
            time.sleep(1)
    SLIDERS = {int(g.get('SideWindow', k)) for k in ('SLIDER', 'HUE', 'SAT', 'TEMP')}


def p_time():
    open_menu('Time / Weather'); shot('time_1'); walk('Time Controls')
    shot('time_2')


def p_weather():
    open_menu('Time / Weather')
    tabs = next(r for r in g.rows() if r['label'] == '@sections')
    g.click(tabs['x0'] + (tabs['vx1'] - tabs['x0']) * 0.40, tabs['y']); time.sleep(0.3)
    shot('weather_1'); walk('Weather Effects'); shot('weather_2')


def p_editor():
    open_menu('Editor'); shot('editor_1'); walk('Editor'); shot('editor_2')


def p_lights():
    open_menu('Lights'); g.move(960, 500); g.key('L'); time.sleep(0.4); shot('lights_1'); walk('Lights'); shot('lights_2')

def fc(n):
    return float(g.call('FreeCam', n))


def cam():
    return [fc(n) for n in ('x', 'y', 'z', 'yaw', 'pitch', 'roll')]


def moved(a, b):
    return sum((p - q) ** 2 for p, q in zip(a[:3], b[:3])) ** 0.5


def same(a, b):
    ok = moved(a, b) < 0.01 and all(abs((p - q + 180) % 360 - 180) < 0.05 for p, q in zip(a[3:], b[3:]))
    if not ok:
        note(f'{a} against {b}')
    return ok


def p_fly():
    """The free camera with real keys and mouse, menu closed."""
    open_menu()
    if menu():
        g.key('TAB'); time.sleep(0.3)
    check(not menu(), 'Tab closes the menu')
    base = cam()
    d = {}
    for k in ('W', 'S', 'A', 'D', 'E', 'SPACE', 'Q', 'SHIFT', 'CTRL+E', 'ALT+E'):
        a = cam(); g.key(k, 0.5); time.sleep(0.3); d[k] = moved(a, cam())
    check(all(0.8 < d[k] < 3.2 for k in ('E', 'SPACE')), 'fly keys, blocks in 0.5 s: ' + ', '.join(f'{k} {v:.2f}' for k, v in d.items()))
    check(d['CTRL+E'] > 2.5 * d['E'] and d['ALT+E'] < 0.5 * d['E'], 'Ctrl faster, Alt slower')
    a = cam(); g.look(300, 100); time.sleep(0.2); b = cam()
    check(b[3] != a[3] and b[4] > a[4], f'mouse look: yaw {a[3]:.1f} -> {b[3]:.1f}, pitch {a[4]:.1f} -> {b[4]:.1f}')
    g.key('C', 0.5); c = cam(); check(abs(c[5]) > 5, f'C rolls: {c[5]:.1f}')
    shot('fly_roll')
    g.key('V'); time.sleep(0.2); check(abs(cam()[5]) < 0.01, 'V levels')
    z = g.call('FilterSession', 'focalLengthMm')
    g.raw('wheel 1'); time.sleep(0.3)
    note(f'zoom by wheel: {z} -> {g.call("FilterSession", "focalLengthMm")}')
    g.raw('wheel -1')
    g.key('F4'); time.sleep(0.4); check(g.call('FreeCam', 'floating') == 'false', 'F4: camera back on the player'); shot('fly_f4')
    g.key('F4'); time.sleep(0.4); check(g.call('FreeCam', 'floating') == 'true', 'F4 again: floats')
    g.key('X'); time.sleep(0.4); check(g.call('FreeCam', 'worldFrozen') == 'true', 'X freezes time'); shot('fly_frozen')
    g.key('X'); time.sleep(0.4); check(g.call('FreeCam', 'worldFrozen') == 'false', 'X again: runs')
    g.key('H'); time.sleep(0.4); shot('fly_clean'); g.key('H')
    g.key('F6'); time.sleep(0.4); shot('fly_f6'); g.key('F6')
    g.key('F'); time.sleep(0.4); shot('fly_focus'); g.move(700, 500); g.click(700, 500); time.sleep(0.5); shot('fly_focus2')


def photo(how, name, wait=25):
    n = int(g.call('PhotoCapture', 'savedCount'))
    how(); t = time.time()
    while time.time() - t < wait:
        if int(g.call('PhotoCapture', 'savedCount')) > n:
            f = g.call('PhotoCapture', 'lastSavedFile')
            time.sleep(0.4)
            check(os.path.isfile(f), f'photo {name}: {os.path.basename(f)} in {time.time() - t:.1f} s')
            return f
        time.sleep(0.1)
    shot('photo_none_' + name)
    check(False, f'photo {name}: none after {wait} s')


def size(f):
    b = open(f, 'rb').read(26)
    return int.from_bytes(b[16:20], 'big'), int.from_bytes(b[20:24], 'big'), b[24]


def p_photo():
    """The shutter by key and button, every size, both file types, an aspect, double exposure."""
    open_menu('Shot')
    f = photo(lambda: g.key('F8'), 'F8 with the menu open'); note(str(f and size(f)))
    f = photo(lambda: g.click(960, 1034), 'shutter button'); shot('photo_after')
    for i in range(4):
        want = cell('Photo Size')['value']
        f = photo(lambda: g.key('F8'), 'size ' + want, 60)
        if f:
            check('x'.join(map(str, size(f)[:2])) == want, f'its size {size(f)}')
        c = cell('Photo Size'); g.move(c['x'], c['y']); g.raw('wheel 1'); time.sleep(0.2)
        if cell('Photo Size')['value'] == want:
            break
    c = cell('Photo Size'); g.click(c['x'], c['y'], 2)
    c = cell('File Type')
    if c:
        g.move(c['x'], c['y']); g.raw('wheel 1'); time.sleep(0.2)
        want = cell('File Type')['value']; f = photo(lambda: g.key('F8'), want)
        if f:
            check(str(size(f)[2]) in want, f'its depth {size(f)}')
        c = cell('File Type'); g.click(c['x'], c['y'], 2)
    c = cell('Aspect'); g.move(c['x'], c['y']); g.raw('wheel 1'); g.raw('wheel 1'); time.sleep(0.3)
    a = cell('Aspect')['value']; shot('photo_aspect'); f = photo(lambda: g.key('F8'), 'aspect ' + a); note(f'{a}: {f and size(f)}')
    c = cell('Aspect'); g.click(c['x'], c['y'], 2)
    c = cell('Double Exposure'); g.click(c['x'], c['y']); time.sleep(0.3); note('double: ' + cell('Double Exposure')['value'])
    n = int(g.call('PhotoCapture', 'savedCount'))
    g.key('F8'); time.sleep(2.5); shot('double_live')
    g.raw('down 1'); g.move(1100, 400, 10); g.raw('up 1'); time.sleep(0.5); shot('double_live2')
    f = photo(lambda: g.key('F8'), 'double exposure'); note(str(f and size(f)))
    if cell('Double Exposure')['value'] != 'Off':
        c = cell('Double Exposure'); g.click(c['x'], c['y'])


def p_keys():
    """The KEYS window, rebinding by a real key press, one default, all defaults."""
    open_menu('Camera')
    f = lambda n: float(g.get('Keys', n))
    names = lambda: [x.rsplit(' ', 1) for x in g.call('Keys', 'describe').split(', ')]
    g.key('CTRL+H'); time.sleep(0.4); check(g.call('Keys', 'isOpen') == 'true', 'Ctrl+H opens KEYS'); shot('keys_1')
    u = float(g.get('Ui', 'g')); first = names(); note(str(first))
    i = next(k for k, x in enumerate(first) if x[0] == 'Shoot')
    x, y = (f('colX') - 60) * u, (f('y0') + 48 + f('ROW') * (i + 1.5)) * u
    g.click(x, y); time.sleep(0.2); shot('keys_listen'); g.key('N'); time.sleep(0.3)
    check(names()[i][1] == 'N', f'{first[i][0]} is now N: {names()[i]}')
    g.key('ESC'); time.sleep(0.3); check(g.call('Keys', 'isOpen') == 'false' and menu(), 'Esc closes KEYS, the menu stays')
    photo(lambda: g.key('N'), 'with the new key')
    n = g.call('PhotoCapture', 'savedCount'); g.key('F8'); time.sleep(1.5); check(g.call('PhotoCapture', 'savedCount') == n, 'F8 does nothing now')
    g.key('CTRL+H'); time.sleep(0.3); g.click(x, y, 2); time.sleep(0.2); check(names()[i] == first[i], 'middle click: default again')
    g.click(x, y); time.sleep(0.2); g.key('CTRL+N'); time.sleep(0.3); check(names()[i][1] == 'CTRL+N', f'a combination: {names()[i]}')
    g.click((f('resetX0') + 20) * u, (f('footY') + 11) * u); time.sleep(0.3); check(names() == first, 'Reset All Keys'); g.key('ESC'); time.sleep(0.3)


def p_masks():
    """The Editor's + menu, a mask dragged in the picture, the tone curve, delete."""
    open_menu('Editor'); W = 1920
    count = lambda: g.get('Editor', 'MASKS').count('Layer@')
    for k in range(4):
        g.click(1397, 110); time.sleep(0.25)
        if k == 0:
            shot('masks_menu')
        x = min(float(g.get('Editor', 'menuX')), W / 2 - 154) + 40
        g.click(x * 2, (float(g.get('Editor', 'menuY')) + 19 * k + 9) * 2); time.sleep(0.3)
        check(count() == k + 1, f'mask {k + 1} added'); shot(f'masks_{k + 1}')
    r = g.row('Exposure (EV)') if any(q['label'] == 'Exposure (EV)' for q in g.rows()) else None
    note('rows: ' + ', '.join(q['label'] for q in g.rows()))
    if r:
        g.click(r['vx0'] + (r['vx1'] - r['vx0']) * 0.9, r['y']); time.sleep(0.3); shot('masks_exp')
    g.key('DELETE'); time.sleep(0.3); note(f'Delete: {count()} masks'); shot('masks_del')
    g.at('RESET PAGE') if g.point('RESET PAGE') else g.at('@bar:RESET PAGE'); time.sleep(0.4); note(f'RESET PAGE: {count()} masks'); shot('masks_reset')


def section(i):
    """The i-th of the five Studio list pages."""
    g.click((1420, 1527, 1629, 1720, 1810)[i], 153); time.sleep(0.4)


def btn(label, right=False):
    r = g.row(label); g.click(r['vx1'] - 25 if right else r['vx0'] + 30, r['y']); time.sleep(0.4)


def val(label):
    return g.row(label)['value']


def actors():
    open_menu('Studio')
    if any(r['label'] == 'Character List' for r in g.rows()):
        btn('Character List')
    section(0)
    return [r['label'] for r in g.rows() if r['value'] == 'Edit']


def p_studio():
    """A mob added at the +, dragged, turned, lifted, undone, geared, posed, bent; an item, an effect, a backdrop; hidden kinds."""
    # from the stage's own view, focus in the middle
    p_stage(); open_menu('Camera'); g.click(960, 540); time.sleep(0.4)
    actors(); section(1); g.move(700, 560); btn('Zombie', True); time.sleep(0.6); shot('st_added')
    pos = lambda: [val(k) for k in ('POSITION X', 'POSITION Y', 'HEIGHT', 'ROTATE Z')]
    p0 = pos(); fx = fy = None
    a = [float(p.split()[0]) for p in p0[:3]]
    c = [float(q) for q in (g.call('FreeCam', 'x'), g.call('FreeCam', 'y'), g.call('FreeCam', 'z'))]
    note(f'zombie at {p0}, camera at {[round(q, 2) for q in c]}'); check(((a[0] - c[0]) ** 2 + (a[1] - c[2]) ** 2) ** 0.5 < 30, 'it stands near')
    q = g.call('View', 'project', f'{a[0]}|{a[2] + 1.0}|{a[1]}'); note('on screen: ' + q)
    if q.startswith('['):
        fx, fy = [float(t) * float(g.get('Ui', 'g')) for t in q.strip('[]').split(', ')[:2]]
    if fx and 160 < fx < 1340 and 0 < fy < 900:
        g.drag(fx, fy, fx - 150, fy); time.sleep(0.2); p1 = pos(); check(p1[:2] != p0[:2] and p1[2] == p0[2], f'dragged along the floor: {p1}'); shot('st_drag')
        b = cam(); g.raw('press 340'); time.sleep(0.4); g.drag(fx - 150, fy, fx - 90, fy); g.raw('release 340'); time.sleep(0.2); p2 = pos()
        check(p2[3] != p1[3], f'Shift turns: {p2}'); check(same(cam(), b), 'Shift leaves the camera where it is')
        g.raw('press 341'); g.drag(fx - 150, fy, fx - 150, fy - 60); g.raw('release 341'); time.sleep(0.2); p3 = pos(); check(p3[2] != p2[2], f'Ctrl lifts: {p3}')
        for want in (p2, p1, p0):
            g.key('CTRL+Z'); time.sleep(0.15); check(pos() == want, f'undo: {want}')
    else:
        check(False, 'the zombie is not in the picture')
    for slot, typed, want in (('RIGHT HAND', 'diamond sw', 'Diamond Sword'), ('HEAD', 'golden hel', 'Golden Helmet'), ('FEET', 'netherite boo', 'Netherite Boots')):
        r = g.row(slot); g.click((r['vx0'] + r['vx1']) / 2, r['y']); time.sleep(0.3); g.text(typed); time.sleep(0.3); g.key('ENTER'); time.sleep(0.3)
        check(val(slot) == want, f'{slot}: {val(slot)}')
    r = g.row('POSE'); g.click(r['vx1'] - 6, r['y']); time.sleep(0.3); check(val('POSE') != 'Default', 'POSE: ' + val('POSE'))
    r = g.row('EDIT JOINTS'); g.click(r['vx1'] - 6, r['y']); time.sleep(0.4); check(val('EDIT JOINTS') == 'On', 'joints'); shot('st_joints')
    r = g.row('JOINT'); g.click(r['vx1'] - 6, r['y']); time.sleep(0.3); note('joint ' + val('JOINT')); shot('st_joint')
    r = g.row('EDIT JOINTS'); g.click(r['vx1'] - 6, r['y']); time.sleep(0.2)
    btn('Character List'); section(2)
    r = g.row('Search'); g.click(r['x0'] + 60, r['y']); time.sleep(0.2); g.text('lantern'); time.sleep(0.3); g.key('ENTER'); time.sleep(0.2)
    btn('minecraft:lantern', True); time.sleep(0.4); check(any(r['label'] == 'SIZE' for r in g.rows()), 'a lantern was added'); shot('st_item'); btn('Character List')
    section(3); btn('Fire', True); time.sleep(1.2); check(any(r['label'] == 'PATTERN' for r in g.rows()), 'a fire was added'); shot('st_fire')
    section(4); btn('Add Backdrop', True); time.sleep(0.4); check(any(r['label'] == 'WALL WIDTH' for r in g.rows()), 'a backdrop was added'); shot('st_backdrop')
    names = actors(); note(str(names)); check(len(names) == 3, 'you, the zombie and the lantern are listed'); shot('st_scene')


def p_scene():
    """Save, clear, load, delete a scene and a camera placement."""
    names = actors(); g.at('Save Scene'); time.sleep(0.3)
    press = lambda l: (g.click(cell(l)['x'], cell(l)['y']), time.sleep(0.6))
    press('Save Scene'); press('Save Camera Placement'); c = cam(); note(f"{cell('Scene')['value']}, {cell('Camera Placement')['value']}")
    actors(); btn('Clear Scene'); btn('Clear Scene'); left = actors(); check(len(left) == 1, f'Clear Scene: {left}')
    g.key('W', 0.4); time.sleep(0.4); g.at('Save Scene'); time.sleep(0.3); press('Load Scene'); press('Load Camera Placement')
    check(same(cam(), c), 'the camera is back'); shot('scene_loaded'); check(actors() == names, 'the scene is back')
    g.at('Save Scene'); time.sleep(0.3)
    for l in ('Delete Scene', 'Delete Camera Placement'):
        press(l); note(l + ': ' + cell(l)['value'])
        if 'elete' in cell(l)['value'] and cell(l)['value'] != 'Delete':
            press(l)
    note(str([(q['label'], q['value']) for q in g.cells()])); actors(); btn('Clear Scene'); btn('Clear Scene')


FABRIC_NAMES = {'class_442': 'TitleScreen', 'class_526': 'SelectWorldScreen', 'class_525': 'CreateWorldScreen', 'class_500': 'JoinMultiplayerScreen',
                'class_433': 'PauseScreen'}


def scr():
    s = g.call('Mc', 'screen')
    for a, b in FABRIC_NAMES.items():   # Fabric before 26.1 runs with its own class names
        if a in s:
            return b
    return s


def p_world():
    """Title screen -> Singleplayer -> the first world (1920x1080, GUI scale 3), then a small stage to stand on."""
    for _ in range(60):
        if 'Title' in scr():
            break
        time.sleep(1)
    y = 444   # NeoForge before 26: 394, its Mods button moves the others up
    for _ in range(20):   # the title takes no clicks while the loading picture fades
        if 'Title' in scr():
            shot('world_title'); g.click(960, y)
        elif 'Multiplayer' in scr():
            note('the click opened Multiplayer'); g.key('ESC'); y = 394
        elif 'World' in scr():
            break
        time.sleep(1.5)
    time.sleep(1); shot('world_list')
    saves = os.path.join(os.path.dirname(g.call('PhotoCapture', 'saveDir')), 'saves')
    if os.path.isdir(saves) and any(os.path.isfile(os.path.join(saves, d, 'level.dat')) for d in os.listdir(saves)):
        g.click(960, 200); time.sleep(0.3); g.click(780, 953)
    else:
        if 'CreateWorld' not in scr():   # some versions go straight there when there is no world
            g.click(1196, 953); time.sleep(1.5)
        old = OLD_CREATE
        for _ in range(2):   # Survival -> Hardcore -> Creative
            g.click(*(old[0] if old else (960, 316))); time.sleep(0.3)
        shot('world_new'); g.click(*(old[1] if old else (722, 1031))); note('a new world')
        time.sleep(2); shot('world_new2')
    for _ in range(90):
        time.sleep(1)
        if scr() == 'null' and g.call('Mc', 'camera') != 'null':
            break
    time.sleep(3); p_stage()


def p_stage():
    if active():
        g.key('P'); time.sleep(0.5)
    g.chat('/gamemode creative'); g.chat('/tp @s 0.5 150 0.5'); time.sleep(2.5)   # the ground must be loaded before anything is built
    for c in ('gamemode creative', 'time set 3000', 'weather clear 1000000', 'fill -14 150 -14 14 170 14 air', 'fill -14 149 -14 14 149 14 grass_block',
              'fill -3 150 9 -3 153 9 oak_log', 'fill 2 150 10 3 151 10 gold_block', 'fill -14 150 14 14 155 14 white_wool', 'tp @s 0.5 150 0.5 0 5'):
        g.chat('/' + c)
    time.sleep(2); shot('stage')
    check(scr() == 'null', 'standing on the stage')


def p_menus():
    """Pause menu, inventory, chat and the window's size with photo mode open."""
    open_menu('Camera'); g.key('TAB'); time.sleep(0.3)
    g.key('ESC'); time.sleep(0.6); note('Esc: ' + g.call('Mc', 'screen')); shot('menus_esc')
    if g.call('Mc', 'screen') != 'null':
        g.key('ESC'); time.sleep(0.4)
    check(active(), 'photo mode still on after the pause menu')
    for w, h in ((1000, 1400), (640, 400), (2560, 1080), (1920, 1080)):
        g.raw(f'size {w} {h}'); time.sleep(0.7)
        if not menu():
            g.key('TAB'); time.sleep(0.3)
        shot(f'size_{w}x{h}'); check(menu(), f'menu at {w}x{h}')
    g.key('P'); time.sleep(0.5); shot('menus_p')
    if active():
        g.key('TAB'); time.sleep(0.2); g.key('P'); time.sleep(0.5)
    check(not active(), 'P closes photo mode'); shot('menus_closed')
    g.key('P'); time.sleep(0.8); check(active(), 'P opens it again')


def tl(m, *a):
    """A place on the Replay strip (TimelineUi.test...), in window pixels."""
    r = g.call('TimelineUi', m, *a)
    if not r.startswith('['):
        return None
    k = float(g.get('Ui', 'g')) / float(g.get('Ui', 'k'))
    return [float(v) * k for v in r.strip('[]').split(', ')[:2]]


def tbtn(name):
    p = tl('testButton', name); assert p, 'no button ' + name
    g.click(*p); time.sleep(0.35)


def titem(start):
    p = tl('testItem', start); assert p, 'no menu entry ' + start
    g.click(*p); time.sleep(0.35)


def head():
    return float(g.get('Timeline', 'head'))


def playing():
    return g.get('Timeline', 'playing') == 'true'


def p_record():
    """J in the game, a walk, J, a name."""
    if active():
        g.key('P'); time.sleep(0.6)
    check(not active(), 'photo mode closed')
    g.key('J'); time.sleep(0.4); check(g.call('Takes', 'recording') == 'true', 'J starts a recording'); shot('rec_on')
    g.key('W', 0.9); g.key('SPACE', 0.1); g.look(300, 0); g.key('W', 0.9); time.sleep(1.2)
    g.key('J'); time.sleep(0.6)
    check(g.call('Takes', 'recording') == 'false', 'J stops it'); check(g.call('TakeNames', 'open') == 'true', 'the name is asked for')
    g.text('Tour walk'); time.sleep(0.2); shot('rec_name'); g.key('ENTER'); time.sleep(0.5)
    check(g.call('TakeNames', 'open') == 'false', 'Enter saves the name')


def p_replay():
    """A take, camera keys, playing, speed, daytime, focus, undo, export."""
    open_menu('Replay'); time.sleep(0.3)
    if ntracks() or g.call('Timeline', 'take') != 'null':
        tbtn('more'); titem('Clear the whole'); titem('Click again'); note('cleared')
    tbtn('takes'); shot('rp_takes'); titem('Tour walk'); time.sleep(0.6); shot('rp_take')
    check(g.call('Timeline', 'take') != 'null', 'the take is shown')
    tbtn('track'); shot('rp_tracks'); g.key('ESC'); time.sleep(0.2)
    check(menu(), 'Esc closes the list only')
    r = tl('testRuler')
    tbtn('start'); check(head() < 0.01, 'start button'); a = cam()
    u = float(g.get('Ui', 'g')); plus = (float(g.get('TimelineUi', 'tx0')) - 24) * u
    cy = (float(g.get('TimelineUi', 'rowsY')) + float(g.get('TimelineUi', 'ROW_H')) * 1.5) * u   # GAMEPLAY is the first row
    g.click(plus, cy); time.sleep(0.4); shot('rp_key1')
    g.click(*r); time.sleep(0.3); mid = head(); check(mid > 0.5, f'a click on the time moves the playhead ({mid:.2f} s)')
    g.key('D', 0.5); g.key('E', 0.3); time.sleep(0.4); b = cam()
    g.click(plus, cy); time.sleep(0.4); shot('rp_key2')
    # Ctrl + the time shows the keyed camera; without it only the playhead moves (as in the Zelda build)
    g.raw('press 341'); g.click(float(g.get('TimelineUi', 'tx0')) * u + 1, r[1]); time.sleep(0.3)
    check(same(cam(), a), 'Ctrl on the first key: its place'); g.click(*r); time.sleep(0.3); check(same(cam(), b), 'Ctrl on the second: its place')
    g.raw('release 341'); tbtn('start')
    g.key('Y'); time.sleep(0.5); check(playing(), 'Y plays'); h = head(); time.sleep(0.4); check(head() > h, 'the playhead moves')
    g.key('Y'); time.sleep(0.2); check(not playing(), 'Y stops'); h = head(); time.sleep(0.4); check(abs(head() - h) < 1e-6, 'it stands')
    tbtn('play'); time.sleep(0.2); check(playing(), 'PLAY plays'); tbtn('play'); check(not playing(), 'PLAY stops'); shot('rp_mid')
    tbtn('next'); time.sleep(0.3); check(abs(head() - mid) < 0.02, f'>> goes to the next key ({head():.2f} s)')
    tbtn('prev'); check(head() < 0.01, '<< goes back')
    for t in ('Speed', 'Daytime', 'Zoom'):
        tbtn('track'); n = ntracks(); titem(t); shot('rp_' + t.lower()); check(ntracks() == n + 1, t + ' track added')
        if g.get('TimelineUi', 'popup') != 'null':
            g.key('ESC'); time.sleep(0.2)
    n = ntracks(); g.key('CTRL+Z'); time.sleep(0.3)
    check(ntracks() == n - 1, f'Ctrl+Z takes the last track away ({n} -> {ntracks()})'); shot('rp_undo')


def ntracks():
    return g.get('Timeline', 'tracks').count('Track@')


def vids():
    import glob
    return glob.glob(os.path.join(g.call('PhotoCapture', 'saveDir'), '*.mp4'))


def grey(name, x, y):
    """Mean brightness (0..255) of 40 x 40 pixels of a picture of this run."""
    b = subprocess.run(['C:/PATH/ffmpeg', '-v', 'error', '-i', f'{OUT}/{name}.jpg', '-vf', f'crop=40:40:{x - 20}:{y - 20}', '-f', 'rawvideo', '-pix_fmt', 'gray', '-'], capture_output=True).stdout
    return sum(b) / max(len(b), 1)


def differ(a, b):
    """Mean difference (of 255) of the middle of two pictures of this run."""
    x, y = (subprocess.run(['C:/PATH/ffmpeg', '-v', 'error', '-i', f'{OUT}/{n}.jpg', '-vf', 'crop=900:760:180:120,scale=450:380', '-f', 'rawvideo', '-pix_fmt', 'gray', '-'], capture_output=True).stdout for n in (a, b))
    return sum(abs(p - q) for p, q in zip(x, y)) / max(len(x), 1)


def setcell(lab, want, steps=60):
    """Turns the wheel over a strip cell until it shows what starts with `want`."""
    way, was = -1, None
    for _ in range(steps):
        c = cell(lab)
        if c['value'].startswith(want):
            return True
        if c['value'] == was:   # the end of a list that does not go round
            way = -way
        was = c['value']; g.move(c['x'], c['y']); g.raw(f'wheel {way}'); time.sleep(0.05)
    return False


def p_extra():
    """What the other parts leave out: a custom recipe, the tone curve and a mask by mouse, hidden kinds, Scene Backup, a player by name,
    the exposure modes, a long exposure, the focus mark beside the framed picture."""
    p_stage()
    # the window of a custom recipe
    open_menu('Recipes'); check(setcell('Recipe', 'Custom 1'), 'recipe Custom 1'); time.sleep(0.4); shot('x_custom')
    rs = [r for r in g.rows() if r['label'] in ('HIGHLIGHT', 'SHADOW', 'COLOR')]
    note('custom recipe rows: ' + ', '.join(r['label'] for r in g.rows())); check(len(rs) > 2, 'the custom recipe has its window')
    if rs:
        r = rs[0]; g.click(r['vx1'] - 6, r['y']); time.sleep(0.2); q = g.row(r['label'])
        check(q['value'] != r['value'], f"{r['label']}: {r['value']} -> {q['value']}"); g.click((r['vx0'] + r['vx1']) / 2, r['y'], 2); time.sleep(0.2)
        check(g.row(r['label'])['value'] == r['value'], 'middle click puts it back')
    c = cell('Recipe'); g.click(c['x'], c['y'], 2); time.sleep(0.3); check(cell('Recipe')['value'] == 'Standard', 'recipe back to Standard')
    # a recipe at 0 % strength is the plain picture (the three files are named in the notes, compare them)
    f0 = photo(lambda: g.key('F8'), 'recipe Standard'); setcell('Recipe', 'Portrait Neg'); time.sleep(0.3); f1 = photo(lambda: g.key('F8'), 'Portrait Neg 100%')
    setcell('Strength', '0%'); time.sleep(0.3); f2 = photo(lambda: g.key('F8'), 'Portrait Neg 0%')
    if f0 and f1 and f2:
        note(f'STRENGTH {f0}|{f1}|{f2}')
    c = cell('Strength'); g.click(c['x'], c['y'], 2); c = cell('Recipe'); g.click(c['x'], c['y'], 2); time.sleep(0.2)
    # Show Depth: near is brighter than far, whatever the exposure is set to
    open_menu('Camera'); check(setcell('Exposure Comp.', '+3'), 'Exposure Comp. +3'); open_menu('Advanced Settings'); check(setcell('Show Depth', 'Depth'), 'Show Depth on'); time.sleep(0.6); shot('x_depth')
    near, far = grey('x_depth', 960, 880), grey('x_depth', 960, 450); check(near > far + 12 and near < 245, f'Show Depth at +3 EV: near {near:.0f}, far {far:.0f}')
    setcell('Show Depth', 'Focus'); time.sleep(0.6); shot('x_depth_focus'); setcell('Show Depth', 'Off'); open_menu('Camera'); c = cell('Exposure Comp.'); g.click(c['x'], c['y'], 2)
    # every weather effect, seen in the picture with some sky in it
    open_menu('Time / Weather'); tabs = next(r for r in g.rows() if r['label'] == '@sections')
    g.click(tabs['x0'] + (tabs['vx1'] - tabs['x0']) * 0.40, tabs['y']); time.sleep(0.3); g.drag(500, 700, 500, 480, 1); time.sleep(0.4); shot('wx_none')
    for lab in ('ATMOS FOG', 'RAIN', 'SNOW', 'LIGHTNING', 'STORM CLOUDS'):
        r = g.row(lab); g.click(r['vx1'] - 1, r['y']); time.sleep(0.4); n = 'wx_' + lab.split()[0].lower(); shot(n)
        check(differ('wx_none', n) > 0.8, f"{lab} {val(lab)} shows in the picture ({differ('wx_none', n):.1f})"); r = g.row(lab); g.click((r['vx0'] + r['vx1']) / 2, r['y'], 2); time.sleep(0.2)
    time.sleep(0.3); shot('wx_after'); check(differ('wx_none', 'wx_after') < 3, f"the weather is gone again ({differ('wx_none', 'wx_after'):.1f})"); p_stage()
    # the tone curve
    open_menu('Editor'); plain = lambda: 'plain true' in g.call('Editor', 'describe')
    check(plain(), 'nothing edited yet'); r = g.row('@curve'); shot('x_curve0')
    x, y = r['x0'] + (r['vx1'] - r['x0']) * 0.3, r['y']
    g.drag(x, y + 20, x, y - 60); time.sleep(0.3); check(not plain(), 'a point dragged on the tone curve'); shot('x_curve1')
    g.at('RESET PAGE') if g.point('RESET PAGE') else g.at('@bar:RESET PAGE'); time.sleep(0.4); check(plain(), 'RESET PAGE: the curve is straight')
    # a mask dragged in the picture
    g.click(1397, 110); time.sleep(0.3); x = min(float(g.get('Editor', 'menuX')), 806) + 40
    g.click(x * 2, (float(g.get('Editor', 'menuY')) + 9) * 2); time.sleep(0.4); a = val('POSITION X'), val('POSITION Y')
    g.drag(960, 540, 700, 440); time.sleep(0.3); b = val('POSITION X'), val('POSITION Y'); check(a != b, f'mask dragged {a} -> {b}'); shot('x_mask')
    g.at('RESET PAGE') if g.point('RESET PAGE') else g.at('@bar:RESET PAGE'); time.sleep(0.3)
    # Studio: hidden kinds, Scene Backup, a player by name
    actors()
    for lab in ('Hide Players', 'Hide Monsters', 'Hide Villagers', 'Hide Animals', 'Hide Name Tags'):
        r = g.row(lab); v = r['value']; g.click(r['vx1'] - 6, r['y']); time.sleep(0.15); on = val(lab); r = g.row(lab); g.click(r['vx1'] - 6, r['y'])
        time.sleep(0.15); check(on != v and val(lab) == v, f'{lab}: {v} -> {on} -> {val(lab)}')
    btn('Scene Backup'); time.sleep(0.4); n0 = actors()
    section(1); r = g.row('Add Player'); g.click(r['x0'] + 60, r['y']); time.sleep(0.2); g.text('jeb_'); time.sleep(0.2); shot('x_typed'); g.key('ENTER')
    for _ in range(10):
        time.sleep(1)
        if 'Loading' not in ' '.join(r['value'] for r in g.rows()):
            break
    time.sleep(1); shot('x_player'); n1 = actors(); check(len(n1) == len(n0) + 1, f'a player by name: {n1}')
    btn('Scene Backup', True); time.sleep(0.6); check(actors() == n0, f'Scene Backup, Load Last: {actors()}')
    # the focus mark stays inside the framed picture (black bars left and right of 3:2)
    open_menu('Camera'); g.click(20, 500); time.sleep(0.6); shot('x_focus_bar'); u = float(g.get('FilterSession', 'focusU')); check(150 <= u * 1920 <= 1770, f'the focus mark stays in the picture after a click in the black bar: x {u * 1920:.0f}')
    g.click(960, 500); time.sleep(0.4)
    # exposure modes and a long exposure
    for m in ('P', 'A', 'S', 'M'):
        check(setcell('Shooting Mode', m), 'mode ' + m); time.sleep(1.0); shot('x_mode_' + m)
        photo(lambda: g.key('F8'), 'mode ' + m)
    if setcell('Shutter Speed', '0.5') or setcell('Shutter Speed', '1/2') or True:
        note('shutter ' + cell('Shutter Speed')['value']); photo(lambda: g.key('F8'), 'long exposure', 60); shot('x_long')
        c = cell('Shutter Speed'); g.click(c['x'], c['y'], 2); time.sleep(0.2)
    c = cell('Shooting Mode'); g.click(c['x'], c['y'], 2)


def p_export():
    """A video of the timeline."""
    open_menu('Replay'); before = set(vids())
    tbtn('export'); shot('ex_menu'); titem('Export at 30 fps'); time.sleep(1.5); shot('ex_run')
    for _ in range(60):
        if g.call('Timeline', 'exporting') == 'false':
            break
        time.sleep(1)
    time.sleep(1.5); shot('ex_done'); new = [f for f in vids() if f not in before]
    check(len(new) == 1 and os.path.getsize(new[0]) > 50000, f'a video was saved: {[(f, os.path.getsize(f)) for f in new]}')
    check(menu(), 'the menu is back')
    tbtn('more'); titem('Clear the whole'); titem('Click again')
    tbtn('takes'); titem('Live world'); time.sleep(0.3); check(g.call('Timeline', 'take') == 'null', 'back to the live world')


if __name__ == '__main__':
    kinds()
    if ARG[1:2] == ['world'] and 'extra' not in ARG:
        ARG.insert(ARG.index('menus') if 'menus' in ARG else len(ARG), 'extra')
    for part in ARG[1:]:
        t = time.time()
        try:
            globals()['p_' + part]()
        except Exception as e:
            shot('stopped_' + part)
            check(False, f'{part} stopped: {type(e).__name__} {e}')
        print(f'--- {part} {time.time() - t:.0f} s', flush=True)
        if part == 'world' and bad:
            break
    print('DONE, failures:', bad)
