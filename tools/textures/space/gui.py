"""The rocket's menu. Our own work.   usage: gui.py <assets/ashfall_space/textures>"""
import sys, os
from px import *

def slot(c, x, y, s=18):
    c.rect(x, y, x + s - 1, y + s - 1, DARK, 1)
    for i in range(s): c.p(x + i, y, DARK, 0); c.p(x, y + i, DARK, 0); c.p(x + i, y + s - 1, DARK, 5); c.p(x + s - 1, y + i, DARK, 5)

def rocket_menu():
    c = Cv(256, 256); w, h = 176, 184
    c.plate(0, 0, w - 1, h - 1, DARK, 3, 3, 2); c.rect(1, 1, w - 2, 1, DARK, 5)
    c.rect(3, 15, w - 4, 15, EMBER, 4); c.rect(3, 16, w - 4, 16, DARK, 1); c.rect(3, 87, w - 4, 87, DARK, 1); c.rect(3, 88, w - 4, 88, DARK, 5)
    for x, y in ((3, 3), (w - 5, 3), (3, h - 5), (w - 5, h - 5)): c.bolt(x, y, DARK, 5)
    # a small cut-away rocket on the left
    c.rect(10, 20, 53, 83, DARK, 1)
    for i in range(10, 54): c.p(i, 20, DARK, 0); c.p(i, 83, DARK, 5)
    for y in range(20, 84): c.p(10, y, DARK, 0); c.p(53, y, DARK, 5)
    for y in range(24, 74):
        half = 8 if y > 38 else int(1 + 7 * ((y - 23) / 15) ** .6)
        for x in range(32 - half, 32 + half):
            t = 6 - int(5 * (x - (32 - half)) / (2 * half)); r = EMBER if y < 31 or 58 <= y < 61 else HULL
            c.p(x, y, r, t)
    for y in range(62, 78):
        d = (y - 62) // 2
        for x in range(d + 1 if y < 74 else 7): c.p(23 - x, y, EMBER, 5 - x // 3); c.p(40 + x, y, EMBER, 3 - x // 3)
    for y in range(74, 79):
        for x in range(28 - (y - 74) // 2, 36 + (y - 74) // 2): c.p(x, y, STEEL, 5 - (x - 26) // 2)
    for y in range(42, 52):
        for x in range(27, 37):
            d = ((x - 31.5) ** 2 + (y - 46.5) ** 2) ** .5
            if d < 5: c.p(x, y, STEEL if d > 3.6 else GLASS, 5 if d > 3.6 else (6 if x + y < 76 else 3))
    for j in range(3):
        for i in range(3): slot(c, 61 + i * 18, 19 + j * 18)
    slot(c, 133, 55)
    for k, (x0, x1) in enumerate(((138, 144), (139, 143), (140, 142), (141, 141))): c.rect(x0, 48 + k, x1, 48 + k, EMBER, 4)   # arrow: fuel goes in here
    c.rect(140, 42, 142, 47, EMBER, 4)
    slot(c, 151, 19, 16); c.rect(151, 19, 166, 74, DARK, 0); c.rect(152, 20, 165, 73, DARK, 1)
    for x in range(151, 167): c.p(x, 74, DARK, 5)
    for y in range(19, 75): c.p(166, y, DARK, 5)
    for y in range(20, 74, 9): c.rect(162, y, 165, y, DARK, 4)
    for j in range(3):
        for i in range(9): slot(c, 7 + i * 18, 101 + j * 18)
    for i in range(9): slot(c, 7 + i * 18, 159)
    # the filled gauge, drawn over the empty one
    for y in range(54):
        for x in range(14): c.p(176 + x, y, EMBER, (6 if x < 2 else 5 if x < 5 else 4 if x < 10 else 3) - (1 if (y * 3 + x) % 17 == 0 else 0))
    for y in range(0, 54, 9): c.rect(186, y, 189, y, EMBER, 1)
    return c.a

if __name__ == '__main__':
    os.makedirs(sys.argv[1] + '/gui', exist_ok=True); save(rocket_menu(), sys.argv[1] + '/gui/rocket.png')
