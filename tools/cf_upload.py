"""Uploads the release jars to CurseForge with its upload API.
   python -I tools/cf_upload.py <token file> <project id> <jar folder> [--go]
Without --go it only lists what it would upload (game version, loader, client, dependency) and stops: read that first.
The token is read from the file and sent only to minecraft.curseforge.com; it is never printed.
Jar names: photomode-<loader>-<version>+<minecraft>.jar. Fabric jars get Fabric API as a required dependency."""
import json, os, re, sys, urllib.request, uuid

API = 'https://minecraft.curseforge.com/api'


def get(path, token):
    r = urllib.request.Request(API + path, headers={'X-Api-Token': token})
    with urllib.request.urlopen(r, timeout=60) as f:
        return json.load(f)


def upload(project, token, jar, meta):
    b = uuid.uuid4().hex
    parts = []
    parts.append(f'--{b}\r\nContent-Disposition: form-data; name="metadata"\r\n\r\n{json.dumps(meta)}\r\n'.encode())
    parts.append(f'--{b}\r\nContent-Disposition: form-data; name="file"; filename="{os.path.basename(jar)}"\r\n'
                 'Content-Type: application/java-archive\r\n\r\n'.encode())
    parts.append(open(jar, 'rb').read())
    parts.append(f'\r\n--{b}--\r\n'.encode())
    r = urllib.request.Request(f'{API}/projects/{project}/upload-file', data=b''.join(parts), method='POST',
                               headers={'X-Api-Token': token, 'Content-Type': f'multipart/form-data; boundary={b}'})
    with urllib.request.urlopen(r, timeout=300) as f:
        return json.load(f)


def main():
    tokfile, project, folder = sys.argv[1], sys.argv[2], sys.argv[3]
    go = '--go' in sys.argv
    token = open(tokfile, encoding='utf-8').read().strip()
    types = {t['id']: t['slug'] for t in get('/game/version-types', token)}
    versions = get('/game/versions', token)
    mc = {}       # minecraft version name -> id
    other = {}    # loader / environment name (lower case) -> id
    for v in versions:
        slug = types.get(v['gameVersionTypeID'], '')
        if slug.startswith('minecraft-'):
            mc.setdefault(v['name'], v['id'])
        elif slug in ('modloader', 'environment'):
            other[v['name'].lower()] = v['id']
    log = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'CHANGELOG.md'), encoding='utf-8').read()
    m = re.search(r'## [^\n]+\n(.*?)(?=\n## |\Z)', log, re.S)
    changelog = m.group(1).strip() if m else ''
    jars = sorted(f for f in os.listdir(folder) if f.endswith('.jar'))
    plan, bad = [], []
    for f in jars:
        m = re.match(r'photomode-(fabric|forge|neoforge)-([^+]+)\+(.+)\.jar$', f)
        if not m:
            bad.append(f'{f}: name not understood')
            continue
        loader, ver, game = m.groups()
        ids = []
        if game not in mc:
            bad.append(f'{f}: CurseForge has no Minecraft version "{game}"')
            continue
        ids.append(mc[game])
        lname = {'fabric': 'fabric', 'forge': 'forge', 'neoforge': 'neoforge'}[loader]
        if lname not in other:
            bad.append(f'{f}: CurseForge has no loader "{lname}"')
            continue
        ids.append(other[lname])
        if 'client' in other:
            ids.append(other['client'])
        loaderName = {'fabric': 'Fabric', 'forge': 'Forge', 'neoforge': 'NeoForge'}[loader]
        meta = {'changelog': changelog, 'changelogType': 'markdown',
                'displayName': f'Photomode {ver} for {loaderName} {game}', 'gameVersions': ids, 'releaseType': 'release'}
        if loader == 'fabric':
            meta['relations'] = {'projects': [{'slug': 'fabric-api', 'type': 'requiredDependency'}]}
        plan.append((f, meta))
    for f, meta in plan:
        print(f'{f}: "{meta["displayName"]}" versions {meta["gameVersions"]}'
              + (' + Fabric API' if 'relations' in meta else ''))
    for b in bad:
        print('PROBLEM', b)
    print(f'{len(plan)} to upload, {len(bad)} problems')
    if not go:
        print('(list only: run again with --go to upload)')
        return
    for f, meta in plan:
        try:
            r = upload(project, token, os.path.join(folder, f), meta)
            print('uploaded', f, r.get('id'))
        except urllib.error.HTTPError as e:
            print('FAILED', f, e.code, e.read()[:300].decode('utf-8', 'replace'))


if __name__ == '__main__':
    main()
