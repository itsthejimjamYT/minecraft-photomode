"""tools/play.sh: the java command for a loader version the Modrinth app has installed (E:/Minecraft/meta, only read).

python playlaunch.py <meta version id> <game dir> <java.exe> <agent jar> <agent args> <out argfile> [game arguments ...]
Offline user "Player0". Prints the main class. Everything written goes into the game dir.
"""
import glob, json, os, shutil, sys

META = 'E:/Minecraft/meta'
vid, gamedir, java, agent, agentargs, out = sys.argv[1:7]
extra = sys.argv[7:]
v = json.load(open(f'{META}/versions/{vid}/{vid}.json', encoding='utf-8'))


def allowed(rules):
    """The app's own reading of the rules: an "allow" that does not fit this PC leaves the entry out, whatever the others say
    (else 1.18.2 / 1.19.2 get LWJGL 3.2.1 as well)."""
    for r in rules or []:
        if 'features' in r:
            continue
        o = r.get('os', {})
        fits = o.get('name') in (None, 'windows') and o.get('arch') in (None, 'x86_64', 'x64') and 'version' not in o
        if fits != (r['action'] == 'allow'):
            return False
    return True


def path_of(name, art):
    if art and art.get('path'):
        return art['path']
    ext = 'jar'
    if '@' in name:
        name, ext = name.split('@')
    p = name.split(':')
    return '/'.join(p[0].split('.') + [p[1], p[2], '-'.join(p[1:]) + '.' + ext])


natives = os.path.join(gamedir, 'natives').replace(os.sep, '/')
for d in ('', '/java', '/jna', '/lwjgl', '/netty'):
    os.makedirs(natives + d, exist_ok=True)
for f in glob.glob(f'{META}/natives/{vid}/**/*.dll', recursive=True):   # 1.18.2: unpacked by the app, used from a copy
    shutil.copyfile(f, f'{natives}/{os.path.basename(f)}')
cp = []
for lib in v['libraries']:
    if not allowed(lib.get('rules')):
        continue
    dl = lib.get('downloads') or {}
    if lib.get('include_in_classpath') is False or ('downloads' in lib and 'artifact' not in dl and 'natives' in lib):
        continue
    f = f"{META}/libraries/{path_of(lib['name'], dl.get('artifact'))}"
    if not os.path.isfile(f):
        print('missing library: ' + f, file=sys.stderr)
    elif f not in cp:
        cp.append(f)
cp.append(f'{META}/versions/{vid}/{vid}.jar')

values = {'auth_player_name': 'Player0', 'version_name': vid, 'game_directory': gamedir, 'assets_root': f'{META}/assets',
          'assets_index_name': v['assetIndex']['id'], 'auth_uuid': '0' * 32, 'auth_access_token': '0', 'clientid': '0', 'auth_xuid': '0',
          'user_type': 'msa', 'version_type': 'release', 'user_properties': '{}', 'natives_directory': natives, 'launcher_name': 'pmprod',
          'launcher_version': '1', 'classpath': ';'.join(cp), 'library_directory': f'{META}/libraries', 'classpath_separator': ';'}


def fill(s):
    for k, x in values.items():
        s = s.replace('${' + k + '}', x)
    return s


def flat(args):
    res = []
    for a in args or []:
        if isinstance(a, str):
            res.append(fill(a))
        elif allowed(a.get('rules')) and not any('features' in r for r in a.get('rules', [])):
            res += [fill(x) for x in (a['value'] if isinstance(a['value'], list) else [a['value']])]
    return res


tmp = os.path.join(gamedir, 'tmp')
os.makedirs(tmp, exist_ok=True)
pre = ['-javaagent:' + agent + '=' + agentargs, '-Xmx3G', '-Djava.awt.headless=true', '-Djava.io.tmpdir=' + tmp]
args = v.get('arguments', {})
with open(out, 'w', encoding='utf-8') as f:
    for a in pre + flat(args.get('jvm')) + [v['mainClass']] + flat(args.get('game')) + extra:
        f.write('"' + a.replace('\\', '\\\\').replace('"', '\\"') + '"\n')
print(v['mainClass'])
