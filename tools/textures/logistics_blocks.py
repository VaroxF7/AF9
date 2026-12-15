#!/usr/bin/env python3
"""Draws the textures of the rocket logistics blocks (Fuel Loader, Cargo Loader): brushed dark steel panels with
hazard markings and a fluid / cargo emblem. Plain 16x16 pixel art made here, no one else's artwork.
Usage: python3 tools/textures/logistics_blocks.py   (writes af9-core/src/main/resources/assets/af9/textures/block)"""
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "af9-core/src/main/resources/assets/af9/textures/block"

STEEL = [(86, 92, 100), (98, 105, 114), (110, 117, 126), (74, 79, 87)]
EDGE = (44, 48, 54)
RIVET = (146, 153, 162)
HAZ_Y = (232, 188, 40)
HAZ_K = (36, 36, 40)
FUEL = (222, 112, 36)
CARGO = (70, 150, 200)


def steel(seed):
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), STEEL[((x * 7 + y * 3 + seed) // 2 + (y % 2) * 0) % 3 if (x + seed) % 5 else 3])
    for i in range(16):
        for p in ((i, 0), (i, 15), (0, i), (15, i)):
            img.putpixel(p, EDGE)
    for p in ((2, 2), (13, 2), (2, 13), (13, 13)):
        img.putpixel(p, RIVET)
    return img


def hazard_band(img, y0, y1):
    for y in range(y0, y1):
        for x in range(1, 15):
            img.putpixel((x, y), HAZ_Y if ((x + y) // 2) % 2 == 0 else HAZ_K)


def fuel_front():
    img = steel(1)
    hazard_band(img, 2, 4)
    # a drop of fuel in a round window
    for y in range(5, 13):
        for x in range(4, 12):
            d = (x - 7.5) ** 2 + (y - 8.5) ** 2
            if d < 14:
                img.putpixel((x, y), EDGE if d > 10 else (FUEL if y > 7 else (60, 64, 70)))
    for y in range(6, 9):
        w = y - 5
        for x in range(8 - w // 2 - 1, 8 + w // 2):
            img.putpixel((x, y), FUEL)
    return img


def cargo_front():
    img = steel(2)
    hazard_band(img, 2, 4)
    # a crate
    for y in range(6, 13):
        for x in range(4, 12):
            edge = x in (4, 11) or y in (6, 12)
            img.putpixel((x, y), EDGE if edge else CARGO)
    for i in range(5, 11):
        img.putpixel((i, 9), (40, 90, 130))
        img.putpixel((8, i - 0 if 6 < i < 12 else 7), (40, 90, 130))
    return img


def top(accent):
    img = steel(3)
    for y in range(5, 11):
        for x in range(5, 11):
            border = x in (5, 10) or y in (5, 10)
            img.putpixel((x, y), EDGE if border else accent)
    return img


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    steel(0).save(OUT / "logistics_loader_side.png")
    steel(5).save(OUT / "logistics_loader_bottom.png")
    fuel_front().save(OUT / "fuel_loader_front.png")
    top(FUEL).save(OUT / "fuel_loader_top.png")
    cargo_front().save(OUT / "cargo_loader_front.png")
    top(CARGO).save(OUT / "cargo_loader_top.png")


if __name__ == "__main__":
    main()
