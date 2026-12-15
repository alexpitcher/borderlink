#!/usr/bin/env python3
"""Builds and validates resourcepacks/borderlink-announcements:
- Seven original national chimes (synthesised from additive sine partials; no samples, no operator jingles).
- Twenty-one multilingual spoken station announcements (7 cues x EN/FR/DE) from voice-scripts.json using open-licensed Piper neural
  voices (en_GB-cori-high Public Domain, fr_FR-siwis-medium CC-BY-4.0, de_DE-kerstin-medium CC0-1.0), preceded by the national chime,
  filtered for station-PA clarity and normalised to -21.0 dBFS RMS (< -2.5 dBFS peak).

    python3 scripts/announcements/build_pack.py --piper /path/to/piper --models /path/to/models   # synthesise chimes + voice + encode
    python3 scripts/announcements/build_pack.py --check                                            # validate committed pack (ffmpeg/ffprobe only)
"""
import argparse, hashlib, json, math, os, struct, subprocess, sys, tempfile, wave

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "resourcepacks", "borderlink-announcements")
NS = "borderlink_announce"
SR = 44100
HZ = {"D5": 587.33, "F5": 698.46, "A5": 880.00, "G4": 392.00, "E5": 659.26, "G5": 783.99, "A4": 440.00, "C5": 523.25,
      "F4": 349.23, "B4": 493.88}

CHIMES = {
    "fr": (["D5", "F5", "A5"], 0.20, "bell", "France"),
    "gb": (["G4", "D5"], 0.30, "mellow", "United Kingdom"),
    "de": (["E5", "G5", "E5"], 0.17, "clean", "Germany"),
    "at": (["A4", "C5", "E5"], 0.22, "mallet", "Austria"),
    "be": (["F4", "A4"], 0.28, "round", "Belgium"),
    "ie": (["D5", "A4"], 0.26, "pluck", "Ireland"),
    "lu": (["G4", "B4", "E5"], 0.21, "clear", "Luxembourg"),
}
TIMBRE = {
    "bell":   ([(1, 1.0), (2.0, 0.30), (2.76, 0.14), (5.4, 0.05)], 0.34),
    "mellow": ([(1, 1.0), (2.0, 0.18), (3.0, 0.05)], 0.42),
    "clean":  ([(1, 1.0), (2.0, 0.22), (3.0, 0.08)], 0.22),
    "mallet": ([(1, 1.0), (2.0, 0.25), (4.0, 0.10), (6.0, 0.03)], 0.30),
    "round":  ([(1, 1.0), (2.0, 0.12), (3.0, 0.04)], 0.40),
    "pluck":  ([(1, 1.0), (2.0, 0.40), (3.0, 0.20), (4.0, 0.08)], 0.16),
    "clear":  ([(1, 1.0), (2.0, 0.20), (3.0, 0.10)], 0.30),
}
TOTAL = 1.0
TARGET_RMS_DB = -21.0
PEAK_LIMIT_DB = -2.5


def synth(notes, spacing, timbre):
    parts, tau = TIMBRE[timbre]
    n = int(TOTAL * SR)
    buf = [0.0] * n
    for i, name in enumerate(notes):
        f0, start = HZ[name], int(i * spacing * SR)
        for k in range(start, n):
            t = (k - start) / SR
            env = min(1.0, t / 0.006) * math.exp(-t / tau)
            if t > 0.05 and env < 1e-4:
                break
            buf[k] += env * sum(a * math.sin(2 * math.pi * f0 * r * t) for r, a in parts) / sum(a for _, a in parts)
    fade = int(0.04 * SR)
    for k in range(fade):
        buf[n - 1 - k] *= k / fade
    return buf


def normalise(buf):
    rms = math.sqrt(sum(x * x for x in buf) / max(1, len(buf)))
    gain = 10 ** (TARGET_RMS_DB / 20) / max(1e-9, rms)
    limit = 10 ** (PEAK_LIMIT_DB / 20)
    shaped = []
    for x in buf:
        v = x * gain
        if abs(v) > limit * 0.82:
            sign = 1.0 if v >= 0 else -1.0
            excess = abs(v) - limit * 0.82
            v = sign * (limit * 0.82 + (limit * 0.18) * math.tanh(excess / (limit * 0.18)))
        shaped.append(v)
    rms2 = math.sqrt(sum(x * x for x in shaped) / max(1, len(shaped)))
    adj = 10 ** (TARGET_RMS_DB / 20) / max(1e-9, rms2)
    out = [max(-limit, min(limit, x * adj)) for x in shaped]
    return out


def write_wav(path, buf):
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(struct.pack("<%dh" % len(buf), *[int(max(-1.0, min(1.0, x)) * 32767) for x in buf]))


HAVE_LIBVORBIS = "libvorbis" in subprocess.run(["ffmpeg", "-hide_banner", "-encoders"], capture_output=True, text=True).stdout


def encode_ogg(wav_path, ogg_path, buf):
    os.makedirs(os.path.dirname(ogg_path), exist_ok=True)
    if HAVE_LIBVORBIS:
        subprocess.run([
            "ffmpeg", "-y", "-loglevel", "error", "-i", wav_path,
            "-ac", "1", "-ar", str(SR),
            "-fflags", "+bitexact", "-flags:a", "+bitexact",
            "-c:a", "libvorbis", "-q:a", "4", ogg_path,
        ], check=True)
    else:
        import numpy as np
        import soundfile
        soundfile.write(ogg_path, np.asarray(buf, dtype="float32"), SR, format="OGG", subtype="VORBIS")


def decode(path):
    probe = subprocess.run([
        "ffprobe", "-v", "error", "-select_streams", "a:0",
        "-show_entries", "stream=codec_name,channels,sample_rate", "-of", "json", path,
    ], capture_output=True, text=True, check=True)
    st = json.loads(probe.stdout)["streams"][0]
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-f", "s16le", "-ac", "1", "-"], capture_output=True, check=True).stdout
    return struct.unpack("<%dh" % (len(raw) // 2), raw), int(st["sample_rate"]), int(st["channels"]), st["codec_name"]


def measured_levels(ogg_path):
    pcm, rate, _, _ = decode(ogg_path)
    dur = round(len(pcm) / rate, 2)
    peak = round(20 * math.log10(max(1, max(abs(x) for x in pcm)) / 32768.0), 1)
    rms = round(20 * math.log10(max(1e-9, math.sqrt(sum(x * x for x in pcm) / len(pcm))) / 32768.0), 1)
    return dur, peak, rms


def synth_voice_buf(piper_bin, model_path, text, chime_buf, tmp_dir, tag):
    raw_wav = os.path.join(tmp_dir, f"{tag}_raw.wav")
    eq_wav = os.path.join(tmp_dir, f"{tag}_eq.wav")
    subprocess.run(
        [piper_bin, "-m", model_path, "-f", raw_wav, "--length-scale", "1.05", "--sentence-silence", "0.32"],
        input=(text + "\n").encode("utf-8"),
        check=True,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    subprocess.run([
        "ffmpeg", "-y", "-loglevel", "error", "-i", raw_wav,
        "-af", "highpass=f=115,lowpass=f=7600,acompressor=threshold=-19dB:ratio=2.4:attack=10:release=140",
        "-ac", "1", "-ar", str(SR), "-f", "s16le", eq_wav,
    ], check=True)
    pcm_bytes = open(eq_wav, "rb").read()
    speech = [s / 32768.0 for s in struct.unpack("<%dh" % (len(pcm_bytes) // 2), pcm_bytes)]
    thr = 0.008
    i0 = next((i for i, v in enumerate(speech) if abs(v) > thr), 0)
    i1 = next((len(speech) - i for i, v in enumerate(reversed(speech)) if abs(v) > thr), len(speech))
    speech = speech[max(0, i0 - int(0.03 * SR)):min(len(speech), i1 + int(0.08 * SR))]
    fade = min(int(0.04 * SR), len(speech) // 4)
    for k in range(fade):
        speech[-1 - k] *= k / fade
    gap = [0.0] * int(0.30 * SR)
    tail = [0.0] * int(0.12 * SR)
    combined = normalise(chime_buf + gap + speech + tail)
    return combined


def build(piper_bin, models_dir):
    vs = json.load(open(os.path.join(ROOT, "voice-scripts.json"), encoding="utf-8"))
    chime_dir = os.path.join(ROOT, "assets", NS, "sounds", "chime")
    os.makedirs(chime_dir, exist_ok=True)
    manifest = []
    chime_bufs = {}

    with tempfile.TemporaryDirectory() as tmp:
        for cc, (notes, spacing, timbre, name) in CHIMES.items():
            buf = normalise(synth(notes, spacing, timbre))
            chime_bufs[cc] = buf
            wav = os.path.join(tmp, f"chime_{cc}.wav")
            ogg = os.path.join(chime_dir, f"{cc}.ogg")
            if not os.path.isfile(ogg):
                write_wav(wav, buf)
                encode_ogg(wav, ogg, buf)
            dur, peak, rms = measured_levels(ogg)
            manifest.append({
                "id": f"{NS}:chime.{cc}",
                "file": f"assets/{NS}/sounds/chime/{cc}.ogg",
                "kind": "chime",
                "country": name,
                "cue": "international_service_chime",
                "notes": notes,
                "timbre": timbre,
                "duration_s": dur,
                "peak_dbfs": peak,
                "rms_dbfs": rms,
                "format": "ogg vorbis mono 44.1 kHz",
                "provenance": "Original synthesis by scripts/announcements/build_pack.py (additive sine partials, exponential decay). MIT.",
            })

        voices = vs["voices"]
        for clip in vs["clips"]:
            cid = clip["id"]
            for lang in ("en", "fr", "de"):
                vmeta = voices[lang]
                model_path = os.path.join(models_dir, f"{vmeta['model']}.onnx")
                if not os.path.isfile(model_path):
                    raise SystemExit(f"Missing Piper voice model: {model_path}")
                buf = synth_voice_buf(piper_bin, model_path, clip["scripts"][lang], chime_bufs[vmeta["chime"]], tmp, f"{cid}_{lang}")
                wav = os.path.join(tmp, f"{cid}_{lang}.wav")
                ogg = os.path.join(ROOT, "assets", NS, "sounds", "voice", lang, f"{cid}.ogg")
                write_wav(wav, buf)
                encode_ogg(wav, ogg, buf)
                dur, peak, rms = measured_levels(ogg)
                manifest.append({
                    "id": f"{NS}:voice.{lang}.{cid}",
                    "file": f"assets/{NS}/sounds/voice/{lang}/{cid}.ogg",
                    "kind": "voice",
                    "locale": lang,
                    "cue": cid,
                    "voice_model": vmeta["model"],
                    "voice_license": vmeta["license"],
                    "duration_s": dur,
                    "peak_dbfs": peak,
                    "rms_dbfs": rms,
                    "format": "ogg vorbis mono 44.1 kHz",
                    "provenance": f"Chime ({vmeta['chime']}) + Piper TTS {vmeta['model']} ({vmeta['license']}, {vmeta['source_url']}); see PROVENANCE.md.",
                })

    write_json_files(vs, manifest)


def write_json_files(vs, manifest):
    base = os.path.join(ROOT, "assets", NS)
    sounds = {}
    for cc in CHIMES:
        sounds[f"chime.{cc}"] = {
            "subtitle": f"subtitles.{NS}.chime.{cc}",
            "sounds": [{"name": f"{NS}:chime/{cc}", "stream": False}],
        }
    for clip in vs["clips"]:
        cid = clip["id"]
        for lang in ("en", "fr", "de"):
            ev = f"voice.{lang}.{cid}"
            sounds[ev] = {
                "subtitle": f"subtitles.{NS}.{ev}",
                "sounds": [{"name": f"{NS}:voice/{lang}/{cid}", "stream": True}],
            }
    with open(os.path.join(base, "sounds.json"), "w", encoding="utf-8") as fh:
        json.dump(sounds, fh, indent=2, ensure_ascii=False)
        fh.write("\n")

    lang_dir = os.path.join(base, "lang")
    os.makedirs(lang_dir, exist_ok=True)
    chime_labels = {
        "en_us": lambda name: f"{name} station chime",
        "fr_fr": lambda name: f"Carillon de gare ({name})",
        "de_de": lambda name: f"Bahnhofsgong ({name})",
    }
    for loc_file, _ in (("en_us", "en"), ("fr_fr", "fr"), ("de_de", "de")):
        d = {f"subtitles.{NS}.chime.{cc}": chime_labels[loc_file](CHIMES[cc][3]) for cc in CHIMES}
        for clip in vs["clips"]:
            cid = clip["id"]
            for spk in ("en", "fr", "de"):
                d[f"subtitles.{NS}.voice.{spk}.{cid}"] = clip["subtitles"][spk]
        with open(os.path.join(lang_dir, f"{loc_file}.json"), "w", encoding="utf-8") as fh:
            json.dump(d, fh, indent=2, ensure_ascii=False)
            fh.write("\n")

    with open(os.path.join(ROOT, "pack.mcmeta"), "w", encoding="utf-8") as fh:
        json.dump({"pack": {"pack_format": 15, "description": "BorderLink multilingual station chimes & PA announcements"}}, fh, indent=2)
        fh.write("\n")
    with open(os.path.join(ROOT, "manifest.json"), "w", encoding="utf-8") as fh:
        json.dump({
            "clips": manifest,
            "voice": "included: 21 spoken EN/FR/DE clips generated from voice-scripts.json with open-licensed Piper models (see PROVENANCE.md)",
        }, fh, indent=2, ensure_ascii=False)
        fh.write("\n")

    write_jcm_presets(manifest)


PA_PRESETS = (
    ("gbr_dep", "borderlink_pa_dep_gbr", "BorderLink PA — UK International Departures (EN/FR)", "GBR", "departures", ["en", "fr"], 0x101318, 0xFFB838, 0xFF8C24, 0x4CE09B, 0xB8935A),
    ("gbr_arr", "borderlink_pa_arr_gbr", "BorderLink PA — UK International Arrivals (EN/FR)", "GBR", "arrivals", ["en", "fr"], 0x101318, 0xFFB838, 0xFF8C24, 0x4CE09B, 0xB8935A),
    ("fra_dep", "borderlink_pa_dep_fra", "BorderLink PA — France International Departures (FR/EN)", "FRA", "departures", ["fr", "en"], 0x14263C, 0xFFFFFF, 0x7BCFFC, 0x6DD59A, 0xBBCFE5),
    ("fra_arr", "borderlink_pa_arr_fra", "BorderLink PA — France International Arrivals (FR/EN)", "FRA", "arrivals", ["fr", "en"], 0x14263C, 0xFFFFFF, 0x7BCFFC, 0x6DD59A, 0xBBCFE5),
    ("deu_dep", "borderlink_pa_dep_deu", "BorderLink PA — Germany International Departures (DE/EN)", "DEU", "departures", ["de", "en"], 0x1A2B5F, 0xFFFFFF, 0x8BC4FF, 0x7CE0A3, 0xC3D3EE),
    ("deu_arr", "borderlink_pa_arr_deu", "BorderLink PA — Germany International Arrivals (DE/EN)", "DEU", "arrivals", ["de", "en"], 0x1A2B5F, 0xFFFFFF, 0x8BC4FF, 0x7CE0A3, 0xC3D3EE),
)


def write_jcm_presets(manifest):
    clip_ms = {
        f"{c['locale']}.{c['cue']}": int(round(c["duration_s"] * 1000))
        for c in manifest if c.get("kind") == "voice"
    }
    presets_dir = os.path.join(ROOT, "assets", NS, "scripts", "presets")
    os.makedirs(presets_dir, exist_ok=True)
    jcm_entries = []
    for slug, pid, label, code, mode, langs, bg, text_col, accent, live_col, muted in PA_PRESETS:
        js_path = os.path.join(presets_dir, f"{slug}.js")
        with open(js_path, "w", encoding="utf-8") as fh:
            fh.write(f"// {label}. Generated by scripts/announcements/build_pack.py.\n")
            fh.write(f"var BL_CLIP_MS = {json.dumps(clip_ms, sort_keys=True)};\n")
            fh.write(
                f"var BL_PA_PRESET = {{ code: {json.dumps(code)}, mode: {json.dumps(mode)}, langs: {json.dumps(langs)}, "
                f"bg: 0x{bg:06X}, text: 0x{text_col:06X}, accent: 0x{accent:06X}, live: 0x{live_col:06X}, muted: 0x{muted:06X} }};\n"
            )
            fh.write(f'include(Resources.id("{NS}:scripts/pa.js"));\n')
        jcm_entries.append({
            "id": pid,
            "name": label,
            "builtin": False,
            "scriptFiles": [f"{NS}:scripts/presets/{slug}.js"],
            "blacklist": [],
        })
    jcm_dir = os.path.join(ROOT, "assets", "jsblock")
    os.makedirs(jcm_dir, exist_ok=True)
    with open(os.path.join(jcm_dir, "joban_custom_resources.json"), "w", encoding="utf-8") as fh:
        json.dump({"pids_images": jcm_entries}, fh, indent=2, ensure_ascii=False)
        fh.write("\n")


def check():
    problems = []
    for tool in ("ffmpeg", "ffprobe"):
        if subprocess.run(["which", tool], capture_output=True).returncode != 0:
            print("FAIL: " + tool + " is required for the pack check")
            return 1
    vs = json.load(open(os.path.join(ROOT, "voice-scripts.json"), encoding="utf-8"))
    man = json.load(open(os.path.join(ROOT, "manifest.json"), encoding="utf-8"))
    snds = json.load(open(os.path.join(ROOT, "assets", NS, "sounds.json"), encoding="utf-8"))
    if json.load(open(os.path.join(ROOT, "pack.mcmeta"), encoding="utf-8"))["pack"]["pack_format"] != 15:
        problems.append("pack_format must be 15 for Minecraft 1.20.1")

    expected_chimes = {f"{NS}:chime.{cc}" for cc in CHIMES}
    expected_voices = {f"{NS}:voice.{lang}.{c['id']}" for c in vs["clips"] for lang in ("en", "fr", "de")}
    expected = expected_chimes | expected_voices

    ids = [c["id"] for c in man["clips"]]
    if len(ids) != len(set(ids)) or set(ids) != expected:
        problems.append(f"manifest ids mismatch: expected {len(expected)} unique ids, got {len(ids)}")
    if set(snds) != {i.split(":", 1)[1] for i in expected}:
        problems.append("sounds.json events do not match manifest ids")

    levels, hashes = [], set()
    for event, body in snds.items():
        is_chime = event.startswith("chime.")
        for entry in body["sounds"]:
            ns, _, rel = entry["name"].partition(":")
            path = os.path.join(ROOT, "assets", ns, "sounds", rel + ".ogg")
            if ns != NS or not os.path.isfile(path):
                problems.append(f"sounds.json event {event} points to missing file: {entry['name']}")
                continue
            data = open(path, "rb").read()
            if data[:4] != b"OggS":
                problems.append(path + " is not Ogg")
                continue
            hashes.add(hashlib.sha256(data).hexdigest())
            pcm, rate, ch, codec = decode(path)
            dur = len(pcm) / rate
            peak = 20 * math.log10(max(1, max(abs(x) for x in pcm)) / 32768.0)
            rms = 20 * math.log10(max(1e-9, math.sqrt(sum(x * x for x in pcm) / len(pcm))) / 32768.0)
            levels.append(rms)
            if codec != "vorbis" or ch != 1 or rate not in (44100, 48000):
                problems.append(f"{path}: {codec} {ch}ch {rate} Hz (need mono Vorbis 44.1/48 kHz)")
            if is_chime and not (0.6 <= dur <= 1.1):
                problems.append(f"{path}: chime duration {dur:.2f}s outside 0.6-1.1 s")
            if not is_chime and not (3.5 <= dur <= 18.0):
                problems.append(f"{path}: spoken duration {dur:.2f}s outside 3.5-18.0 s")
            if peak > -1.0:
                problems.append(f"{path}: decoded peak {peak:.1f} dBFS above -1 dBFS")
            m = next((c for c in man["clips"] if c["id"] == f"{NS}:{event}"), None)
            if m and (abs(m["peak_dbfs"] - peak) > 0.6 or abs(m["rms_dbfs"] - rms) > 0.6):
                problems.append(f"{path}: manifest levels disagree with decoded audio ({peak:.1f}/{rms:.1f})")

    if len(hashes) != len(expected):
        problems.append(f"audio files are not all distinct ({len(hashes)} unique hashes for {len(expected)} events)")
    if levels and max(levels) - min(levels) > 1.5:
        problems.append(f"decoded clips differ in RMS level by {max(levels) - min(levels):.2f} dB (> 1.5 dB)")

    jcm_path = os.path.join(ROOT, "assets", "jsblock", "joban_custom_resources.json")
    pa_js_path = os.path.join(ROOT, "assets", NS, "scripts", "pa.js")
    if not os.path.isfile(jcm_path) or not os.path.isfile(pa_js_path):
        problems.append("missing JCM station PA resources (joban_custom_resources.json or scripts/pa.js)")
    else:
        jcm = json.load(open(jcm_path, encoding="utf-8"))
        pids_imgs = jcm.get("pids_images", [])
        if len(pids_imgs) != len(PA_PRESETS):
            problems.append(f"expected {len(PA_PRESETS)} JCM PA presets, found {len(pids_imgs)}")
        for entry in pids_imgs:
            for sf in entry.get("scriptFiles", []):
                ns, _, rel = sf.partition(":")
                if not os.path.isfile(os.path.join(ROOT, "assets", ns, rel)):
                    problems.append(f"missing JCM PA preset script: {sf}")
    for p in problems:
        print("FAIL:", p)
    print(f"announcement pack OK ({len(expected)} clips validated)" if not problems else f"{len(problems)} problem(s)")
    return 1 if problems else 0


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--piper", default="/tmp/bl83_tts/bin/piper")
    ap.add_argument("--models", default="/tmp/bl83_models")
    args = ap.parse_args()
    if args.check:
        sys.exit(check())
    build(args.piper, args.models)
    sys.exit(check())
