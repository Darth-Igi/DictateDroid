#!/usr/bin/env python3
"""Measure speech recognition speed and accuracy for the variants DictateDroid can ship.

Runs whisper-cli and parakeet-cli (from external/whisper.cpp) on a set of WAV files,
takes the wall time of each run (model loading excluded by subtracting a run on
silence is not done; load time is reported separately by the tools and parsed here)
and compares the text with a reference transcript (word error rate after lower-casing
and removing punctuation).

Usage:
  asr-measure.py --bin DIR --refs transcripts.tsv --label NAME \
      [--whisper MODEL] [--parakeet MODEL ...] [--threads N] WAV...

The reference file has one line per clip: <clip id> TAB <text>. A clip id is the WAV
file name without extension. Clips without reference are timed but not scored.
Output: one Markdown table row per variant on stdout, details on stderr.
"""
import argparse
import os
import re
import subprocess
import sys
import time
import unicodedata
import wave


def normalize(text):
    text = unicodedata.normalize("NFC", text).lower()
    text = text.replace("ß", "ss")
    text = re.sub(r"[^\w\s']", " ", text)
    text = text.replace("'", "")
    return text.split()


def word_errors(ref, hyp):
    d = list(range(len(hyp) + 1))
    for i, r in enumerate(ref, 1):
        prev, d[0] = d[0], i
        for j, h in enumerate(hyp, 1):
            cur = min(d[j] + 1, d[j - 1] + 1, prev + (r != h))
            prev, d[j] = d[j], cur
    return d[len(hyp)]


def duration(path):
    with wave.open(path) as w:
        return w.getnframes() / w.getframerate()


TIME_RE = re.compile(r"(load|encode|decode|batchd|total) time\s*=\s*([\d.]+) ms")


def run(cmd):
    start = time.monotonic()
    out = subprocess.run(cmd, capture_output=True, text=True)
    wall = time.monotonic() - start
    if out.returncode != 0:
        sys.stderr.write(out.stderr)
        raise SystemExit(f"failed: {' '.join(cmd)}")
    times = {k: float(v) / 1000 for k, v in TIME_RE.findall(out.stderr)}
    return out.stdout, wall, times


def whisper_text(stdout):
    lines = [l.strip() for l in stdout.splitlines() if l.strip()]
    return " ".join(re.sub(r"^\[[^\]]*\]\s*", "", l) for l in lines)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--bin", required=True)
    p.add_argument("--refs")
    p.add_argument("--label", required=True)
    p.add_argument("--whisper")
    p.add_argument("--audio-ctx", default="0", help="0, a number, or 'fit' (length + 1.3 s)")
    p.add_argument("--language", default="de")
    p.add_argument("--parakeet")
    p.add_argument("--threads", type=int, default=4)
    p.add_argument("wavs", nargs="+")
    a = p.parse_args()

    refs = {}
    if a.refs:
        for line in open(a.refs, encoding="utf-8"):
            if "\t" in line:
                k, v = line.rstrip("\n").split("\t", 1)
                refs[k] = v

    total_audio = total_wall = total_load = 0.0
    errors = words = 0
    for wav in a.wavs:
        clip = os.path.splitext(os.path.basename(wav))[0]
        secs = duration(wav)
        if a.whisper:
            ctx = a.audio_ctx
            if ctx == "fit":
                ctx = str(min(1500, int(secs * 50) + 64))
            cmd = [os.path.join(a.bin, "whisper-cli"), "-m", a.whisper, "-f", wav,
                   "-t", str(a.threads), "-l", a.language, "-nt", "-bs", "1", "-bo", "1",
                   "-ac", ctx]
            stdout, wall, times = run(cmd)
            text = whisper_text(stdout)
        else:
            cmd = [os.path.join(a.bin, "parakeet-cli"), "-m", a.parakeet, "-f", wav,
                   "-t", str(a.threads), "-ng"]
            stdout, wall, times = run(cmd)
            text = " ".join(stdout.split())
        load = times.get("load", 0.0)
        total_audio += secs
        total_wall += wall
        total_load += load
        score = ""
        if clip in refs:
            ref = normalize(refs[clip])
            e = word_errors(ref, normalize(text))
            errors += e
            words += len(ref)
            score = f" errors {e}/{len(ref)}"
        sys.stderr.write(f"[{a.label}] {clip} {secs:.1f}s wall {wall:.2f}s load {load:.2f}s{score}: {text}\n")

    recog = total_wall - total_load
    wer = f"{100 * errors / words:.1f} %" if words else "–"
    print(f"| {a.label} | {len(a.wavs)} | {total_audio:.0f} s | {total_load / len(a.wavs):.2f} s "
          f"| {recog / len(a.wavs):.2f} s | {recog / total_audio:.2f} | {wer} |")


if __name__ == "__main__":
    main()
