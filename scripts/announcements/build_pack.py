#!/usr/bin/env python3
"""Builds resourcepacks/borderlink-announcements: seven original national chimes (synthesised here, no samples, no operator jingles).

    python3 scripts/announcements/build_pack.py          # synthesise + encode (needs ffmpeg with libvorbis)
    python3 scripts/announcements/build_pack.py --check  # validate the committed pack (no encoding)

Only the compressed .ogg runtime clips are committed; this script is the editable source of the sounds. Spoken announcements are NOT
generated: no licensed or consented voice is available to this project, so the scripts are shipped as text (voice-scripts.json) for
recording and the pack's manifest marks them pending. Voice-over files, once recorded, are added to sounds.json and manifest.json.
"""
import json, math, os, struct, subprocess, sys, tempfile, wave

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "resourcepacks", "borderlink-announcements")
NS = "borderlink_announce"
SR = 44100
HZ = {"D5": 587.33, "F5": 698.46, "A5": 880.00, "G4": 392.00, "E5": 659.26, "G5": 783.99, "A4": 440.00, "C5": 523.25,
      "F4": 349.23, "B4": 493.88}

# country: (notes, spacing seconds, timbre, display name). Proposed original sequences from the design handoff; not any operator's sound.
CHIMES = {
    "fr": (["D5", "F5", "A5"], 0.20, "bell", "France"),
    "gb": (["G4", "D5"], 0.30, "mellow", "United Kingdom"),
    "de": (["E5", "G5", "E5"], 0.17, "clean", "Germany"),
    "at": (["A4", "C5", "E5"], 0.22, "mallet", "Austria"),
    "be": (["F4", "A4"], 0.28, "round", "Belgium"),
    "ie": (["D5", "A4"], 0.26, "pluck", "Ireland"),
    "lu": (["G4", "B4", "E5"], 0.21, "clear", "Luxembourg"),
}
# partial ratios/amplitudes and decay time constant per timbre
TIMBRE = {
    "bell":   ([(1, 1.0), (2.0, 0.30), (2.76, 0.14), (5.4, 0.05)], 0.34),
    "mellow": ([(1, 1.0), (2.0, 0.18), (3.0, 0.05)], 0.42),
    "clean":  ([(1, 1.0), (2.0, 0.22), (3.0, 0.08)], 0.22),
    "mallet": ([(1, 1.0), (2.0, 0.25), (4.0, 0.10), (6.0, 0.03)], 0.30),
    "round":  ([(1, 1.0), (2.0, 0.12), (3.0, 0.04)], 0.40),
    "pluck":  ([(1, 1.0), (2.0, 0.40), (3.0, 0.20), (4.0, 0.08)], 0.16),
    "clear":  ([(1, 1.0), (2.0, 0.20), (3.0, 0.10)], 0.30),
}
TOTAL = 1.0           # seconds, inside the 0.6-1.1 s window of the brief
TARGET_RMS_DB = -21.0  # equal perceived level across countries (RMS over the clip)
PEAK_LIMIT_DB = -3.0   # well under the brief's -1 dBFS


def synth(notes, spacing, timbre):
    parts, tau = TIMBRE[timbre]
    n = int(TOTAL * SR)
    buf = [0.0] * n
    for i, name in enumerate(notes):
        f0, start = HZ[name], int(i * spacing * SR)
        for k in range(start, n):
            t = (k - start) / SR
            env = min(1.0, t / 0.006) * math.exp(-t / tau)      # 6 ms attack, exponential decay
            if t > 0.05 and env < 1e-4:
                break
            buf[k] += env * sum(a * math.sin(2 * math.pi * f0 * r * t) for r, a in parts) / sum(a for _, a in parts)
    fade = int(0.04 * SR)                                        # end on silence: no click
    for k in range(fade):
        buf[n - 1 - k] *= k / fade
    return buf


def normalise(buf):
    rms = math.sqrt(sum(x * x for x in buf) / len(buf))
    gain = 10 ** (TARGET_RMS_DB / 20) / rms
    out = [x * gain for x in buf]
    peak = max(abs(x) for x in out)
    limit = 10 ** (PEAK_LIMIT_DB / 20)
    if peak > limit:
        out = [x * limit / peak for x in out]
    return out


def write_wav(path, buf):
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, x)) * 32767)) for x in buf))


def build():
    snd = os.path.join(ROOT, "assets", NS, "sounds", "chime")
    os.makedirs(snd, exist_ok=True)
    manifest = []
    with tempfile.TemporaryDirectory() as tmp:
        for cc, (notes, spacing, timbre, name) in CHIMES.items():
            buf = normalise(synth(notes, spacing, timbre))
            wav = os.path.join(tmp, cc + ".wav")
            write_wav(wav, buf)
            ogg = os.path.join(snd, cc + ".ogg")
            subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-ac", "1", "-ar", str(SR), "-fflags", "+bitexact", "-flags:a", "+bitexact", "-c:a", "libvorbis", "-q:a", "4", ogg], check=True)
            manifest.append(entry(cc, name, notes, timbre, buf))
    write_json_files(manifest)


def entry(cc, name, notes, timbre, buf):
    peak = max(abs(x) for x in buf)
    rms = math.sqrt(sum(x * x for x in buf) / len(buf))
    return {"id": f"{NS}:chime.{cc}", "file": f"assets/{NS}/sounds/chime/{cc}.ogg", "country": name, "cue": "international_service_chime",
            "notes": notes, "timbre": timbre, "duration_s": round(len(buf) / SR, 2), "peak_dbfs": round(20 * math.log10(peak), 1),
            "rms_dbfs": round(20 * math.log10(rms), 1), "format": "ogg vorbis mono 44.1 kHz",
            "provenance": "Original synthesis by scripts/announcements/build_pack.py (additive sine partials, exponential decay). No samples, no recorded or imitated operator jingle. Licence: not chosen (maintainers)."}


def write_json_files(manifest):
    base = os.path.join(ROOT, "assets", NS)
    sounds = {f"chime.{cc}": {"subtitle": f"subtitles.{NS}.chime.{cc}", "sounds": [{"name": f"{NS}:chime/{cc}", "stream": False}]} for cc in CHIMES}
    json.dump(sounds, open(os.path.join(base, "sounds.json"), "w"), indent=2); open(os.path.join(base, "sounds.json"), "a").write("\n")
    lang = {f"subtitles.{NS}.chime.{cc}": f"{CHIMES[cc][3]} station chime" for cc in CHIMES}
    os.makedirs(os.path.join(base, "lang"), exist_ok=True)
    json.dump(lang, open(os.path.join(base, "lang", "en_us.json"), "w"), indent=2, ensure_ascii=False); open(os.path.join(base, "lang", "en_us.json"), "a").write("\n")
    json.dump({"pack": {"pack_format": 15, "description": "BorderLink national station chimes (optional)"}}, open(os.path.join(ROOT, "pack.mcmeta"), "w"), indent=2)
    open(os.path.join(ROOT, "pack.mcmeta"), "a").write("\n")
    json.dump({"clips": manifest, "voice": "pending: see voice-scripts.json (no licensed or consented voice recordings are included)"}, open(os.path.join(ROOT, "manifest.json"), "w"), indent=2, ensure_ascii=False)
    open(os.path.join(ROOT, "manifest.json"), "a").write("\n")


def decode(path):
    """Decodes an Ogg to mono 16-bit PCM with ffmpeg and returns (samples, sample_rate, channels) from ffprobe."""
    probe = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=codec_name,channels,sample_rate", "-of", "json", path], capture_output=True, text=True, check=True)
    st = json.loads(probe.stdout)["streams"][0]
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-f", "s16le", "-ac", "1", "-"], capture_output=True, check=True).stdout
    return struct.unpack("<%dh" % (len(raw) // 2), raw), int(st["sample_rate"]), int(st["channels"]), st["codec_name"]


def check():
    """Validates the committed pack from the audio files themselves (ffmpeg/ffprobe are required; nothing is trusted from the manifest)."""
    import hashlib
    problems = []
    for tool in ("ffmpeg", "ffprobe"):
        if subprocess.run(["which", tool], capture_output=True).returncode != 0:
            print("FAIL: " + tool + " is required for the pack check"); return 1
    man = json.load(open(os.path.join(ROOT, "manifest.json"), encoding="utf-8"))
    snds = json.load(open(os.path.join(ROOT, "assets", NS, "sounds.json"), encoding="utf-8"))
    if json.load(open(os.path.join(ROOT, "pack.mcmeta")))["pack"]["pack_format"] != 15:
        problems.append("pack_format must be 15 for Minecraft 1.20.1")
    expected = {f"{NS}:chime.{cc}" for cc in CHIMES}
    ids = [c["id"] for c in man["clips"]]
    if len(ids) != len(set(ids)) or set(ids) != expected: problems.append(f"manifest ids must be exactly {sorted(expected)}, got {sorted(ids)}")
    if set(snds) != {i.split(":", 1)[1] for i in expected}: problems.append("sounds.json events must be exactly the seven chimes: " + str(sorted(snds)))
    levels, hashes = [], set()
    for event, body in snds.items():
        for entry in body["sounds"]:
            ns, _, rel = entry["name"].partition(":")
            path = os.path.join(ROOT, "assets", ns, "sounds", rel + ".ogg")
            if ns != NS or not os.path.isfile(path): problems.append(f"sounds.json event {event} points to a missing file: {entry['name']}"); continue
            data = open(path, "rb").read()
            if data[:4] != b"OggS": problems.append(path + " is not Ogg"); continue
            hashes.add(hashlib.sha256(data).hexdigest())
            pcm, rate, ch, codec = decode(path)
            dur = len(pcm) / rate
            peak = 20 * math.log10(max(1, max(abs(x) for x in pcm)) / 32768)
            rms = 20 * math.log10(max(1e-9, math.sqrt(sum(x * x for x in pcm) / len(pcm))) / 32768)
            levels.append(rms)
            if codec != "vorbis" or ch != 1 or rate not in (44100, 48000): problems.append(f"{path}: {codec} {ch}ch {rate} Hz (need mono Vorbis 44.1/48 kHz)")
            if not 0.6 <= dur <= 1.1: problems.append(f"{path}: decoded duration {dur:.2f}s outside 0.6-1.1 s")
            if peak > -1.0: problems.append(f"{path}: decoded peak {peak:.1f} dBFS above -1 dBFS")
            m = next((c for c in man["clips"] if c["id"] == f"{NS}:{event}"), None)
            if m and (abs(m["peak_dbfs"] - peak) > 0.6 or abs(m["rms_dbfs"] - rms) > 0.6): problems.append(f"{path}: manifest levels disagree with the decoded audio")
    if len(hashes) != len(CHIMES): problems.append("the seven chime files are not all distinct")
    if levels and max(levels) - min(levels) > 1.0: problems.append("decoded clips differ in level by more than 1 dB")
    for p in problems: print("FAIL:", p)
    print("announcement pack OK" if not problems else f"{len(problems)} problem(s)")
    return 1 if problems else 0


if __name__ == "__main__":
    if "--check" in sys.argv: sys.exit(check())
    build(); sys.exit(check())
