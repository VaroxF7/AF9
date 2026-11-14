#!/usr/bin/env python3
"""Draws the Naquadah Extractor's controller face (overlay_front, active, paused, with emissive layers).

    python3 tools/textures/naquadah_extractor.py

Writes kubejs/assets/gtceu/textures/block/multiblock/naquadah_extractor/. A dark panel with a nether-star sparkle in
violet; running, the star pulses and four sparks orbit it (8 frames, 2 ticks each).
"""
import json
import math
import os

from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../kubejs/assets/gtceu/textures/block/multiblock/naquadah_extractor')

FRAME = (38, 42, 53, 255)
FRAME_HI = (62, 68, 84, 255)
PANEL = (18, 13, 31, 255)
CORE = (241, 235, 255)
ARM = (180, 154, 255)
OUTER = (109, 82, 201)
SPARK = (255, 255, 255)


def panel():
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y in range(2, 14):
        for x in range(2, 14):
            edge = x in (2, 13) or y in (2, 13)
            px[x, y] = FRAME if edge else PANEL
    for x in range(3, 13):
        px[x, 2] = FRAME_HI
    for y in range(3, 13):
        px[2, y] = FRAME_HI
    for (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px[x, y] = (86, 94, 112, 255)
    return im


def star(px, level, arms=3):
    """The sparkle around the 2 x 2 core at (7..8, 7..8): level scales the brightness (0..1)."""
    def put(x, y, c, a=1.0):
        if 3 <= x <= 12 and 3 <= y <= 12:
            k = max(0.0, min(1.0, level * a))
            px[x, y] = (int(c[0] * k + 18 * (1 - k)), int(c[1] * k + 13 * (1 - k)), int(c[2] * k + 31 * (1 - k)), 255)
    for (x, y) in ((7, 7), (8, 7), (7, 8), (8, 8)):
        put(x, y, CORE)
    for d in range(1, arms + 1):
        a = 1.0 if d == 1 else (0.75 if d == 2 else 0.45)
        c = ARM if d < 3 else OUTER
        put(7 - d, 7, c, a), put(7 - d, 8, c, a * 0.6)
        put(8 + d, 7, c, a * 0.6), put(8 + d, 8, c, a)
        put(7, 7 - d, c, a * 0.6), put(8, 7 - d, c, a)
        put(7, 8 + d, c, a), put(8, 8 + d, c, a * 0.6)
    for (dx, dy) in ((-1, -1), (2, -1), (-1, 2), (2, 2)):
        put(7 + dx, 7 + dy, OUTER, 0.9)


def sparks(px, t):
    for k in range(4):
        ang = (t / 8.0 + k / 4.0) * 2 * math.pi
        x = int(round(7.5 + 4.2 * math.cos(ang)))
        y = int(round(7.5 + 4.2 * math.sin(ang)))
        if 3 <= x <= 12 and 3 <= y <= 12:
            px[x, y] = (*SPARK, 255)


def emissive_of(im):
    """Only the bright pixels glow."""
    out = Image.new('RGBA', im.size, (0, 0, 0, 0))
    src, dst = im.load(), out.load()
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, a = src[x, y]
            if a and max(r, g, b) > 120 and b > 150:
                dst[x, y] = (r, g, b, 255)
    return out


def main():
    os.makedirs(OUT, exist_ok=True)
    idle = panel()
    star(idle.load(), 0.55)
    idle.save(os.path.join(OUT, 'overlay_front.png'))
    emissive_of(idle).save(os.path.join(OUT, 'overlay_front_emissive.png'))

    paused = panel()
    star(paused.load(), 0.3, arms=2)
    paused.save(os.path.join(OUT, 'overlay_front_paused.png'))
    emissive_of(paused).save(os.path.join(OUT, 'overlay_front_paused_emissive.png'))

    frames = 8
    strip = Image.new('RGBA', (16, 16 * frames), (0, 0, 0, 0))
    for t in range(frames):
        f = panel()
        px = f.load()
        star(px, 0.7 + 0.3 * math.sin(2 * math.pi * t / frames))
        sparks(px, t)
        strip.paste(f, (0, 16 * t))
    strip.save(os.path.join(OUT, 'overlay_front_active.png'))
    emissive_of(strip).save(os.path.join(OUT, 'overlay_front_active_emissive.png'))
    for n in ('overlay_front_active.png.mcmeta', 'overlay_front_active_emissive.png.mcmeta'):
        with open(os.path.join(OUT, n), 'w', newline='\n') as fh:
            json.dump({'animation': {'frametime': 2}}, fh, indent=2)
            fh.write('\n')
    print('written to', os.path.normpath(OUT))


if __name__ == '__main__':
    main()
