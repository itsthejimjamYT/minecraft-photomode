"""Talks to a game started by tools/play.sh. As a script: python tools/play.py [-p PORT] "command" "command" ...
Commands: click X Y [button] | drag X0 Y0 X1 Y1 [button] | key NAME[+NAME] | hold NAME SECONDS | text WORDS |
chat /COMMAND | move X Y | wheel N | sleep S | shot FILE | at LABEL (clicks a menu label) | call Class method a|b |
get Class field | size W H | clip TEXT | quit. X / Y in window pixels, as in the pictures."""
import socket, sys, time

K = {'ESC': 256, 'ENTER': 257, 'TAB': 258, 'BACKSPACE': 259, 'DELETE': 261, 'RIGHT': 262, 'LEFT': 263, 'DOWN': 264, 'UP': 265,
     'PGUP': 266, 'PGDN': 267, 'HOME': 268, 'END': 269, 'SPACE': 32, 'SHIFT': 340, 'CTRL': 341, 'ALT': 342, '/': 47, '.': 46, ',': 44}
K.update({f'F{i}': 289 + i for i in range(1, 13)})
K.update({c: ord(c) for c in 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789'})


class Game:
    def __init__(self, port=25591, wait=0):
        t = time.time()
        while True:
            try:
                self.s = socket.create_connection(('127.0.0.1', port), 5)
                break
            except OSError:
                if time.time() - t > wait:
                    raise
                time.sleep(1)
        self.s.settimeout(90)
        self.f = self.s.makefile('r', encoding='utf-8', newline='\n')
        self.pos = (0, 0)

    def raw(self, line):
        self.s.sendall((line + '\n').encode('utf-8'))
        a = self.f.readline().rstrip('\r\n')
        if not a.startswith('ok'):
            raise RuntimeError(f'{line}: {a or "game gone"}')
        return a[3:]

    def move(self, x, y, steps=1):
        x0, y0 = self.pos
        for i in range(1, steps + 1):
            self.raw(f'move {x0 + (x - x0) * i / steps} {y0 + (y - y0) * i / steps}')
            if steps > 1:
                time.sleep(0.02)
        self.pos = (x, y)

    def click(self, x, y, b=0, hold=0.06):
        self.move(x, y); time.sleep(0.06)
        self.raw(f'down {b}'); time.sleep(hold); self.raw(f'up {b}'); time.sleep(0.12)

    def drag(self, x0, y0, x1, y1, b=0, steps=12):
        self.move(x0, y0); time.sleep(0.06); self.raw(f'down {b}'); time.sleep(0.05)
        self.move(x1, y1, steps); time.sleep(0.05); self.raw(f'up {b}'); time.sleep(0.12)

    def look(self, dx, dy, steps=10):
        for _ in range(steps):
            self.raw(f'rel {dx / steps} {dy / steps}'); time.sleep(0.02)

    def key(self, name, hold=0.06):
        ks = [K[k.upper()] for k in name.split('+')]
        for k in ks:
            self.raw(f'press {k}')
        time.sleep(hold)
        for k in reversed(ks):
            self.raw(f'release {k}')
        time.sleep(0.12)

    def text(self, s):
        self.raw('type ' + s); time.sleep(0.1)

    def chat(self, s):
        self.key('T'); time.sleep(0.25); self.text(s); self.key('ENTER'); time.sleep(0.3)

    def shot(self, f):
        return self.raw('shot ' + f)

    def call(self, c, m, *a):
        return self.raw(f'call {c} {m} ' + '|'.join(str(x) for x in a))

    def get(self, c, f):
        return self.raw(f'get {c} {f}')

    def rows(self):
        """The open side window's rows: dicts with px coordinates."""
        keys = 'kind label value y x0 vx0 vx1 enabled seen t options on'.split()
        res = []
        for r in self.raw('rows').split('\u00a6'):
            if r:
                d = dict(zip(keys, r.split('\t')))
                for k in ('y', 'x0', 'vx0', 'vx1', 't'):
                    d[k] = float(d[k])
                d['kind'] = int(d['kind']); d['options'] = int(d['options'])
                d['enabled'] = d['enabled'] == 'true'; d['seen'] = d['seen'] == 'true'
                res.append(d)
        return res

    def selected(self):
        """Index of the side-window row picked with the arrow keys, -1 = none."""
        return self.raw('selected')

    def cells(self):
        return [dict(zip(('label', 'value', 'x', 'y'), (a, b, float(x), float(y)))) for a, b, x, y in
                (c.split('\t') for c in self.raw('cells').split('\u00a6') if c)]

    def point(self, label):
        """Where a tab title, bar button (@bar:KEYS), the shutter (@shutter) or a strip cell is, in window pixels."""
        r = self.call('SettingsPanelScreen', 'testPoint', label)
        if r == 'null':
            return None
        k = float(self.get('Ui', 'g')) / float(self.get('Ui', 'k'))
        x, y = [float(v) * k for v in r.strip('[]').split(', ')[:2]]
        return x, y

    def at(self, label, b=0):
        p = self.point(label)
        if p is None:
            raise RuntimeError('nothing called ' + label)
        self.click(p[0], p[1], b)

    def row(self, label, scroll=True):
        """The row, scrolled into view with the wheel as a player would."""
        for _ in range(60):
            rs = self.rows()
            i = next((i for i, r in enumerate(rs) if r['label'] == label), None)
            if i is None:
                raise RuntimeError('no row ' + label)
            if rs[i]['seen'] or not scroll:
                return rs[i]
            seen = [j for j, q in enumerate(rs) if q['seen']]   # rows out of view have no place of their own
            self.move(rs[i]['x0'] + 5, rs[seen[len(seen) // 2]]['y'])
            self.raw('wheel ' + ('-1' if i > seen[-1] else '1')); time.sleep(0.08)
        raise RuntimeError('could not scroll to ' + label)

    def one(self, line):
        a = line.split(' ')
        n = [float(x) for x in a[1:]] if a[0] in ('click', 'drag', 'move') else []
        if a[0] == 'click':
            self.click(n[0], n[1], int(n[2]) if len(n) > 2 else 0)
        elif a[0] == 'dbl':
            for _ in range(2):
                self.click(float(a[1]), float(a[2]))
        elif a[0] == 'drag':
            self.drag(*n[:4], b=int(n[4]) if len(n) > 4 else 0)
        elif a[0] == 'look':
            self.look(float(a[1]), float(a[2]))
        elif a[0] == 'move':
            self.move(*n)
        elif a[0] == 'key':
            self.key(a[1])
        elif a[0] == 'hold':
            self.key(a[1], float(a[2]))
        elif a[0] == 'text':
            self.text(line[5:])
        elif a[0] == 'chat':
            self.chat(line[5:])
        elif a[0] == 'sleep':
            time.sleep(float(a[1]))
        elif a[0] == 'at':
            self.at(line[3:])
        elif a[0] == 'row':
            r = self.row(line[4:]); self.click((r['vx0'] + r['vx1']) / 2, r['y'])
        elif a[0] == 'list':
            return '\n'.join(f"{r['kind']} {r['label']} = {r['value']}{'' if r['enabled'] else ' (off)'}{'' if r['seen'] else ' (out of view)'}" for r in self.rows()) \
                + '\n' + ' | '.join(f"{c['label']}={c['value']}" for c in self.cells())
        elif a[0] == 'quit':
            return self.raw('quit')
        else:
            return self.raw(line)
        return ''


if __name__ == '__main__':
    av = sys.argv[1:]
    port = 25591
    if av and av[0] == '-p':
        port = int(av[1]); av = av[2:]
    g = Game(port)
    for line in av:
        r = g.one(line)
        if r:
            print(line[:60], '->', r)
