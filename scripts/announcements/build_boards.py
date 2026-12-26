#!/usr/bin/env python3
"""Records the pieces the station boards' announcements are joined from: src/main/resources/assets/borderlink/sounds/pa/<language>/*.ogg

    python3 scripts/announcements/build_boards.py --models <folder with the three Piper voices>    # needs piper-tts, numpy, ffmpeg
    python3 scripts/announcements/build_boards.py --check                                          # every piece is there, right length and format

Only missing or changed pieces are recorded (--all: everything). Voices, licences and attribution: docs/assets/station-board-voices.md
"""
import argparse
import concurrent.futures
import json
import os
import re
import struct
import subprocess
import sys
import unicodedata

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
A = os.path.join(ROOT, "src", "main", "resources", "assets", "borderlink")
SR = 22050
EN = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split()
FR = "zéro un deux trois quatre cinq six sept huit neuf dix onze douze treize quatorze quinze seize dix-sept dix-huit dix-neuf".split()
DE = "null eins zwei drei vier fünf sechs sieben acht neun zehn elf zwölf dreizehn vierzehn fünfzehn sechzehn siebzehn achtzehn neunzehn".split()

LETTERS = {      # written out as words: a voice given a single character often adds noise after it
    "en": "ay bee see dee ee eff gee aitch eye jay kay ell em en oh pea queue are ess tea you vee double-you ex why zed".split(),
    "fr": [c.upper() + "." for c in "abcdefghijklmnopqrstuvwxyz"],
    "de": "Ah Beh Zeh Deh Eh Eff Geh Hah Ih Jott Kah Ell Emm Enn Oh Peh Kuh Err Ess Teh Uh Vau Weh Ix Ypsilon Zett".split(),
}

# Said first and cut off again: a voice that starts cold swallows the first consonant of a short piece ("vier" becomes "hier").
LEAD = {"en": ["Attention, ", "Announcement: "], "fr": ["Annonce : ", "Attention, "], "de": ["Ansage: ", "Nun ja, ", "Hallo: "]}


def number(lang, n):
    t, u = divmod(n, 10)
    if lang == "en":
        return EN[n] if n < 20 else ["twenty", "thirty", "forty", "fifty"][t - 2] + (" " + EN[u] if u else "")
    if lang == "fr":
        return FR[n] if n < 20 else ["vingt", "trente", "quarante", "cinquante"][t - 2] + (" et un" if u == 1 else "-" + FR[u] if u else "")
    return DE[n] if n < 20 else ("" if not u else ("ein" if u == 1 else DE[u]) + "und") + ["zwanzig", "dreißig", "vierzig", "fünfzig"][t - 2]


def hour(lang, h):
    if lang == "en":
        return "zero zero" if h == 0 else "oh " + EN[h] if h < 10 else number(lang, h)
    if lang == "fr":
        return ("une" if h == 1 else "vingt et une" if h == 21 else number(lang, h)) + (" heure" if h < 2 else " heures")
    return ("ein" if h == 1 else number(lang, h)) + " Uhr"


def minute(lang, m):
    if lang == "en":
        return "hundred" if m == 0 else "oh " + EN[m] if m < 10 else number(lang, m)
    return re.sub(r"\bun$", "une", number(lang, m)) if lang == "fr" else number(lang, m)


def slug(s):                                   # BoardPhrases.slug
    s = "".join(c for c in unicodedata.normalize("NFD", s.replace("ß", "ss")) if not unicodedata.combining(c)).lower()
    return re.sub(r"[^a-z0-9]+", "_", s).strip("_")


def pieces(lang, conf):
    """id -> what the voice reads."""
    phrases = json.load(open(os.path.join(A, "pa", lang + ".json"), encoding="utf-8"))
    out = {k: v for k, v in phrases.items()}
    out.update({f"n{n}": number(lang, n) for n in range(41)})
    out.update({f"h{h}": hour(lang, h) for h in range(24)})
    out.update({f"m{m}": minute(lang, m) for m in range(0 if lang == "en" else 1, 60)})
    out.update({"letter_" + c: LETTERS[lang][i] for i, c in enumerate("abcdefghijklmnopqrstuvwxyz")})
    for p in conf["places"][lang]:
        name, _, said = p.partition("=")
        out["place_" + slug(name)] = said or name
    return out


def encode(pcm, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ac", "1", "-ar", str(SR), "-i", "-", "-fflags", "+bitexact", "-flags:a", "+bitexact",
                    "-c:a", "libvorbis", "-q:a", "3", path], input=pcm, check=True)


def record(lang, models, conf, todo):
    import io
    import warnings
    import wave
    import numpy as np
    warnings.simplefilter("ignore", DeprecationWarning)
    from piper import PiperVoice, SynthesisConfig
    voice = PiperVoice.load(os.path.join(models, conf["voices"][lang][0] + ".onnx"))
    cfg = SynthesisConfig(length_scale=1.08, noise_scale=0.4, noise_w_scale=0.5)
    missed = 0
    for pid, text in todo.items():
        said = text if text[-1] in ".!?" else text + ("," if pid.endswith(("_a", "_b", "_arr")) or pid in ("to", "from") else ".")
        for lead in LEAD[lang] + [""]:                                                      # the first lead-in that leaves a clear pause to cut at
            raw = io.BytesIO()
            with wave.open(raw, "wb") as w:
                voice.synthesize_wav(lead + said, w, syn_config=cfg)
            raw.seek(0)
            out = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", "-", "-af", "highpass=f=90,lowpass=f=9000,acompressor=threshold=-19dB:ratio=2.4:attack=10:release=140",
                                  "-ac", "1", "-ar", str(SR), "-f", "f32le", "-"], input=raw.read(), capture_output=True, check=True).stdout
            x = np.concatenate([np.zeros(int(0.08 * SR)), np.frombuffer(out, dtype="<f4").astype("float64")])
            n = int(0.01 * SR)
            loud = np.nonzero(np.sqrt(np.convolve(x ** 2, np.ones(n) / n, "same")) > 0.006)[0]
            if not lead:
                break
            at = (loud[:-1] - loud[0]) / SR
            cut = np.nonzero((np.diff(loud) > 0.06 * SR) & (at > 0.38) & (at < 1.1))[0]    # after the lead-in, not inside it
            if len(cut) and loud[-1] - loud[cut[0] + 1] > 0.12 * SR:
                loud = loud[cut[0] + 1:]
                break
            missed += 1
        if pid.startswith("letter_"):                                                       # one sound only: the loudest; before or after a pause is noise of the model
            loud = max(np.split(loud, np.nonzero(np.diff(loud) > 0.09 * SR)[0] + 1), key=lambda b: np.sum(x[b[0]:b[-1] + 1] ** 2))
        x = x[max(0, loud[0] - int(0.05 * SR)):loud[-1] + int(0.09 * SR)]
        spoken = np.abs(x) > 0.01
        x = x * 10 ** (-17 / 20) / np.sqrt(np.mean(x[spoken] ** 2))
        x = np.tanh(x / 0.75) * 0.75                                                        # a soft limit at -2.5 dBFS
        fade = int(0.012 * SR)
        x[:fade] *= np.linspace(0, 1, fade)
        x[-fade:] *= np.linspace(1, 0, fade)
        pause = 0.32 if text.endswith(".") and not pid.startswith("letter_") else 0.16 if pid.startswith(("n", "letter_")) and pid not in ("next_a",) else 0.05
        x = np.concatenate([x, np.zeros(int(pause * SR))])
        encode((x * 32767).astype("<i2").tobytes(), os.path.join(A, "sounds", "pa", lang, pid + ".ogg"))
    return lang, len(todo), missed


def chime(lang, conf):
    import build_pack as b
    notes, spacing, timbre = b.CHIMES[conf["voices"][lang][1]][:3]
    buf = b.normalise(b.synth(notes, spacing, timbre)) + [0.0] * int(0.3 * b.SR)
    pcm = struct.pack("<%dh" % len(buf), *[int(v * 32767) for v in buf])
    pcm = subprocess.run(["ffmpeg", "-loglevel", "error", "-f", "s16le", "-ac", "1", "-ar", str(b.SR), "-i", "-", "-ar", str(SR), "-f", "s16le", "-"], input=pcm, capture_output=True, check=True).stdout
    encode(pcm, os.path.join(A, "sounds", "pa", lang, "chime.ogg"))


def probe(path):
    st = json.loads(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=codec_name,channels,sample_rate,duration", "-of", "json", path], capture_output=True, text=True, check=True).stdout)["streams"][0]
    ok = st["codec_name"] == "vorbis" and st["channels"] == 1 and int(st["sample_rate"]) == SR and 0.12 < float(st["duration"]) < 6
    return None if ok else f"{os.path.relpath(path, ROOT)}: {st}"


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--models")
    ap.add_argument("--all", action="store_true")
    ap.add_argument("--only", help="record again the pieces whose id starts with this")
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    conf = json.load(open(os.path.join(ROOT, "scripts", "announcements", "boards.json"), encoding="utf-8"))
    lock = os.path.join(ROOT, "scripts", "announcements", "boards.lock.json")               # what every piece was recorded from
    want = {l: pieces(l, conf) for l in conf["voices"]}
    folder = lambda l: os.path.join(A, "sounds", "pa", l)
    if a.check:
        bad = [] if json.load(open(lock, encoding="utf-8")) == want else ["the recordings are older than the texts: run build_boards.py --models"]
        files = []
        for l, w in want.items():
            have = {f[:-4] for f in os.listdir(folder(l)) if f.endswith(".ogg")}
            bad += [f"{l}: missing {x}" for x in sorted(set(w) | {"chime"}) if x not in have] + [f"{l}: unused {x}" for x in sorted(have - set(w) - {"chime"})]
            files += [os.path.join(folder(l), x + ".ogg") for x in have]
        with concurrent.futures.ThreadPoolExecutor(os.cpu_count()) as ex:
            bad += [r for r in ex.map(probe, files) if r]
        print("\n".join(bad) or f"station board voices OK ({len(files)} pieces)")
        return 1 if bad else 0
    old = json.load(open(lock, encoding="utf-8")) if os.path.exists(lock) and not a.all else {}
    jobs = []
    with concurrent.futures.ProcessPoolExecutor(os.cpu_count()) as ex:
        for l, w in want.items():
            chime(l, conf)
            for f in os.listdir(folder(l)):
                if f.endswith(".ogg") and f[:-4] not in w and f != "chime.ogg":
                    os.remove(os.path.join(folder(l), f))
            todo = {k: v for k, v in w.items() if old.get(l, {}).get(k) != v or a.only and k.startswith(a.only) or not os.path.exists(os.path.join(folder(l), k + ".ogg"))}
            if todo:
                keys, n = sorted(todo), 4
                jobs += [ex.submit(record, l, a.models, conf, {k: todo[k] for k in keys[i::n]}) for i in range(min(n, len(keys)))]
        for j in jobs:
            print("recorded %s: %d (%d lead-ins without a pause)" % j.result(), flush=True)
    json.dump(want, open(lock, "w", encoding="utf-8"), ensure_ascii=False, indent=1, sort_keys=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
