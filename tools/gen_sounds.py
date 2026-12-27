#!/usr/bin/env python3
"""
Erzeugt alle eigenen Klaenge der Mod "Einer zu viel" rechnerisch (keine Aufnahmen, keine fremden Samples).

Stimmen entstehen aus einer kleinen Formantsynthese: Eine Quelle (Stimmlippen oder Atemrauschen) laeuft durch
Resonanzen, die sich wie ein Mund bewegen. Holz entsteht aus gedaempften Eigenschwingungen, die von einem
Schlag oder von Haftreibung angeregt werden.

Aufruf:  python3 tools/gen_sounds.py            braucht numpy, scipy und ffmpeg (libvorbis)
"""
import os
import subprocess
import sys
import tempfile
import wave

import numpy as np
from scipy.signal import butter, fftconvolve, lfilter, sosfilt

SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "einerzuviel", "sounds")


# ---------------------------------------------------------------- Grundlagen

def seconds(t):
    return int(round(t * SR))


def noise(n, rng):
    return rng.standard_normal(n)


def band(x, lo, hi, order=2):
    return sosfilt(butter(order, [lo, min(hi, SR * 0.49)], "bandpass", fs=SR, output="sos"), x)


def low(x, f, order=2):
    return sosfilt(butter(order, f, "lowpass", fs=SR, output="sos"), x)


def high(x, f, order=2):
    return sosfilt(butter(order, f, "highpass", fs=SR, output="sos"), x)


def smooth(t):
    t = np.clip(t, 0, 1)
    return t * t * (3 - 2 * t)


def curve(n, points):
    """Weiche Kurve durch (Sekunde, Wert)."""
    t = np.arange(n) / SR
    out = np.full(n, float(points[0][1]))
    for (t0, v0), (t1, v1) in zip(points, points[1:]):
        m = (t >= t0) & (t < t1)
        out[m] = v0 + (v1 - v0) * smooth((t[m] - t0) / max(1e-9, t1 - t0))
    out[t >= points[-1][0]] = points[-1][1]
    return out


def wander(n, rate, rng):
    """Langsam schwankender Zufallswert um 0, Streuung etwa 1."""
    k = max(4, int(n / SR * rate) + 4)
    pts = rng.standard_normal(k)
    x = np.linspace(0, k - 3.001, n)
    i = x.astype(int)
    f = x - i
    a, b, c, d = pts[i], pts[np.minimum(i + 1, k - 1)], pts[np.minimum(i + 2, k - 1)], pts[np.minimum(i + 3, k - 1)]
    return 0.5 * (2 * b + (c - a) * f + (2 * a - 5 * b + 4 * c - d) * f ** 2 + (3 * b - a - 3 * c + d) * f ** 3)


def fade(x, a, b):
    n = len(x)
    a, b = min(seconds(a), n // 2), min(seconds(b), n // 2)
    e = np.ones(n)
    e[:a] = smooth(np.linspace(0, 1, a))
    e[n - b:] = smooth(np.linspace(1, 0, b))
    return x * (e if x.ndim == 1 else e[:, None])


def level(x, peak=0.9, drive=1.0):
    """Auf Spitzenpegel bringen, optional mit weicher Saettigung fuer mehr Dichte."""
    x = x / (np.max(np.abs(x)) + 1e-12)
    if drive > 1:
        x = np.tanh(x * drive) / np.tanh(drive)
    return x * peak


def resonator(x, freq, width, block=48):
    """Resonanz mit beweglicher Frequenz (Klatt). freq und width: Zahl oder Verlauf."""
    n = len(x)
    freq = np.broadcast_to(np.asarray(freq, float), n)
    width = np.broadcast_to(np.asarray(width, float), n)
    out = np.empty(n)
    zi = np.zeros(2)
    for s in range(0, n, block):
        e = min(n, s + block)
        f, w = freq[(s + e) // 2 if (s + e) // 2 < n else n - 1], width[s]
        c = -np.exp(-2 * np.pi * w / SR)
        b = 2 * np.exp(-np.pi * w / SR) * np.cos(2 * np.pi * f / SR)
        out[s:e], zi = lfilter([1 - b - c], [1, -b, -c], x[s:e], zi=zi)
    return out


def room(x, seconds_long, brightness, wet, rng, size=0.02, channels=1):
    """Nachhall aus abklingendem Rauschen mit einzelnen fruehen Reflexionen."""
    n = seconds(seconds_long)
    t = np.arange(n) / SR
    parts = []
    for _ in range(channels):
        ir = noise(n, rng) * np.exp(-6.9 * t / seconds_long)
        ir *= smooth(t / size)
        ir = low(ir, brightness, 1)
        for _ in range(7):
            k = rng.integers(seconds(0.004), seconds(0.06))
            ir[k] += rng.uniform(-1, 1) * 9 * np.exp(-k / SR * 14)
        ir /= np.sqrt(np.sum(ir ** 2))
        tail = fftconvolve(x, ir)
        dry = np.concatenate([x, np.zeros(len(tail) - len(x))])
        parts.append(dry * (1 - wet) + tail * wet)
    return parts[0] if channels == 1 else np.stack(parts, 1)


# ---------------------------------------------------------------- Mund

# Resonanzen F1 bis F4 in Hertz
VOWEL = {
    "a": (760, 1260, 2550, 3500), "e": (430, 2050, 2700, 3600), "i": (300, 2230, 3050, 3700),
    "o": (440, 820, 2400, 3350), "u": (330, 760, 2300, 3300), "y": (310, 1720, 2250, 3350),
    "q": (500, 1500, 2500, 3500), "E": (590, 1800, 2600, 3550),
}
# Mitlaute: Ort der Resonanzen, Rauschband, Rauschstaerke, Oeffnung, Dauer
SOUND = {
    "s": ((320, 1700, 2600, 3600), (4700, 9500), 1.0, 0.02, 0.115),
    "S": ((330, 1800, 2400, 3400), (2100, 6200), 1.0, 0.03, 0.125),
    "C": ((320, 2100, 2900, 3700), (2900, 6800), 0.62, 0.05, 0.100),
    "x": ((500, 1250, 2400, 3400), (1000, 3200), 0.60, 0.08, 0.105),
    "f": ((330, 1150, 2350, 3400), (1500, 9000), 0.30, 0.03, 0.095),
    "h": ((560, 1500, 2550, 3500), (900, 4500), 0.25, 0.60, 0.075),
    "t": ((340, 1800, 2700, 3600), (3200, 8000), 1.1, 0.00, 0.085),
    "k": ((330, 1700, 2300, 3400), (1500, 4200), 1.0, 0.00, 0.095),
    "m": ((260, 1050, 2200, 3200), None, 0, 0.26, 0.080),
    "n": ((270, 1500, 2500, 3400), None, 0, 0.28, 0.070),
    "l": ((350, 1250, 2700, 3500), None, 0, 0.45, 0.065),
    "v": ((320, 950, 2300, 3300), (1500, 7000), 0.12, 0.30, 0.070),
    "R": ((470, 1150, 2300, 3300), (900, 2600), 0.20, 0.40, 0.070),
}


def speak(text, rng, pace=1.0, voiced=True, pitch=95.0, melody=None, stretch_last=1.6):
    """
    Spricht eine Lautfolge. '.' ist eine kurze Pause.

    @return Signal vor dem Raumklang
    """
    segs = []
    t = 0.05
    letters = list(text)
    for i, c in enumerate(letters):
        if c == ".":
            t += 0.16 * pace * rng.uniform(0.8, 1.3)
            segs.append((t, None, None, 0, 0, 0))
            continue
        if c in VOWEL:
            d = 0.105 * pace * rng.uniform(0.82, 1.25)
            if i >= len(letters) - 2 or letters[i + 1] == ".":
                d *= stretch_last
            segs.append((t + d * 0.5, VOWEL[c], None, 0, 1.0, d))
        else:
            f, b, fr, op, d = SOUND[c]
            d *= pace * rng.uniform(0.85, 1.2)
            segs.append((t + d * 0.5, f, b, fr, op, d))
        t += d
    n = seconds(t + 0.22)
    pts = [s for s in segs if s[1]]
    formants = []
    for k in range(4):
        shift = 1.0 if voiced else (1.16, 1.06, 1.03, 1.01)[k]
        p = [(s[0], s[1][k] * shift * rng.uniform(0.965, 1.035)) for s in pts]
        formants.append(curve(n, [(0, p[0][1])] + p + [(t + 0.2, p[-1][1])]))
    opening = np.zeros(n)
    fricative = np.zeros(n)
    x = np.arange(n) / SR
    for mid, f, b, fr, op, d in segs:
        if f is None:
            continue
        w = d * 0.5 + 0.022
        shape = np.clip(1 - np.abs(x - mid) / w, 0, 1) ** 0.55
        opening = np.maximum(opening, op * shape)
        if b:
            if op == 0:  # Verschlusslaut: Stille, dann ein kurzer Knall
                burst = np.where(x >= mid + d * 0.16, np.exp(-(x - mid - d * 0.16) * 95), 0)
                fricative += band(noise(n, rng), *b) * fr * burst * 1.5
            else:
                fricative += band(noise(n, rng), *b) * fr * shape
    opening = low(opening, 28, 1)

    if voiced:
        base = pitch * (melody(x / x[-1]) if melody else 1.0) * (1 + 0.018 * wander(n, 5, rng) + 0.006 * wander(n, 28, rng))
        phase = np.cumsum(base) / SR
        frac = phase % 1.0
        # Rosenberg-Puls: Stimmlippen gehen langsam auf und schnell zu
        opened, closed = 0.42, 0.17
        flow = np.where(frac < opened, 0.5 * (1 - np.cos(np.pi * frac / opened)),
                        np.where(frac < opened + closed, np.cos(np.pi * (frac - opened) / (2 * closed)), 0))
        src = np.diff(flow, prepend=0) * 32
        shimmer = 1 + 0.10 * rng.standard_normal(int(phase[-1]) + 2)
        src *= shimmer[phase.astype(int)]
        src += noise(n, rng) * (0.02 + 0.09 * flow)
        gains, widths = (1.0, 0.62, 0.34, 0.2), (75, 105, 150, 220)
    else:
        src = noise(n, rng) * 0.5
        gains, widths = (0.34, 1.0, 0.85, 0.6), (190, 170, 210, 300)
    mouth = sum(g * resonator(src, f, w) for g, f, w in zip(gains, formants, widths))
    mouth /= np.max(np.abs(mouth)) + 1e-9
    out = mouth * opening ** 0.9 * (1 + 0.14 * wander(n, 7, rng))
    f_level = 0.05 if voiced else 0.44
    return out + fricative * f_level


def silence(t):
    return np.zeros(seconds(t))


# ---------------------------------------------------------------- Die einzelnen Klaenge

def stimme(i, rng):
    """Jemand uebt hinter Stein denselben Satz zweimal, mit falscher Betonung."""
    text, pitch = [("haltonimRa", 92), ("vomaluntEna", 84), ("ikvanRimena", 97), ("tumaloveRan", 88)][i]
    up = lambda u: 1.10 - 0.22 * u + 0.10 * np.sin(np.pi * np.clip(u * 1.4, 0, 1))
    wrong = lambda u: 0.92 + 0.26 * smooth((u - 0.45) / 0.5) - 0.06 * np.sin(5 * u)
    a = speak(text, rng, 1.32, True, pitch, up)
    b = speak(text, rng, 1.55, True, pitch * 0.96, wrong)
    x = np.concatenate([a, silence(rng.uniform(0.35, 0.7)), b * 0.85])
    x = low(x, 1150, 2)
    x = room(x, 1.25, 1100, 0.26, rng, 0.03)
    x = x[:seconds(4.6)]
    return fade(level(high(x, 85), 0.92, 1.7), 0.03, 0.9)


def fluestern(i, rng):
    """Dicht am Ohr, fast ein Wort. Verstehen kann man es nicht."""
    text = ["haSunt.iCtaRe", "vastux.haniS", "SlafsnoC.tuax", "hEtniCt.umaset", "iCkentaS.uSt"][i]
    x = speak(text, rng, 1.06, False)
    breath = band(noise(len(x), rng), 400, 5200, 1) * curve(len(x), [(0, 0), (0.12, 1), (len(x) / SR - 0.2, 0.7), (len(x) / SR, 0)])
    x = x + breath * 0.012
    x = x + 0.25 * low(x, 420, 1)
    x = room(x, 0.28, 4200, 0.13, rng)
    return fade(level(high(x, 130), 0.86, 1.5), 0.01, 0.12)


def atem(i, rng):
    """Ein Atemzug durch den Mund: hell hinein, kurze Pause, dunkel und etwas zittrig hinaus."""
    into, hold, out = [(1.05, 0.22, 1.55), (1.25, 0.30, 1.35), (0.90, 0.16, 1.75), (1.15, 0.35, 1.45)][i]
    total = into + hold + out + 0.15
    n = seconds(total)
    src = noise(n, rng)
    a = curve(n, [(0, 0), (into * 0.35, 0.55), (into * 0.72, 0.85), (into + 0.04, 0), (into + hold, 0),
                  (into + hold + 0.16, 1.5), (into + hold + out * 0.45, 0.85), (into + hold + out, 0), (total, 0)])
    f1 = curve(n, [(0, 520), (into, 700), (into + hold, 640), (total, 430)])
    f2 = curve(n, [(0, 1500), (into, 1950), (into + hold, 1350), (total, 1050)])
    f3 = curve(n, [(0, 2700), (into, 3050), (into + hold, 2500), (total, 2300)])
    inhale = curve(n, [(0, 1), (into, 1), (into + hold, 0), (total, 0)])
    x = 0.55 * resonator(src, f1, 260) + (0.75 + 0.5 * inhale) * resonator(src, f2, 330) + (0.25 + 0.7 * inhale) * resonator(src, f3, 480)
    x += 0.10 * band(src, 4200, 8500) * inhale
    tremble = 1 + (0.05 + 0.13 * (1 - inhale)) * wander(n, 19, rng)
    x = x * a * tremble
    # kaum hoerbares Loesen der Lippen
    k = seconds(0.03)
    click = band(noise(seconds(0.012), rng) * np.exp(-np.linspace(0, 6, seconds(0.012))), 1200, 4200)
    x[k:k + len(click)] += click * np.max(np.abs(x)) * 0.25
    x = room(x, 0.2, 3500, 0.08, rng)[:n]
    return fade(level(high(x, 110), 0.85, 1.35), 0.01, 0.12)


def modes(exc, freqs, decays, gains):
    out = np.zeros(len(exc))
    for f, d, g in zip(freqs, decays, gains):
        out += g * resonator(exc, f, 1 / (np.pi * d), block=4096)
    return out


def klopfen(i, rng):
    """Ein Knoechel auf einer schweren Holztuer."""
    n = seconds(0.75)
    exc = np.zeros(n)
    k = seconds(0.004)
    exc[:k] = np.hanning(k * 2)[:k] * (1 + 0.35 * noise(k, rng))
    second = seconds(rng.uniform(0.006, 0.011))
    exc[second:second + k] += 0.3 * np.hanning(k)
    scale = [1.0, 0.96, 1.05, 0.985][i]
    f = np.array([92, 158, 233, 327, 448, 612, 835, 1130, 1580]) * scale * rng.uniform(0.985, 1.015, 9)
    d = np.array([.030, .038, .036, .031, .026, .020, .015, .011, .007])
    g = np.array([.45, .80, 1.0, .98, .85, .68, .52, .36, .22])
    x = modes(exc, f, d, g)
    x /= np.max(np.abs(x))
    contact = band(noise(n, rng), 700, 3400) * np.exp(-np.arange(n) / SR * 420)
    x += 0.09 * contact / np.max(np.abs(contact))
    x = room(x, 0.42, 1800, 0.16, rng, 0.006)[:n]
    return fade(level(high(x, 55), 0.95, 1.5), 0.0005, 0.25)


def grain_pulses(n, rate, jitter, rng):
    """Einzelne Rucke: So klingt Haftreibung (Dielen, Fingernaegel)."""
    out = np.zeros(n)
    t = 0.0
    while True:
        r = rate[min(n - 1, int(t * SR))]
        t += max(0.0015, (1 + jitter * rng.standard_normal()) / r)
        k = int(t * SR)
        if k >= n - 40:
            return out
        w = rng.integers(8, 26)
        out[k:k + w] += np.hanning(w) * rng.uniform(0.45, 1.0)


def kratzen(i, rng):
    """Zwei bis vier Zuege mit den Naegeln ueber Holz."""
    strokes = [2, 3, 3, 4][i]
    parts = []
    for s in range(strokes):
        d = rng.uniform(0.17, 0.42)
        n = seconds(d)
        push = curve(n, [(0, 0), (d * 0.18, 1), (d * 0.7, 0.75), (d, 0)])
        nails = np.zeros(n)
        for _ in range(3):  # mehrere Naegel, jeder etwas versetzt
            rate = rng.uniform(120, 210) * curve(n, [(0, 0.7), (d * 0.4, 1.15), (d, 0.6)])
            p = grain_pulses(n, rate, 0.45, rng)
            f = rng.uniform(1500, 2500) * curve(n, [(0, 0.85), (d, 1.22)])
            nails += resonator(p, f, 240) + 0.55 * resonator(p, f * 1.63, 420)
        rub = band(noise(n, rng), 900, 5200) * (0.5 + 0.5 * np.abs(wander(n, 60, rng)))
        body = modes(nails, [212, 334, 505], [.02, .016, .012], [1, .8, .6])
        x = nails / np.max(np.abs(nails)) + 0.35 * rub / np.max(np.abs(rub)) + 0.55 * body / np.max(np.abs(body))
        parts += [x * push * rng.uniform(0.6, 1.0), silence(rng.uniform(0.05, 0.19))]
    x = np.concatenate(parts + [silence(0.25)])
    x = low(x, 4300, 1)
    x = room(x, 0.35, 1900, 0.2, rng, 0.008)
    return fade(level(high(x, 140), 0.88, 1.6), 0.004, 0.15)


def knarren(i, rng):
    """Eine Diele gibt langsam nach."""
    d = [0.95, 1.25, 0.75, 1.1][i]
    n = seconds(d)
    shape = [[(0, 30), (d * .35, 74), (d * .7, 58), (d, 26)],
             [(0, 22), (d * .5, 52), (d * .85, 92), (d, 60)],
             [(0, 62), (d * .3, 88), (d, 30)],
             [(0, 26), (d * .25, 58), (d * .55, 38), (d * .8, 70), (d, 24)]][i]
    rate = curve(n, shape) * (1 + 0.10 * wander(n, 9, rng))
    p = grain_pulses(n, rate, 0.10, rng)
    tension = 0.92 + 0.16 * (rate / np.max(rate))
    x = np.zeros(n)
    for f, w, g in [(286, 42, .8), (471, 55, 1.0), (742, 70, .85), (1130, 95, .6), (1720, 150, .34), (2640, 230, .16)]:
        x += g * resonator(p, f * rng.uniform(0.94, 1.06) * tension, w)
    x *= curve(n, [(0, 0), (d * .12, .8), (d * .5, 1), (d * .85, .7), (d, 0)])
    x += 0.04 * np.max(np.abs(x)) * band(noise(n, rng), 300, 2200) * curve(n, [(0, 0), (d * .4, 1), (d, 0)])
    x = room(np.concatenate([x, silence(0.25)]), 0.45, 2200, 0.2, rng, 0.008)
    return fade(level(high(x, 120), 0.85, 1.5), 0.004, 0.2)


def rascheln(i, rng):
    """Laub, durch das kurz jemand streift."""
    d = [0.8, 1.05, 0.65, 0.95][i]
    n = seconds(d + 0.15)
    x = np.zeros(n)
    for _ in range(int(150 * d)):
        t = np.clip(rng.beta(1.7, 2.4), 0, 1) * d
        w = seconds(rng.uniform(0.003, 0.020))
        k = seconds(t)
        if k + w >= n:
            continue
        c = rng.uniform(1800, 7600)
        g = band(noise(w + 64, rng), c * 0.72, c * 1.35, 1)[64:] * np.hanning(w) ** 0.6
        x[k:k + w] += g * rng.uniform(0.15, 1.0) ** 2
    cloth = band(noise(n, rng), 260, 1100, 1) * curve(n, [(0, 0), (d * .3, 1), (d * .75, .35), (d, 0)])
    x = x / np.max(np.abs(x)) + 0.16 * cloth / np.max(np.abs(cloth))
    x = low(x, 7800, 1)
    return fade(level(high(x, 180), 0.8, 1.6), 0.003, 0.1)


def druck(i, rng):
    """Als wuerde der Luftdruck fallen. Mehr gespuert als gehoert."""
    d = 8.0
    n = seconds(d)
    t = np.arange(n) / SR
    swell = curve(n, [(0, 0), (2.8, 1), (4.6, .8), (d, 0)])
    out = []
    for c in range(2):
        f = 43 * (1 + 0.012 * wander(n, 0.8, rng))
        ph = 2 * np.pi * np.cumsum(f) / SR
        tone = np.sin(ph) + 0.55 * np.sin(2 * ph + 0.4) + 0.30 * np.sin(3.02 * ph) + 0.12 * np.sin(4.97 * ph)
        rumble = low(noise(n, rng), 130, 2)
        x = tone * (0.75 + 0.25 * np.sin(2 * np.pi * 0.33 * t + c * 1.3)) + 1.2 * rumble / np.max(np.abs(rumble))
        out.append(x * swell)
    x = np.stack(out, 1)
    return fade(level(x, 0.8, 1.2), 0.3, 1.2)


def aussetzer(i, rng):
    """Sechs Sekunden Dunkelheit: Sog, Schlag, Herz, fremde Stimme, dann der erste eigene Atemzug."""
    n = seconds(6.0)
    both = np.zeros((n, 2))

    def put(x, at, gain, pan=0.0):
        k = seconds(at)
        x = x[: n - k]
        if x.ndim == 1:
            x = np.stack([x * np.sqrt((1 - pan) / 2), x * np.sqrt((1 + pan) / 2)], 1)
        both[k:k + len(x)] += x * gain

    m = seconds(0.75)
    for pan in (-0.8, 0.8):
        rush = noise(m, rng) * np.linspace(0, 1, m) ** 2.6
        rush = resonator(rush, np.linspace(1500, 180, m), 420)
        put(rush / np.max(np.abs(rush)), 0.0, 0.55, pan)
    k = seconds(1.4)
    t = np.arange(k) / SR
    thud = np.sin(2 * np.pi * np.cumsum(34 + 34 * np.exp(-t * 9)) / SR) * np.exp(-t * 3.4)
    thud += 0.35 * low(noise(k, rng), 240, 2) * np.exp(-t * 16)
    put(thud, 0.70, 1.0)
    drone_n = seconds(3.9)
    drone = low(noise(drone_n, rng), 95, 2)
    drone = drone / np.max(np.abs(drone)) * curve(drone_n, [(0, 0), (0.9, 1), (2.6, .8), (3.9, 0)])
    put(drone, 0.9, 0.34)
    beat_n = seconds(0.32)
    t = np.arange(beat_n) / SR
    beat = np.sin(2 * np.pi * np.cumsum(38 + 26 * np.exp(-t * 30)) / SR) * np.exp(-t * 13) * smooth(t / 0.008)
    beat += 0.2 * np.sin(2 * np.pi * 118 * t) * np.exp(-t * 26)
    for b in (1.55, 2.62, 3.66, 4.74):
        put(beat, b, 0.62)
        put(beat, b + 0.29, 0.42)
    far = speak("inamalotnah", rng, 1.7, True, 78, None)[::-1]
    far = room(low(far, 520, 2), 2.0, 600, 0.85, rng, 0.05, channels=2)
    far /= np.max(np.abs(far))
    put(far, 1.7, 0.20)
    gasp_n = seconds(0.95)
    gasp = noise(gasp_n, rng) * curve(gasp_n, [(0, 0), (.55, 1), (.8, .5), (.95, 0)])
    gasp = 0.6 * resonator(gasp, np.linspace(600, 850, gasp_n), 260) + resonator(gasp, np.linspace(1500, 2300, gasp_n), 340)
    put(gasp / np.max(np.abs(gasp)), 4.15, 0.24)
    return fade(level(high(both.T, 24, 1).T, 0.9, 1.4), 0.01, 0.5)


SOUNDS = {
    "stimme": (stimme, 4), "fluestern": (fluestern, 5), "atem": (atem, 4), "klopfen": (klopfen, 4),
    "kratzen": (kratzen, 4), "knarren": (knarren, 4), "rascheln": (rascheln, 4), "druck": (druck, 1),
    "aussetzer": (aussetzer, 1),
}


def write(path, x):
    if x.ndim == 1:
        x = x[:, None]
    pcm = (np.clip(x, -1, 1) * 32767).astype("<i2")
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f:
        name = f.name
    with wave.open(name, "wb") as w:
        w.setnchannels(x.shape[1])
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", name, "-map_metadata", "-1", "-fflags", "+bitexact",
                    "-c:a", "libvorbis", "-q:a", "5", path], check=True)
    os.unlink(name)


def main():
    only = set(sys.argv[1:])
    os.makedirs(OUT, exist_ok=True)
    for name, (make, count) in SOUNDS.items():
        if only and name not in only:
            continue
        for i in range(count):
            rng = np.random.default_rng([sum(map(ord, name)), i, 7])
            x = make(i, rng)
            write(os.path.join(OUT, f"{name}{i + 1}.ogg"), x)
            peak, rms = np.max(np.abs(x)), np.sqrt(np.mean(x ** 2))
            print(f"{name}{i + 1}: {len(x) / SR:.2f} s, Spitze {peak:.2f}, RMS {20 * np.log10(rms):.1f} dB")


if __name__ == "__main__":
    main()
