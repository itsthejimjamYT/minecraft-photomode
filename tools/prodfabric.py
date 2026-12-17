"""Release-jar smoke tests: a Fabric install made from the Gradle cache, as Fabric's installer would make it (no download).

python tools/prodfabric.py <mc version> <loader version> <install dir>
versions/<mc>/<mc>.json + .jar = Loom's cached copies of Mojang's files; versions/fabric-loader-<l>-<mc>/ = the profile the
installer writes: inheritsFrom <mc>, main class and libraries from the loader jar's own fabric-installer.json ("common"
and "client"), plus the loader itself. Library files are copied from the Gradle cache by prodlaunch.py. Unobfuscated game
versions (26.1 and later) only: no intermediary is added.
"""
import json, os, shutil, sys, glob, zipfile

mc, loader, inst = sys.argv[1:4]
C = 'E:/Claude/Minecraft/.gradle-home/caches'
loom = os.path.join(C, 'fabric-loom', mc)
vd = os.path.join(inst, 'versions', mc)
os.makedirs(vd, exist_ok=True)
shutil.copyfile(os.path.join(loom, 'mojang_minecraft_info.json'), os.path.join(vd, mc + '.json'))
shutil.copyfile(os.path.join(loom, 'minecraft-client.jar'), os.path.join(vd, mc + '.jar'))
lj = glob.glob(os.path.join(C, 'modules-2', 'files-2.1', 'net.fabricmc', 'fabric-loader', loader, '*', f'fabric-loader-{loader}.jar'))[0]
meta = json.loads(zipfile.ZipFile(lj).read('fabric-installer.json'))
libs = [{'name': l['name']} for l in meta['libraries']['common'] + meta['libraries'].get('client', [])]
libs.append({'name': f'net.fabricmc:fabric-loader:{loader}'})
vid = f'fabric-loader-{loader}-{mc}'
os.makedirs(os.path.join(inst, 'versions', vid), exist_ok=True)
with open(os.path.join(inst, 'versions', vid, vid + '.json'), 'w', encoding='utf-8') as f:
    json.dump({'id': vid, 'inheritsFrom': mc, 'type': 'release', 'mainClass': meta['mainClass']['client'],
               'libraries': libs}, f, indent=1)
print(vid)
