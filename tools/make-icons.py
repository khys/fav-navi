#!/usr/bin/env python3
"""よく行く店ナビ launcher icons: navy map-pin line glyph on white.

Matches the adaptive-icon vector foreground. All ink stays inside the
central safe circle (radius 33 of the 108 canvas); the farthest point is
the pin tip, 26 units from center. Generates legacy mipmap PNGs and a
masked preview (circle + squircle) under preview/.
Run: python3 tools/make-icons.py
"""
import math
import os
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
RES = os.path.join(ROOT, "app/src/main/res")
NAVY = (0x23, 0x2F, 0x3E, 255)
WHITE = (255, 255, 255, 255)
SS = 8  # supersampling


def draw_pin(size):
    """Pin glyph on transparent ground, coordinates in a 108 canvas."""
    img = Image.new("RGBA", (size * SS, size * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    s = size * SS / 108.0

    def pt(x, y):
        return (x * s, y * s)

    # Pin outline: circle arc (center 54,47 r16) flowing into the tip (54,80).
    # Approximate the two cubic sides with sampled points.
    pts = []
    for deg in range(140, 401, 4):  # arc from lower-left over the top to lower-right
        rad = math.radians(deg)
        pts.append(pt(54 + 16 * math.cos(rad), 47 + 16 * math.sin(rad)))
    # right side down to tip, then left side back up (quadratic-ish sampling)
    def quad(p0, p1, p2, n=24):
        out = []
        for i in range(1, n + 1):
            t = i / n
            x = (1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t ** 2 * p2[0]
            y = (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t ** 2 * p2[1]
            out.append(pt(x, y))
        return out

    right = (54 + 16 * math.cos(math.radians(40)), 47 + 16 * math.sin(math.radians(40)))
    left = (54 + 16 * math.cos(math.radians(140)), 47 + 16 * math.sin(math.radians(140)))
    pts += quad(right, (68, 66), (54, 80))
    pts += quad((54, 80), (40, 66), left)
    d.line(pts + [pts[0]], fill=NAVY, width=max(1, round(4 * s)), joint="curve")
    # Round caps at the arc/side junctions and the tip so no gap shows.
    jr = 2 * s
    for jx, jy in [left, right, (54, 80)]:
        cx, cy = pt(jx, jy)
        d.ellipse([cx - jr, cy - jr, cx + jr, cy + jr], fill=NAVY)
    # Inner dot
    r = 6 * s
    cx, cy = pt(54, 47)
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=NAVY)
    return img.resize((size, size), Image.LANCZOS)


def legacy(size):
    img = Image.new("RGBA", (size, size), WHITE)
    img.alpha_composite(draw_pin(size))
    return img


def masked(size, shape):
    img = legacy(size)
    mask = Image.new("L", (size * SS, size * SS), 0)
    md = ImageDraw.Draw(mask)
    if shape == "circle":
        md.ellipse([0, 0, size * SS, size * SS], fill=255)
    else:  # squircle-ish rounded rect
        md.rounded_rectangle([0, 0, size * SS, size * SS],
                             radius=size * SS * 0.28, fill=255)
    mask = mask.resize((size, size), Image.LANCZOS)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


def main():
    for density, size in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96),
                          ("xxhdpi", 144), ("xxxhdpi", 192)]:
        folder = os.path.join(RES, f"mipmap-{density}")
        os.makedirs(folder, exist_ok=True)
        legacy(size).save(os.path.join(folder, "ic_launcher.png"))
        masked(size, "circle").save(os.path.join(folder, "ic_launcher_round.png"))
    preview_dir = os.path.join(ROOT, "preview")
    os.makedirs(preview_dir, exist_ok=True)
    preview = Image.new("RGBA", (432 + 24, 216), (220, 220, 220, 255))
    preview.alpha_composite(masked(216, "circle"), (0, 0))
    preview.alpha_composite(masked(216, "squircle"), (240, 0))
    preview.save(os.path.join(preview_dir, "icon-mask-preview.png"))
    print("icons written; farthest ink from center = 26/108 (safe radius 33)")


if __name__ == "__main__":
    main()
