"""Checks a release jar the way a player's game will load it.
   python tools/check_jar.py <jar> [<jar> ...]
Per jar: the loader's metadata is there (and no other loader's), the mixin list is named where that loader reads it, every
mixin in the list is in the jar, a refmap named in the list is in the jar, no test / harness classes or test resources,
and the version ranges the metadata asks for (printed, so they can be compared with deps.<loader>_min)."""
import json, re, sys, zipfile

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
