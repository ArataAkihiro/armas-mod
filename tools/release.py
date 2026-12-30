"""Prepara dist/: jar, instalador y manifest.json. Uso: python tools/release.py <usuario/repo> [--local]"""
import hashlib, json, os, re, shutil, subprocess, sys, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
repo, local = sys.argv[1], '--local' in sys.argv
props = dict(l.strip().split('=', 1) for l in open('gradle.properties') if '=' in l and l[0] != '#')
ver, mc = props['version'], props['minecraft_version']
MODS = ['fabric-api', 'sodium', 'lithium', 'ferrite-core', 'entityculling', 'immediatelyfast', 'dynamic-fps', 'e4mc']
def api(p, **q):
    u = f'https://api.modrinth.com/v2/{p}?' + urllib.parse.urlencode({k: json.dumps(v) for k, v in q.items()})
    return json.load(urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent': 'armas-release'}), timeout=30))
# e4mc 6.2.3 dice aceptar >=26.1 pero revienta al arrancar en 26.4.1: solo entra cuando publiquen version para esta
def best(p):
    v = [x for x in api(f'project/{p}/version', loaders=['fabric'], game_versions=[mc]) if x['version_type'] == 'release']
    return p, (v[0] if v else None)
files, seen, todo = [], set(), MODS
while todo:
    with ThreadPoolExecutor(6) as ex: got = list(ex.map(best, todo))
    todo = []
    for p, v in got:
        if v is None: print(f'AVISO: {p} no tiene version estable para {mc}; se omite'); continue
        if v['project_id'] in seen: continue
        seen.add(v['project_id'])
        f = next((x for x in v['files'] if x['primary']), v['files'][0])
        assert re.fullmatch(r'[\w.+\- ]+\.jar', f['filename']), f['filename']
        files.append({'path': 'mods/' + f['filename'], 'url': f['url'], 'sha512': f['hashes']['sha512']}); print('  ', f['filename'])
        todo += [d['project_id'] for d in v['dependencies'] if d['dependency_type'] == 'required' and d['project_id'] and d['project_id'] not in seen]
    todo = list(dict.fromkeys(todo))
shutil.rmtree('dist', ignore_errors=True); os.makedirs('dist')
jar = f'armas-{ver}.jar'; shutil.copy(f'build/libs/{jar}', 'dist/' + jar)
files.append({'path': 'mods/' + jar, 'url': os.path.abspath('dist/' + jar) if local else f'https://github.com/{repo}/releases/download/v{ver}/{jar}',
              'sha512': hashlib.sha512(open('dist/' + jar, 'rb').read()).hexdigest()})
def cerrar(base):
    m['installer'] = {'url': f'{base}/ArmasInstalador.exe', 'sha512': hashlib.sha512(open('dist/ArmasInstalador.exe', 'rb').read()).hexdigest()}
    json.dump(m, open('dist/manifest.json', 'w'), indent=1)
m = ({'version': ver, 'minecraft': mc, 'loader': props['loader_version'], 'files': files})
src = open('instalador/Instalador.cs', encoding='utf-8').read().replace('@MANIFEST@', f'https://github.com/{repo}/releases/latest/download/manifest.json')
open('dist/i.cs', 'w', encoding='utf-8-sig').write(src)
subprocess.run([r'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe', '/nologo', '/target:winexe', '/optimize', '/out:dist\\ArmasInstalador.exe',
                '/r:System.Web.Extensions.dll', '/r:System.Windows.Forms.dll', '/r:System.Drawing.dll', 'dist\\i.cs'], check=True)
os.remove('dist/i.cs'); cerrar('http://localhost:8765' if local else f'https://github.com/{repo}/releases/download/v{ver}'); print(os.listdir('dist'))
