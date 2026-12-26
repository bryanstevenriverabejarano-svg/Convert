#!/usr/bin/env python3
"""Build the four small mouth overlays from Bryan's supplied artwork, without replacing base.png."""
import argparse
import hashlib
import math
from pathlib import Path
from PIL import Image

NAMES = ("Salveb1.png", "salveb2.png", "salveb3.png", "Gemini_Generated_Image_3c0e9412510115c7.png")
BOX = (478, 188, 548, 228)
BASE_SIZE = (1024, 1536)
SOURCE_SIZE = (1365, 2048)

def build(source: Path, base: Path, output: Path):
    original_hash = hashlib.sha256(base.read_bytes()).hexdigest()
    with Image.open(base) as approved:
        if approved.size != BASE_SIZE or approved.mode != "RGBA":
            raise ValueError("The approved current base.png is not the expected RGBA canvas.")
    if output.resolve() == base.resolve():
        raise ValueError("The mouth atlas must never overwrite base.png.")
    w, h = BOX[2] - BOX[0], BOX[3] - BOX[1]
    mask = Image.new("L", (w, h))
    for y in range(h):
        for x in range(w):
            r = math.hypot((x - 35) / 31, (y - 21) / 18)
            t = max(0, min(1, (1 - r) / .22))
            mask.putpixel((x, y), round(255 * t * t * (3 - 2 * t)))
    atlas = Image.new("RGBA", (w, h * 4))
    for i, name in enumerate(NAMES):
        with Image.open(source / name) as supplied:
            if supplied.size != SOURCE_SIZE or supplied.convert("RGBA").getchannel("A").getextrema() != (0, 255):
                raise ValueError(f"{name}: expected the supplied transparent full-size sprite.")
            patch = supplied.convert("RGBA").resize(BASE_SIZE, Image.Resampling.LANCZOS).crop(BOX)
            patch.putalpha(mask)
            atlas.paste(patch, (0, i*h))
    atlas.save(output)
    if hashlib.sha256(base.read_bytes()).hexdigest() != original_hash:
        raise RuntimeError("The base changed during the operation.")

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="directory containing the four original mouth illustrations")
    parser.add_argument("base", type=Path, help="approved existing realistic/base.png")
    parser.add_argument("output", type=Path, help="astral_mouth_b1234.png")
    args = parser.parse_args()
    build(args.source, args.base, args.output)
