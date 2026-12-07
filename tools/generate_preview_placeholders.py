#!/usr/bin/env python3
"""Génère les vignettes PNG 320x180 distinctives et associe les aperçus MP4 H.264 synthétiques
des 5 nouveaux modèles de démonstration, en attendant les médias photoréalistes finaux.
"""

import os
import shutil
import struct
import zlib


def write_gradient_png(path: str, width: int, height: int, c1: tuple[int, int, int], c2: tuple[int, int, int], accent: tuple[int, int, int]) -> None:
    raw_rows = bytearray()
    for y in range(height):
        raw_rows.append(0)  # PNG filter type None
        ty = y / float(max(height - 1, 1))
        for x in range(width):
            tx = x / float(max(width - 1, 1))
            t = 0.55 * tx + 0.45 * ty
            r = int(c1[0] * (1.0 - t) + c2[0] * t)
            g = int(c1[1] * (1.0 - t) + c2[1] * t)
            b = int(c1[2] * (1.0 - t) + c2[2] * t)
            # Cadre cinéma / repère subtil en barre inférieure + vignette d'angle
            if 152 <= y <= 156 and 28 <= x <= 140:
                r, g, b = accent
            elif x < 4 or x >= width - 4 or y < 4 or y >= height - 4:
                r, g, b = int(r * 0.45), int(g * 0.45), int(b * 0.45)
            raw_rows.extend((r, g, b))

    def chunk(tag: bytes, payload: bytes) -> bytes:
        crc = zlib.crc32(tag + payload) & 0xFFFFFFFF
        return struct.pack(">I", len(payload)) + tag + payload + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    idat = zlib.compress(bytes(raw_rows), level=6)
    png_bytes = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png_bytes)


def main() -> None:
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    previews_dir = os.path.join(root, "app", "src", "main", "assets", "previews")

    specs = [
        ("velocity_flow_001", "gym_motivation_001_preview.mp4", (10, 28, 44), (18, 92, 114), (0, 229, 255)),
        ("glitch_hype_001", "city_discovery_001_preview.mp4", (20, 12, 34), (82, 24, 96), (236, 72, 153)),
        ("vintage_vlog_001", "coffee_moments_001_preview.mp4", (46, 32, 20), (118, 76, 38), (217, 119, 6)),
        ("couple_memories_001", "birthday_memories_001_preview.mp4", (52, 24, 38), (144, 68, 96), (244, 114, 182)),
        ("cinematic_trailer_001", "film_noir_001_preview.mp4", (12, 16, 26), (48, 34, 24), (245, 158, 11)),
    ]

    for tpl_id, base_mp4, c1, c2, accent in specs:
        png_path = os.path.join(previews_dir, f"{tpl_id}_thumb.png")
        mp4_path = os.path.join(previews_dir, f"{tpl_id}_preview.mp4")
        src_mp4 = os.path.join(previews_dir, base_mp4)
        write_gradient_png(png_path, 320, 180, c1, c2, accent)
        if not os.path.exists(src_mp4):
            raise FileNotFoundError(f"Missing baseline placeholder MP4: {src_mp4}")
        shutil.copyfile(src_mp4, mp4_path)
        print(f"Created {tpl_id}_thumb.png and placeholder {tpl_id}_preview.mp4")


if __name__ == "__main__":
    main()
