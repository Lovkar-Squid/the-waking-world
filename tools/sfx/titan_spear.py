"""The Titan's Void Spear's sounds: converts the 14 source files (mp3 or wav) of a folder into the mod's OGGs.

    python -I tools/sfx/titan_spear.py <folder with the sources>

Each source is named as in the plan's sound table (docs/PLAN-TITAN-SPEAR.md, section 4), with the extension
.mp3 or .wav (hit1, hit2, sweep, charge, ready, throw, flight_loop, impact, rift_open, rift_hum, burst, return,
catch, claim). Every file becomes mono, 44.1 kHz, OGG Vorbis -q:a 4 in
resources/assets/wakingworld/sounds/item/titan_spear/<name>.ogg:

  * mono, because Minecraft only attenuates mono sounds by distance;
  * leading silence of more than 20 ms is trimmed (not for the loop, flight_loop, which is never trimmed);
  * the peak is normalised to -1 dBFS.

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
LOOPS = {"flight_loop"}              # never trimmed: a seamless loop starts exactly where it starts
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


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    folder = argv[1]
    if shutil.which("ffmpeg") is None:
        print("ffmpeg is not on the PATH")
        return 1
    missing = [n for n in SOURCES if find_source(folder, n) is None]
    if missing:
        print("missing in " + folder + ": " + ", ".join(m + " (.mp3 or .wav)" for m in missing))
        return 1
    os.makedirs(OUT, exist_ok=True)
    for name in SOURCES:
        trim, gain, peak = convert(find_source(folder, name), name)
        print(f"{name}.ogg  trimmed {trim * 1000:.0f} ms, gain {gain:+.1f} dB, peak {peak:.1f} dBFS")
    print(f"{len(SOURCES)} files in {OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
