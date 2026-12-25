"""Checks a release jar the way a player's game will load it.
   python tools/check_jar.py <jar> [<jar> ...]
Per jar: the loader's metadata is there (and no other loader's), the mixin list is named where that loader reads it, every
mixin in the list is in the jar, a refmap named in the list is in the jar, no test / harness classes or test resources,
and the version ranges the metadata asks for (printed, so they can be compared with deps.<loader>_min)."""
import glob, json, re, sys, zipfile

def utf8(data):
    """All text constants of a class file."""
    out, i = set(), 10
    size = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}
    n, k = int.from_bytes(data[8:10], 'big'), 1
    while k < n:
        t = data[i]; i += 1
        if t == 1:
            m = int.from_bytes(data[i:i + 2], 'big'); out.add(data[i + 2:i + 2 + m].decode('utf-8', 'replace')); i += 2 + m
        else:
            i += size[t]; k += t in (5, 6)
        k += 1
    return out


def srg_lambdas(z, path):
    """Forge before 1.20.2 runs with SRG names, and a refmap has no entry for a lambda: a mixin that names one must also
    give the SRG name of this very game version (1.19.2 / 1.18.2 crashed at start up to 1.0.2; dev runs don't show it)."""
    v = re.search(r'\+(1\.\d+(?:\.\d+)?)\.jar$', path)
    if not v or tuple(map(int, v[1].split('.'))) >= (1, 20, 2):
        return []
    srg = glob.glob(f'E:/Minecraft/meta/libraries/net/minecraft/client/{v[1]}-*/client-{v[1]}-*-srg.jar')
    if not srg:
        return [f'no srg jar of {v[1]} to check the lambda names against']
    game, bad = zipfile.ZipFile(srg[0]), []
    known = {n: None for n in game.namelist()}
    for n in z.namelist():
        if '/mixin/' not in n or not n.endswith('.class'):
            continue
        t = utf8(z.read(n))
        if not any(c.startswith('lambda$') and not 'photomode' in c for c in t):
            continue
        targets = {c.replace('.', '/').strip('L;') + '.class' for c in t} & set(known)
        have = set().union(*(utf8(game.read(c)) for c in targets)) if targets else set()
        if any(re.fullmatch(r'lambda\$\w+\$\d+', c) for c in t) and not any(re.fullmatch(r'm_\d+_', c) and c in have for c in t):
            bad.append(f'{n}: names a lambda, but not by its name in the game {v[1]} ({sorted(targets)})')
    return bad


def check(path):
    bad = []
    z = zipfile.ZipFile(path)
    names = set(z.namelist())
    meta = {'fabric': 'fabric.mod.json', 'neoforge': 'META-INF/neoforge.mods.toml', 'forge': 'META-INF/mods.toml'}
    found = [k for k, v in meta.items() if v in names]
    if len(found) != 1:
        bad.append(f'loader metadata: {found or "none"}')
    loader = found[0] if found else None
    text = z.read(meta[loader]).decode('utf-8') if loader else ''
    if '${' in text:
        bad.append('metadata has an unexpanded ${...}')
    manifest = z.read('META-INF/MANIFEST.MF').decode('utf-8') if 'META-INF/MANIFEST.MF' in names else ''
    # where each loader reads the mixin lists from
    if loader == 'fabric':
        configs = [m if isinstance(m, str) else m['config'] for m in json.loads(text).get('mixins', [])]
    else:
        configs = re.findall(r'^\s*config\s*=\s*"([^"]+)"', text, re.M)
        if loader == 'forge':
            m = re.search(r'^MixinConfigs:\s*(.+)$', manifest, re.M)
            configs = sorted(set(configs) | ({c.strip() for c in m.group(1).split(',')} if m else set()))
    if not configs:
        bad.append('no mixin list named in the metadata / manifest')
    for c in configs:
        if c not in names:
            bad.append(f'mixin list {c} named but not in the jar'); continue
        cfg = json.loads(z.read(c))
        pkg = cfg['package'].replace('.', '/')
        for side in ('mixins', 'client', 'server'):
            for m in cfg.get(side, []):
                if f'{pkg}/{m.replace(".", "/")}.class' not in names:
                    bad.append(f'{c}: {m} listed but not in the jar')
        if cfg.get('refmap') and cfg['refmap'] not in names:
            bad.append(f'{c}: refmap {cfg["refmap"]} not in the jar')
        print(f'   {c}: {sum(len(cfg.get(s, [])) for s in ("mixins", "client", "server"))} mixins, level {cfg.get("compatibilityLevel")}, refmap {cfg.get("refmap")}')
    bad += srg_lambdas(z, path) if loader == 'forge' else []
    test = [n for n in names if re.search(r'(^|/)(test|gametest|harness)(/|$)|photomode-(test|harness)\.mixins\.json|testagent', n)]
    if test:
        bad.append(f'test files in the jar: {len(test)} (e.g. {test[0]})')
    ranges = re.findall(r'modId\s*=\s*"(\w+)"[^\[]*?versionRange\s*=\s*"([^"]+)"', text, re.S) if loader != 'fabric' \
        else list(json.loads(text).get('depends', {}).items())
    print(f'   {loader}: needs ' + ', '.join(f'{a} {b}' for a, b in ranges))
    return bad

fails = 0
for p in sys.argv[1:]:
    print(p)
    b = check(p)
    for x in b:
        print('   PROBLEM: ' + x)
    fails += bool(b)
    print('   ok' if not b else '')
sys.exit(1 if fails else 0)
