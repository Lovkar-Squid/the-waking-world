"""The Titan's Void Spear's sounds: converts the source files (mp3 or wav) of a folder into the mod's OGGs.

    python -I tools/sfx/titan_spear.py <folder with the round-1 sources>            (14 files, docs/PLAN-TITAN-SPEAR.md section 4)
    python -I tools/sfx/titan_spear.py --round2 <folder with the round-2 sources>   (20 files, docs/PLAN-TITAN-SPEAR-2.md section 11)
    python -I tools/sfx/titan_spear.py --sigil <folder with the sigil sources>      (12 files, docs/PLAN-SPEAR-SIGILS.md section 7, W11)
    python -I tools/sfx/titan_spear.py --round3 <folder with the round-3 sources>   (12 files, docs/PLAN-TITAN-SPEAR-3.md section 3.13, R3f)
    python -I tools/sfx/titan_spear.py --check                                      (the OGGs, sounds.json, lang and WakingSounds agree)
    python -I tools/sfx/titan_spear.py --levels                                     (measures every OGG: loudness and true peak; needs ffmpeg)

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

The twelve sigil sounds (--sigil: sigil_open, sigil_hold, sigil_call, sigil_draw, sigil_bind, sigil_break, element_stone, element_earth,
element_sand, element_ice, element_sea, element_grove) are converted the same way (mono, 44.1 kHz, OGG q4, leading silence trimmed) but
levelled by loudness, not by peak: round 2's files measure about -17 LUFS (-12 to -23), and the sigil takes came in from -16 to -27, so
each is brought to SIGIL_LUFS with a limiter at SIGIL_CEILING (a take that is mostly one transient also gets the mildest of four
compressors that lets it get there; the limiter never takes more than SIGIL_MAX_REDUCTION dB off the loudest sample), and the OGG that comes out is measured and corrected until its true peak is at or below
SIGIL_TP_MAX (-1.0 dBTP). Their relative levels still live in sounds.json (volume per sound).

The twelve round-3 sounds (--round3: charge_hum, charge_stage, charge_full, overcharge_hum, overcharge_ready, overcharge_release, soul_steal,
soul_take, heart_bind, void_bind, combo_chime, combo_cut) are levelled by loudness like the sigil sounds (each to ROUND3_LUFS, its own target
where the sound is gentle), with three differences. The two hums are loops: the source (the exact-length WAV when there is one) is never trimmed,
and everything that processes it runs on three copies in a row of which only the middle one is kept, so the limiter and the shaping below see the
seam as part of the signal and the file's end flows into its start. charge_hum also has its envelope flattened first: the take swells and falls by
about 20 dB once per 2 s, which in a loop is a pulse, not a hum, so it goes through two compressors (LOOP_SHAPE) that bring the per-100 ms level
inside a few dB. And combo_cut, which is already at the true-peak limit, is never boosted (its gain can only be zero or negative).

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
SOURCES3 = ["sigil_open", "sigil_hold", "sigil_call", "sigil_draw", "sigil_bind", "sigil_break", "element_stone", "element_earth",
            "element_sand", "element_ice", "element_sea", "element_grove"]
SOURCES4 = ["charge_hum", "charge_stage", "charge_full", "overcharge_hum", "overcharge_ready", "overcharge_release", "soul_steal",
            "soul_take", "heart_bind", "void_bind", "combo_chime", "combo_cut"]
ROUND3_LUFS = {"soul_take": -20.0}   # a gentle shimmer: a take with 14 dB of headroom is not squeezed up to -17
ROUND3_LUFS_DEFAULT = -17.0
LOOPS3 = {"charge_hum", "overcharge_hum"}   # seamless loops (round 3): processed on three copies, the middle one kept
# charge_hum breathes about 20 dB once per 2 s: a fast compressor takes the swell down, a slow one evens what is left (per-100 ms level
# range 20 dB -> about 3 dB, measured on the take); overcharge_hum is steady (about 6 dB) and is left as it is
LOOP_SHAPE = {"charge_hum": "acompressor=threshold=0.03:ratio=20:attack=10:release=100:makeup=1:knee=1:detection=rms,"
                            "acompressor=threshold=0.015:ratio=6:attack=20:release=600:makeup=1:knee=1:detection=rms"}
SIGIL_LUFS = -17.0                   # the median loudness of round 2's OGGs
SIGIL_CEILING = -1.4                 # the limiter's ceiling, dBFS (Vorbis overshoots a little; the encoded file is measured and corrected)
SIGIL_TP_MAX = -1.0                  # the true peak of the file that comes out, dBTP
SIGIL_MAX_REDUCTION = 8.0            # the most the limiter takes off the loudest sample, dB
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
    # a loop's exact-length WAV (88200 samples = 2.000 s) wins over its MP3, whose decoder padding would blur the loop length
    for ext in (EXTENSIONS[::-1] if name in LOOPS3 else EXTENSIONS):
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


def loudness(path, trim=0.0, af=""):
    """(integrated loudness in LUFS, true peak in dBTP) of the mono 44.1 kHz signal of a file, optionally trimmed and filtered."""
    chain = f"atrim=start={trim:.6f},asetpts=PTS-STARTPTS," if trim > 0 else ""
    err = run(["-i", path, "-af", f"{chain}{FORMAT}{(',' + af) if af else ''},ebur128=peak=true", "-f", "null", "-"])
    tail = err[err.rfind("Summary:"):]
    i = re.search(r"I:\s+(-?[0-9.]+) LUFS", tail)
    tp = re.search(r"True peak:\s+Peak:\s+(-?[0-9.]+|-inf) dBFS", tail)
    if not i or not tp or tp.group(1) == "-inf":
        raise RuntimeError(f"{path}: no loudness in it")
    return float(i.group(1)), float(tp.group(1))


def sample_peak(path, trim=0.0):
    """The loudest sample of the mono, trimmed source in dB (astats), for how much a gain would push past full scale."""
    return peak_db(path, trim)


# what a take that is mostly one transient gets before the limiter, mildest first: (name, filter)
SIGIL_SQUEEZE = [("none", ""),
                 ("light 2:1", "acompressor=threshold=-26dB:ratio=2:attack=6:release=80:makeup=1"),
                 ("medium 3:1", "acompressor=threshold=-30dB:ratio=3:attack=6:release=80:makeup=1"),
                 ("firm 4:1", "acompressor=threshold=-34dB:ratio=4:attack=6:release=90:makeup=1")]


def chain_peak(path, trim, af):
    """The loudest sample, in dB, of the trimmed mono signal after a filter chain (no limiter): what the limiter will have to take down."""
    chain = (f"atrim=start={trim:.6f},asetpts=PTS-STARTPTS," if trim > 0 else "") + FORMAT + ("," + af if af else "")
    err = run(["-i", path, "-af", f"{chain},astats=metadata=0:reset=0", "-f", "null", "-"])
    found = re.findall(r"Peak level dB: (-?[0-9.]+|-inf)", err)
    if not found or found[-1] == "-inf":
        raise RuntimeError(f"{path}: no sound in it")
    return float(found[-1])


def limited(gain, ceiling, squeeze=""):
    lim = 10.0 ** (ceiling / 20.0)
    return (squeeze + "," if squeeze else "") + f"volume={gain:.3f}dB,alimiter=limit={lim:.5f}:attack=2:release=40:level=disabled"


def sample_count(path):
    """The length of a file as the mono 44.1 kHz signal the converter works on, in samples (decoded, so a loop's exact length is known)."""
    p = subprocess.run(["ffmpeg", "-hide_banner", "-nostdin", "-v", "error", "-i", path, "-af", FORMAT, "-f", "s16le", "-"],
                       stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if p.returncode != 0:
        raise RuntimeError("ffmpeg failed to decode " + path + "\n" + p.stderr.decode("utf-8", "replace")[-800:])
    return len(p.stdout) // 2


def looped(inner, n):
    """A filter chain for a seamless loop of {n} samples: three copies in a row go through {inner}, the middle one is kept. Whatever carries
    state (a limiter, a compressor) then sees the seam as part of the signal, and the kept second copy ends the way it begins."""
    return f"aloop=loop=2:size={n}," + (inner + "," if inner else "") + f"atrim=start_sample={n}:end_sample={2 * n},asetpts=PTS-STARTPTS"


def convert_sigil(path, name, target=SIGIL_LUFS, loop=0, shape=""):
    """One sigil sound: trimmed, mono, levelled to {target} by loudness (SIGIL_LUFS), the OGG measured and corrected so that its true peak is at
    or below SIGIL_TP_MAX. The mono mix of these stereo takes peaks above full scale, so a limiter at SIGIL_CEILING does the levelling;
    a take that is mostly one transient (a crack, a splash) gains little from it, and gets the mildest compressor of SIGIL_SQUEEZE that
    lets it reach the target (the loudest one if none does). The gain is searched with the real filter chain, so what is reported is
    what the OGG measures. {loop}: the sample count of a seamless loop (0: not a loop), which is never trimmed and goes through the chain as
    the middle of three copies; {shape}: a filter chain applied before the squeeze (a loop's envelope). The target is never above what the
    source already is when that would need a boost it cannot take (a gain is only ever searched down from what the cap allows).
    Returns (trim, gain, loudness before, loudness after, true peak after, compressor name)."""
    trim = 0.0 if loop else leading_silence(path)
    prefix = (f"atrim=start={trim:.6f},asetpts=PTS-STARTPTS," if trim > 0 else "") + FORMAT
    wrap = (lambda inner: looped(inner, loop)) if loop else (lambda inner: inner)
    def chain(inner):
        return wrap((shape + "," if shape and inner else shape) + inner)
    before, _ = loudness(path, trim, chain(""))
    best = None                                              # (loudness, gain, squeeze name, squeeze filter)
    for sq_name, sq in SIGIL_SQUEEZE:
        # the most gain the limiter may be asked to carry: it takes at most SIGIL_MAX_REDUCTION dB off the loudest sample
        cap = SIGIL_CEILING - chain_peak(path, trim, chain(sq)) + SIGIL_MAX_REDUCTION
        gain = min(target - before, cap)
        got = None
        for _ in range(6):
            lufs, _ = loudness(path, trim, chain(limited(gain, SIGIL_CEILING, sq)))
            got = (lufs, gain)
            if abs(lufs - target) <= 0.3 or (gain >= cap - 0.01 and lufs < target):
                break
            gain = min(cap, gain + (target - lufs) * 0.9)
        if best is None or got[0] > best[0] + 0.2:
            best = (got[0], got[1], sq_name, sq)
        if got[0] >= target - 0.5:
            break
    _, gain, sq_name, sq = best
    out = os.path.join(OUT, name + ".ogg")
    ceiling = SIGIL_CEILING
    for _ in range(8):
        run(["-y", "-i", path, "-vn", "-af", f"{prefix},{chain(limited(gain, ceiling, sq))}", "-ar", str(RATE), "-ac", "1", "-c:a", "libvorbis",
             "-q:a", "4", "-fflags", "+bitexact", "-flags:a", "+bitexact", out])
        after, tp = loudness(out)
        if tp <= SIGIL_TP_MAX:
            break
        ceiling -= (tp - SIGIL_TP_MAX) + 0.1
    return trim, gain, before, after, tp, sq_name


def convert_round3(path, name):
    """One round-3 sound: convert_sigil to ROUND3_LUFS (or the sound's own target), the loops as loops."""
    loop = sample_count(path) if name in LOOPS3 else 0
    return convert_sigil(path, name, ROUND3_LUFS.get(name, ROUND3_LUFS_DEFAULT), loop, LOOP_SHAPE.get(name, ""))


def levels():
    """Every titan_spear OGG: integrated loudness and true peak (what docs/FX-LOOK.md quotes). Returns the lines."""
    lines = []
    for fn in sorted(os.listdir(OUT)):
        if fn.endswith(".ogg"):
            i, tp = loudness(os.path.join(OUT, fn))
            lines.append(f"{fn[:-4]:<16} {i:6.1f} LUFS  {tp:5.1f} dBTP")
    return lines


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
    for want in SOURCES3:
        if not os.path.isfile(os.path.join(OUT, want + ".ogg")):
            bad.append(f"{want}.ogg is missing (sigils, W11)")
        if f"item.titan_spear.{want}" not in sounds:
            bad.append(f"item.titan_spear.{want} is missing from sounds.json (sigils, W11)")
    for want in SOURCES4:
        if not os.path.isfile(os.path.join(OUT, want + ".ogg")):
            bad.append(f"{want}.ogg is missing (round 3, R3f)")
        if f"item.titan_spear.{want}" not in sounds:
            bad.append(f"item.titan_spear.{want} is missing from sounds.json (round 3, R3f)")
    return bad


def main(argv):
    if argv[1:] == ["--levels"]:
        if shutil.which("ffmpeg") is None:
            print("ffmpeg is not on the PATH")
            return 1
        print("\n".join(levels()))
        return 0
    if argv[1:] == ["--check"]:
        problems = check()
        for p in problems:
            print("FAIL", p)
        if not problems:
            print("ok: sounds.json, the OGGs, en_us.json and WakingSounds agree")
        return 1 if problems else 0
    sources = SOURCES
    args = argv[1:]
    sigil = round3 = False
    if args and args[0] == "--round2":
        sources, args = SOURCES2, args[1:]
    elif args and args[0] == "--sigil":
        sources, args, sigil = SOURCES3, args[1:], True
    elif args and args[0] == "--round3":
        sources, args, round3 = SOURCES4, args[1:], True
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
        if sigil or round3:
            trim, gain, before, after, tp, red = (convert_round3 if round3 else convert_sigil)(find_source(folder, name), name)
            print(f"{name}.ogg  trimmed {trim * 1000:.0f} ms, gain {gain:+.1f} dB, {before:.1f} -> {after:.1f} LUFS, true peak {tp:.1f} dBTP, compressor {red}")
            continue
        trim, gain, peak = convert(find_source(folder, name), name)
        print(f"{name}.ogg  trimmed {trim * 1000:.0f} ms, gain {gain:+.1f} dB, peak {peak:.1f} dBFS")
    print(f"{len(sources)} files in {OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
