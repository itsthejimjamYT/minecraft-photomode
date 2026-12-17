#!/usr/bin/env bash
# A real Fabric install for tools/prodtest.sh, made from the Gradle cache (no installer, nothing downloaded here):
#   bash tools/prodfabric.sh <minecraft version>      -> _scratch/prod/<version>-fabric
# Mojang's obfuscated client jar + Fabric Loader + the intermediary names: what players run, and what the dev runs (Mojang
# names) never show. Big files are hard links to the cache. The loader's version file is the installed 26.2 one's.
cd "$(dirname "$0")/.."
/e/Claude/shared-tools/python312/python.exe -I - "$1" <<'P'
import glob, json, os, shutil, sys
v = sys.argv[1]; C = 'E:/Claude/Minecraft/.gradle-home/caches'; PROD = 'E:/Claude/Minecraft/_scratch/prod'
inst = f'{PROD}/{v}-fabric'; L = 'fabric-loader-0.19.5'; vid = f'{L}-{v}'
def link(a, b):
    os.makedirs(os.path.dirname(b), exist_ok=True)
    if not os.path.exists(b): os.link(a, b)
def lib(g, a, ver, suffix=''):
    hits = glob.glob(f'{C}/modules-2/files-2.1/{g}/{a}/{ver}/*/{a}-{ver}{suffix}.jar')
    return hits[0] if hits else None
src = f'{C}/fabric-loom/{v}'
info = json.load(open(f'{src}/mojang_minecraft_info.json', encoding='utf-8'))
# before 1.19 the natives are classifier jars named apart: listed as libraries of their own (LWJGL finds them on the class path)
more = []
for l in info['libraries']:
    n = l.get('natives', {}).get('windows'); art = l.get('downloads', {}).get('classifiers', {}).get(n or '')
    if art: more.append({'name': l['name'] + ':' + n, 'downloads': {'artifact': art}})
info['libraries'] = [l for l in info['libraries'] if l.get('downloads', {}).get('artifact')] + more
link(f'{src}/minecraft-client.jar', f'{inst}/versions/{v}/{v}.jar'); link(f'{src}/minecraft-client.jar', f'{inst}/versions/{vid}/{vid}.jar')
json.dump(info, open(f'{inst}/versions/{v}/{v}.json', 'w', encoding='utf-8'))
j = json.load(open(f'{PROD}/26.2-fabric/versions/{L}-26.2/{L}-26.2.json', encoding='utf-8'))
j['id'] = vid; j['inheritsFrom'] = v
j['libraries'] = [l for l in j['libraries'] if not l['name'].startswith('net.fabricmc:intermediary')] + [{'name': f'net.fabricmc:intermediary:{v}'}]
json.dump(j, open(f'{inst}/versions/{vid}/{vid}.json', 'w', encoding='utf-8'))
link(lib('net.fabricmc', 'intermediary', v, '-v2'), f'{inst}/libraries/net/fabricmc/intermediary/{v}/intermediary-{v}.jar')
miss = []
for l in info['libraries'] + j['libraries']:
    p = l['name'].split(':'); g, a, ver = p[:3]; cls = '-' + p[3] if len(p) > 3 else ''
    art = l.get('downloads', {}).get('artifact') or {}
    if any(r.get('os', {}).get('name') not in (None, 'windows') and r['action'] == 'allow' for r in l.get('rules', [])): continue
    dst = f"{inst}/libraries/" + (art.get('path') or f"{g.replace('.', '/')}/{a}/{ver}/{a}-{ver}{cls}.jar")
    s = lib(g, a, ver, cls)
    if s: link(s, dst)
    elif not os.path.exists(dst): miss.append(l['name'])
print(inst, 'ready; not in the cache:', miss or 'nothing')
P
