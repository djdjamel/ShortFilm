#!/usr/bin/env python3
"""
Generate 10 stereo 44.1 kHz musical masters (23-29s, exact bar multiples per BPM),
normalize/encode them to AAC .m4a (-14 LUFS) via ingest_media_assets.py,
and optionally migrate templates/index.json and template/pack JSON references.

Usage:
  python tools/generate_music_masters.py --apply-json --remove-legacy-wav
"""

from __future__ import annotations

import argparse
import json
import sys
import tempfile
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from scipy.io import wavfile

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import ingest_media_assets as ingest  # noqa: E402

SR = 44100


def midi_to_hz(midi: int) -> float:
    return 440.0 * (2.0 ** ((midi - 69) / 12.0))


def synthesize_kick(dur_sec: float, punch_hz: float = 135.0, sub_hz: float = 48.0) -> np.ndarray:
    n = int(round(dur_sec * SR))
    t = np.arange(n, dtype=np.float64) / SR
    freq = sub_hz + (punch_hz - sub_hz) * np.exp(-t / 0.028)
    phase = 2.0 * np.pi * np.cumsum(freq) / SR
    env = np.exp(-t / 0.14) * np.minimum(1.0, t / 0.002)
    click = np.sin(2.0 * np.pi * 1600.0 * t) * np.exp(-t / 0.004) * 0.22
    return np.tanh((np.sin(phase) + click) * env * 1.4) * 0.85


def synthesize_snare(dur_sec: float, rng: np.random.Generator, tone_hz: float = 190.0) -> np.ndarray:
    n = int(round(dur_sec * SR))
    t = np.arange(n, dtype=np.float64) / SR
    noise = rng.standard_normal(n)
    # Simple 1-pole high-pass brightness
    hp = np.diff(noise, prepend=noise[0])
    body = np.sin(2.0 * np.pi * tone_hz * t) * np.exp(-t / 0.045) * 0.5
    snap = hp * np.exp(-t / 0.095) * 0.55
    return (body + snap) * np.minimum(1.0, t / 0.0015)


def synthesize_hat(dur_sec: float, rng: np.random.Generator, decay: float = 0.028) -> np.ndarray:
    n = int(round(dur_sec * SR))
    t = np.arange(n, dtype=np.float64) / SR
    noise = rng.standard_normal(n)
    hp = np.diff(np.diff(noise, prepend=0.0), prepend=0.0)
    mx = np.max(np.abs(hp)) or 1.0
    return (hp / mx) * np.exp(-t / decay) * 0.35


def place(buf: np.ndarray, sample: np.ndarray, start_idx: int, gain_l: float, gain_r: float) -> None:
    if start_idx >= buf.shape[0] or start_idx < 0:
        return
    avail = min(sample.shape[0], buf.shape[0] - start_idx)
    if avail <= 0:
        return
    seg = sample[:avail]
    buf[start_idx : start_idx + avail, 0] += seg * gain_l
    buf[start_idx : start_idx + avail, 1] += seg * gain_r


def synth_note(
    dur_sec: float,
    hz: float,
    timbre: str = "warm_pad",
    attack: float = 0.04,
    release: float = 0.25,
) -> np.ndarray:
    n = max(1, int(round(dur_sec * SR)))
    t = np.arange(n, dtype=np.float64) / SR
    a_n = max(1, int(round(attack * SR)))
    r_n = max(1, int(round(release * SR)))
    env = np.ones(n, dtype=np.float64)
    if a_n < n:
        env[:a_n] = np.linspace(0.0, 1.0, a_n)
    if r_n < n:
        env[-r_n:] *= np.linspace(1.0, 0.0, r_n)

    if timbre == "warm_pad":
        sig = (
            0.55 * np.sin(2.0 * np.pi * hz * t)
            + 0.25 * np.sin(2.0 * np.pi * (hz * 1.003) * t)
            + 0.14 * np.sin(2.0 * np.pi * (hz * 2.0) * t)
            + 0.06 * np.sin(2.0 * np.pi * (hz * 3.0) * t)
        )
    elif timbre == "piano":
        decay = np.exp(-t / 1.45)
        sig = (
            0.60 * np.sin(2.0 * np.pi * hz * t)
            + 0.26 * np.sin(2.0 * np.pi * 2.0 * hz * t) * np.exp(-t / 0.85)
            + 0.10 * np.sin(2.0 * np.pi * 3.0 * hz * t) * np.exp(-t / 0.45)
            + 0.04 * np.sin(2.0 * np.pi * 4.0 * hz * t) * np.exp(-t / 0.22)
        ) * decay
    elif timbre == "rhodes":
        decay = np.exp(-t / 1.8)
        bell = np.sin(2.0 * np.pi * 6.0 * hz * t) * np.exp(-t / 0.08) * 0.16
        trem = 0.88 + 0.12 * np.sin(2.0 * np.pi * 4.2 * t)
        sig = (
            0.72 * np.sin(2.0 * np.pi * hz * t)
            + 0.20 * np.sin(2.0 * np.pi * 2.0 * hz * t)
            + bell
        ) * decay * trem
    elif timbre == "pluck":
        decay = np.exp(-t / 0.26)
        sig = (
            0.60 * np.sin(2.0 * np.pi * hz * t)
            + 0.28 * np.sin(2.0 * np.pi * 2.0 * hz * t) * np.exp(-t / 0.14)
            + 0.12 * np.sin(2.0 * np.pi * 3.0 * hz * t) * np.exp(-t / 0.08)
        ) * decay
    elif timbre == "bass":
        decay = np.exp(-t / max(0.35, dur_sec * 0.85))
        sig = np.tanh(
            (0.76 * np.sin(2.0 * np.pi * hz * t) + 0.24 * np.sin(2.0 * np.pi * 2.0 * hz * t)) * 1.35
        ) * decay
    elif timbre == "brass_strings":
        mod = 1.0 + 0.002 * np.sin(2.0 * np.pi * 5.2 * t)
        sig = (
            0.48 * np.sin(2.0 * np.pi * hz * mod * t)
            + 0.26 * np.sin(2.0 * np.pi * 2.0 * hz * mod * t)
            + 0.16 * np.sin(2.0 * np.pi * 3.0 * hz * t)
            + 0.10 * np.sin(2.0 * np.pi * 4.0 * hz * t)
        )
    else:
        sig = np.sin(2.0 * np.pi * hz * t)
    return sig * env


@dataclass(frozen=True)
class TrackSpec:
    track_id: str
    bpm: int
    bars: int
    chords: tuple[tuple[int, ...], ...]  # MIDI notes per bar (bass + chord tones)
    melody: tuple[int, ...]             # 8th-note or quarter-note pattern MIDI offsets
    pad_timbre: str
    lead_timbre: str
    groove: str
    seed: int


TRACK_SPECS: tuple[TrackSpec, ...] = (
    TrackSpec(
        track_id="travel_ambient_01",
        bpm=78,
        bars=8,
        chords=(
            (36, 48, 55, 59, 62, 64),  # Cmaj9
            (33, 45, 52, 55, 59, 60),  # Am9
            (41, 53, 57, 60, 64, 67),  # Fmaj9
            (43, 55, 57, 62, 64, 67),  # G6sus4
        ),
        melody=(72, 74, 76, 79, 76, 74, 71, 72),
        pad_timbre="warm_pad",
        lead_timbre="pluck",
        groove="ambient",
        seed=101,
    ),
    TrackSpec(
        track_id="coffee_acoustic_01",
        bpm=92,
        bars=10,
        chords=(
            (41, 53, 57, 60, 64),  # Fmaj7
            (38, 50, 53, 57, 60),  # Dm7
            (46, 58, 62, 65, 69),  # Bbmaj7
            (48, 55, 58, 62, 65),  # C9sus4
        ),
        melody=(69, 72, 74, 72, 69, 67, 65, 67),
        pad_timbre="rhodes",
        lead_timbre="pluck",
        groove="acoustic",
        seed=102,
    ),
    TrackSpec(
        track_id="commercial_pulse_01",
        bpm=118,
        bars=12,
        chords=(
            (40, 52, 59, 62, 67),  # Em7
            (36, 48, 55, 59, 64),  # Cmaj7
            (43, 55, 59, 62, 66),  # Gmaj7
            (38, 50, 57, 62, 66),  # Dadd9
        ),
        melody=(76, 79, 83, 79, 76, 74, 76, 79),
        pad_timbre="warm_pad",
        lead_timbre="pluck",
        groove="pulse",
        seed=103,
    ),
    TrackSpec(
        track_id="piano_romantic_01",
        bpm=72,
        bars=8,
        chords=(
            (39, 51, 58, 62, 63, 67),  # Ebmaj7
            (36, 48, 55, 58, 63, 67),  # Cm7
            (44, 56, 60, 63, 67, 70),  # Abmaj7
            (46, 58, 62, 65, 67, 70),  # Bb6
        ),
        melody=(75, 74, 75, 79, 77, 75, 74, 70),
        pad_timbre="piano",
        lead_timbre="piano",
        groove="ballad",
        seed=104,
    ),
    TrackSpec(
        track_id="lofi_chill_01",
        bpm=84,
        bars=10,
        chords=(
            (45, 57, 60, 64, 67),  # Am7
            (38, 50, 54, 57, 60, 64),  # D9
            (43, 55, 59, 62, 66),  # Gmaj7
            (40, 52, 55, 59, 62),  # Em7
        ),
        melody=(72, 74, 71, 69, 67, 71, 74, 72),
        pad_timbre="rhodes",
        lead_timbre="rhodes",
        groove="lofi",
        seed=105,
    ),
    TrackSpec(
        track_id="hype_trap_01",
        bpm=140,
        bars=16,
        chords=(
            (42, 54, 57, 61, 64),  # F#m7
            (38, 50, 54, 57, 61),  # Dmaj7
            (37, 49, 53, 56, 59),  # C#7
            (42, 54, 57, 61, 66),  # F#madd9
        ),
        melody=(73, 74, 76, 73, 69, 73, 78, 76),
        pad_timbre="warm_pad",
        lead_timbre="pluck",
        groove="trap",
        seed=106,
    ),
    TrackSpec(
        track_id="indie_pop_01",
        bpm=110,
        bars=12,
        chords=(
            (43, 55, 59, 62, 66),  # Gmaj7
            (38, 50, 57, 62, 66),  # D
            (40, 52, 59, 64, 67),  # Em7
            (36, 48, 55, 60, 64),  # C
        ),
        melody=(74, 78, 79, 78, 74, 71, 74, 76),
        pad_timbre="warm_pad",
        lead_timbre="pluck",
        groove="pop",
        seed=107,
    ),
    TrackSpec(
        track_id="festive_celebration_01",
        bpm=124,
        bars=12,
        chords=(
            (36, 48, 55, 60, 64),  # C
            (43, 55, 59, 62, 67),  # G
            (45, 57, 60, 64, 67),  # Am7
            (41, 53, 57, 60, 64),  # Fmaj7
        ),
        melody=(72, 76, 79, 84, 79, 76, 74, 76),
        pad_timbre="rhodes",
        lead_timbre="pluck",
        groove="pulse",
        seed=108,
    ),
    TrackSpec(
        track_id="trailer_orchestral_01",
        bpm=96,
        bars=10,
        chords=(
            (38, 50, 57, 62, 65),  # Dm
            (46, 58, 62, 65, 70),  # Bb
            (41, 53, 60, 65, 69),  # F
            (45, 57, 64, 69, 73),  # A
        ),
        melody=(62, 65, 69, 74, 73, 69, 65, 64),
        pad_timbre="brass_strings",
        lead_timbre="brass_strings",
        groove="trailer",
        seed=109,
    ),
    TrackSpec(
        track_id="jazz_funk_01",
        bpm=106,
        bars=12,
        chords=(
            (40, 52, 55, 59, 62, 66),  # Em9
            (45, 57, 61, 64, 67, 70),  # A13b9
            (38, 50, 53, 57, 60, 64),  # Dm9
            (43, 55, 59, 62, 65, 69),  # G13
        ),
        melody=(71, 74, 76, 74, 71, 69, 67, 71),
        pad_timbre="rhodes",
        lead_timbre="pluck",
        groove="funk",
        seed=110,
    ),
)


def render_track_wav(spec: TrackSpec, out_wav: Path) -> Path:
    rng = np.random.default_rng(spec.seed)
    beat_sec = 60.0 / spec.bpm
    bar_sec = beat_sec * 4.0
    total_sec = bar_sec * spec.bars
    total_samples = int(round(total_sec * SR))
    buf = np.zeros((total_samples, 2), dtype=np.float64)

    kick = synthesize_kick(0.32)
    snare = synthesize_snare(0.20, rng)
    hat_closed = synthesize_hat(0.08, rng, decay=0.022)
    hat_open = synthesize_hat(0.18, rng, decay=0.075)

    for bar_idx in range(spec.bars):
        chord = spec.chords[bar_idx % len(spec.chords)]
        bar_start_idx = int(round(bar_idx * bar_sec * SR))

        # 1. Warm harmonic pad / piano chord across the bar
        for voice_i, note in enumerate(chord[1:]):
            pan = 0.5 + (voice_i - (len(chord) - 2) / 2.0) * 0.16
            pan = float(np.clip(pan, 0.2, 0.8))
            wave = synth_note(
                dur_sec=bar_sec * 1.02,
                hz=midi_to_hz(note),
                timbre=spec.pad_timbre,
                attack=0.08 if spec.pad_timbre in {"warm_pad", "brass_strings"} else 0.012,
                release=min(0.45, bar_sec * 0.25),
            )
            gain = 0.17 * (0.8 + 0.35 * (bar_idx / max(1, spec.bars - 1)) if spec.groove == "trailer" else 1.0)
            place(buf, wave, bar_start_idx, gain * (1.0 - pan * 0.4), gain * (0.6 + pan * 0.4))

        # 2. Bassline aligned to beats
        bass_note = chord[0]
        if spec.groove in {"pulse", "pop", "funk"}:
            pattern = (0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5)
            for step in pattern:
                n_midi = bass_note + (12 if step in {1.5, 3.5} else 0)
                w_b = synth_note(beat_sec * 0.45, midi_to_hz(n_midi), timbre="bass", attack=0.008, release=0.08)
                idx = int(round((bar_idx * 4.0 + step) * beat_sec * SR))
                place(buf, w_b, idx, 0.28, 0.28)
        else:
            for b in (0.0, 2.0):
                w_b = synth_note(beat_sec * 1.85, midi_to_hz(bass_note), timbre="bass", attack=0.015, release=0.22)
                idx = int(round((bar_idx * 4.0 + b) * beat_sec * SR))
                place(buf, w_b, idx, 0.32, 0.32)

        # 3. Melodic motif / arpeggio
        steps_per_bar = 8
        for s in range(steps_per_bar):
            if spec.groove == "ballad" and s % 2 == 1:
                continue
            note_m = spec.melody[(bar_idx * steps_per_bar + s) % len(spec.melody)]
            # Subtle harmonic rise in second half
            if bar_idx >= spec.bars // 2 and spec.groove in {"trailer", "pulse", "pop"}:
                note_m += 12 if s % 4 == 2 else 0
            w_m = synth_note(
                dur_sec=beat_sec * 0.48,
                hz=midi_to_hz(note_m),
                timbre=spec.lead_timbre,
                attack=0.008,
                release=0.14,
            )
            idx = int(round((bar_idx * 4.0 + s * 0.5) * beat_sec * SR))
            stereo_l = 0.20 if s % 2 == 0 else 0.13
            stereo_r = 0.13 if s % 2 == 0 else 0.20
            place(buf, w_m, idx, stereo_l, stereo_r)

        # 4. Percussion / beat anchors for AudioBeatDetector onset clarity
        if spec.groove in {"ambient", "ballad"}:
            # Soft pulse kick on beats 1 and 3 so BPM beat grid anchors cleanly without harshness
            for b in (0.0, 2.0):
                idx = int(round((bar_idx * 4.0 + b) * beat_sec * SR))
                place(buf, kick, idx, 0.24, 0.24)
            for s in range(8):
                idx = int(round((bar_idx * 4.0 + s * 0.5) * beat_sec * SR))
                place(buf, hat_closed, idx, 0.06, 0.08)
        elif spec.groove in {"pulse", "pop", "festive"}:
            for b in range(4):
                idx = int(round((bar_idx * 4.0 + b) * beat_sec * SR))
                place(buf, kick, idx, 0.52, 0.52)
                if b in (1, 3):
                    place(buf, snare, idx, 0.42, 0.42)
            for s in range(16):
                idx = int(round((bar_idx * 4.0 + s * 0.25) * beat_sec * SR))
                h = hat_open if s % 4 == 2 else hat_closed
                place(buf, h, idx, 0.16, 0.21)
        elif spec.groove in {"trap"}:
            for b in (0.0, 1.5, 2.5):
                idx = int(round((bar_idx * 4.0 + b) * beat_sec * SR))
                place(buf, kick, idx, 0.62, 0.62)
            idx_sn = int(round((bar_idx * 4.0 + 2.0) * beat_sec * SR))
            place(buf, snare, idx_sn, 0.48, 0.48)
            for s in range(16):
                idx = int(round((bar_idx * 4.0 + s * 0.25) * beat_sec * SR))
                place(buf, hat_closed, idx, 0.22, 0.17)
        elif spec.groove in {"trailer"}:
            for b in (0.0, 2.0):
                idx = int(round((bar_idx * 4.0 + b) * beat_sec * SR))
                gain = 0.42 + 0.28 * (bar_idx / max(1, spec.bars - 1))
                place(buf, kick, idx, gain, gain)
            if bar_idx >= 2:
                idx_sn = int(round((bar_idx * 4.0 + 3.0) * beat_sec * SR))
                place(buf, snare, idx_sn, 0.35, 0.35)
        else:  # acoustic / lofi / funk
            for b in (0.0, 1.5, 2.0):
                idx = int(round((bar_idx * 4.0 + b) * beat_sec * SR))
                place(buf, kick, idx, 0.38, 0.38)
            for b in (1.0, 3.0):
                idx = int(round((bar_idx * 4.0 + b) * beat_sec * SR))
                place(buf, snare, idx, 0.32, 0.32)
            for s in range(8):
                swing = 0.06 if (s % 2 == 1 and spec.groove == "lofi") else 0.0
                idx = int(round((bar_idx * 4.0 + s * 0.5 + swing) * beat_sec * SR))
                place(buf, hat_closed, idx, 0.14, 0.18)

    # Subtle stereo width delay & clean head/tail fades
    delay_samples = int(0.018 * SR)
    wide = buf.copy()
    wide[delay_samples:, 1] += buf[:-delay_samples, 0] * 0.14
    wide[delay_samples:, 0] += buf[:-delay_samples, 1] * 0.14

    fade_in = min(int(0.008 * SR), total_samples // 10)
    fade_out = min(int(0.35 * SR), total_samples // 6)
    wide[:fade_in, :] *= np.linspace(0.0, 1.0, fade_in)[:, None]
    wide[-fade_out:, :] *= np.linspace(1.0, 0.0, fade_out)[:, None]

    peak = float(np.max(np.abs(wide))) or 1.0
    pcm = np.clip((wide / peak) * 0.88, -1.0, 1.0)
    pcm16 = (pcm * 32767.0).astype(np.int16)
    wavfile.write(str(out_wav), SR, pcm16)
    return out_wav


def update_catalog_jsons(durations_ms: dict[str, int], remove_legacy_wav: bool) -> None:
    index_path = ingest.ASSETS_ROOT / "templates" / "index.json"
    idx_data = json.loads(index_path.read_text(encoding="utf-8"))
    for track in idx_data.get("musicTracks", []):
        tid = track["id"]
        if tid in durations_ms:
            track["assetPath"] = f"audio/{tid}.m4a"
            track["durationMs"] = durations_ms[tid]
            track["sourceType"] = "synthesized_master"
            track["licenseRef"] = "ShortFilm Built-in Royalty-Free"
            track["author"] = "Short Film Maker Studio"
    index_path.write_text(json.dumps(idx_data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    # Update 16 templates + 2 packs
    for json_dir in (ingest.ASSETS_ROOT / "templates", ingest.ASSETS_ROOT / "packs"):
        for path in sorted(json_dir.glob("*.json")):
            if path.name in {"index.json", "packs_catalog.json"}:
                continue
            data = json.loads(path.read_text(encoding="utf-8"))
            changed = False
            for profile in data.get("renderProfiles", {}).values():
                cur_path = profile.get("musicAssetPath", "")
                if cur_path.startswith("audio/") and cur_path.endswith(".wav"):
                    profile["musicAssetPath"] = cur_path[:-4] + ".m4a"
                    changed = True
            if changed:
                path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    if remove_legacy_wav:
        for spec in TRACK_SPECS:
            legacy_wav = ingest.ASSETS_ROOT / "audio" / f"{spec.track_id}.wav"
            if legacy_wav.is_file():
                legacy_wav.unlink()


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate stereo AAC .m4a music masters for Short Film Maker")
    parser.add_argument("--apply-json", action="store_true", help="Update index.json, templates, and packs to .m4a")
    parser.add_argument("--remove-legacy-wav", action="store_true", help="Delete legacy music .wav files after encoding")
    args = parser.parse_args()

    durations_ms: dict[str, int] = {}
    with tempfile.TemporaryDirectory() as tmp_dir:
        tmp = Path(tmp_dir)
        for spec in TRACK_SPECS:
            wav_path = tmp / f"{spec.track_id}.wav"
            render_track_wav(spec, wav_path)
            m4a_path = ingest.ingest_audio(wav_path, spec.track_id, bitrate="128k")
            info = ingest.probe_media(m4a_path)
            dur = int(info.get("duration_ms", 0))
            durations_ms[spec.track_id] = dur
            aud = info.get("audio")
            print(
                f"Generated {spec.track_id}.m4a: {dur} ms, {info['size_bytes']/1024:.1f} KB, "
                f"codec={aud}"
            )

    if args.apply_json:
        update_catalog_jsons(durations_ms, remove_legacy_wav=args.remove_legacy_wav)
        print("Updated templates/index.json, 16 templates, and 2 packs to .m4a.")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
