#!/usr/bin/env python3
"""Synthesises BorderLink's original equipment sounds from scratch (numpy only; no samples, no third-party audio).

Deterministic: fixed seed, fixed maths, so re-running reproduces the same WAVs. WAVs are written to a scratch dir and encoded to
Ogg Vorbis (mono, 44.1 kHz) with ffmpeg into src/main/resources/assets/borderlink/sounds/. Run: python3 scripts/author/sounds.py [name ...]
(no names = all; name only the new ones to leave already shipped files byte-identical across encoder versions)

  scan_ack      ~0.11 s  two quick high sine ticks (reader accepted the passport)
  approved      ~0.38 s  soft rising two-note chime (clearance granted)
  refused       ~0.42 s  two low descending muted tones (not cleared)
  door_motor    ~0.55 s  filtered-noise whirr with a short pitch glide (door travel; played once per door movement)
  welcome       ~1.30 s  three-note soft bell figure (national arrival welcome, played only to the person who just entered)
  stamp         ~0.22 s  staffed booth: a rubber stamp landing on a desk (dull thump plus a short paper tick)
  paper_slide   ~0.30 s  staffed booth: a passport sliding across the tray (soft band-limited noise swish)
  scanner_chirp ~0.16 s  staffed booth: the officer's document scanner reading the data page (two quick mid ticks, softer than the gate's)
  security_alarm ~0.95 s security alarm: one cycle of a restrained two-tone electronic transport-terminal warning (650 Hz then 900 Hz, soft harmonics, lowpassed)
"""
import os, subprocess, sys, wave
import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "borderlink", "sounds")
rng = np.random.default_rng(20240917)
HAVE_LIBVORBIS = "libvorbis" in subprocess.run(["ffmpeg", "-hide_banner", "-encoders"], capture_output=True, text=True).stdout


def t(d): return np.arange(int(SR * d)) / SR
def env(n, a, r):
    e = np.ones(n); na, nr = int(SR * a), int(SR * r)
    e[:na] = np.linspace(0, 1, na) ** 1.5
    e[-nr:] *= np.linspace(1, 0, nr) ** 2
    return e
def sine(f, d, a=0.004, r=0.05, harm=()):
    x = t(d); y = np.sin(2 * np.pi * f * x)
    for k, g in harm: y += g * np.sin(2 * np.pi * f * k * x)
    return y * env(len(x), a, r)
def bell(f, d):  # inharmonic partials with exponential decay: a soft struck-glass tone
    x = t(d); y = np.zeros_like(x)
    for k, g, dec in ((1, 1.0, 5.0), (2.76, 0.35, 8.0), (5.40, 0.12, 12.0)):
        y += g * np.sin(2 * np.pi * f * k * x) * np.exp(-dec * x)
    return y * env(len(x), 0.002, 0.03)
def lowpass(y, c):
    out = np.zeros_like(y); a = np.exp(-2 * np.pi * c / SR); s = 0.0
    for i, v in enumerate(y): s = a * s + (1 - a) * v; out[i] = s
    return out
def place(parts):
    n = max(int(SR * off) + len(p) for off, p in parts); y = np.zeros(n)
    for off, p in parts: y[int(SR * off):int(SR * off) + len(p)] += p
    return y
def norm(y, peak): return y / np.max(np.abs(y)) * peak

def scan_ack(): return norm(place([(0, sine(2093, 0.05, 0.002, 0.02)), (0.055, sine(2793, 0.055, 0.002, 0.03))]), 0.5)
def approved(): return norm(place([(0, bell(880, 0.25)), (0.12, bell(1318.5, 0.26))]), 0.55)
def refused():
    a = lowpass(sine(196, 0.2, 0.004, 0.05, ((2, 0.5), (3, 0.3))), 900)
    b = lowpass(sine(146.8, 0.24, 0.004, 0.08, ((2, 0.5), (3, 0.3))), 800)
    return norm(place([(0, a), (0.17, b)]), 0.55)
def door_motor():
    d = 0.55; x = t(d)
    f = 70 + 40 * np.sin(np.pi * x / d) ** 0.7
    ph = 2 * np.pi * np.cumsum(f) / SR
    y = np.sin(ph) + 0.5 * np.sin(2 * ph) + 0.25 * np.sin(3 * ph)
    y += 0.5 * lowpass(rng.standard_normal(len(x)), 1400)
    y *= 0.5 + 0.5 * np.sin(2 * np.pi * 22 * x) ** 2 * 0.4
    return norm(lowpass(y, 2400) * env(len(x), 0.05, 0.14), 0.45)
def welcome():
    return norm(place([(0, bell(659.3, 0.9)), (0.28, bell(830.6, 0.9)), (0.56, bell(987.8, 0.75))]), 0.5)

def stamp():
    x = t(0.22)
    thump = np.sin(2 * np.pi * (95 + 60 * np.exp(-40 * x)) * x) * np.exp(-26 * x)
    body = lowpass(rng.standard_normal(len(x)), 700) * np.exp(-30 * x) * 0.8
    tick = np.zeros(len(x)); n = int(SR * 0.012)
    tick[:n] = lowpass(rng.standard_normal(n), 5200) * np.linspace(1, 0, n) ** 2 * 0.35
    return norm(thump + body + tick, 0.6)
def paper_slide():
    d = 0.30; x = t(d)
    n = rng.standard_normal(len(x))
    y = lowpass(lowpass(n, 3200), 3200) - lowpass(n, 600)  # keep a ~0.6-3 kHz paper swish, drop rumble and fizz
    y *= np.sin(np.pi * x / d) ** 1.6 * (0.7 + 0.3 * np.sin(2 * np.pi * 31 * x))
    return norm(y, 0.4)
def scanner_chirp():
    return norm(place([(0, sine(1760, 0.045, 0.003, 0.02)), (0.075, sine(1760, 0.07, 0.003, 0.04))]), 0.35)

def security_alarm():
    def tone(f): return lowpass(sine(f, 0.30, 0.008, 0.04, ((2, 0.18), (3, 0.08))), 2600)
    return norm(place([(0, tone(650)), (0.35, tone(900)), (0.95, np.zeros(1))]), 0.6)

SOUNDS = {"scan_ack": scan_ack, "approved": approved, "refused": refused, "door_motor": door_motor, "welcome": welcome,
          "stamp": stamp, "paper_slide": paper_slide, "scanner_chirp": scanner_chirp, "security_alarm": security_alarm}

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    import tempfile
    with tempfile.TemporaryDirectory() as tmp:
        only = sys.argv[1:]
        for name, fn in SOUNDS.items():
            if only and name not in only: continue
            y = fn(); wav = os.path.join(tmp, name + ".wav")
            with wave.open(wav, "wb") as w:
                w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
                w.writeframes((y * 32767).astype("<i2").tobytes())
            ogg = os.path.join(OUT, name + ".ogg")
            if HAVE_LIBVORBIS:
                subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "4", "-ac", "1", ogg], check=True)
            else:  # ffmpeg built without libvorbis: libsndfile (pip install soundfile) writes the same codec
                import soundfile
                soundfile.write(ogg, y.astype("float32"), SR, format="OGG", subtype="VORBIS")
            print(f"{name}: {len(y) / SR * 1000:.0f} ms")
