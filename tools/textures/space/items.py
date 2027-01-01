#!/usr/bin/env python3
"""Ashfall Space item icons (16 x 16, drawn by hand) and the worn space suit (64 x 32). Run: python3 tools/textures/space/items.py <assets/ashfall_space/textures>"""
import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from px import *
PAL = dict(k='2b2d36', W='f7f4ea', w='d9d8d1', g='adb0b1', d='6d717c', D='474b57', O='ee7a22', o='cf5218', r='9e3213', y='ffc768', c='55b8b5', C='93ded1', b='1d6270', G='e0b74c', h='f3d775', j='946522')
CYL = '...kWWwwwggdk...'
ICONS = {
'rocket_t1': ['.......kk.......', '......kOok......', '......kOok......', '.....kOOook.....', '.....kWwwgk.....', '.....kWwwgk.....', '.....kWbbgk.....', '.....kWCbgk.....', '.....kWwwgk.....', '.....kOOook.....', '....kkWwwgkk....', '...kOkWwwgkok...', '..kOOkWwwgkook..', '..kOkkddDDkkok..', '..kk..kdDk..kk..', '......kkkk......'],
'rocket_nose_cone': ['', '.......dk.......', '.......dk.......', '......kOok......', '......kOok......', '.....kOOook.....', '.....kOOook.....', '....kOOOoork....', '....kOOOoork....', CYL, CYL, CYL, '...kdDDDDDDDk...', '....kkkkkkkk....'],
'rocket_hull_section': ['', '', '...kkkkkkkkkk...', CYL, '...kDDDDDDDDk...', CYL, '...kWWkkkggdk...', '...kWkbCbkgdk...', '...kWkCbbkgdk...', '...kWkbbbkgdk...', '...kWWkkkggdk...', CYL, '...kOOOooorrk...', CYL, '...kkkkkkkkkk...'],
'rocket_fin': ['', '....kk..........', '....kOk.........', '....kOok........', '....kOOok.......', '....kOOook......', '....kOOOook.....', '....kOOOOook....', '....kOOOOOook...', '....kOOOOOook...', '....kWwwwwwgk...', '....kOOOOOook...', '....kOok.kOok...', '....kdDk.kdDk...', '....kkkk.kkkk...'],
'rocket_engine': ['', '.....kkkkkk.....', '.....kdDDDk.....', '....kkkkkkkk....', '....kWwggddk....', '....kOOooork....', '....kWwggddk....', '.....kkkkkk.....', '.....kggddk.....', '....kWgggddk....', '....kWgggdDk....', '...kWggggddDk...', '...kWggggddDk...', '..kWwgggggddDk..', '..kyOOOooorrrk..', '...kkkkkkkkkk...'],
'fuel_tank': ['', '......kkkk......', '......kdDk......', '....kkkkkkkk....', CYL, CYL, '...kDDDDDDDDk...', '...kOOOooorrk...', '...kOOOooorrk...', '...kOOOooorrk...', '...kDDDDDDDDk...', CYL, CYL, '...kddDDDDDDk...', '....kkkkkkkk....'],
'oxygen_canister': ['', '......kkkkk.....', '......kOook.....', '.......kdk......', '......kkkkk.....', '.....kWwwgdk....', '.....kWwwgdk....', '.....kCccbbk....', '.....kWwwgdk....', '.....kWwwgdk....', '.....kWwwgdk....', '.....kWwwgdk....', '.....kCccbbk....', '.....kWwwgdk....', '.....kdDDDDk....', '......kkkkk.....'],
'space_helmet': ['', '', '.....kkkkkk.....', '...kkWWWwwwkk...', '..kWWWWwwwwwgk..', '..kWWkkkkkkwgk..', '..kWkGhhGGGjkk..', '..kOkhhGGGGjkk..', '..kOkhGGGGjjkk..', '..kWkGGGGjjjkk..', '..kwwkkkkkkggk..', '..kwwwwwwggggk..', '...kDDDDDDDDk...', '...kdOOOOOodk...', '....kkkkkkkk....'],
'space_suit': ['', '..kkk......kkk..', '.kWWwkkkkkkwwgk.', '.kWWwwDDDDwwwgk.', '.kWWwwwwwwwwggk.', '.kOokwwwwwwkork.', '.kWwkWkkkkgkwgk.', '.kWwkWkCOkgkwgk.', '.kDDkWkbykgkDDk.', '..kkkWkkkkgkkk..', '...kWwwwwwggk...', '...kWwwwwwggk...', '...kDDDyyDDDk...', '...kOooooorrk...', '...kWwwwwwggk...', '....kkkkkkkk....'],
'space_leggings': ['', '...kkkkkkkkkk...', '...kDDDyyDDDk...', '...kWwwwwwggk...', '...kWwwwwwggk...', '...kWwwkkwwgk...', '...kWwgkkWwgk...', '...kDDDkkDDDk...', '...kDODkkDODk...', '...kDDDkkDDDk...', '...kWwgkkWwgk...', '...kWwgkkWwgk...', '...kOorkkOork...', '...kDDDkkDDDk...', '....kkk..kkk....'],
'space_boots': ['', '', '', '', '..kkkk....kkkk..', '..kWwk....kWgk..', '..kWwk....kwgk..', '..kOok....kork..', '..kWwk....kwgk..', '.kkWwk....kwgkk.', '.kWWwk....kwwgk.', '.kWwwk....kwggk.', '.kDDDk....kDDDk.', '.kdddk....kdddk.', '..kkk......kkk..'],
'hull_plate': ['', '', '', '...kkkkkkkkkkkk.', '..kWWWWWWWWWWgk.', '..kWdwwwwwwdwgk.', '..kWwwwwwwwwwgk.', '..kWOOOOOOooogk.', '..kWwwwwwwwwwgk.', '..kWwwwwwwwwwgk.', '..kWdwwwwwwdwgk.', '..kwggggggggggk.', '..kkkkkkkkkkkkk.'],
'rocket_fuel_bucket': ['', '', '', '...kkkkkkkkkk...', '..kOyyOOOOOook..', '..kkOOOOOoookk..', '..kWkkkkkkkkdk..', '..kWwwwggggddk..', '...kWwwgggddk...', '...kWwwgggddk...', '...kOOOoooork...', '...kWwwgggddk...', '....kwwgggdk....', '....kwwggddk....', '.....kkkkkk.....'],
}

def icon(rows):
    a = np.zeros((16, 16, 4))
    for y, row in enumerate(rows):
        assert len(row) in (0, 16), (y, row)
        for x, ch in enumerate(row):
            if ch != '.': a[y, x] = (*hexc(PAL[ch]), 255)
    return a

def worn(layer):
    """the suit on the player in the usual armour layout"""
    c = Cv(64, 32)
    def box(u, v, w, h, d, f):
        """f(face, x, y, W, H) gives (ramp, tone), or None for nothing"""
        for face, x0, y0, W, H in (('top', u + d, v, w, d), ('bottom', u + d + w, v, w, d), ('right', u, v + d, d, h), ('front', u + d, v + d, w, h), ('left', u + d + w, v + d, d, h), ('back', u + 2 * d + w, v + d, w, h)):
            for y in range(H):
                for x in range(W):
                    q = f(face, x, y, W, H)
                    if q: c.p(x0 + x, y0 + y, q[0], q[1] - (1 if face in ('right', 'left') and q[0] is CLOTH else 0))
    cloth = lambda x, y, W: (CLOTH, 4 if x == W - 1 or (x * 5 + y * 3) % 11 == 0 else 5)
    side = lambda f: f not in ('top', 'bottom')
    if layer == 1:
        def head(f, x, y, W, H):
            if f == 'front' and 1 <= x <= 6 and 1 <= y <= 6: return (DARK, 2) if x in (1, 6) or y in (1, 6) else (GOLD, 7 if (x, y) in ((2, 3), (3, 2)) else 5 if x + y < 7 else 4 if x + y < 9 else 3)
            if f in ('left', 'right') and 3 <= x <= 5 and 3 <= y <= 5: return (EMBER, 4) if x == y == 4 else (DARK, 3)
            if side(f) and y == 7: return DARK, 3
            if f == 'top' and x in (3, 4): return EMBER, 4
            return cloth(x, y, W)
        def body(f, x, y, W, H):
            if f == 'front' and 2 <= x <= 5 and 3 <= y <= 6: return {(3, 4): (GLASS, 5), (4, 4): (EMBER, 4), (3, 5): (GOLD, 5)}.get((x, y), (DARK, 3))
            if f == 'back' and 1 <= x <= 6 and 1 <= y <= 8: return (GLASS, 5) if y in (2, 7) and x not in (3, 4) else (DARK, 3) if x in (3, 4) else (HULL, 6 if x in (1, 5) else 4)
            if side(f) and y == 10: return (GOLD, 4) if f == 'front' and x in (3, 4) else (DARK, 3)
            return cloth(x, y, W)
        def arm(f, x, y, W, H):
            if f == 'bottom' or side(f) and y >= 10: return DARK, 3
            if side(f) and y == 3: return EMBER, 4
            return cloth(x, y, W)
        def boot(f, x, y, W, H):
            if f == 'bottom': return DARK, 2
            if not side(f) or y < 6: return None
            return (EMBER, 4) if y == 7 else (DARK, 3) if y >= 10 else cloth(x, y, W)
        box(0, 0, 8, 8, 8, head); box(16, 16, 8, 12, 4, body); box(40, 16, 4, 12, 4, arm); box(0, 16, 4, 12, 4, boot)
    else:
        def leg(f, x, y, W, H):
            if f == 'bottom': return None
            if f == 'front' and 0 < x < 3 and 5 <= y <= 7: return DARK, 3
            return cloth(x, y, W)
        box(0, 16, 4, 12, 4, leg); box(16, 16, 8, 12, 4, lambda f, x, y, W, H: None if side(f) and y < 8 or f == 'top' else (DARK, 3) if y == 8 else cloth(x, y, W))
    return c.a

def fluid(still):
    """rocket fuel, an animated strip of 16 frames"""
    g = np.random.default_rng(9); a = noise(g, 16, 2, 2); b = noise(g, 16, 4); out = []
    for k in range(16):
        v = np.roll(a, k, 0) + np.roll(b, (-k if still else k), 1 if still else 0) * .8; e = np.abs((v * 2.2) % 1 - .5) * 2; out.append(snap(np.round(3.1 + e * 1.5), EMBER))
    return np.vstack(out)

if __name__ == '__main__':
    o = sys.argv[1]; E = o + '/entity/equipment'
    for d in (o + '/item', o + '/block', E + '/humanoid', E + '/humanoid_leggings'): os.makedirs(d, exist_ok=True)
    for k, rows in ICONS.items(): save(icon(rows), f'{o}/item/{k}.png')
    save(worn(1), E + '/humanoid/space_suit.png'); save(worn(2), E + '/humanoid_leggings/space_suit.png')
    for n, s in (('still', True), ('flow', False)):
        save(fluid(s), f'{o}/block/rocket_fuel_{n}.png'); open(f'{o}/block/rocket_fuel_{n}.png.mcmeta', 'w').write('{"animation": {"frametime": 3}}\n')
