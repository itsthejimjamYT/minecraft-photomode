"""Checks every mixin of one version against that version's Minecraft, without starting the game.
   python tools/check_mixins.py 26.1.2-fabric      (compile that version first: its generated sources are read)
Says which target classes, methods and call sites do not exist there. Of the handlers only the parameters of @Inject are checked (all of the target's, or none)."""
import os, re, subprocess, sys, glob
ver = sys.argv[1]; mc = ver.rsplit('-', 1)[0]
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
javap = r'E:\Claude\shared-tools\jdk\jdk-25.0.5+8\bin\javap.exe'
loader = ver.rsplit('-', 1)[1]
# Forge: the build in stonecutter.properties.toml, or PM_LOADER=<build> (the one a -Ppm.loader build used)
forge = os.environ.get('PM_LOADER') or (re.search(r'\[forge\."' + re.escape(mc) + r'"\](?:(?!\n\[)[\s\S])*?deps\.forge = "([^"]+)"', open(f'{root}/stonecutter.properties.toml', encoding='utf-8').read()) or [None, '*'])[1]
neo = os.environ.get('PM_LOADER') or (re.search(r'\[neoforge\."' + re.escape(mc) + r'"\](?:(?!\n\[)[\s\S])*?deps\.neoforge = "([^"]+)"', open(f'{root}/stonecutter.properties.toml', encoding='utf-8').read()) or [None, ''])[1]
# the game as that loader patches it: NeoForge's (ModDevGradle) and Forge's (ForgeGradle 7's Mavenizer) jars
patched = {'neoforge': [p for p in glob.glob(f'{root}/versions/{ver}/build/moddev/artifacts/minecraft-patched-*.jar') + glob.glob(f'{root}/versions/{ver}/build/moddev/artifacts/neoforge-*.jar') if p.endswith(f'-{neo}.jar') and not re.search(r'-(merged|sources|client-extra.*)\.jar$', p)],
           'forge': [p for p in glob.glob(f'{root}/.gradle/mavenizer/repo/net/minecraftforge/forge/{mc}-{forge}/forge-{mc}-{forge}.jar')]
                    # Forge before 1.20.2 builds with ModDevGradle's legacyforge: its patched game jar (Mojang names)
                    + [p for p in glob.glob(f'{root}/versions/{ver}/build/moddev/artifacts/forge-{mc}-*.jar') if not re.search(r'-(merged|sources|client-extra.*)\.jar$', p)]}.get(loader)
if patched is not None and not sys.argv[2:] and not patched: sys.exit(f'{ver}: no patched game jar yet (build that version first)')
jars = sys.argv[2:] or patched or [p for p in glob.glob('E:/Claude/Minecraft/.gradle-home/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged/' + mc + '-*/*.jar') if 'sources' not in p] \
    or glob.glob('E:/Claude/Minecraft/.gradle-home/caches/fabric-loom/' + mc + '/**/minecraft-merged*.jar', recursive=True)
gen = f'{root}/versions/{ver}/build/generated/stonecutter/main/java'
src = gen if os.path.isdir(gen) else root + '/src/main/java'
skip = open(next(p for p in (f'{root}/versions/{ver}/build/resources/main/photomode.mixins.json', f'{root}/versions/{ver}/build/sourceSets/main/photomode.mixins.json') if os.path.exists(p)), encoding='utf-8').read()   # Forge: one folder per source set
cache = {}
def load(cls):
    """{(name, desc): code} of a class, None when missing"""
    if cls not in cache:
        o = subprocess.run([javap, '-p', '-c', '-s', '-cp', os.pathsep.join(jars), cls.replace('/', '.')], capture_output=True, text=True)
        m = None
        if o.returncode == 0:
            m = {}; name = None; key = None
            for line in o.stdout.split('\n'):
                h = re.match(r'  (?! )(.*?)([\w$.<>]+)\(.*\).*;$', line)
                if h:
                    name = h.group(2); name = '<init>' if name.replace('$', '.').endswith(cls.replace('/', '.').replace('$', '.')) else name
                elif line.strip() == 'static {};': name = '<clinit>'
                d = re.match(r'    descriptor: (.*)', line)
                if d and name: key = (name, d.group(1)); m[key] = ''; name = None
                elif key: m[key] += line + '\n'
        cache[cls] = m
    return cache[cls]
# the test client's mixins too (test/mixin, and the harness's own: test/harness/mixin), each listed in its json
tgen = f'{root}/versions/{ver}/build/generated/stonecutter/gametest/java'
tsrc = tgen if os.path.isdir(tgen) else root + '/src/gametest/java'
tjson = ''.join(open(j, encoding='utf-8').read() for j in glob.glob(root + '/src/gametest/resources/*.mixins.json'))
files = [(f, skip) for f in sorted(glob.glob(src + '/com/itsthejimjam/photomode/mixin/*.java'))] \
    + [(f, tjson) for f in sorted(glob.glob(tsrc + '/com/itsthejimjam/photomode/test/mixin/*.java') + glob.glob(tsrc + '/com/itsthejimjam/photomode/test/harness/mixin/*.java'))]
bad = 0
for f, listed in files:
    if os.environ.get("PM_CHECK_LIST"): print("checking", os.path.basename(f))
    n = os.path.basename(f)[:-5]
    if f'"{n}"' not in listed: continue
    s = open(f, encoding='utf-8').read(); s = re.sub(r'/\*.*?\*/', '', s, flags=re.S); s = re.sub(r'(?m)^\s*//.*$', '', s)
    imp = {i.rsplit('.', 1)[1]: i for i in re.findall(r'import ([\w.]+);', s)}
    tg = re.search(r'@Mixin\((.*?)\)\s*(?:public|abstract|final|interface)', s, re.S).group(1)
    classes = []
    for c in re.findall(r'([\w.]+)\.class', tg):
        p = c.split('.'); base = imp.get(p[0]) or c
        classes.append(base + ''.join('$' + x for x in p[1:]) if p[0] in imp else c)
    classes += [c for c in re.findall(r'"([\w./$]+)"', tg)]
    for c in classes:
        if not (c.startswith('net.minecraft') or c.startswith('com.mojang')): print(f'  skip {n}: {c} (another mod)'); continue
        m = load(c)
        if m is None: print(f'!! {n}: class {c} missing'); bad += 1; continue
        for a in re.finditer(r'@(?:[\w.]+\.)?(Inject|ModifyArg|ModifyArgs|WrapOperation|Redirect|ModifyVariable|ModifyReturnValue|ModifyExpressionValue|WrapMethod|WrapWithCondition|ModifyConstant)\((.*?)\)\s*\n\s*(?:private|public|protected|static)', s, re.S):
            body = a.group(2); ms = re.search(r'method\s*=\s*(\{.*?\}|"[^"]*")', body, re.S)
            body_t = re.findall(r'target\s*=\s*"([^"]*)"', re.sub(r'"\s*\+\s*"', '', body))
            for w in re.findall(r'"([^"]*)"', ms.group(1)):
                name, d = (w.split('(', 1) + [None])[:2]; name = name.split(';')[-1]
                hit = [k for k in m if (name == '*' or k[0] == name) and (d is None or k[1] == '(' + d)]   # "*" = every method
                if not hit and re.fullmatch(r'm_\d+_', name) and len(re.findall(r'"([^"]*)"', ms.group(1))) > 1:
                    print(f'  srg {n}: {c}.{name} (the game\'s SRG name on Forge 47, next to the Mojang one)'); continue
                if not hit:
                    print(f'!! {n}: {c}.{w} missing; there: ' + '; '.join(k[0] + k[1] for k in m if k[0] == name)[:500]); bad += 1; continue
                if not any('Code:' in m[k] for k in hit):   # abstract / native: no body to inject into (fails at start only)
                    print(f'!! {n}: {c}.{w} has no body there (abstract)'); bad += 1; continue
                if d is None and name != '*' and len(hit) > 1:   # Mixin then takes one of them: say which (NeoForge / Forge add overloads)
                    print(f'!! {n}: {c}.{name} is overloaded there, name it with its descriptor: ' + '; '.join(k[1] for k in hit)); bad += 1
                for t in body_t:
                    q = re.match(r'L([^;]+);([^(:]+)[:]?(.*)', t)
                    if not q: continue
                    o, nm, ds = q.groups(); lab = '"<init>"' if nm == '<init>' else nm
                    own = o == c.replace('.', '/')
                    if not any(f'{o}.{lab}:{ds}' in m[k] or own and re.search(r' ' + re.escape(f'{lab}:{ds}'), m[k]) for k in hit):
                        near = sorted({x for k in hit for x in re.findall(r'[\w/$]+\.' + re.escape(lab) + r':\S+', m[k])})
                        print(f'!! {n}: in {c}.{w[:60]} no call of {t}; there: {near[:4]}'); bad += 1
        fields = dict((b, a) for a, b in re.findall(r'(?m)^  (?:[a-z]+ )*(\S.*?) ([\w$]+);$', subprocess.run([javap, '-p', '-cp', os.pathsep.join(jars), c.replace('/', '.')], capture_output=True, text=True).stdout))
        for a in re.finditer(r'@(?:[\w.]+\.)?(Accessor|Invoker|Shadow)(?:\("([^"]*)"\))?((?:\s*@\w+)*)\s*([^;({=]*?)([\w$]+)\s*([(;=])', s):
            kind, nm, _, _, dn, end = a.groups()
            isfield = kind == 'Accessor' or kind == 'Shadow' and end != '('
            if not nm:
                nm = dn if kind == 'Shadow' else re.sub(r'^\w+\$', '', dn)
                if kind != 'Shadow': nm = re.sub(r'^(get|set|is|call|invoke)(?=[A-Z])', '', nm); nm = nm[0].lower() + nm[1:]
            if isfield and nm in fields and (kind == 'Shadow' or not re.search(r'\bvoid\s*$', a.group(4))):   # Accessor getters too
                short = lambda t: re.sub(r'<.*', '', t).split('.')[-1].split('$')[-1]
                want, got = short(fields[nm]), short(re.sub(r'.*(private|public|protected|static|final)\s+', '', a.group(4)).strip())
                if want != got: print(f'!! {n}: field {c}.{nm} is a {want} there, not {got}'); bad += 1
            ok = nm in fields if isfield else nm == '<init>' or any(k[0] == nm for k in m)
            if not ok: print(f'!! {n}: {kind} {"field" if isfield else "method"} {c}.{nm} missing'); bad += 1
        # handler parameters of @Inject (no captured locals) and @WrapMethod: the target's own, then the callback
        for a in re.finditer(r'@(?:[\w.]+\.)?(?:Inject|WrapMethod)\((.*?)\)\s*\n\s*(?:private|public|protected|static)[^(]*\((.*?)\)\s*\{', s, re.S):
            ps = [x.strip() for x in re.sub(r'@\w+(\([^)]*\))?\s*', '@', re.sub(r'<[^<>]*(<[^<>]*>)?[^<>]*>', '', a.group(2))).split(',')]
            ps = [x for x in ps if x and not x.startswith('@')]; own = []
            for x in ps:
                if 'CallbackInfo' in x or re.search(r'\bOperation\b', x): break
                own.append(x.split()[-2].split('.')[-1])
            if not own: continue
            w = re.search(r'method\s*=\s*\{?\s*"([^"]*)"', a.group(1), re.S).group(1); name = w.split('(')[0]
            want = [[q.split('/')[-1].split('$')[-1].rstrip(';') if q[0] == 'L' else {'I':'int','F':'float','D':'double','Z':'boolean','J':'long','B':'byte','S':'short','C':'char'}.get(q, q)
                     for q in re.findall(r'\[*L[^;]+;|\[*[IFDZJBSC]', k[1].split(')')[0])] for k in m if k[0] == name and ('(' not in w or '(' + w.split('(')[1] == k[1])]
            if not any(len(x) == len(own) and all(p == q or len(q) == 1 for p, q in zip(x, own)) for x in want): print(f'!! {n}: {name} handler takes {own}, the game gives {want}'); bad += 1
print(f'{ver}: {bad} problems')
