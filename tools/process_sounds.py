"""Convierte grabaciones reales con licencia CC0 en los sonidos del mod. Uso: python tools/process_sounds.py carpeta_con_las_grabaciones
Las fuentes estan en SONIDOS.md. No entran en el repositorio porque ocupan casi 200 MB."""
import json, os, sys
import numpy as np, soundfile as sf
SRC = sys.argv[1]; R = 44100; rng = np.random.default_rng(7)
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'armas')
LIB = os.path.join(SRC, 'lib', 'Prepared SFX Library')
def load(p):
    x, r = sf.read(p, always_2d=True); x = x.mean(1)
    if r != R:
        n = int(len(x) * R / r); X = np.fft.rfft(x); k = n // 2 + 1  # remuestreo por Fourier
        x = np.fft.irfft(X[:k] if k <= len(X) else np.pad(X, (0, k - len(X))), n) * (n / len(x))
    return x
def curve(x, f):
    X = np.fft.rfft(x, len(x) * 2); q = np.fft.rfftfreq(len(x) * 2, 1 / R); return np.fft.irfft(X * f(q))[:len(x)]
low = lambda x, c, o=2: curve(x, lambda q: 1 / np.sqrt(1 + (q / c) ** (2 * o)))
high = lambda x, c, o=2: curve(x, lambda q: (np.maximum(q, 1e-6) / c) ** o / np.sqrt(1 + (q / c) ** (2 * o)))
shelf = lambda x, c, g: curve(x, lambda q: 1 + (g - 1) / (1 + (q / c) ** 2))
def norm(x, p=.95): return x * p / max(1e-9, np.abs(x).max())
def fade(x, a=.001, b=.1):
    x = x.copy(); n = int(a * R); m = min(len(x), int(b * R)); x[:n] *= np.linspace(0, 1, n); x[-m:] *= np.linspace(1, 0, m) ** 2; return x
def onsets(x, gap=.35, thr=.3):
    w = R // 200; n = len(x) // w; e = np.abs(x[:n * w]).reshape(n, w).max(1); top = e.max(); out = []
    for i in range(1, n):
        if e[i] > thr * top and e[i] > 2.5 * e[max(0, i - 8):i].max() and (not out or i - out[-1] > gap * 200): out.append(i)
    return [max(0, i * w - int(.004 * R)) for i in out]
def cut(x, i, s): y = x[i:i + int(s * R)]; return np.pad(y, (0, max(0, int(s * R) - len(y))))
def room(x, secs, damp, wet, n=None):
    """Eco de un sitio cerrado: primeras reflexiones y cola densa."""
    m = int(secs * R); ir = rng.standard_normal(m) * np.exp(-np.linspace(0, 7, m)); ir = low(ir, damp); ir /= np.sqrt((ir ** 2).sum())
    for ms in (9, 17, 26, 39): ir[int(ms * R / 1000)] += .35
    L = len(x) + m; y = np.fft.irfft(np.fft.rfft(x, L) * np.fft.rfft(ir, L), L); return y[:n or L] * wet
def rate(x, k): i = np.arange(0, len(x) - 1, k); return np.interp(i, np.arange(len(x)), x)
made = {}
def save(name, takes, sub='SoundCategory'):
    names = []
    for k, t in enumerate(takes):
        f = name if len(takes) == 1 else f'{name}_{k + 1}'; sf.write(os.path.join(OUT, 'sounds', f + '.ogg'), np.clip(t, -.99, .99).astype('float32'), R, format='OGG', subtype='VORBIS'); names.append('armas:' + f)
    made[name] = names
def shots(files, n=3):
    out = []
    for f in files:
        x = load(os.path.join(LIB, f)); out += [cut(x, i, 2.6) for i in onsets(x)]
    out.sort(key=lambda y: -np.abs(y).max()); assert len(out) >= n, (files, len(out)); return out[:n]
# clase: grabaciones, duracion cercana, golpe grave, brillo, velocidad
G = {'ar': (['AR-15/D_24P.wav', 'AR-15/D_32P.wav'], .75, 1.5, 1.2, 1), 'ak': (['AK-47/C_27P.wav', 'AK-47/C_29P.wav'], .8, 1.8, 1, .97), 'smg': (['Carl Gustav M45/G_20P.wav', 'Carl Gustav M45/G_22P.wav', 'PPSh/P_22P.wav'], .55, 1.2, 1.2, 1.05),
     'pistol': (['Walther PPQ/X_31P.wav', 'Walther PPQ/X_39P.wav'], .6, 1.2, 1.1, 1), 'heavy': (['1911/A_42P.wav', '1917/B_16P.wav'], .75, 1.8, 1, .92), 'dmr': (['SKS/U_14P.wav', 'SKS/U_19P.wav'], .95, 1.7, 1.1, 1),
     'sr': (['Mosin Nagant/M_21P.wav', 'Mosin Nagant/M_26P.wav', 'Tikka/W_24P.wav'], 1.5, 2, 1, .95), 'sg': (['Mossberg/N_26P.wav', 'Nova/O_17P.wav', 'Model 12/K_22P.wav'], 1.1, 2.1, .9, .97), 'lmg': (['AK-47/C_34P.wav'], .8, 2.2, .9, .9)}
tail = None
for c, (files, secs, bass, air, k) in G.items():
    raw = [rate(t, k) for t in shots(files)]
    near = []
    for t in raw:
        y = shelf(t, 160, bass); y = y + high(y, 5000) * (air - 1); y = np.tanh(norm(y, 1) * 2.1)  # comprime el golpe para que tenga cuerpo
        near.append(norm(fade(cut(y, 0, secs), .0005, secs * .55), .97))
    save('shot_' + c, near)
    # A lo lejos solo llega lo grave, sin chasquido y con mas cola
    far = [norm(fade(room(low(shelf(t, 120, 2.2), 650), 1.1, 700, 1, int(1.9 * R)) * .7 + cut(low(t, 900), 0, 1.9), .012, 1.2), .9) for t in raw[:2]]
    save('far_' + c, far)
    if c == 'ak': tail = raw
save('tail_out', [norm(fade(high(low(cut(t, int(.12 * R), 2.2), 2600), 90), .05, 1.6), .8) for t in tail[:3]])
save('tail_in', [norm(fade(room(cut(t, 0, .12), .55, 3200, 1, int(.75 * R)), .006, .4), .85) for t in tail[:3]])
quiet = shots(['Ruger Mark III/R_30P.wav', 'Ruger Mark III/R_35P.wav'])
save('shot_silenced', [norm(fade(cut(low(shelf(t, 300, 1.6), 1500), 0, .28) + .25 * cut(high(t, 3500), 0, .28) * np.exp(-np.linspace(0, 14, int(.28 * R))), .001, .2), .8) for t in quiet])
def clip(p, a, b, hp=120, gain=.8): x = load(os.path.join(SRC, p)); return norm(fade(high(x[int(a * R):int(b * R)], hp), .002, .05), gain)
M = 'raw/'; S = 'g2/ShotgunSounds/'
gr = load(os.path.join(SRC, M + 'reload.wav'))
save('mag_out', [clip(M + 'assaultriflereload1_0.wav', 0, .7), clip(M + 'reload.wav', 0, .45)]); save('mag_in', [clip(M + 'assaultriflereload1_0.wav', .85, 1.5), clip(M + 'gunreload1.wav', 1.1, 1.58)])
save('bolt', [clip(M + 'shotguncock_0.wav', 0, .47)]); save('rack', [clip(M + 'gunreload1.wav', .1, 1.1)]); save('pump', [clip(S + 'Rack.mp3', .45, 1.13)])
save('shell', [clip(S + '5 Shell Reload.mp3', t - .05, t + .5) for t in (1.08, 1.98, 3.06)]); save('empty', [clip(M + 'clipload2.wav', 0, .21, gain=.6)])
def casing():
    y = np.zeros(int(.45 * R)); t0 = 0; g = 1
    for _ in range(4):  # rebotes de laton
        i = int(t0 * R); n = len(y) - i; t = np.arange(n) / R
        for f in (3900, 6100, 8300, 11200): y[i:] += g * np.sin(2 * np.pi * f * rng.uniform(.96, 1.04) * t) * np.exp(-t * rng.uniform(45, 80)) / 4
        t0 += rng.uniform(.05, .1); g *= .5
    return norm(fade(y, .0005, .1), .5)
save('casing', [casing() for _ in range(3)])
old = {k for k in os.listdir(os.path.join(OUT, 'sounds'))}
p = os.path.join(OUT, 'sounds.json'); j = json.load(open(p, encoding='utf8'))
for k, v in made.items(): j[k] = {'sounds': [{'name': n, 'attenuation_distance': 24 if k in ('mag_out', 'mag_in', 'bolt', 'rack', 'pump', 'shell', 'empty', 'casing') else 64} for n in v]}
json.dump(j, open(p, 'w', encoding='utf8', newline='\n'), ensure_ascii=False, separators=(',', ':'))
used = {s['name'].split(':')[1] + '.ogg' if isinstance(s, dict) else s.split(':')[1] + '.ogg' for v in j.values() for s in v['sounds']}
for f in old - used: print('sobra', f); os.remove(os.path.join(OUT, 'sounds', f))
print(len(made), 'sonidos,', sum(os.path.getsize(os.path.join(OUT, 'sounds', f)) for f in os.listdir(os.path.join(OUT, 'sounds'))) // 1024, 'KB')
