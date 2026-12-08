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


def ease_in_out_cubic(u: float) -> float:
    u = max(0.0, min(1.0, u))
    if u < 0.5:
        return 4.0 * u * u * u
    return 1.0 - ((-2.0 * u + 2.0) ** 3) / 2.0


def speed_ramp_curve(u: float) -> float:
    """Slow entry -> rapid mid-shot burst -> crisp settle."""
    u = max(0.0, min(1.0, u))
    return 0.5 + 0.5 * math.tanh(4.2 * (u - 0.5)) / math.tanh(2.1)


def render_shot_frame(
    src: Image.Image,
    out_w: int,
    out_h: int,
    base_crop_w: float,
    motion: str,
    u: float,
    rng: np.random.Generator | None = None,
) -> np.ndarray:
    """Sample a single shot frame from high-res source plate with distinct camera choreography."""
    u = max(0.0, min(1.0, u))
    su = smoothstep(u)
    cu = ease_in_out_cubic(u)
    ru = speed_ramp_curve(u)
    aspect = 9.0 / 16.0
    shear = 0.0

    if motion == "pan_right":
        cw = base_crop_w * lerp(0.74, 0.72, u)
        cx = lerp(0.36, 0.64, su)
        cy = 0.50 + 0.01 * math.sin(math.pi * u)
    elif motion == "pan_left":
        cw = base_crop_w * lerp(0.72, 0.75, u)
        cx = lerp(0.64, 0.36, su)
        cy = 0.50 - 0.01 * math.sin(math.pi * u)
    elif motion == "tilt_up":
        cw = base_crop_w * lerp(0.74, 0.71, u)
        cx = 0.50
        cy = lerp(0.64, 0.36, su)
    elif motion == "tilt_down":
        cw = base_crop_w * lerp(0.71, 0.75, u)
        cx = 0.50
        cy = lerp(0.36, 0.64, su)
    elif motion == "push_in":
        cw = base_crop_w * lerp(0.95, 0.56, su)
        cx = lerp(0.50, 0.51, u)
        cy = lerp(0.51, 0.48, u)
    elif motion == "macro_push_in":
        cw = base_crop_w * lerp(0.76, 0.48, ease_in_out_cubic(u))
        cx = lerp(0.49, 0.52, su)
        cy = lerp(0.52, 0.48, su)
    elif motion == "pull_out":
        cw = base_crop_w * lerp(0.56, 0.96, su)
        cx = lerp(0.51, 0.50, u)
        cy = lerp(0.48, 0.50, u)
    elif motion == "orbit":
        cw = base_crop_w * lerp(0.74, 0.66, math.sin(math.pi * u))
        cx = 0.50 + lerp(-0.10, 0.10, su)
        cy = 0.50 - 0.035 * math.sin(math.pi * u)
        shear = lerp(-0.042, 0.042, su)
    elif motion == "dutch_orbit":
        cw = base_crop_w * lerp(0.72, 0.65, math.sin(math.pi * u))
        cx = 0.50 + lerp(0.09, -0.09, cu)
        cy = 0.49 + 0.025 * math.sin(math.pi * u)
        shear = lerp(0.055, -0.055, cu)
    elif motion == "handheld_static":
        cw = base_crop_w * (0.83 - 0.025 * u)
        cx = 0.50 + 0.011 * math.sin(2.0 * math.pi * u * 1.5)
        cy = 0.50 + 0.008 * math.cos(2.0 * math.pi * u * 1.1)
    elif motion == "speed_push_in":
        cw = base_crop_w * lerp(0.96, 0.52, ru)
        cx = 0.50
        cy = lerp(0.51, 0.48, ru)
    elif motion == "speed_pull_out":
        cw = base_crop_w * lerp(0.52, 0.96, ru)
        cx = 0.50
        cy = lerp(0.48, 0.50, ru)
    elif motion == "speed_pan_right":
        cw = base_crop_w * lerp(0.72, 0.66, math.sin(math.pi * u))
        cx = lerp(0.35, 0.65, ru)
        cy = 0.50
    elif motion == "diagonal_pull_out":
        cw = base_crop_w * lerp(0.58, 0.94, su)
        cx = lerp(0.43, 0.55, su)
        cy = lerp(0.44, 0.53, su)
    elif motion == "tilt_pull_out":
        cw = base_crop_w * lerp(0.60, 0.96, su)
        cx = 0.50
        cy = lerp(0.38, 0.52, su)
    elif motion == "cradle_orbit":
        cw = base_crop_w * lerp(0.84, 0.76, smoothstep(u))
        cx = 0.50 + 0.045 * math.sin(math.pi * (u - 0.5))
        cy = 0.50 - 0.02 * math.sin(math.pi * u)
        shear = 0.018 * math.sin(math.pi * (u - 0.5))
    elif motion == "slow_push_in":
        cw = base_crop_w * lerp(0.94, 0.72, smoothstep(u))
        cx = 0.50
        cy = lerp(0.50, 0.485, u)
    else:
        raise ValueError(f"Unsupported shot motion: {motion}")

    img = sample_affine(src, out_w, out_h, cx, cy, cw, cw * aspect, shear_x=shear)
    arr = np.asarray(img, dtype=np.float32)

    if motion == "speed_push_in" and rng is not None and 0.35 < u < 0.65:
        dx = int(rng.integers(-2, 3))
        dy = int(rng.integers(-2, 3))
        if dx or dy:
            arr = np.roll(np.roll(arr, dx, axis=1), dy, axis=0)
    return arr


def horizontal_motion_blur(arr: np.ndarray, radius_px: int) -> np.ndarray:
    """Fast box-weighted directional horizontal blur for whip-pan transitions."""
    if radius_px <= 1:
        return arr
    offsets = (-radius_px, -radius_px // 2, 0, radius_px // 2, radius_px)
    acc = np.zeros_like(arr, dtype=np.float32)
    for off in offsets:
        acc += np.roll(arr, off, axis=1)
    return acc / float(len(offsets))


def radial_zoom_blur(arr: np.ndarray, strength: float) -> np.ndarray:
    """Fast multi-scale zoom blur toward center for velocity_flow transitions."""
    if strength <= 0.01:
        return arr
    h, w, _ = arr.shape
    base = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))
    acc = arr * 0.40
    for scale in (1.0 + 0.06 * strength, 1.0 + 0.13 * strength):
        cw = w / scale
        ch = h / scale
        x0 = (w - cw) * 0.5
        y0 = (h - ch) * 0.5
        zoomed = base.crop((x0, y0, x0 + cw, y0 + ch)).resize((w, h), Image.Resampling.BILINEAR)
        acc += np.asarray(zoomed, dtype=np.float32) * 0.30
    return acc


def apply_glitch_effect(arr: np.ndarray, amount: float, rng: np.random.Generator) -> np.ndarray:
    """Digital RGB channel split, slice displacement, and subtle scanlines."""
    h, w, _ = arr.shape
    out = arr.copy()
    shift_r = max(4, int(22 * amount))
    shift_b = -max(4, int(18 * amount))
    out[:, :, 0] = np.roll(arr[:, :, 0], shift_r, axis=1)
    out[:, :, 2] = np.roll(arr[:, :, 2], shift_b, axis=1)

    n_slices = 6
    for _ in range(n_slices):
        y0 = int(rng.integers(0, max(1, h - 24)))
        bh = int(rng.integers(8, 28))
        y1 = min(h, y0 + bh)
        dx = int(rng.integers(-int(48 * amount), int(48 * amount) + 1))
        out[y0:y1] = np.roll(out[y0:y1], dx, axis=1)

    # Scanline contrast pulse on every 4th row
    out[::4] *= 1.0 - 0.18 * amount
    return np.clip(out, 0.0, 255.0)


def apply_transition_composite(
    a: np.ndarray,
    b: np.ndarray,
    trans: str,
    p: float,
    rng: np.random.Generator,
) -> np.ndarray:
    """Composite outgoing frame `a` and incoming frame `b` over transition progress p in [0, 1]."""
    p = max(0.0, min(1.0, p))
    if trans == "cross_dissolve":
        sp = smoothstep(p)
        return a * (1.0 - sp) + b * sp

    if trans == "fade_black":
        # Fade A down to deep black in first half, fade B up in second half
        if p < 0.5:
            return a * smoothstep(1.0 - p * 2.0)
        return b * smoothstep((p - 0.5) * 2.0)

    if trans == "flash_cut":
        base = a if p < 0.5 else b
        flash = max(0.0, 1.0 - abs(p - 0.5) * 2.4)
        return np.clip(base * (1.0 - 0.85 * flash) + 255.0 * (0.85 * flash), 0.0, 255.0)

    if trans == "whip_pan":
        sp = ease_in_out_cubic(p)
        w = a.shape[1]
        blur_r = int(28 * math.sin(math.pi * sp))
        a_blur = horizontal_motion_blur(a, blur_r)
        b_blur = horizontal_motion_blur(b, blur_r)
        split_x = max(1, min(w - 1, int(round((1.0 - sp) * w))))
        out = np.empty_like(a)
        out[:, :split_x] = a_blur[:, w - split_x :]
        out[:, split_x:] = b_blur[:, : w - split_x]
        return out

    if trans == "zoom_blur":
        sp = ease_in_out_cubic(p)
        blur_strength = math.sin(math.pi * sp) * 1.4
        base = a * (1.0 - sp) + b * sp
        return radial_zoom_blur(base, blur_strength)

    if trans == "wipe_right":
        sp = ease_in_out_cubic(p)
        w = a.shape[1]
        cut_x = max(0, min(w, int(round(sp * w))))
        out = a.copy()
        out[:, :cut_x] = b[:, :cut_x]
        if 2 < cut_x < w - 2:
            out[:, cut_x - 2 : cut_x + 2] = np.clip(out[:, cut_x - 2 : cut_x + 2] + 35.0, 0.0, 255.0)
        return out

    if trans == "wipe_left":
        sp = ease_in_out_cubic(p)
        w = a.shape[1]
        cut_x = max(0, min(w, int(round((1.0 - sp) * w))))
        out = a.copy()
        out[:, cut_x:] = b[:, cut_x:]
        if 2 < cut_x < w - 2:
            out[:, cut_x - 2 : cut_x + 2] = np.clip(out[:, cut_x - 2 : cut_x + 2] + 35.0, 0.0, 255.0)
        return out

    if trans == "light_leak_burn":
        sp = smoothstep(p)
        h, w, _ = a.shape
        yy, xx = np.mgrid[0:h, 0:w]
        nx = xx / float(w)
        ny = yy / float(h)
        leak = np.exp(-(((nx - (1.1 - 0.9 * sp)) ** 2) / 0.16 + ((ny - 0.18) ** 2) / 0.25))
        flare = math.sin(math.pi * sp)
        burn = leak[:, :, None] * flare * np.array([245.0, 145.0, 58.0], dtype=np.float32) * 0.85
        return np.clip(a * (1.0 - sp) + b * sp + burn, 0.0, 255.0)

    if trans == "glitch":
        base = a if p < 0.5 else b
        amount = math.sin(math.pi * p)
        return apply_glitch_effect(base, amount, rng)

    return b


def apply_template_grade(arr: np.ndarray, template_id: str) -> np.ndarray:
    """Apply template-matched cinema color grading in float32 [0..255] space."""
    norm = arr / 255.0
    if template_id == "film_noir_001":
        luma = 0.299 * norm[:, :, 0] + 0.587 * norm[:, :, 1] + 0.114 * norm[:, :, 2]
        luma = np.clip((luma - 0.5) * 1.32 + 0.47, 0.0, 1.0)
        mono_rgb = np.stack([luma * 0.95, luma * 0.98, luma * 1.04], axis=-1)
        out = norm * 0.12 + mono_rgb * 0.88
        return np.clip(out * 255.0, 0.0, 255.0)

    if template_id in {"travel_cinematic_001", "couple_memories_001", "birthday_memories_001", "food_commercial_001"}:
        out = np.clip((norm - 0.5) * 1.08 + 0.50, 0.0, 1.0)
        out[:, :, 0] *= 1.07
        out[:, :, 1] *= 1.01
        out[:, :, 2] *= 0.90
    elif template_id in {"coffee_moments_001", "vintage_vlog_001"}:
        # Warm Kodachrome fade with slightly lifted blacks
        out = np.clip((norm - 0.5) * 1.02 + 0.515, 0.0, 1.0)
        out[:, :, 0] = out[:, :, 0] * 1.05 + 0.02
        out[:, :, 1] = out[:, :, 1] * 1.01 + 0.015
        out[:, :, 2] = out[:, :, 2] * 0.86 + 0.03
    elif template_id == "baby_memories_001":
        # Soft pastel highlight lift
        out = np.clip((norm - 0.5) * 0.96 + 0.53, 0.0, 1.0)
        out[:, :, 0] *= 1.03
        out[:, :, 1] *= 1.02
        out[:, :, 2] *= 1.01
    elif template_id in {"city_discovery_001", "weekend_escape_001", "velocity_flow_001", "alpine_roadtrip_001"}:
        luma = 0.299 * norm[:, :, 0] + 0.587 * norm[:, :, 1] + 0.114 * norm[:, :, 2]
        shadow_w = np.clip(1.0 - luma * 1.6, 0.0, 1.0)[:, :, None]
        hi_w = np.clip((luma - 0.45) * 1.6, 0.0, 1.0)[:, :, None]
        out = np.clip((norm - 0.5) * 1.11 + 0.50, 0.0, 1.0)
        out = out + shadow_w * np.array([-0.03, 0.02, 0.07], dtype=np.float32) + hi_w * np.array([0.07, 0.02, -0.04], dtype=np.float32)
    elif template_id == "glitch_hype_001":
        out = np.clip((norm - 0.5) * 1.16 + 0.49, 0.0, 1.0)
        out[:, :, 0] *= 1.04
        out[:, :, 1] *= 0.96
        out[:, :, 2] *= 1.09
    elif template_id in {"gym_motivation_001", "cinematic_portrait_001", "cinematic_trailer_001"}:
        out = np.clip((norm - 0.5) * 1.15 + 0.48, 0.0, 1.0)
        out[:, :, 0] *= 0.96
        out[:, :, 1] *= 0.99
        out[:, :, 2] *= 1.05
    else:
        out = np.clip((norm - 0.5) * 1.07 + 0.51, 0.0, 1.0)
    return np.clip(out * 255.0, 0.0, 255.0)


def make_vignette_mask(w: int, h: int, strength: float = 0.24) -> np.ndarray:
    yy, xx = np.mgrid[0:h, 0:w]
    nx = (xx - w * 0.5) / (w * 0.5)
    ny = (yy - h * 0.5) / (h * 0.5)
    r2 = nx * nx + ny * ny
    mask = 1.0 - strength * np.clip((r2 - 0.35) / 1.15, 0.0, 1.0)
    return mask[:, :, None].astype(np.float32)


def make_top_right_leak_mask(w: int, h: int) -> np.ndarray:
    yy, xx = np.mgrid[0:h, 0:w]
    nx = xx / float(w)
    ny = yy / float(h)
    glow = np.exp(-(((nx - 0.95) ** 2) / 0.14 + ((ny - 0.08) ** 2) / 0.18))
    return (glow[:, :, None] * np.array([240.0, 145.0, 62.0], dtype=np.float32)).astype(np.float32)


def build_letterbox_rows(out_w: int, out_h: int) -> int:
    """Compute black bar height per side for 2.35:1 cinema scope inside 16:9."""
    active_h = int(round(out_w / 2.35))
    return max(0, (out_h - active_h) // 2)


# Per-template multi-shot preview recipe (all sum over 156 frames = 6.5s @ 24fps):
#   shots: list of (motion_name, frame_duration)
#   transitions: list of (transition_name, half_or_full_window_frames), len == len(shots) - 1
#   fade_edges: (fade_in_frames, fade_out_frames)
#   vignette: vignette strength
#   letterbox: bool (2.35:1 cinema scope)
#   light_leak: float strength (subtle top-right golden leak pulse)
#   thumb_sec: non-black representative frame timestamp for crisp thumbnail
TEMPLATE_PREVIEW_RECIPES: dict[str, dict[str, object]] = {
    "travel_cinematic_001": {
        "shots": [("pan_right", 56), ("tilt_up", 48), ("pull_out", 52)],
        "transitions": [("cross_dissolve", 12), ("cross_dissolve", 12)],
        "fade_edges": (0, 0),
        "vignette": 0.22,
        "letterbox": False,
        "light_leak": 0.16,
        "thumb_sec": 3.4,
    },
    "weekend_escape_001": {
        "shots": [("pan_right", 52), ("push_in", 48), ("diagonal_pull_out", 56)],
        "transitions": [("whip_pan", 8), ("cross_dissolve", 12)],
        "fade_edges": (0, 0),
        "vignette": 0.18,
        "letterbox": False,
        "light_leak": 0.12,
        "thumb_sec": 3.2,
    },
    "city_discovery_001": {
        "shots": [("tilt_up", 40), ("pan_left", 38), ("push_in", 38), ("pull_out", 40)],
        "transitions": [("whip_pan", 7), ("cut", 0), ("whip_pan", 7)],
        "fade_edges": (0, 0),
        "vignette": 0.22,
        "letterbox": False,
        "light_leak": 0.0,
        "thumb_sec": 3.8,
    },
    "day_in_my_life_001": {
        "shots": [("handheld_static", 48), ("pan_left", 52), ("push_in", 56)],
        "transitions": [("cut", 0), ("cross_dissolve", 10)],
        "fade_edges": (0, 0),
        "vignette": 0.14,
        "letterbox": False,
        "light_leak": 0.08,
        "thumb_sec": 3.2,
    },
    "coffee_moments_001": {
        "shots": [("tilt_down", 52), ("orbit", 54), ("macro_push_in", 50)],
        "transitions": [("cross_dissolve", 14), ("cross_dissolve", 14)],
        "fade_edges": (0, 0),
        "vignette": 0.20,
        "letterbox": False,
        "light_leak": 0.14,
        "thumb_sec": 3.3,
    },
    "birthday_memories_001": {
        "shots": [("pull_out", 38), ("pan_right", 38), ("tilt_up", 40), ("push_in", 40)],
        "transitions": [("flash_cut", 5), ("cross_dissolve", 10), ("flash_cut", 5)],
        "fade_edges": (0, 0),
        "vignette": 0.16,
        "letterbox": False,
        "light_leak": 0.18,
        "thumb_sec": 5.6,
    },
    "baby_memories_001": {
        "shots": [("slow_push_in", 78), ("cradle_orbit", 78)],
        "transitions": [("cross_dissolve", 24)],
        "fade_edges": (8, 8),
        "vignette": 0.10,
        "letterbox": False,
        "light_leak": 0.10,
        "thumb_sec": 1.6,
    },
    "product_showcase_001": {
        "shots": [("orbit", 42), ("tilt_down", 36), ("pan_left", 38), ("pull_out", 40)],
        "transitions": [("wipe_right", 8), ("cut", 0), ("wipe_left", 8)],
        "fade_edges": (0, 0),
        "vignette": 0.12,
        "letterbox": False,
        "light_leak": 0.0,
        "thumb_sec": 2.4,
    },
    "food_commercial_001": {
        "shots": [("tilt_down", 38), ("macro_push_in", 42), ("pan_right", 38), ("pull_out", 38)],
        "transitions": [("whip_pan", 7), ("cross_dissolve", 10), ("cross_dissolve", 10)],
        "fade_edges": (0, 0),
        "vignette": 0.20,
        "letterbox": False,
        "light_leak": 0.0,
        "thumb_sec": 2.6,
    },
    "gym_motivation_001": {
        "shots": [("speed_push_in", 32), ("tilt_up", 30), ("push_in", 32), ("pan_left", 30), ("pull_out", 32)],
        "transitions": [("cut", 0), ("cut", 0), ("flash_cut", 4), ("cut", 0)],
        "fade_edges": (0, 0),
        "vignette": 0.30,
        "letterbox": False,
        "light_leak": 0.0,
        "thumb_sec": 1.9,
    },
    "cinematic_portrait_001": {
        "shots": [("tilt_down", 52), ("orbit", 52), ("push_in", 52)],
        "transitions": [("cross_dissolve", 14), ("cross_dissolve", 14)],
        "fade_edges": (10, 10),
        "vignette": 0.28,
        "letterbox": False,
        "light_leak": 0.0,
        "thumb_sec": 3.2,
    },
    "velocity_flow_001": {
        "shots": [("speed_push_in", 40), ("speed_pull_out", 38), ("speed_pan_right", 40), ("push_in", 38)],
        "transitions": [("zoom_blur", 9), ("whip_pan", 7), ("zoom_blur", 9)],
        "fade_edges": (0, 0),
        "vignette": 0.22,
        "letterbox": False,
        "light_leak": 0.0,
        "thumb_sec": 2.4,
    },
    "glitch_hype_001": {
        "shots": [("push_in", 32), ("pan_left", 30), ("orbit", 32), ("tilt_up", 30), ("pull_out", 32)],
        "transitions": [("glitch", 6), ("glitch", 6), ("glitch", 6), ("glitch", 6)],
        "fade_edges": (0, 0),
        "vignette": 0.28,
        "letterbox": False,
        "light_leak": 0.0,
        "thumb_sec": 2.0,
    },
    "vintage_vlog_001": {
        "shots": [("pan_right", 52), ("tilt_up", 52), ("pull_out", 52)],
        "transitions": [("light_leak_burn", 12), ("light_leak_burn", 12)],
        "fade_edges": (0, 0),
        "vignette": 0.26,
        "letterbox": False,
        "light_leak": 0.26,
        "thumb_sec": 3.2,
    },
    "couple_memories_001": {
        "shots": [("orbit", 54), ("pull_out", 50), ("push_in", 52)],
        "transitions": [("cross_dissolve", 14), ("cross_dissolve", 14)],
        "fade_edges": (6, 8),
        "vignette": 0.20,
        "letterbox": False,
        "light_leak": 0.22,
        "thumb_sec": 3.2,
    },
    "cinematic_trailer_001": {
        "shots": [("pan_right", 40), ("tilt_up", 38), ("push_in", 38), ("pull_out", 40)],
        "transitions": [("fade_black", 10), ("fade_black", 10), ("fade_black", 10)],
        "fade_edges": (10, 12),
        "vignette": 0.34,
        "letterbox": True,
        "light_leak": 0.0,
        "thumb_sec": 2.4,
    },
    "alpine_roadtrip_001": {
        "shots": [("pan_left", 52), ("tilt_pull_out", 52), ("push_in", 52)],
        "transitions": [("cross_dissolve", 12), ("whip_pan", 8)],
        "fade_edges": (0, 0),
        "vignette": 0.18,
        "letterbox": False,
        "light_leak": 0.0,
        "thumb_sec": 3.2,
    },
    "film_noir_001": {
        "shots": [("tilt_down", 52), ("dutch_orbit", 52), ("pull_out", 52)],
        "transitions": [("fade_black", 12), ("cross_dissolve", 12)],
        "fade_edges": (12, 14),
        "vignette": 0.42,
        "letterbox": True,
        "light_leak": 0.0,
        "thumb_sec": 3.2,
    },
}


def render_template_preview(
    plate_path: Path,
    template_id: str,
    out_mp4: Path,
    out_thumb: Path,
    crf: int = 24,
) -> None:
    if template_id not in TEMPLATE_PREVIEW_RECIPES:
        raise ValueError(f"Missing preview choreography recipe for template_id={template_id}")

    recipe = TEMPLATE_PREVIEW_RECIPES[template_id]
    shots: list[tuple[str, int]] = recipe["shots"]  # type: ignore[assignment]
    transitions: list[tuple[str, int]] = recipe["transitions"]  # type: ignore[assignment]
    fade_in_f, fade_out_f = recipe["fade_edges"]  # type: ignore[misc]
    vignette_strength: float = float(recipe["vignette"])  # type: ignore[arg-type]
    use_letterbox: bool = bool(recipe["letterbox"])
    light_leak_strength: float = float(recipe["light_leak"])  # type: ignore[arg-type]
    thumb_sec: float = float(recipe["thumb_sec"])  # type: ignore[arg-type]

    src = Image.open(plate_path).convert("RGB")
    sw, sh = src.size
    out_w, out_h = 960, 540
    fps = 24
    n_frames = sum(d for _, d in shots)
    vignette = make_vignette_mask(out_w, out_h, strength=vignette_strength)
    leak_mask = make_top_right_leak_mask(out_w, out_h) if light_leak_strength > 0.0 else None
    letterbox_bar_h = build_letterbox_rows(out_w, out_h) if use_letterbox else 0

    base_crop_w = min(float(sw), float(sh) * (16.0 / 9.0))
    rng = np.random.default_rng(abs(hash(template_id)) % (2**31 - 1))

    # Build cut boundaries [start, end) for each shot
    starts: list[int] = []
    ends: list[int] = []
    cursor = 0
    for _, dur in shots:
        starts.append(cursor)
        cursor += dur
        ends.append(cursor)

    frames: list[np.ndarray] = []
    for i in range(n_frames):
        u_total = i / max(1, n_frames - 1)
        # Find active shot k containing frame i
        k = 0
        for idx, (s_k, e_k) in enumerate(zip(starts, ends)):
            if s_k <= i < e_k:
                k = idx
                break

        # Evaluate outgoing/incoming transition overlap centered on cut boundary
        arr: np.ndarray | None = None
        for c_idx in range(len(transitions)):
            trans_name, trans_len = transitions[c_idx]
            if trans_len <= 0:
                continue
            cut_pos = ends[c_idx]
            t_start = cut_pos - trans_len // 2
            t_end = t_start + trans_len
            if t_start <= i < t_end:
                p = (i - t_start) / float(max(1, trans_len - 1))
                u_a = min(1.0, (i - starts[c_idx]) / float(max(1, (ends[c_idx] - starts[c_idx]) + trans_len // 2)))
                u_b = max(0.0, (i - (starts[c_idx + 1] - trans_len // 2)) / float(max(1, (ends[c_idx + 1] - starts[c_idx + 1]) + trans_len // 2)))
                frame_a = render_shot_frame(src, out_w, out_h, base_crop_w, shots[c_idx][0], u_a, rng)
                frame_b = render_shot_frame(src, out_w, out_h, base_crop_w, shots[c_idx + 1][0], u_b, rng)
                arr = apply_transition_composite(frame_a, frame_b, trans_name, p, rng)
                break

        if arr is None:
            u_shot = (i - starts[k]) / float(max(1, ends[k] - starts[k] - 1))
            arr = render_shot_frame(src, out_w, out_h, base_crop_w, shots[k][0], u_shot, rng)

        # Mid-frame glitch impact accent on glitch_hype_001 during middle shot
        if template_id == "glitch_hype_001" and k == 2 and i == (starts[2] + ends[2]) // 2:
            arr = apply_glitch_effect(arr, 0.75, rng)

        graded = apply_template_grade(arr, template_id)
        graded = graded * vignette

        if leak_mask is not None:
            pulse = 0.55 + 0.45 * math.sin(2.0 * math.pi * (u_total * 1.5))
            graded = graded + leak_mask * (light_leak_strength * pulse)

        # Edge fade in/out for theatrical templates
        edge_gain = 1.0
        if fade_in_f > 0 and i < fade_in_f:
            edge_gain *= smoothstep(i / float(fade_in_f))
        if fade_out_f > 0 and i >= n_frames - fade_out_f:
            edge_gain *= smoothstep((n_frames - 1 - i) / float(fade_out_f))
        if edge_gain < 1.0:
            graded *= edge_gain

        if letterbox_bar_h > 0:
            graded[:letterbox_bar_h, :, :] = 0.0
            graded[out_h - letterbox_bar_h :, :, :] = 0.0

        frames.append(np.clip(graded, 0.0, 255.0).astype(np.uint8))

    encode_frames_ffmpeg(frames, out_w, out_h, fps, crf, out_mp4)

    # Extract crisp non-black midpoint thumbnail via FFmpeg
    out_thumb.parent.mkdir(parents=True, exist_ok=True)
    ingest.run_ffmpeg(
        [
            "-y",
            "-ss",
            f"{thumb_sec:.2f}",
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
    parser.add_argument("--only-previews", action="store_true", help="Skip movement guides and only render the 18 template previews")
    args = parser.parse_args()

    mov_dir = args.plates_dir / "movements"
    prev_dir = args.plates_dir / "previews"

    if not args.only_previews:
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
