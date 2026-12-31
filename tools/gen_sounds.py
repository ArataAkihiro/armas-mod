"""Sintetiza los sonidos de las armas (sin muestras de terceros). Necesita: pip install numpy soundfile"""
import json, os
import numpy as np, soundfile as sf
R = 44100; OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'armas')
os.makedirs(OUT + '/sounds', exist_ok=True); rng = np.random.default_rng(7)
def t(d): return np.arange(int(R * d)) / R
def band(x, lo, hi):
    f = np.fft.rfftfreq(len(x), 1 / R); X = np.fft.rfft(x)
    return np.fft.irfft(X / (1 + (f / hi) ** 4) * (1 - 1 / (1 + (f / max(lo, 1)) ** 4)), len(x))
def noise(d, lo, hi, dec): k = t(d); x = band(rng.standard_normal(len(k)), lo, hi); return x / np.abs(x).max() * np.exp(-k * dec)
def add(a, b, at=0, g=1):
    i = int(at * R)
    if len(a) < i + len(b): a = np.pad(a, (0, i + len(b) - len(a)))
    a = a.copy(); a[i:i + len(b)] += b * g; return a
def shot(d, body, crack, low, dec, tail):
    k = t(d); x = noise(d, 60, body, dec)
    x = add(x, noise(.03, 1500, 14000, 160), 0, crack)                                   # chasquido
    x = add(x, np.sin(2 * np.pi * (low * k + low * 1.6 / 30 * (1 - np.exp(-30 * k)))) * np.exp(-k * dec * .8), 0, .9)  # golpe grave
    for i in range(5): x = add(x, noise(d * .7, 80, body * .4, 9), .05 + .047 * i, tail * .6 ** i)                     # eco
    x = np.tanh(x * 1.9); x = x[:int(R * d)]; x[-2000:] *= np.linspace(1, 0, 2000); return x
def click(f, g=1): k = t(.07); return (noise(.07, f * .6, f * 3, 90) + .5 * np.sin(2 * np.pi * f * k) * np.exp(-k * 110)) * g
def seq(*c):
    x = np.zeros(10)
    for at, f, g in c: x = add(x, click(f, g), at)
    return x
S = {'shot_ar': shot(.55, 3800, .9, 95, 22, .16), 'shot_smg': shot(.38, 4600, .7, 130, 32, .1), 'shot_pistol': shot(.42, 4300, .9, 120, 28, .13), 'shot_dmr': shot(.8, 3300, 1, 80, 16, .22),
     'shot_sr': shot(1.4, 2700, 1.2, 58, 9, .34), 'shot_sg': shot(.95, 2100, .7, 62, 12, .26), 'shot_lmg': shot(.6, 3100, .9, 78, 19, .18), 'shot_silenced': noise(.2, 300, 2600, 38) * .55 + 0,
     'mag_out': seq((0, 1500, .8), (.09, 800, .6)), 'mag_in': seq((0, 700, .9), (.05, 1300, .6), (.26, 1900, .8), (.36, 1500, .9)), 'empty': seq((0, 2300, .7)),
     'bolt': seq((0, 1700, .7), (.14, 1200, .7), (.34, 1400, .7), (.46, 1900, .8))}
def loop(d, hz, parts, grit, lo, hi): # periodos enteros y ruido por FFT: se repite sin costura
    k = t(d); x = sum(g * np.sin(2 * np.pi * round(hz * m * d) / d * k) for m, g in parts); n = band(rng.standard_normal(len(k)), lo, hi); n /= np.abs(n).max()
    return np.tanh((x + grit * n * (1 + .6 * np.sin(2 * np.pi * round(hz * d) / d * k))) * 1.3)
def whistle(*notes):
    x = np.zeros(10); at = 0
    for d, a, b in notes:
        k = t(d); f = a + (b - a) * k / d; w = np.sin(2 * np.pi * np.cumsum(f) / R + .25 * np.sin(2 * np.pi * 6 * k)) * np.minimum(1, np.minimum(k * 60, (d - k) * 40)); x = add(x, w + .05 * noise(d, a * .8, b * 1.6, 0), at); at += d + .04
    return x
S.update({'engine': loop(1.2, 46, ((1, .8), (2, .6), (3, .35), (4.5, .2), (6, .12)), .5, 80, 1400), 'plane': loop(2, 62, ((1, .7), (1.03, .5), (2, .5), (3, .3), (4, .15)), .7, 90, 1800),
          'whistle1': whistle((.22, 1500, 2300), (.34, 2300, 1300)), 'whistle2': whistle((.16, 1900, 1900), (.16, 1900, 1900), (.3, 2500, 2500)), 'whistle3': whistle((.5, 1200, 2600))})
subt = {'mag_out': 'Recarga', 'mag_in': 'Recarga', 'empty': 'Arma vacía', 'bolt': 'Cerrojo'}
for n, x in S.items():
    x = x / np.abs(x).max() * .95; sf.write(f'{OUT}/sounds/{n}.ogg', x.astype('float32'), R, format='OGG', subtype='VORBIS'); assert np.isfinite(x).all()
json.dump({n: {'sounds': [f'armas:{n}']} for n in S}, open(OUT + '/sounds.json', 'w'), indent=1)
print(len(S), 'sonidos', {n: round(len(x) / R, 2) for n, x in S.items()})
