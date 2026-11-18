"""Draws the animated Novigen cattail (16x32, split into bottom/top strips of N frames, stalks sway with their own phase).
Own pixel art, no copied pixels. Run: python3 tools/textures/cattail.py (writes into novigen textures + .mcmeta)."""
import math, json, os
from PIL import Image

N = 16                       # frames
OUT = os.path.join(os.path.dirname(__file__), '..', '..', 'novigen', 'src', 'main', 'resources', 'assets', 'novigen', 'textures', 'block')

G = [(31, 74, 30), (46, 105, 40), (68, 138, 52), (104, 172, 70), (146, 200, 96)]   # dark .. light leaf greens
BR = [(58, 32, 18), (92, 54, 28), (128, 80, 40), (160, 108, 58)]                      # head browns
TIP = [(196, 170, 100), (224, 202, 130)]

# (base x, height rows, lean px over height, width, head?, phase, amplitude)
STALKS = [
    (3, 22, -1.5, 1, False, 0.0, 1.6),
    (5, 27, 1.0, 1, True, 0.9, 1.7),
    (8, 20, -0.5, 1, False, 2.0, 1.4),
    (10, 29, -1.0, 1, True, 3.3, 1.9),
    (12, 23, 2.0, 1, False, 4.4, 1.5),
    (14, 17, 1.5, 1, False, 5.5, 1.2),
    (1, 15, -1.0, 1, False, 1.5, 1.0),
    (7, 24, 0.5, 1, True, 5.0, 1.8),
]
H = 32


def frame(t):
    img = Image.new('RGBA', (16, H), (0, 0, 0, 0))
    px = img.load()

    def put(x, y, c):
        if 0 <= x < 16 and 0 <= y < H:
            px[x, y] = c + (255,)

    # grass clump at the water line first (rows 27..31)
    for y in range(26, H):
        d = (y - 26) / 5.0
        for x in range(16):
            if (x * 7 + y * 3) % 5 < 2 + d * 3:
                shade = 1 + ((x + y) % 3) + (1 if d > 0.6 else 0)
                put(x, y, G[min(4, max(0, shade - (1 if d > 0.8 else 0)))])
    for s in STALKS:
        bx, height, lean, w, head, ph, amp = s
        for r in range(height):                      # r = rows above the base
            y = H - 1 - r
            h = r / height
            sway = amp * (h ** 1.6) * math.sin(2 * math.pi * t / N + ph)
            cx = bx + lean * h + sway
            x = int(round(cx))
            top = (r == height - 1)
            if head and r >= height - 9:
                k = r - (height - 9)                 # 0..8 from head bottom to tip
                if k <= 5:                           # brown spike 2 wide, 6 tall
                    for dx in (0, 1):
                        shade = 1 if dx == 0 else 2
                        if (k + dx) % 3 == 0:
                            shade -= 1
                        if k == 5:
                            shade = max(0, shade - 1)
                        if k == 0 and dx == 1:
                            shade = 3
                        put(x + dx, y, BR[max(0, min(3, shade + 1))] if dx == 1 and k % 2 == 1 else BR[max(0, min(3, shade))])
                else:                                # pale tip
                    put(x, y, TIP[0] if k == 6 else TIP[1])
                    continue
            else:
                shade = 1 + (r // 3) % 2 + (1 if h > 0.5 else 0)
                put(x, y, G[min(4, shade)])
                if h < 0.85:
                    put(x + 1, y, G[max(0, shade - 1)])          # darker side edge
                if h < 0.25 and r % 2 == 0:
                    put(x - 1, y, G[2])
    return img


def main():
    top = Image.new('RGBA', (16, 16 * N))
    bot = Image.new('RGBA', (16, 16 * N))
    for t in range(N):
        f = frame(t)
        top.paste(f.crop((0, 0, 16, 16)), (0, 16 * t))
        bot.paste(f.crop((0, 16, 16, 32)), (0, 16 * t))
    top.save(os.path.join(OUT, 'cattail_top.png'))
    bot.save(os.path.join(OUT, 'cattail_bottom.png'))
    meta = {"animation": {"frametime": 3, "interpolate": True}}
    for n in ('cattail_top', 'cattail_bottom'):
        json.dump(meta, open(os.path.join(OUT, n + '.png.mcmeta'), 'w'), indent=2)
    prev = Image.new('RGBA', (16 * 4, 32), (110, 160, 210, 255))
    for i, t in enumerate((0, 4, 8, 12)):
        prev.alpha_composite(frame(t), (16 * i, 0))
    prev.resize((64 * 6, 32 * 6), Image.NEAREST).save('/tmp/cat_new.png')


main()
