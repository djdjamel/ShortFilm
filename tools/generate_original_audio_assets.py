#!/usr/bin/env python3
"""Générateur autonome (stdlib Python 3) des pistes audio et bruitages originaux de Short Film Maker.

Produit des fichiers PCM 16-bit mono 22050 Hz avec normalisation à crête <= 0.78
pour préserver une réserve de mixage sûre et zéro ressource tierce protégée.
"""

import math
import os
import random
import struct
import wave

SAMPLE_RATE = 22050
MAX_PEAK = 0.78


def write_wav_mono(path: str, samples: list[float]) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    peak = max((abs(s) for s in samples), default=1.0)
    scale = (MAX_PEAK / peak) if peak > 1e-6 else 1.0
    # Doux fondu aux extrémités (10 ms) pour éviter tout clic au bouclage
    edge_frames = min(len(samples) // 10, int(SAMPLE_RATE * 0.012))
    out_bytes = bytearray()
    n = len(samples)
    for i, s in enumerate(samples):
        env = 1.0
        if i < edge_frames:
            env = i / float(edge_frames)
        elif i >= n - edge_frames:
            env = (n - 1 - i) / float(edge_frames)
        val = max(-0.99, min(0.99, s * scale * env))
        out_bytes.extend(struct.pack("<h", int(round(val * 32767.0))))

    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        wf.writeframes(bytes(out_bytes))


def synth_chord_pad(t: float, freqs: list[float], harmonics: float = 0.25) -> float:
    acc = 0.0
    for f in freqs:
        acc += math.sin(2.0 * math.pi * f * t)
        acc += harmonics * math.sin(2.0 * math.pi * f * 2.0 * t)
    return acc / max(len(freqs), 1)


def generate_music_tracks(audio_dir: str) -> None:
    rng = random.Random(20261207)
    dur_sec = 8.0
    total = int(SAMPLE_RATE * dur_sec)

    def render_track(filename: str, fn) -> None:
        samples = [fn(i / SAMPLE_RATE, i) for i in range(total)]
        write_wav_mono(os.path.join(audio_dir, filename), samples)

    # 1. piano_romantic_01.wav (72 BPM)
    chords_rom = [
        [261.63, 329.63, 392.00, 493.88],  # Cmaj7
        [220.00, 261.63, 329.63, 392.00],  # Am7
        [174.61, 220.00, 261.63, 349.23],  # Fmaj7
        [196.00, 246.94, 293.66, 329.63],  # G6
    ]
    beat_rom = 60.0 / 72.0

    def fn_romantic(t: float, _: int) -> float:
        idx = int(t / (dur_sec / 4.0)) % 4
        beat_pos = (t % beat_rom) / beat_rom
        arp_freq = chords_rom[idx][int(t / (beat_rom * 0.5)) % 4]
        pad = synth_chord_pad(t, chords_rom[idx], 0.15) * 0.45
        arp_env = math.exp(-beat_pos * 4.5)
        arp = math.sin(2.0 * math.pi * arp_freq * t) * arp_env * 0.45
        return pad + arp

    render_track("piano_romantic_01.wav", fn_romantic)

    # 2. lofi_chill_01.wav (84 BPM)
    chords_lofi = [
        [220.00, 261.63, 329.63, 440.00],
        [196.00, 246.94, 293.66, 392.00],
        [174.61, 220.00, 261.63, 349.23],
        [164.81, 196.00, 246.94, 329.63],
    ]
    beat_lofi = 60.0 / 84.0

    def fn_lofi(t: float, _: int) -> float:
        idx = int(t / (dur_sec / 4.0)) % 4
        b = (t % beat_lofi) / beat_lofi
        warm = synth_chord_pad(t, chords_lofi[idx], 0.10) * (0.42 + 0.10 * math.sin(2 * math.pi * 1.5 * t))
        kick = math.sin(2 * math.pi * (88.0 - 45.0 * min(b * 4.0, 1.0)) * t) * math.exp(-b * 11.0) * 0.45
        crackle = (rng.random() - 0.5) * 0.03
        return warm + kick + crackle

    render_track("lofi_chill_01.wav", fn_lofi)

    # 3. hype_trap_01.wav (140 BPM)
    beat_trap = 60.0 / 140.0
    notes_trap = [110.0, 110.0, 130.81, 123.47]

    def fn_trap(t: float, _: int) -> float:
        idx = int(t / (dur_sec / 4.0)) % 4
        b = (t % beat_trap) / beat_trap
        sub = math.sin(2.0 * math.pi * (notes_trap[idx] * 0.5) * t) * math.exp(-b * 3.5) * 0.55
        hat_pos = (t % (beat_trap * 0.25)) / (beat_trap * 0.25)
        hat = (rng.random() - 0.5) * math.exp(-hat_pos * 18.0) * 0.22
        lead = math.sin(2.0 * math.pi * notes_trap[idx] * 4.0 * t) * math.exp(-b * 7.0) * 0.25
        return sub + hat + lead

    render_track("hype_trap_01.wav", fn_trap)

    # 4. indie_pop_01.wav (110 BPM)
    chords_indie = [
        [293.66, 369.99, 440.00],  # D
        [220.00, 277.18, 329.63],  # A
        [246.94, 293.66, 369.99],  # Bm
        [196.00, 246.94, 293.66],  # G
    ]
    beat_indie = 60.0 / 110.0

    def fn_indie(t: float, _: int) -> float:
        idx = int(t / (dur_sec / 4.0)) % 4
        b = (t % beat_indie) / beat_indie
        strum = synth_chord_pad(t, chords_indie[idx], 0.30) * (0.28 + 0.35 * math.exp(-b * 5.0))
        bass = math.sin(2.0 * math.pi * (chords_indie[idx][0] * 0.5) * t) * 0.30
        return strum + bass

    render_track("indie_pop_01.wav", fn_indie)

    # 5. festive_celebration_01.wav (124 BPM)
    chords_fest = [
        [261.63, 329.63, 392.00, 523.25],
        [196.00, 246.94, 293.66, 392.00],
        [220.00, 261.63, 329.63, 440.00],
        [174.61, 220.00, 261.63, 349.23],
    ]
    beat_fest = 60.0 / 124.0

    def fn_festive(t: float, _: int) -> float:
        idx = int(t / (dur_sec / 4.0)) % 4
        b = (t % beat_fest) / beat_fest
        bounce = synth_chord_pad(t, chords_fest[idx], 0.25) * math.exp(-b * 4.0) * 0.52
        sparkle_f = chords_fest[idx][int(t / (beat_fest * 0.5)) % 4] * 2.0
        sparkle = math.sin(2.0 * math.pi * sparkle_f * t) * math.exp(-((t % (beat_fest * 0.5)) / (beat_fest * 0.5)) * 7.0) * 0.25
        return bounce + sparkle

    render_track("festive_celebration_01.wav", fn_festive)

    # 6. trailer_orchestral_01.wav (96 BPM)
    roots_epic = [110.0, 98.0, 87.31, 130.81]
    beat_epic = 60.0 / 96.0

    def fn_trailer(t: float, _: int) -> float:
        idx = int(t / (dur_sec / 4.0)) % 4
        r = roots_epic[idx]
        b = (t % beat_epic) / beat_epic
        swell = min(1.0, 0.45 + 0.55 * (t / dur_sec))
        brass = synth_chord_pad(t, [r, r * 1.5, r * 2.0, r * 3.0], 0.35) * 0.45 * swell
        timpani = math.sin(2.0 * math.pi * (r * 0.5) * t) * math.exp(-b * 7.5) * 0.48
        return brass + timpani

    render_track("trailer_orchestral_01.wav", fn_trailer)

    # 7. jazz_funk_01.wav (106 BPM)
    chords_funk = [
        [261.63, 311.13, 392.00, 466.16],  # Cm7
        [233.08, 293.66, 349.23, 440.00],  # Bbmaj7
        [196.00, 233.08, 293.66, 349.23],  # Gm7
        [174.61, 220.00, 261.63, 311.13],  # F7
    ]
    beat_funk = 60.0 / 106.0

    def fn_funk(t: float, _: int) -> float:
        idx = int(t / (dur_sec / 4.0)) % 4
        sub_b = (t % (beat_funk * 0.5)) / (beat_funk * 0.5)
        stab = synth_chord_pad(t, chords_funk[idx], 0.32) * math.exp(-sub_b * 6.5) * 0.48
        slap_bass = math.sin(2.0 * math.pi * (chords_funk[idx][0] * 0.5) * t) * math.exp(-sub_b * 4.5) * 0.38
        return stab + slap_bass

    render_track("jazz_funk_01.wav", fn_funk)


def generate_sfx_assets(sfx_dir: str) -> None:
    rng = random.Random(7701)

    def render_sfx(filename: str, dur_sec: float, fn) -> None:
        total = int(SAMPLE_RATE * dur_sec)
        samples = [fn(i / SAMPLE_RATE, dur_sec, i) for i in range(total)]
        write_wav_mono(os.path.join(sfx_dir, filename), samples)

    # 1. sfx_whoosh.wav (0.45s)
    prev_lp = 0.0

    def fn_whoosh(t: float, d: float, _: int) -> float:
        nonlocal prev_lp
        p = t / d
        env = math.sin(math.pi * p) ** 1.4
        noise = rng.random() * 2.0 - 1.0
        alpha = 0.08 + 0.35 * math.sin(math.pi * p)
        prev_lp = prev_lp + alpha * (noise - prev_lp)
        tonal = math.sin(2.0 * math.pi * (180.0 + 320.0 * p) * t) * 0.25
        return (prev_lp * 0.85 + tonal) * env

    render_sfx("sfx_whoosh.wav", 0.45, fn_whoosh)

    # 2. sfx_impact.wav (0.65s)
    def fn_impact(t: float, d: float, _: int) -> float:
        p = t / d
        freq = 40.0 + 110.0 * math.exp(-t * 22.0)
        body = math.sin(2.0 * math.pi * freq * t) * math.exp(-t * 6.2)
        crack = (rng.random() * 2.0 - 1.0) * math.exp(-t * 48.0) * 0.5
        return (body * 0.8 + crack) * (1.0 - p * 0.15)

    render_sfx("sfx_impact.wav", 0.65, fn_impact)

    # 3. sfx_bass_drop.wav (0.95s)
    def fn_bass_drop(t: float, d: float, _: int) -> float:
        p = t / d
        freq = 36.0 + 96.0 * math.exp(-p * 3.8)
        sub = math.sin(2.0 * math.pi * freq * t) * math.exp(-p * 2.6)
        click = math.sin(2.0 * math.pi * 620.0 * t) * math.exp(-t * 55.0) * 0.25
        return sub * 0.85 + click

    render_sfx("sfx_bass_drop.wav", 0.95, fn_bass_drop)

    # 4. sfx_shutter.wav (0.40s)
    def fn_shutter(t: float, _d: float, _: int) -> float:
        burst1 = (rng.random() * 2.0 - 1.0) * math.exp(-t * 95.0)
        t2 = max(0.0, t - 0.085)
        burst2 = ((rng.random() * 2.0 - 1.0) * math.exp(-t2 * 110.0)) if t >= 0.085 else 0.0
        tone = math.sin(2.0 * math.pi * 1350.0 * t) * math.exp(-t * 75.0) * 0.35
        return (burst1 * 0.7 + burst2 * 0.65 + tone)

    render_sfx("sfx_shutter.wav", 0.40, fn_shutter)

    # 5. sfx_projector.wav (0.85s)
    def fn_projector(t: float, d: float, _: int) -> float:
        tick_period = 1.0 / 18.0
        local = (t % tick_period) / tick_period
        tick = math.sin(2.0 * math.pi * 760.0 * t) * math.exp(-local * 14.0) * 0.5
        hum = math.sin(2.0 * math.pi * 110.0 * t) * 0.16
        return (tick + hum) * (1.0 - 0.15 * (t / d))

    render_sfx("sfx_projector.wav", 0.85, fn_projector)

    # 6. sfx_cheer.wav (0.90s)
    def fn_cheer(t: float, d: float, _: int) -> float:
        p = t / d
        env = math.sin(math.pi * p) ** 0.8
        shimmer = synth_chord_pad(t, [523.25, 659.25, 783.99, 1046.5], 0.25) * 0.45
        applause_mod = 0.65 + 0.35 * math.sin(2.0 * math.pi * 14.0 * t)
        crowd = (rng.random() * 2.0 - 1.0) * 0.35 * applause_mod
        return (shimmer + crowd) * env

    render_sfx("sfx_cheer.wav", 0.90, fn_cheer)


if __name__ == "__main__":
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    audio_root = os.path.join(root, "app", "src", "main", "assets", "audio")
    generate_music_tracks(audio_root)
    generate_sfx_assets(os.path.join(audio_root, "sfx"))
    print("Generated 7 original music WAVs and 6 SFX WAVs cleanly.")
