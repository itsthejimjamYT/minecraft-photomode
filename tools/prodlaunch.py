"""Release-jar smoke tests (tools/prodtest.sh): the java command for an installed game, as the official launcher builds it.

python tools/prodlaunch.py <install dir> <version id> <game dir> <assets root> <java.exe> <agent jar> <agent args> <out argfile>
                           [extra game arguments ...]

Reads versions/<id>/<id>.json (and the one it inheritsFrom), keeps the libraries whose rules allow Windows x64, fills
the ${...} values (offline user "Player0", no account) and writes a java @argfile; prints the main class.
"""
import glob, hashlib, json, os, shutil, sys, urllib.request

inst, vid, gamedir, assets, java, agent, agentargs, out = sys.argv[1:9]
extra = sys.argv[9:]


GRADLE = 'E:/Claude/Minecraft/.gradle-home/caches'
FETCHED = os.path.join(inst, 'fetched.txt')   # every file this script had to download: name and size


def load(v):
    jf = os.path.join(inst, 'versions', v, v + '.json')
    cached = os.path.join(GRADLE, 'neoformruntime', 'artifacts', f'minecraft_{v}_version_manifest.json')
    if not os.path.isfile(jf) and os.path.isfile(cached):   # the vanilla file the launcher would have: from the cache
        os.makedirs(os.path.dirname(jf), exist_ok=True)
        shutil.copyfile(cached, jf)
    with open(jf, encoding='utf-8') as f:
        j = json.load(f)
    if 'inheritsFrom' in j:
        base = load(j['inheritsFrom'])
        merged = dict(base)
        merged.update({k: v for k, v in j.items() if k not in ('libraries', 'arguments')})
        # as the launcher: a library the child lists (group:artifact[:classifier]) replaces the parent's
        # (Forge 1.21.4 lists failureaccess 1.0.1, the game 1.0.2: both on the path stops the module layer)
        def key(lib):
            p = lib['name'].split(':')
            return ':'.join(p[:2] + p[3:])
        own = {key(l) for l in j.get('libraries', [])}
        merged['libraries'] = j.get('libraries', []) + [l for l in base.get('libraries', []) if key(l) not in own]
        args = {'game': base.get('arguments', {}).get('game', []) + j.get('arguments', {}).get('game', []),
                'jvm': base.get('arguments', {}).get('jvm', []) + j.get('arguments', {}).get('jvm', [])}
        merged['arguments'] = args
        merged['_jar'] = j.get('jar') or base.get('_jar') or j['inheritsFrom']
        return merged
    j['_jar'] = j.get('jar') or v
    return j


def allowed(rules):
    if not rules:
        return True
    ok = False
    for r in rules:
        if 'features' in r:
            continue   # optional launcher features (demo, quick play, custom size): not used
        os_ = r.get('os', {})
        match = (os_.get('name') in (None, 'windows')) and (os_.get('arch') in (None, 'x86_64', 'x64'))
        if match:
            ok = r['action'] == 'allow'
    return ok


def fetch(lib, art, path):
    """A library the installer leaves to the launcher: from the Gradle cache, else Mojang's listed URL (SHA-1 checked)."""
    g, a, ver = lib['name'].split(':')[:3]
    hits = glob.glob(os.path.join(GRADLE, 'modules-2', 'files-2.1', g, a, ver, '*', os.path.basename(path)))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if hits:
        shutil.copyfile(hits[0], path)
        return
    if not art or not art.get('url'):
        return
    data = urllib.request.urlopen(art['url'], timeout=60).read()
    if art.get('sha1') and hashlib.sha1(data).hexdigest() != art['sha1']:
        print('checksum differs, not kept: ' + art['url'], file=sys.stderr)
        return
    with open(path, 'wb') as f:
        f.write(data)
    with open(FETCHED, 'a', encoding='utf-8') as f:
        f.write(f"{os.path.basename(path)} {len(data)} {art['url']}\n")


v = load(vid)
libdir = os.path.join(inst, 'libraries')
cp, seen = [], set()
for lib in v['libraries']:
    if not allowed(lib.get('rules')):
        continue
    art = lib.get('downloads', {}).get('artifact')
    if art and art.get('path'):
        path = os.path.join(libdir, art['path'])
    else:
        g, a, ver = lib['name'].split(':')[:3]
        cls = lib['name'].split(':')[3] if lib['name'].count(':') >= 3 else None
        path = os.path.join(libdir, *g.split('.'), a, ver, f"{a}-{ver}{'-' + cls if cls else ''}.jar")
    if lib['name'] in seen:
        continue
    if not os.path.isfile(path):
        fetch(lib, art, path)
    if not os.path.isfile(path):
        print('missing library: ' + path, file=sys.stderr)
        continue
    seen.add(lib['name'])
    cp.append(path)
# As the official launcher: a version that inherits runs the game jar under its own name (Forge's ignoreList names it so)
own = os.path.join(inst, 'versions', vid, vid + '.jar')
if not os.path.isfile(own):
    shutil.copyfile(os.path.join(inst, 'versions', v['_jar'], v['_jar'] + '.jar'), own)
cp.append(own)

values = {
    'auth_player_name': 'Player0', 'version_name': vid, 'game_directory': gamedir, 'assets_root': assets,
    'assets_index_name': v['assetIndex']['id'], 'auth_uuid': '00000000000000000000000000000000', 'auth_access_token': '0',
    'clientid': '0', 'auth_xuid': '0', 'user_type': 'msa', 'version_type': 'release', 'user_properties': '{}',
    'natives_directory': os.path.join(gamedir, 'natives'), 'launcher_name': 'pmprod', 'launcher_version': '1',
    'classpath': os.pathsep.join(cp), 'library_directory': libdir, 'classpath_separator': os.pathsep,
}


def fill(s):
    for k, val in values.items():
        s = s.replace('${' + k + '}', val)
    return s


def flat(args):
    res = []
    for a in args:
        if isinstance(a, str):
            res.append(fill(a))
        elif allowed(a.get('rules')) and not any('features' in r for r in a.get('rules', [])):
            vals = a['value'] if isinstance(a['value'], list) else [a['value']]
            res += [fill(x) for x in vals]
    return res


jvm = flat(v['arguments'].get('jvm', [])) if 'arguments' in v else ['-Djava.library.path=' + values['natives_directory'], '-cp', values['classpath']]
game = flat(v['arguments'].get('game', [])) if 'arguments' in v else fill(v['minecraftArguments']).split(' ')
tmp = os.path.join(gamedir, 'tmp')
os.makedirs(tmp, exist_ok=True)
pre = ['-javaagent:' + agent + '=' + agentargs, '-Xmx3G', '-Djava.awt.headless=true', '-Djava.io.tmpdir=' + tmp,
       '-Dorg.lwjgl.system.SharedLibraryExtractPath=' + os.path.join(gamedir, 'natives')]


def q(a):
    return '"' + a.replace('\\', '\\\\').replace('"', '\\"') + '"'


with open(out, 'w', encoding='utf-8') as f:
    f.write('\n'.join(q(a) for a in pre + jvm + [v['mainClass']] + game + extra) + '\n')
print(v['mainClass'])
