"""Santa's soundtrack, made from scratch (no recordings): rumble in the chimney, thump, "ho ho ho", bells, magic.
   python santa_sound.py out.wav      times match pose() in santa.c. "Jingle Bells" is J. Pierpont, 1857 (public domain)."""
import sys, wave
import numpy as np
from scipy.signal import butter, lfilter, sosfilt
R = 48000; T = 21.0; N = int(R * T); rng = np.random.default_rng(5)
out = np.zeros((N, 2))
def put(x, t, pan=.5, g=1.0):
    i = int(t * R); x = x[:max(0, N - i)]
    out[i:i + len(x), 0] += x * g * np.cos(pan * np.pi / 2); out[i:i + len(x), 1] += x * g * np.sin(pan * np.pi / 2)
def band(x, lo, hi): return sosfilt(butter(2, [lo, hi], 'band', fs=R, output='sos'), x)
def low(x, f): return sosfilt(butter(2, f, 'low', fs=R, output='sos'), x)
def tt(d): return np.arange(int(d * R)) / R
def env(t, a, d): return np.minimum(t / a, 1) * np.exp(-np.maximum(t - a, 0) / d)
def smooth_noise(n, f): return low(rng.standard_normal(n + R), f)[R:]
def bell(f, d=.9, bright=1.0):
    t = tt(d * 3); x = 0
    for r, a, k in ((1, 1, 1), (2.0, .35, .7), (2.76, .5 * bright, .45), (5.40, .25 * bright, .22), (8.93, .10 * bright, .12)): x = x + a * np.sin(2 * np.pi * f * r * t) * np.exp(-t / (d * k))
    return x * np.minimum(t / .002, 1)
def sleigh(g=1.0):   # one shake of a strap of little bells
    t = tt(.35); x = np.zeros(len(t))
    for _ in range(11):
        f = rng.uniform(3300, 7800); i = int(rng.uniform(0, .035) * R); s = np.sin(2 * np.pi * f * t + rng.uniform(0, 6)) * np.exp(-t / rng.uniform(.03, .10)); x[i:] += s[:len(s) - i] * rng.uniform(.4, 1)
    return x * .05 * g
def res(x, f, bw):
    r = np.exp(-np.pi * bw / R); a = [1, -2 * r * np.cos(2 * np.pi * f / R), r * r]; return lfilter([sum(a)], a, x)
def ho(f0, d, seed):
    """One "ho": breath, then a deep voiced 'o' through a big man's vocal tract."""
    r = np.random.default_rng(seed); n = int(d * R); t = np.arange(n) / R; u = t / d
    f = f0 * (1.10 - .26 * u + .05 * np.sin(np.pi * u)) * (1 + .010 * np.sin(2 * np.pi * 5.6 * t) + .006 * low(r.standard_normal(n), 40) * 20)
    ph = np.cumsum(f / R); p = ph % 1; op = .62   # Rosenberg-style glottal pulse, differentiated
    g = np.where(p < op * .7, .5 * (1 - np.cos(np.pi * p / (op * .7))), np.where(p < op, np.cos(np.pi / 2 * (p - op * .7) / (op * .3)), 0)); v = np.diff(g, prepend=0) * 60
    v *= 1 + .12 * np.sin(np.pi * ph)            # a little gravel
    ve = np.clip((t - .055) / .05, 0, 1) * np.clip((d - t) / (.42 * d), 0, 1) ** 1.2
    br = r.standard_normal(n) * (np.clip(t / .02, 0, 1) * np.exp(-np.maximum(t - .06, 0) / .035) * .55 + .035 * ve)
    x = v * ve + br; y = 0
    for F, B, A in ((455, 75, 1.0), (800, 95, .62), (2380, 150, .085), (3150, 210, .05)): y = y + A * res(x, F, B) * (R / (np.pi * B)) ** .5 * .05
    y = y + .5 * res(v * ve, 120, 90) * .8
    return y / np.abs(y).max()
# --- soot and scraping, somebody large in the chimney
t = tt(3.9); a = np.clip((t - .35) / .5, 0, 1) * np.clip((3.75 - t) / .3, 0, 1)
put(low(rng.standard_normal(len(t)), 75) * a * (.6 + .4 * np.sin(t * 9)) * 2.2, 0, .5)
put(band(rng.standard_normal(len(t)), 500, 2600) * a * np.clip(smooth_noise(len(t), 7) * 60, 0, 1) * .10, 0, .45)
for k in range(9): put(band(rng.standard_normal(int(.25 * R)), 90, 420) * env(tt(.25), .004, .05) * 1.0, 2.5 + k * .118, .35 + .3 * (k & 1), .55)   # boots kicking brick
for k in range(70): put(band(rng.standard_normal(900), 1800, 7000) * np.exp(-np.arange(900) / 130) * rng.uniform(.02, .09), rng.uniform(.5, 4.0), rng.random())      # grit landing
# --- drop and thump
t = tt(.45); put(band(rng.standard_normal(len(t)), 250, 1500) * (t / .45) ** 2 * .35, 3.69, .5)
t = tt(.8); put(np.sin(2 * np.pi * (48 * t + 9 * (1 - np.exp(-t * 18)))) * np.exp(-t / .16) * .95 + low(rng.standard_normal(len(t)), 260) * np.exp(-t / .07) * 1.6, 4.11, .5)
for k in range(3): put(sleigh(1.6 - k * .4), 4.12 + k * .09, .5)
t = tt(1.4); put(band(rng.standard_normal(len(t)), 300, 2500) * env(t, .05, .35) * .10, 4.15, .5)
for k in range(6): put(band(rng.standard_normal(int(.16 * R)), 180, 1100) * env(tt(.16), .003, .028) * .42, 4.80 + k * .165, .35 + .3 * (k & 1))   # dusting off
# --- ho, ho, ho
for k, (f, d) in enumerate(((128, .47), (120, .47), (111, .62))): put(ho(f, d, k), 6.55 + k * .62, .5, .85)
# --- a music box plays Jingle Bells while he waves and leaves the presents
E5, G5, C5, D5, F5 = 659.26, 783.99, 523.25, 587.33, 698.46; q = .235; tb = 8.75
mel = [(E5, 1), (E5, 1), (E5, 2), (E5, 1), (E5, 1), (E5, 2), (E5, 1), (G5, 1), (C5, 1.5), (D5, .5), (E5, 4), (F5, 1), (F5, 1), (F5, 1.5), (F5, .5), (F5, 1), (E5, 1), (E5, 1), (E5, .5), (E5, .5), (G5, 1), (G5, 1), (F5, 1), (D5, 1), (C5, 4)]
b = 0
for f, l in mel: put(bell(f * 2, .55, .5), tb + b * q, .56, .085); put(bell(f, .6, .3), tb + b * q, .44, .05); b += l
for k in range(int(b)): put(sleigh(.75 if k % 2 == 0 else .4), tb + k * q, .4 + .2 * (k & 1))
for bar, root in enumerate((261.63, 261.63, 261.63, 261.63, 349.23, 261.63, 196.0, 261.63)):
    for o in (0, 2): put(bell(root * (1 if o == 0 else 1.5), .7, .1), tb + (bar * 4 + o) * q, .5, .045)
# --- presents, wink, up the chimney
for k in range(3):
    t0 = 12.2 + k * .33
    for j, s in enumerate((0, 4, 7, 12, 16, 19)): put(bell(1046.5 * 2 ** ((s + k * 2) / 12), .35), t0 + j * .032, .62 + .05 * k, .05)
    put(band(rng.standard_normal(int(.2 * R)), 200, 900) * env(tt(.2), .003, .03) * .35, t0 + .05, .68)
put(bell(2637, .5), 14.10, .55, .09)
t = tt(1.3); w = rng.standard_normal(len(t)); x = np.zeros(len(t))
for k in range(13): c = 260 * 1.32 ** k; x += band(w, c * .85, c * 1.18) * np.exp(-((t - .06 - k * .055) / .10) ** 2)
put(x * .85, 15.78, .5)
for k in range(26): put(bell(1318.5 * 2 ** (rng.choice([0, 2, 4, 7, 9, 12, 14, 16, 19]) / 12), .4), 15.95 + k * .055, .3 + .4 * rng.random(), .045 * (1 - k / 32))
for k in range(5): put(sleigh(1.3 - k * .22), 16.0 + k * .16, .5)
put(ho(122, .40, 8), 16.75, .5, .10); put(ho(115, .40, 9), 17.22, .5, .075); put(ho(108, .55, 10), 17.70, .5, .055)          # far away, over the roof
t = tt(1.8); put((low(rng.standard_normal(len(t)), 170) * 1.8 + band(rng.standard_normal(len(t)), 200, 900) * .22) * env(t, .22, .42), 17.75, .5)   # the fire catches again
# --- the room: a few soft reflections
wet = np.zeros_like(out)
for d, g in ((.019, .22), (.031, .17), (.047, .13), (.071, .09), (.103, .06), (.139, .04)):
    n = int(d * R); wet[n:, 0] += out[:-n, 1] * g; wet[n:, 1] += out[:-n, 0] * g
out += sosfilt(butter(1, 3500, 'low', fs=R, output='sos'), wet, axis=0)
out = np.tanh(out * 1.05); out *= .89 / np.abs(out).max(); n = int(.25 * R); out[-n:] *= np.linspace(1, 0, n)[:, None]
with wave.open(sys.argv[1], 'wb') as f: f.setnchannels(2); f.setsampwidth(2); f.setframerate(R); f.writeframes((out * 32767).astype('<i2').tobytes())
