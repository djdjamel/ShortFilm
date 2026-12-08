#!/usr/bin/env python3
"""
Render all 10 camera movement guide MP4s (512x512, 24fps, 3.5-4.0s) and
18 template preview MP4s (960x540, 24fps, 6.5s) + PNG thumbnails from high-res
photorealistic plates using deterministic sub-pixel camera motion and FFmpeg H.264.

Usage:
  python tools/render_photoreal_assets.py --plates-dir <dir> [--crf-movement 24] [--crf-preview 24]
"""

from __future__ import annotations

import argparse
import math
import subprocess
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import ingest_media_assets as ingest  # noqa: E402


def smoothstep(u: float) -> float:
    u = max(0.0, min(1.0, u))
    return u * u * (3.0 - 2.0 * u)


def lerp(a: float, b: float, u: float) -> float:
    return a + (b - a) * u


def encode_frames_ffmpeg(
    frames_rgb: list[np.ndarray],
    width: int,
    height: int,
    fps: int,
    crf: int,
    out_mp4: Path,
) -> None:
    out_mp4.parent.mkdir(parents=True, exist_ok=True)
    exe = ingest.get_ffmpeg_exe()
    cmd = [
        exe,
        "-y",
        "-hide_banner",
        "-loglevel",
        "error",
        "-f",
        "rawvideo",
        "-pix_fmt",
        "rgb24",
        "-s",
        f"{width}x{height}",
        "-r",
        str(fps),
        "-i",
        "pipe:0",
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
        str(out_mp4),
    ]
    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE, stderr=subprocess.PIPE)
    assert proc.stdin is not None
    try:
        for frame in frames_rgb:
            proc.stdin.write(frame.tobytes())
        proc.stdin.close()
        stderr = proc.stderr.read().decode("utf-8", errors="replace") if proc.stderr else ""
        rc = proc.wait()
        if rc != 0:
            raise RuntimeError(f"FFmpeg encode failed for {out_mp4.name} ({rc}): {stderr}")
    finally:
        if proc.poll() is None:
            proc.kill()


def sample_affine(
    img: Image.Image,
    out_w: int,
    out_h: int,
    cx_norm: float,
    cy_norm: float,
    crop_w: float,
    crop_h: float,
    shear_x: float = 0.0,
) -> Image.Image:
    sw, sh = img.size
    crop_w = max(16.0, min(float(sw), crop_w))
    crop_h = max(16.0, min(float(sh), crop_h))
    cx = max(crop_w * 0.5, min(sw - crop_w * 0.5, cx_norm * sw))
    cy = max(crop_h * 0.5, min(sh - crop_h * 0.5, cy_norm * sh))

    sx = crop_w / float(out_w)
    sy = crop_h / float(out_h)
    x0 = cx - crop_w * 0.5 - shear_x * (out_h * 0.5) * sx
    y0 = cy - crop_h * 0.5
    matrix = (sx, shear_x * sx, x0, 0.0, sy, y0)
    return img.transform(
        (out_w, out_h),
        Image.Transform.AFFINE,
        matrix,
        resample=Image.Resampling.BICUBIC,
    )


def apply_static_water_ripple(arr: np.ndarray, t_norm: float) -> np.ndarray:
    """Gentle horizontal shimmer on bottom 34% reflective water while upper pier & borders stay locked."""
    out = arr.copy()
    h, w, _ = out.shape
    y_start = int(h * 0.66)
    ys = np.arange(y_start, h, dtype=np.float32)
    phase = 2.0 * math.pi * (t_norm * 2.0 + (ys - y_start) * 0.055)
    shifts = np.sin(phase) * 1.4
    xs_base = np.arange(w, dtype=np.float32)
    for idx, y in enumerate(range(y_start, h)):
        blend = min(1.0, (y - y_start) / 28.0)
        shift = shifts[idx] * blend
        src_x = np.clip(xs_base + shift, 0, w - 1)
        x0 = np.floor(src_x).astype(np.int32)
        x1 = np.minimum(x0 + 1, w - 1)
        frac = (src_x - x0)[:, None]
        row = out[y, x0] * (1.0 - frac) + out[y, x1] * frac
        shimmer = 1.0 + 0.022 * blend * math.sin(2.0 * math.pi * (t_norm * 2.0 + (y - y_start) * 0.09))
        out[y] = np.clip(row * shimmer, 0, 255).astype(np.uint8)
    return out


def make_soft_foreground_occluder(w: int, h: int, edge_ratio: float = 0.0) -> Image.Image:
    """Create a realistic blurred foreground stone archway / column RGBA matte."""
    # Draw vertical gradient dark warm limestone foreground edge with organic silhouette & soft bokeh blur
    col_w = int(w * 0.68)
    canvas = Image.new("RGBA", (col_w, h), (0, 0, 0, 0))
    arr = np.zeros((h, col_w, 4), dtype=np.uint8)
    ys = np.linspace(0.0, 1.0, h)
    # Slight architectural arch curve toward top
    arch_curve = (1.0 - np.clip((ys - 0.15) / 0.85, 0.0, 1.0)) ** 2 * int(col_w * 0.14)
    edge_x = int(col_w * 0.84) + arch_curve.astype(np.int32)
    for y in range(h):
        ex = min(col_w, int(edge_x[y]))
        arr[y, :ex, 0] = 28
        arr[y, :ex, 1] = 24
        arr[y, :ex, 2] = 21
        arr[y, :ex, 3] = 250
    canvas = Image.fromarray(arr, mode="RGBA").filter(ImageFilter.GaussianBlur(radius=14))
    return canvas


def make_parallax_column(w: int, h: int) -> Image.Image:
    col_w = max(56, int(w * 0.15))
    arr = np.zeros((h, col_w, 4), dtype=np.uint8)
    arr[:, int(col_w * 0.18) : int(col_w * 0.82), :3] = (24, 22, 20)
    arr[:, int(col_w * 0.18) : int(col_w * 0.82), 3] = 232
    return Image.fromarray(arr, mode="RGBA").filter(ImageFilter.GaussianBlur(radius=12))


def render_movement_guide(plate_path: Path, movement_id: str, out_mp4: Path, crf: int = 24) -> None:
    src = Image.open(plate_path).convert("RGB")
    sw, sh = src.size
    size = 512
    fps = 24
    duration = 4.0 if movement_id in {"tracking", "orbit"} else 3.5
    n_frames = int(round(duration * fps))
    frames: list[np.ndarray] = []

    reveal_occluder = make_soft_foreground_occluder(size, size) if movement_id == "reveal" else None
    parallax_col = make_parallax_column(size, size) if movement_id == "tracking" else None

    min_dim = float(min(sw, sh))
    for i in range(n_frames):
        u = i / max(1, n_frames - 1)
        su = smoothstep(u)

        if movement_id == "static":
            frame_img = sample_affine(src, size, size, 0.5, 0.5, min_dim, min_dim)
            arr = apply_static_water_ripple(np.asarray(frame_img), u)
            frames.append(arr)
            continue

        elif movement_id == "pan_left":
            # Camera pans right->left across wide 16:9 image (crop square equal height moving right->left)
            crop_s = sh * 0.94
            half_norm = (crop_s * 0.5) / sw
            cx = lerp(1.0 - half_norm - 0.01, half_norm + 0.01, u)
            frame_img = sample_affine(src, size, size, cx, 0.5, crop_s, crop_s)

        elif movement_id == "pan_right":
            crop_s = sh * 0.94
            half_norm = (crop_s * 0.5) / sw
            cx = lerp(half_norm + 0.01, 1.0 - half_norm - 0.01, u)
            frame_img = sample_affine(src, size, size, cx, 0.5, crop_s, crop_s)

        elif movement_id == "tilt_up":
            crop_s = sw * 0.94
            half_norm = (crop_s * 0.5) / sh
            cy = lerp(1.0 - half_norm - 0.01, half_norm + 0.01, u)
            frame_img = sample_affine(src, size, size, 0.5, cy, crop_s, crop_s)

        elif movement_id == "tilt_down":
            crop_s = sw * 0.94
            half_norm = (crop_s * 0.5) / sh
            cy = lerp(half_norm + 0.01, 1.0 - half_norm - 0.01, u)
            frame_img = sample_affine(src, size, size, 0.5, cy, crop_s, crop_s)

        elif movement_id == "tracking":
            crop_s = sh * 0.90
            half_norm = (crop_s * 0.5) / sw
            cx = lerp(half_norm + 0.03, 1.0 - half_norm - 0.03, u)
            base_img = sample_affine(src, size, size, cx, 0.5, crop_s, crop_s).convert("RGBA")
            assert parallax_col is not None
            # Foreground out-of-focus colonnade pillar gliding faster across screen to convey parallax
            px = int(lerp(size * 0.96, -parallax_col.width * 1.15, u))
            base_img.alpha_composite(parallax_col, dest=(px, 0))
            frame_img = base_img.convert("RGB")

        elif movement_id == "push_in":
            scale_crop = lerp(min_dim * 0.98, min_dim * 0.70, su)
            frame_img = sample_affine(src, size, size, 0.5, 0.5, scale_crop, scale_crop)

        elif movement_id == "pull_out":
            scale_crop = lerp(min_dim * 0.70, min_dim * 0.98, su)
            frame_img = sample_affine(src, size, size, 0.5, 0.5, scale_crop, scale_crop)

        elif movement_id == "reveal":
            crop_s = sh * 0.92
            half_norm = (crop_s * 0.5) / sw
            cx = lerp(half_norm + 0.04, 1.0 - half_norm - 0.04, smoothstep(min(1.0, u * 1.05)))
            base_img = sample_affine(src, size, size, cx, 0.5, crop_s, crop_s).convert("RGBA")
            assert reveal_occluder is not None
            # Stone archway covers left 58% at u=0, slides completely off left edge by u=0.58
            occ_u = smoothstep(min(1.0, u / 0.58))
            occ_x = int(lerp(-int(reveal_occluder.width * 0.10), -reveal_occluder.width - 12, occ_u))
            base_img.alpha_composite(reveal_occluder, dest=(occ_x, 0))
            frame_img = base_img.convert("RGB")

        elif movement_id == "orbit":
            # 120-degree orbit arc around centered subject
            crop_s = lerp(min_dim * 0.85, min_dim * 0.77, math.sin(math.pi * u))
            cx = 0.5 + lerp(-0.075, 0.075, su)
            cy = 0.5 - 0.03 * math.sin(math.pi * u)
            shear = lerp(-0.045, 0.045, su)
            frame_img = sample_affine(src, size, size, cx, cy, crop_s, crop_s, shear_x=shear)

        else:
            raise ValueError(f"Unsupported movement_id: {movement_id}")

        frames.append(np.asarray(frame_img))

    encode_frames_ffmpeg(frames, size, size, fps, crf, out_mp4)


def apply_template_grade(arr: np.ndarray, template_id: str) -> np.ndarray:
    """Apply subtle template-matched cinema color grading in float32 [0..255] space."""
    norm = arr / 255.0
    if template_id == "film_noir_001":
        luma = 0.299 * norm[:, :, 0] + 0.587 * norm[:, :, 1] + 0.114 * norm[:, :, 2]
        luma = np.clip((luma - 0.5) * 1.24 + 0.48, 0.0, 1.0)
        mono_rgb = np.stack([luma * 0.96, luma * 0.98, luma * 1.03], axis=-1)
        out = norm * 0.18 + mono_rgb * 0.82
        return np.clip(out * 255.0, 0.0, 255.0)

    if template_id in {"travel_cinematic_001", "coffee_moments_001", "couple_memories_001", "vintage_vlog_001", "birthday_memories_001"}:
        out = np.clip((norm - 0.5) * 1.07 + 0.5, 0.0, 1.0)
        out[:, :, 0] *= 1.06
        out[:, :, 1] *= 1.01
        out[:, :, 2] *= 0.91
    elif template_id in {"city_discovery_001", "weekend_escape_001", "velocity_flow_001", "glitch_hype_001"}:
        luma = 0.299 * norm[:, :, 0] + 0.587 * norm[:, :, 1] + 0.114 * norm[:, :, 2]
        shadow_w = np.clip(1.0 - luma * 1.6, 0.0, 1.0)[:, :, None]
        hi_w = np.clip((luma - 0.45) * 1.6, 0.0, 1.0)[:, :, None]
        out = np.clip((norm - 0.5) * 1.09 + 0.5, 0.0, 1.0)
        out = out + shadow_w * np.array([-0.03, 0.02, 0.06], dtype=np.float32) + hi_w * np.array([0.06, 0.02, -0.04], dtype=np.float32)
    elif template_id in {"gym_motivation_001", "cinematic_portrait_001", "cinematic_trailer_001"}:
        out = np.clip((norm - 0.5) * 1.13 + 0.48, 0.0, 1.0)
        out[:, :, 0] *= 0.97
        out[:, :, 1] *= 0.99
        out[:, :, 2] *= 1.04
    else:
        out = np.clip((norm - 0.5) * 1.05 + 0.51, 0.0, 1.0)
    return np.clip(out * 255.0, 0.0, 255.0)


def make_vignette_mask(w: int, h: int, strength: float = 0.24) -> np.ndarray:
    yy, xx = np.mgrid[0:h, 0:w]
    nx = (xx - w * 0.5) / (w * 0.5)
    ny = (yy - h * 0.5) / (h * 0.5)
    r2 = nx * nx + ny * ny
    mask = 1.0 - strength * np.clip((r2 - 0.35) / 1.15, 0.0, 1.0)
    return mask[:, :, None].astype(np.float32)


def render_template_preview(
    plate_path: Path,
    template_id: str,
    out_mp4: Path,
    out_thumb: Path,
    crf: int = 24,
) -> None:
    src = Image.open(plate_path).convert("RGB")
    sw, sh = src.size
    out_w, out_h = 960, 540
    fps = 24
    duration = 6.5
    n_frames = int(round(duration * fps))
    vignette = make_vignette_mask(out_w, out_h, strength=0.22)

    # Ensure source plate covers 16:9 aspect comfortably
    base_crop_w = min(float(sw), float(sh) * (16.0 / 9.0))
    base_crop_h = base_crop_w * (9.0 / 16.0)

    frames: list[np.ndarray] = []
    # Two-beat cinematic preview with a smooth 0.5s cross-dissolve at frames 72..84
    dissolve_start = 72
    dissolve_end = 84

    # Give variety across templates by alternating initial pan direction deterministically
    dir_sign = -1.0 if (sum(ord(c) for c in template_id) % 2 == 1) else 1.0

    for i in range(n_frames):
        u_total = i / max(1, n_frames - 1)
        if i <= dissolve_end:
            u1 = i / float(dissolve_end)
            cw1 = lerp(base_crop_w * 0.90, base_crop_w * 0.84, u1)
            ch1 = cw1 * (9.0 / 16.0)
            cx1 = 0.5 + dir_sign * lerp(-0.045, 0.045, u1)
            img1 = sample_affine(src, out_w, out_h, cx1, 0.50, cw1, ch1)
            arr = np.asarray(img1, dtype=np.float32)

        if i >= dissolve_start:
            u2 = smoothstep((i - dissolve_start) / float(n_frames - 1 - dissolve_start))
            cw2 = lerp(base_crop_w * 0.78, base_crop_w * 0.62, u2)
            ch2 = cw2 * (9.0 / 16.0)
            cx2 = 0.5 - dir_sign * lerp(-0.025, 0.015, u2)
            cy2 = lerp(0.51, 0.48, u2)
            img2 = sample_affine(src, out_w, out_h, cx2, cy2, cw2, ch2)
            arr2 = np.asarray(img2, dtype=np.float32)

            if i <= dissolve_end:
                alpha = (i - dissolve_start) / float(dissolve_end - dissolve_start)
                arr = arr * (1.0 - alpha) + arr2 * alpha
            else:
                arr = arr2

        # Apply template-matched color grading + vignette
        graded = apply_template_grade(arr, template_id)
        arr = np.clip(graded * vignette, 0.0, 255.0).astype(np.uint8)
        frames.append(arr)

    encode_frames_ffmpeg(frames, out_w, out_h, fps, crf, out_mp4)

    # Extract crisp midpoint thumbnail via FFmpeg
    out_thumb.parent.mkdir(parents=True, exist_ok=True)
    ingest.run_ffmpeg(
        [
            "-y",
            "-ss",
            "4.2",
            "-i",
            str(out_mp4),
            "-vframes",
            "1",
            str(out_thumb),
        ]
    )


def main() -> int:
    parser = argparse.ArgumentParser(description="Render 10 movement guides and 18 template previews from photoreal plates")
    parser.add_argument("--plates-dir", required=True, type=Path)
    parser.add_argument("--crf-movement", type=int, default=24)
    parser.add_argument("--crf-preview", type=int, default=24)
    args = parser.parse_args()

    mov_dir = args.plates_dir / "movements"
    prev_dir = args.plates_dir / "previews"

    print("=== RENDERING 10 MOVEMENT GUIDES ===")
    for mid in ingest.MOVEMENT_IDS:
        plate = mov_dir / f"{mid}.png"
        if not plate.is_file():
            raise FileNotFoundError(f"Missing movement plate: {plate}")
        out_mp4 = ingest.ASSETS_ROOT / "guides" / "movements" / f"{mid}.mp4"
        render_movement_guide(plate, mid, out_mp4, crf=args.crf_movement)
        print(f"  Rendered {out_mp4.name} ({out_mp4.stat().st_size / 1024:.1f} KB)")

    print("=== RENDERING 18 TEMPLATE PREVIEWS ===")
    for tid in ingest.TEMPLATE_IDS:
        plate = prev_dir / f"{tid}.png"
        if not plate.is_file():
            raise FileNotFoundError(f"Missing preview plate: {plate}")
        out_mp4 = ingest.ASSETS_ROOT / "previews" / f"{tid}_preview.mp4"
        out_thumb = ingest.ASSETS_ROOT / "previews" / f"{tid}_thumb.png"
        render_template_preview(plate, tid, out_mp4, out_thumb, crf=args.crf_preview)
        print(
            f"  Rendered {out_mp4.name} ({out_mp4.stat().st_size / 1024:.1f} KB) + "
            f"{out_thumb.name} ({out_thumb.stat().st_size / 1024:.1f} KB)"
        )

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
