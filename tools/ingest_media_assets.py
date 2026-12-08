#!/usr/bin/env python3
"""
FFmpeg-based media ingestion, normalization, and verification CLI for Short Film Maker.

Usage:
  python tools/ingest_media_assets.py movement --input <path> --id <movement_id> [--duration 3.5] [--crf 24]
  python tools/ingest_media_assets.py preview --input <path> --id <template_id> [--duration 6.5] [--width 960] [--height 540] [--fps 24] [--crf 23]
  python tools/ingest_media_assets.py audio --input <path> --id <track_id> [--bitrate 128k]
  python tools/ingest_media_assets.py verify [--require-all-videos] [--max-video-mb 25]
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[1]
ASSETS_ROOT = REPO_ROOT / "app" / "src" / "main" / "assets"

MOVEMENT_IDS = (
    "static",
    "pan_left",
    "pan_right",
    "tilt_up",
    "tilt_down",
    "tracking",
    "push_in",
    "pull_out",
    "reveal",
    "orbit",
)

TEMPLATE_IDS = (
    "travel_cinematic_001",
    "weekend_escape_001",
    "city_discovery_001",
    "day_in_my_life_001",
    "coffee_moments_001",
    "birthday_memories_001",
    "baby_memories_001",
    "product_showcase_001",
    "food_commercial_001",
    "gym_motivation_001",
    "cinematic_portrait_001",
    "velocity_flow_001",
    "glitch_hype_001",
    "vintage_vlog_001",
    "couple_memories_001",
    "cinematic_trailer_001",
    "alpine_roadtrip_001",
    "film_noir_001",
)


def get_ffmpeg_exe() -> str:
    """Resolve FFmpeg binary: prefer imageio-ffmpeg, fallback to system PATH."""
    try:
        import imageio_ffmpeg  # type: ignore

        exe = imageio_ffmpeg.get_ffmpeg_exe()
        if exe and Path(exe).is_file():
            return exe
    except ImportError:
        pass
    on_path = shutil.which("ffmpeg")
    if on_path:
        return on_path
    raise RuntimeError(
        "FFmpeg introuvable. Installez 'imageio-ffmpeg' (pip install imageio-ffmpeg) ou ajoutez ffmpeg au PATH."
    )


def run_ffmpeg(args: list[str], capture: bool = False) -> subprocess.CompletedProcess[str]:
    exe = get_ffmpeg_exe()
    cmd = [exe, "-hide_banner", *args]
    proc = subprocess.run(
        cmd,
        check=False,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if proc.returncode != 0 and not capture:
        sys.stderr.write(f"FFmpeg command failed ({proc.returncode}): {' '.join(cmd)}\n")
        sys.stderr.write(proc.stderr + "\n")
        raise RuntimeError(f"FFmpeg failed with exit code {proc.returncode}")
    return proc


def probe_media(path: Path) -> dict[str, Any]:
    """Probe media file using `ffmpeg -hide_banner -i <file>` stderr output."""
    if not path.is_file():
        return {"exists": False}

    exe = get_ffmpeg_exe()
    proc = subprocess.run(
        [exe, "-hide_banner", "-i", str(path)],
        check=False,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    stderr = proc.stderr

    duration_ms = 0
    dur_match = re.search(r"Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)", stderr)
    if dur_match:
        hours = int(dur_match.group(1))
        mins = int(dur_match.group(2))
        secs = float(dur_match.group(3))
        duration_ms = int(round((hours * 3600 + mins * 60 + secs) * 1000.0))

    video_stream: dict[str, Any] | None = None
    vid_match = re.search(r"Stream #\d+:\d+(?:\[[^\]]+\])?(?:\([^\)]+\))?:\s*Video:\s*([^\r\n]+)", stderr)
    if vid_match:
        line = vid_match.group(1)
        codec = line.split(",")[0].strip().split()[0].lower()
        res_match = re.search(r",\s*(\d{2,5})x(\d{2,5})\b", line)
        fps_match = re.search(r",\s*(\d+(?:\.\d+)?)\s*fps\b", line)
        width = int(res_match.group(1)) if res_match else 0
        height = int(res_match.group(2)) if res_match else 0
        fps = float(fps_match.group(1)) if fps_match else 0.0
        video_stream = {
            "codec": codec,
            "width": width,
            "height": height,
            "fps": fps,
        }

    audio_stream: dict[str, Any] | None = None
    aud_match = re.search(r"Stream #\d+:\d+(?:\[[^\]]+\])?(?:\([^\)]+\))?:\s*Audio:\s*([^\r\n]+)", stderr)
    if aud_match:
        line = aud_match.group(1)
        codec = line.split(",")[0].strip().split()[0].lower()
        sr_match = re.search(r",\s*(\d+)\s*Hz\b", line)
        sr = int(sr_match.group(1)) if sr_match else 0
        channels = 0
        if re.search(r",\s*stereo\b", line, re.IGNORECASE) or re.search(r",\s*2 channels\b", line, re.IGNORECASE):
            channels = 2
        elif re.search(r",\s*mono\b", line, re.IGNORECASE) or re.search(r",\s*1 channels\b", line, re.IGNORECASE):
            channels = 1
        elif re.search(r",\s*(\d+)\s*channels\b", line, re.IGNORECASE):
            ch_m = re.search(r",\s*(\d+)\s*channels\b", line, re.IGNORECASE)
            channels = int(ch_m.group(1)) if ch_m else 0
        audio_stream = {
            "codec": codec,
            "sample_rate": sr,
            "channels": channels,
        }

    return {
        "exists": True,
        "size_bytes": path.stat().st_size,
        "duration_ms": duration_ms,
        "video": video_stream,
        "audio": audio_stream,
    }


def ingest_movement(input_path: Path, movement_id: str, duration: float = 3.5, crf: int = 24) -> Path:
    if movement_id not in MOVEMENT_IDS:
        raise ValueError(f"Unknown movement id '{movement_id}'. Expected one of: {', '.join(MOVEMENT_IDS)}")
    if not input_path.is_file():
        raise FileNotFoundError(f"Input file not found: {input_path}")

    out_dir = ASSETS_ROOT / "guides" / "movements"
    out_dir.mkdir(parents=True, exist_ok=True)
    out_path = out_dir / f"{movement_id}.mp4"

    run_ffmpeg(
        [
            "-y",
            "-i",
            str(input_path),
            "-t",
            f"{duration:.2f}",
            "-vf",
            "crop=min(iw\\,ih):min(iw\\,ih),scale=512:512,fps=24",
            "-c:v",
            "libx264",
            "-profile:v",
            "high",
            "-level",
            "4.0",
            "-pix_fmt",
            "yuv420p",
            "-crf",
            str(crf),
            "-preset",
            "slow",
            "-g",
            "24",
            "-an",
            "-movflags",
            "+faststart",
            str(out_path),
        ]
    )
    return out_path


def ingest_preview(
    input_path: Path,
    template_id: str,
    duration: float = 6.5,
    width: int = 960,
    height: int = 540,
    fps: int = 24,
    crf: int = 23,
) -> tuple[Path, Path]:
    if template_id not in TEMPLATE_IDS:
        raise ValueError(f"Unknown template id '{template_id}'. Expected one of: {', '.join(TEMPLATE_IDS)}")
    if not input_path.is_file():
        raise FileNotFoundError(f"Input file not found: {input_path}")

    out_dir = ASSETS_ROOT / "previews"
    out_dir.mkdir(parents=True, exist_ok=True)
    out_video = out_dir / f"{template_id}_preview.mp4"
    out_thumb = out_dir / f"{template_id}_thumb.png"

    vf = f"scale={width}:{height}:force_original_aspect_ratio=increase,crop={width}:{height},fps={fps}"
    run_ffmpeg(
        [
            "-y",
            "-i",
            str(input_path),
            "-t",
            f"{duration:.2f}",
            "-vf",
            vf,
            "-c:v",
            "libx264",
            "-profile:v",
            "high",
            "-level",
            "4.0",
            "-pix_fmt",
            "yuv420p",
            "-crf",
            str(crf),
            "-preset",
            "slow",
            "-g",
            str(fps),
            "-an",
            "-movflags",
            "+faststart",
            str(out_video),
        ]
    )

    info = probe_media(out_video)
    actual_dur_sec = max(0.5, (info.get("duration_ms", 0) or int(duration * 1000)) / 1000.0)
    thumb_ts = min(actual_dur_sec * 0.45, max(0.1, actual_dur_sec - 0.2))
    run_ffmpeg(
        [
            "-y",
            "-ss",
            f"{thumb_ts:.2f}",
            "-i",
            str(out_video),
            "-vframes",
            "1",
            "-vf",
            f"scale={width}:{height}",
            str(out_thumb),
        ]
    )
    return out_video, out_thumb


def ingest_audio(input_path: Path, track_id: str, bitrate: str = "128k") -> Path:
    if not input_path.is_file():
        raise FileNotFoundError(f"Input file not found: {input_path}")

    out_dir = ASSETS_ROOT / "audio"
    out_dir.mkdir(parents=True, exist_ok=True)
    out_path = out_dir / f"{track_id}.m4a"

    run_ffmpeg(
        [
            "-y",
            "-i",
            str(input_path),
            "-af",
            "loudnorm=I=-14:TP=-1.5:LRA=11",
            "-ar",
            "44100",
            "-ac",
            "2",
            "-c:a",
            "aac",
            "-b:a",
            bitrate,
            "-movflags",
            "+faststart",
            str(out_path),
        ]
    )
    return out_path


def verify_assets(require_all_videos: bool = False, max_video_mb: float = 25.0) -> int:
    errors: list[str] = []
    warnings: list[str] = []
    video_total_bytes = 0
    movement_present = 0
    preview_present = 0

    print("=== VERIFYING MOVEMENT GUIDES (10) ===")
    for mid in MOVEMENT_IDS:
        p = ASSETS_ROOT / "guides" / "movements" / f"{mid}.mp4"
        info = probe_media(p)
        if not info.get("exists"):
            msg = f"Missing movement guide: {p.relative_to(REPO_ROOT)}"
            if require_all_videos:
                errors.append(msg)
            else:
                warnings.append(msg)
            continue
        movement_present += 1
        video_total_bytes += info["size_bytes"]
        vid = info.get("video")
        if not vid or vid["codec"] != "h264":
            errors.append(f"{mid}.mp4: expected h264 video, got {vid}")
        else:
            w, h = vid["width"], vid["height"]
            if min(w, h) < 240 or abs((w / max(h, 1)) - 1.0) > 0.08:
                errors.append(f"{mid}.mp4: invalid square dimensions {w}x{h}")
        if info.get("audio") is not None:
            errors.append(f"{mid}.mp4: movement guide must not contain audio track")
        dur_ms = info.get("duration_ms", 0)
        if not (2500 <= dur_ms <= 5000):
            errors.append(f"{mid}.mp4: duration {dur_ms}ms out of 2500..5000ms")
        print(f"  OK {mid}.mp4: {vid['width']}x{vid['height']} {vid['fps']:.1f}fps {dur_ms}ms {info['size_bytes']/1024:.1f}KB")

    print("=== VERIFYING TEMPLATE PREVIEWS (18) ===")
    for tid in TEMPLATE_IDS:
        p = ASSETS_ROOT / "previews" / f"{tid}_preview.mp4"
        thumb = ASSETS_ROOT / "previews" / f"{tid}_thumb.png"
        info = probe_media(p)
        if not info.get("exists"):
            errors.append(f"Missing template preview: {p.relative_to(REPO_ROOT)}")
            continue
        if not thumb.is_file() or thumb.stat().st_size < 100:
            errors.append(f"Missing or invalid thumbnail: {thumb.relative_to(REPO_ROOT)}")
        preview_present += 1
        video_total_bytes += info["size_bytes"]
        vid = info.get("video")
        if not vid or vid["codec"] != "h264":
            errors.append(f"{tid}_preview.mp4: expected h264 video, got {vid}")
        else:
            w, h = vid["width"], vid["height"]
            if min(w, h) < 180 or abs((w / max(h, 1)) - (16.0 / 9.0)) > 0.08:
                errors.append(f"{tid}_preview.mp4: invalid 16:9 dimensions {w}x{h}")
        dur_ms = info.get("duration_ms", 0)
        if not (2500 <= dur_ms <= 12000):
            errors.append(f"{tid}_preview.mp4: duration {dur_ms}ms out of 2500..12000ms")
        print(f"  OK {tid}_preview.mp4: {vid['width']}x{vid['height']} {vid['fps']:.1f}fps {dur_ms}ms {info['size_bytes']/1024:.1f}KB")

    max_bytes = int(max_video_mb * 1024 * 1024)
    print(
        f"Video bundle total ({movement_present}/10 movements + {preview_present}/18 previews): "
        f"{video_total_bytes / (1024 * 1024):.2f} MB (limit {max_video_mb:.2f} MB)"
    )
    if video_total_bytes > max_bytes:
        errors.append(
            f"Video bundle exceeds budget: {video_total_bytes / (1024 * 1024):.2f} MB > {max_video_mb:.2f} MB"
        )

    print("=== VERIFYING AUDIO TRACKS & SFX ===")
    index_path = ASSETS_ROOT / "templates" / "index.json"
    if not index_path.is_file():
        errors.append(f"Missing {index_path}")
    else:
        idx = json.loads(index_path.read_text(encoding="utf-8"))
        for track in idx.get("musicTracks", []):
            rel = track["assetPath"]
            ap = ASSETS_ROOT / rel
            info = probe_media(ap)
            if not info.get("exists"):
                errors.append(f"Missing music track: {rel}")
                continue
            aud = info.get("audio")
            if not aud or aud["codec"] not in {"aac", "vorbis", "opus", "pcm_s16le"}:
                errors.append(f"{rel}: unsupported codec {aud}")
            elif aud["sample_rate"] < 44100 or aud["channels"] < 2:
                errors.append(f"{rel}: expected >=44100Hz stereo, got {aud}")
            dur_ms = info.get("duration_ms", 0)
            if dur_ms < 10000:
                errors.append(f"{rel}: duration {dur_ms}ms < 10000ms")
            print(
                f"  OK {rel}: {aud['codec']} {aud['sample_rate']}Hz ch={aud['channels']} {dur_ms}ms {info['size_bytes']/1024:.1f}KB"
            )

    sfx_dir = ASSETS_ROOT / "audio" / "sfx"
    if sfx_dir.is_dir():
        for sfx in sorted(sfx_dir.glob("*")):
            if not sfx.is_file():
                continue
            info = probe_media(sfx)
            aud = info.get("audio")
            if not aud:
                errors.append(f"SFX undecodable: {sfx.name}")
            else:
                print(
                    f"  OK sfx/{sfx.name}: {aud['codec']} {aud['sample_rate']}Hz ch={aud['channels']} {info.get('duration_ms', 0)}ms"
                )

    for w in warnings:
        print(f"WARN: {w}")
    for e in errors:
        print(f"ERROR: {e}", file=sys.stderr)

    return 1 if errors else 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Short Film Maker FFmpeg asset ingestion & verification CLI")
    sub = parser.add_subparsers(dest="command", required=True)

    p_mov = sub.add_parser("movement", help="Normalize a 1:1 movement guide MP4")
    p_mov.add_argument("--input", required=True, type=Path)
    p_mov.add_argument("--id", required=True, choices=MOVEMENT_IDS)
    p_mov.add_argument("--duration", type=float, default=3.5)
    p_mov.add_argument("--crf", type=int, default=24)

    p_prev = sub.add_parser("preview", help="Normalize a 16:9 template preview MP4 + PNG thumbnail")
    p_prev.add_argument("--input", required=True, type=Path)
    p_prev.add_argument("--id", required=True, choices=TEMPLATE_IDS)
    p_prev.add_argument("--duration", type=float, default=6.5)
    p_prev.add_argument("--width", type=int, default=960)
    p_prev.add_argument("--height", type=int, default=540)
    p_prev.add_argument("--fps", type=int, default=24)
    p_prev.add_argument("--crf", type=int, default=23)

    p_aud = sub.add_parser("audio", help="Normalize stereo audio master to .m4a (-14 LUFS)")
    p_aud.add_argument("--input", required=True, type=Path)
    p_aud.add_argument("--id", required=True)
    p_aud.add_argument("--bitrate", default="128k")

    p_ver = sub.add_parser("verify", help="Verify bundled video and audio assets")
    p_ver.add_argument("--require-all-videos", action="store_true")
    p_ver.add_argument("--max-video-mb", type=float, default=25.0)

    args = parser.parse_args()
    if args.command == "movement":
        out = ingest_movement(args.input, args.id, args.duration, args.crf)
        print(f"Generated movement guide: {out}")
        return 0
    if args.command == "preview":
        out_v, out_t = ingest_preview(
            args.input, args.id, args.duration, args.width, args.height, args.fps, args.crf
        )
        print(f"Generated template preview: {out_v} and thumbnail: {out_t}")
        return 0
    if args.command == "audio":
        out = ingest_audio(args.input, args.id, args.bitrate)
        print(f"Generated audio master: {out}")
        return 0
    if args.command == "verify":
        return verify_assets(args.require_all_videos, args.max_video_mb)
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
