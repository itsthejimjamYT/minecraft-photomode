"""python tools/iris_descriptors.py <mod.jar> <intermediary-<mc>-v2.jar> <out.jar>: a TEST-ONLY copy of a mod jar (Iris, Sodium)
whose mixin selectors without a descriptor get their full one.

Why: some Iris / Sodium builds name a target as "Lnet/minecraft/class_761;method_22714" (no descriptor). In a real install
that works; in the dev runtime (Loom's runClientGameTest, named mappings) Fabric Loader remaps every selector from
intermediary to named, and a selector without a descriptor stops it: "Cannot invoke CharSequence.length() because desc is
null" and the game does not start. A refmap entry does not help: the loader remaps the class (selector included) to
named names before the refmap is asked. So the selector string itself, in the mixin class's constant pool, becomes
"Lnet/minecraft/class_761;method_22714(Lnet/minecraft/class_765;FDDD)V"; no code changes. The descriptor comes from
the intermediary mappings of that Minecraft version (official -> intermediary, tiny v2).
Keep the untouched jar next to the copy (originals/)."""
import io
import json
import re
import struct
import sys
import zipfile

SEL = re.compile(r'^L(net/minecraft/[\w/$]+);(method_\d+)$')
OBJ = re.compile(r'L([^;]+);')


def load_tiny(path):
    with zipfile.ZipFile(path) as z:
        text = z.read('mappings/mappings.tiny').decode('utf-8')
    lines = text.splitlines()
    head = lines[0].split('\t')
    fo, fi = head.index('official') - 3, head.index('intermediary') - 3
    cls = {}
    raw = []   # (intermediary owner, official desc, intermediary name)
    owner = None
    for ln in lines[1:]:
        p = ln.split('\t')
        if p[0] == 'c':
            owner = p[1 + fi]
            cls[p[1 + fo]] = owner
        elif len(p) > 1 and p[0] == '' and p[1] == 'm':
            raw.append((owner, p[2], p[3 + fi]))
    methods, anywhere = {}, {}
    for o, d, n in raw:
        d = OBJ.sub(lambda m: 'L' + cls.get(m.group(1), m.group(1)) + ';', d)
        methods.setdefault((o, n), set()).add(d)
        anywhere.setdefault(n, set()).add(d)
    return methods, anywhere


def utf8_constants(data):
    """Every CONSTANT_Utf8 string of a class file."""
    if data[:4] != b'\xca\xfe\xba\xbe':
        return []
    n = struct.unpack('>H', data[8:10])[0]
    i, k, out = 10, 1, []
    size = {7: 2, 8: 2, 16: 2, 19: 2, 20: 2, 3: 4, 4: 4, 9: 4, 10: 4, 11: 4, 12: 4, 17: 4, 18: 4, 15: 3, 5: 8, 6: 8}
    while k < n:
        tag = data[i]
        if tag == 1:
            ln = struct.unpack('>H', data[i + 1:i + 3])[0]
            out.append(data[i + 3:i + 3 + ln].decode('utf-8', 'replace'))
            i += 3 + ln
        else:
            i += 1 + size[tag]
        k += 2 if tag in (5, 6) else 1
    return out


def rewrite_utf8(data, repl):
    """The class file with some CONSTANT_Utf8 strings replaced (nothing else in a class file points at byte offsets
    inside the constant pool)."""
    n = struct.unpack('>H', data[8:10])[0]
    i, k, out, last = 10, 1, bytearray(data[:10]), 10
    size = {7: 2, 8: 2, 16: 2, 19: 2, 20: 2, 3: 4, 4: 4, 9: 4, 10: 4, 11: 4, 12: 4, 17: 4, 18: 4, 15: 3, 5: 8, 6: 8}
    while k < n:
        tag = data[i]
        if tag == 1:
            ln = struct.unpack('>H', data[i + 1:i + 3])[0]
            s = data[i + 3:i + 3 + ln].decode('utf-8', 'replace')
            if s in repl:
                out += data[last:i]
                b = repl[s].encode('utf-8')
                out += b'\x01' + struct.pack('>H', len(b)) + b
                last = i + 3 + ln
            i += 3 + ln
        else:
            i += 1 + size[tag]
        k += 2 if tag in (5, 6) else 1
    out += data[last:]
    return bytes(out)


def mixin_configs(z):
    mod = json.loads(z.read('fabric.mod.json'))
    out = []
    for m in mod.get('mixins', []):
        out.append(m if isinstance(m, str) else m['config'])
    return out


def main(src, inter, dst):
    methods, anywhere = load_tiny(inter)
    z = zipfile.ZipFile(src)
    names = set(z.namelist())
    rewrites = {}   # class entry -> {selector: full}
    unresolved = 0
    for cfg in mixin_configs(z):
        if cfg not in names:
            continue
        c = json.loads(z.read(cfg))
        pkg = c.get('package', '').replace('.', '/')
        for cl in [x for key in ('mixins', 'client', 'server') for x in c.get(key, [])]:
            entry = pkg + '/' + cl.replace('.', '/') + '.class'
            if entry not in names:
                continue
            for s in utf8_constants(z.read(entry)):
                m = SEL.match(s)
                if not m:
                    continue
                d = methods.get((m.group(1), m.group(2))) or anywhere.get(m.group(2))
                if not d or len(d) != 1:
                    print('  not resolved:', cl, s, sorted(d or []))
                    unresolved += 1
                    continue
                rewrites.setdefault(entry, {})[s] = s + next(iter(d))
                print('  ' + cfg + ': ' + cl + ' ' + s + ' -> ' + s + next(iter(d)))
    with zipfile.ZipFile(dst, 'w', zipfile.ZIP_DEFLATED) as out:
        for info in z.infolist():
            n = info.filename
            if n.startswith('META-INF/') and n.upper().endswith(('.SF', '.RSA', '.DSA', '.EC')):
                continue   # a signature would no longer match
            data = z.read(n)
            out.writestr(info, rewrite_utf8(data, rewrites[n]) if n in rewrites else data)
    print('%s: %d selectors given a descriptor in %d classes, %d not resolved'
          % (dst, sum(len(v) for v in rewrites.values()), len(rewrites), unresolved))
    return 1 if unresolved else 0


if __name__ == '__main__':
    sys.exit(main(*sys.argv[1:4]))
