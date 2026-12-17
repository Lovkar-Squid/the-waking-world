"""The Titan's Void Spear's sounds: converts the source files (mp3 or wav) of a folder into the mod's OGGs.

    python -I tools/sfx/titan_spear.py <folder with the round-1 sources>            (14 files, docs/PLAN-TITAN-SPEAR.md section 4)
    python -I tools/sfx/titan_spear.py --round2 <folder with the round-2 sources>   (20 files, docs/PLAN-TITAN-SPEAR-2.md section 11)
    python -I tools/sfx/titan_spear.py --check                                      (the OGGs, sounds.json, lang and WakingSounds agree)

Each source is named as in the plan's sound table (docs/PLAN-TITAN-SPEAR.md, section 4), with the extension
.mp3 or .wav (hit1, hit2, sweep, charge, ready, throw, flight_loop, impact, rift_open, rift_hum, burst, return,
catch, claim). Round 2 names its files as its ids: wheel_open, wheel_tick, wheel_select, wheel_locked, dash, dash_rift,
dash_snap, shard_fire1..3, shard_hit, chain_throw, chain_hook, chain_pull (a WAV loop), chain_release, slam_lift,
slam_impact, awaken, rite, rite_seal. Every file becomes mono, 44.1 kHz, OGG Vorbis -q:a 4 in
resources/assets/wakingworld/sounds/item/titan_spear/<name>.ogg:

  * mono, because Minecraft only attenuates mono sounds by distance;
  * leading silence of more than 20 ms is trimmed (not for the loops, flight_loop and chain_pull, which are never trimmed);
  * the trailing silence of wheel_tick is cut too (a 0.1 s click in a 0.48 s file), keeping 30 ms;
  * the peak is normalised to -1 dBFS, so the relative levels of the takes live in sounds.json (volume per sound).

Standard library only (so it runs under python -I); needs ffmpeg on the PATH. Anything else in the folder
(credit notes, spare takes) is ignored.
"""
import os
import re
import shutil
import subprocess
import sys

SOURCES = ["hit1", "hit2", "sweep", "charge", "ready", "throw", "flight_loop", "impact", "rift_open", "rift_hum",
           "burst", "return", "catch", "claim"]
SOURCES2 = ["wheel_open", "wheel_tick", "wheel_select", "wheel_locked", "dash", "dash_rift", "dash_snap",
            "shard_fire1", "shard_fire2", "shard_fire3", "shard_hit", "chain_throw", "chain_hook", "chain_pull",
            "chain_release", "slam_lift", "slam_impact", "awaken", "rite", "rite_seal"]
LOOPS = {"flight_loop", "chain_pull"}  # never trimmed: a seamless loop starts exactly where it starts
TAIL_TRIM = {"wheel_tick"}           # a click: its trailing silence goes too (30 ms are kept)
EXTENSIONS = (".mp3", ".wav")
RATE = 44100
PEAK_DB = -1.0                       # the loudest sample ends here, relative to full scale
SILENCE_DB = -50                     # below this the start of a file counts as silence
SILENCE_MIN = 0.02                   # leading silence this long (seconds) or shorter is left alone

REPO = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
OUT = os.path.join(REPO, "resources", "assets", "wakingworld", "sounds", "item", "titan_spear")

FORMAT = f"aformat=sample_rates={RATE}:channel_layouts=mono"


def run(args):
    """ffmpeg's analysis filters print on stderr; returns it, raises with it when ffmpeg fails."""
    p = subprocess.run(["ffmpeg", "-hide_banner", "-nostdin", "-v", "info"] + args,
                       stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, errors="replace")
    if p.returncode != 0:
        raise RuntimeError("ffmpeg failed: " + " ".join(args) + "\n" + p.stderr[-800:])
    return p.stderr


def find_source(folder, name):
    for ext in EXTENSIONS:
        path = os.path.join(folder, name + ext)
        if os.path.isfile(path):
            return path
    return None


def leading_silence(path):
    """Seconds of silence at the very start of the file (0 when it starts with sound)."""
    err = run(["-i", path, "-af", f"{FORMAT},silencedetect=noise={SILENCE_DB}dB:d={SILENCE_MIN}", "-f", "null", "-"])
    start = re.search(r"silence_start: (-?[0-9.e+-]+)", err)
    end = re.search(r"silence_end: ([0-9.e+-]+)", err)
    if start and end and float(start.group(1)) <= 0.001:
        return float(end.group(1))
    return 0.0


def peak_db(path, trim=0.0):
    """The loudest sample of the mono, trimmed signal, in dB relative to full scale."""
    chain = f"atrim=start={trim:.6f},asetpts=PTS-STARTPTS," if trim > 0 else ""
    err = run(["-i", path, "-af", f"{chain}{FORMAT},astats=metadata=0:reset=0", "-f", "null", "-"])
    found = re.findall(r"Peak level dB: (-?[0-9.]+|-inf)", err)
    if not found or found[-1] == "-inf":
        raise RuntimeError(f"{path}: no sound in it")
    return float(found[-1])


def convert(path, name):
    trim = 0.0 if name in LOOPS else leading_silence(path)
    prefix = (f"atrim=start={trim:.6f},asetpts=PTS-STARTPTS," if trim > 0 else "") + FORMAT
    if name in TAIL_TRIM:
        prefix += f",areverse,silenceremove=start_periods=1:start_threshold={SILENCE_DB}dB:start_silence=0.03,areverse"
    out = os.path.join(OUT, name + ".ogg")
    def encode(gain):
        run(["-y", "-i", path, "-vn", "-af", f"{prefix},volume={gain:.3f}dB", "-ar", str(RATE), "-ac", "1",
             "-c:a", "libvorbis", "-q:a", "4", "-fflags", "+bitexact", "-flags:a", "+bitexact", out])
        return peak_db(out)

    # Vorbis overshoots the peak it was given by a couple of dB, and the game clips at full scale: so the file
    # that comes out is measured and the gain corrected, keeping the try whose decoded peak is nearest PEAK_DB.
    gain = PEAK_DB - peak_db(path, trim)
    best = None                                  # (distance from the target, gain)
    for _ in range(8):
        peak = encode(gain)
        if best is None or abs(peak - PEAK_DB) < best[0]:
            best = (abs(peak - PEAK_DB), gain)
        if abs(peak - PEAK_DB) <= 0.15:
            break
        gain += (PEAK_DB - peak) * 0.8
    gain = best[1]
    return trim, gain, encode(gain)


LANG = os.path.join(REPO, "resources", "assets", "wakingworld", "lang", "en_us.json")
SOUNDS_JSON = os.path.join(REPO, "resources", "assets", "wakingworld", "sounds.json")
SOUNDS_JAVA = os.path.join(REPO, "src", "me", "lovkar", "wakingworld", "WakingSounds.java")
NO_SUBTITLE = {"item.titan_spear.wheel_tick"}     # a hover tick on every slice would flood the subtitles


def check():
    """The OGGs, sounds.json, en_us.json and WakingSounds agree for every titan_spear sound. Returns the problems."""
    import json
    bad = []
    with open(SOUNDS_JSON, encoding="utf-8") as f:
        sounds = json.load(f)
    with open(LANG, encoding="utf-8") as f:
        lang = json.load(f)
    with open(SOUNDS_JAVA, encoding="utf-8") as f:
        java = f.read()
    used = set()
    ids = [k for k in sounds if k.startswith("item.titan_spear.")]
    for k in ids:
        e = sounds[k]
        if e.get("category") != "player":
            bad.append(f"{k}: category {e.get('category')!r}, wanted 'player'")
        if not e.get("sounds"):
            bad.append(f"{k}: no sounds")
        for snd in e.get("sounds", []):
            name = snd["name"] if isinstance(snd, dict) else snd
            pre = "wakingworld:item/titan_spear/"
            if not name.startswith(pre):
                bad.append(f"{k}: sound {name} is outside item/titan_spear")
                continue
            used.add(name[len(pre):])
            if not os.path.isfile(os.path.join(OUT, name[len(pre):] + ".ogg")):
                bad.append(f"{k}: {name}.ogg is missing")
            vol = snd.get("volume", 1.0) if isinstance(snd, dict) else 1.0
            if not 0.05 <= vol <= 4.0:
                bad.append(f"{k}: volume {vol} out of range")
        sub = e.get("subtitle")
        if k in NO_SUBTITLE:
            if sub:
                bad.append(f"{k}: should have no subtitle")
        elif not sub:
            bad.append(f"{k}: no subtitle")
        elif sub not in lang:
            bad.append(f"{k}: lang key {sub} is missing")
        if f'sound("{k}")' not in java:
            bad.append(f"{k}: not registered in WakingSounds")
    for fn in sorted(os.listdir(OUT)):
        if fn.endswith(".ogg") and fn[:-4] not in used:
            bad.append(f"{fn}: no sounds.json entry uses it")
    for m in re.findall(r'sound\("(item\.titan_spear\.[a-z0-9_]+)"\)', java):
        if m not in sounds:
            bad.append(f"{m}: registered in WakingSounds but missing from sounds.json")
    for want in SOURCES2:
        if not os.path.isfile(os.path.join(OUT, want + ".ogg")):
            bad.append(f"{want}.ogg is missing (round 2)")
    return bad


def main(argv):
    if argv[1:] == ["--check"]:
        problems = check()
        for p in problems:
            print("FAIL", p)
        if not problems:
            print("ok: sounds.json, the OGGs, en_us.json and WakingSounds agree")
        return 1 if problems else 0
    sources = SOURCES
    args = argv[1:]
    if args and args[0] == "--round2":
        sources, args = SOURCES2, args[1:]
    if len(args) != 1:
        print(__doc__)
        return 2
    folder = args[0]
    if shutil.which("ffmpeg") is None:
        print("ffmpeg is not on the PATH")
        return 1
    missing = [n for n in sources if find_source(folder, n) is None]
    if missing:
        print("missing in " + folder + ": " + ", ".join(m + " (.mp3 or .wav)" for m in missing))
        return 1
    os.makedirs(OUT, exist_ok=True)
    for name in sources:
        trim, gain, peak = convert(find_source(folder, name), name)
        print(f"{name}.ogg  trimmed {trim * 1000:.0f} ms, gain {gain:+.1f} dB, peak {peak:.1f} dBFS")
    print(f"{len(sources)} files in {OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
