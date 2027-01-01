"""Weathered boulders: the small desert rocks and the mossy grey rocks.

A boulder is a few round bodies that rest on each other with a dark joint between them. The surface follows the curve in steps of one block; plates that lie (or stand, on the
pale face) are set back by one block. The stones lie in patches with stepped borders: a pale face, a body of granite with slanting terracotta, a tail of mauve, striped and grey.
Sizes and shares come from measuring the look of hand-built rocks; every shape here is our own.
"""
import math

import numpy as np
from scipy import ndimage as nd

from carve import *


def body(k, x, z, size, middle, turn=0., tilt=0., power=2.35):
    """signed distance (blocks, below 0 inside) to a rounded body; size: half axes along, up, across; middle: height of its middle; tilt: degrees its long axis climbs"""
    c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
    y = np.arange(k.Y)[None, :, None] - k.g + .5 - middle
    u, v = ((k.x - x) * c + (k.z - z) * s)[:, None, :], (-(k.x - x) * s + (k.z - z) * c)[:, None, :]
    c, s = math.cos(math.radians(tilt)), math.sin(math.radians(tilt))
    u, w = u * c + y * s, -u * s + y * c
    q = (np.abs(u / size[0]) ** power + np.abs(w / size[1]) ** power + np.abs(v / size[2]) ** power) ** (1 / power)
    far = np.sqrt(u * u + v * v + w * w)
    return np.where(q > .05, far * (1 - 1 / np.maximum(q, .05)), -min(size))


def plates(k, wide, high, share):
    """0 or 1 for every cell of a plane (along, up): the plates that are set back"""
    r, n = k.r, max(k.X, k.Z)
    out = np.zeros((n, k.Y), bool)
    standing = high[1] > wide[1]
    a, b = (wide, high) if standing else (high, wide)
    i = 0
    while i < (n if standing else k.Y):
        step, j = int(r.integers(a[0], a[1] + 1)), -int(r.integers(0, b[1]))
        while j < (k.Y if standing else n):
            run = int(r.integers(b[0], b[1] + 1))
            if r.random() < share:
                if standing:
                    out[i:i + step, max(j, 0):max(j + run, 0)] = True
                else:
                    out[max(j, 0):max(j + run, 0), i:i + step] = True
            j += run
        i += step
    return out


def relief(k, d, wide, high, share):
    """the plates laid on the sides of a body: each side of it has its own"""
    gx, _, gz = np.gradient(d)
    one, two = plates(k, wide, high, share), plates(k, wide, high, share)
    return np.where(np.abs(gx) > np.abs(gz), two[:k.Z].T[None, :, :], one[:k.X][:, :, None])


def flute(k, share=.48):
    """fine relief on the walls of a big rock: standing plates one or two blocks wide, some set back, some set forward by one block"""
    for turn_ in range(2):
        solid = k.m > 0
        d = -nd.gaussian_filter(solid.astype(np.float32), (2., 1., 2.))
        back = relief(k, d, (1, 2), (3, 8), share)
        around = [np.roll(solid, q, a) for a in (0, 2) for q in (1, -1)]
        level = (np.arange(k.Y) >= k.g + 1)[None, :, None]
        if turn_:  # forward
            new = ~solid & np.logical_or.reduce(around) & back & level & np.roll(solid, -1, 1)
            new[[0, -1]] = new[:, :, [0, -1]] = False
            k.m[new & (k.floor[:, None, :] <= np.arange(k.Y)[None, :, None] - k.g)] = RED
        else:
            k.m[solid & ~np.logical_and.reduce(around) & back & level & np.isin(k.m, (RED, SPECK, LAYER, DARK, DUSKY))] = AIR


def choose(k, scores, scale):
    """the stone with the highest score at every cell, scores = {stone: score}; noise makes patches of about this many blocks"""
    names = list(scores)
    best = np.stack([np.broadcast_to(scores[n], k.m.shape) + .62 * k.noise(scale, 3) for n in names]).argmax(0)
    return np.array(names, np.uint8)[best]


def desert(k, s, slant, small=False):
    """the stones of the desert rocks; s: -1 at the weathered tail to 1 at the pale face"""
    r = k.r
    y = np.arange(k.Y)[None, :, None] - k.g
    tail = np.clip((-.22 - s) / .5, 0, 1)
    jag = r.uniform(-.09, .09, k.Y)[None, :, None] + .05 * k.noise(4, 3)
    band = np.abs((slant + .85 * y + 1.2 * k.noise(5, 3)) % 11 - 5.5) < 1.3
    foot = np.clip((2.5 - y) / 4, 0, 1)
    red = choose(k, {GRANITE: 1.45 - .85 * tail, TERRA: .2 + 1.6 * band * (tail < .8), LILAC: .1 + 1.05 * tail + .3 * foot, DRIP: -.2 + 1.0 * tail, COREL: -.9 + 1.75 * tail + .5 * foot,
                     GREY: -1.1 + 1.6 * tail, MUDDY: -.4 + .35 * tail}, 2.2 if small else 2.9)
    pale = choose(k, {PALE: 1.35, BONE: .15, CUT: .35, WHITE: -1.1 + .9 * foot, GRANITE: -1.0 + .8 * foot}, 2.4)
    return np.where(s + jag > k.pale, pale, red)


def mossy(k, s, slant, small=False):
    """
    the stones of the grey rocks: nearly black on the damp side and in deep hollows, light on what stands out, warm patches between. Neighbours in tone lie next to each other and
    every stone keeps to patches several blocks wide (Rock.merge), so a wall reads as one piece of rock.
    """
    solid = (k.m > 0).astype(np.float32)
    hollow = nd.uniform_filter(solid, 7) - .55  # the share of rock around a block: above 0 in a hollow, below on what stands out
    v = 1.05 * s - 2.6 * nd.gaussian_filter(hollow, 1.2) + .42 * k.noise(7, 3, 1.5) + .56 * k.noise(3., 3, 1.6)
    out = np.full(k.m.shape, TUFF, np.uint8)
    for least, stone in ((-9, SLATE), (-1.35, DEEP), (-.72, TUFF), (-.22, STONE), (.34, ANDESITE), (.92, PALEST)):
        out[v >= least] = stone
    other = k.noise(3.6, 3, 1.4)
    out[(other > 1.05) & (v > -.72)] = COBBLE
    out[(other < -1.25) & (v > -1.35)] = MOSSY
    t = np.where((k.m > 0).any(1), k.Y - 1 - (k.m > 0)[:, ::-1].argmax(1), 0)  # the highest block of every column
    crown = (t[:, None, :] - np.arange(k.Y)[None, :, None] < 5) & (np.arange(k.Y)[None, :, None] > k.g + 4)
    worn = k.noise(3., 3, 1.3)  # the tops are weathered: small plates of every stone, with moss in them
    for least, most, stone in ((-9, -1.15, DEEP), (-.55, -.2, MOSSY), (.25, .6, COBBLE), (1.0, 1.4, PALEST), (1.4, 9, MOSSY)):
        out[crown & (worn >= least) & (worn < most)] = stone
    warm = k.noise(7, 3, 1.6)
    out[(warm > 2.0) & (v > -.9)] = GRANITE
    out[(warm < -2.1)] = DRIP
    return out


# how many layers more the rocks go on below the ground: they stand on mountain sides too, where the ground falls away under them
ROOT = 20


def rock(seed, bodies, light=0., stones=desert, size=46, high=30, cracks=5, rubble=7, face=True, spread=1., flat=2.35, green=False):
    """
    bodies: (x, z, (along, up, across), middle, turn, tilt), each rests on those before it. light: angle toward the pale face. cracks: dark level gaps in each big body.
    rubble: stepped stones round the foot
    """
    k = Rock(size, high, size, seed)
    r = k.r
    k.pale = r.uniform(.12, .70)  # where the pale face begins
    y = np.arange(k.Y)[None, :, None] - k.g
    c, sn = math.cos(math.radians(light)), math.sin(math.radians(light))
    along = (k.x * c + k.z * sn)[:, None, :]
    dist = [body(k, *b, power=flat) for b in bodies]
    whole = np.min(dist, 0) <= 0
    reach = np.abs(along[whole.any(1)[:, None, :]]).max()
    zone = np.zeros(k.m.shape)
    owner = np.full(k.m.shape, -1)
    for i, (b, d) in enumerate(zip(bodies, dist)):
        big = min(b[2]) > 3
        mine = (along - (b[0] * c + b[1] * sn)) / max(3., (b[2][0] + b[2][2]) / 2)
        s = .55 * mine + .60 * along / reach
        stand = relief(k, d, (1, 2), (4, 9), .42)
        lie = relief(k, d, (3, 6), (4, 10), .48) if green else relief(k, d, (2, 6), (1, 3), .40)
        back = np.where((s > .3) & face, stand, lie) if big else np.zeros(k.m.shape, bool)
        if green and big:  # up to two blocks deep
            back = back + relief(k, d, (2, 5), (4, 10), .40)
        if green and big:  # the crown is broken into blocks too, not round
            d = d + 1.7 * k.chunks((3, 3, 4)) * (np.gradient(d, axis=1) > .45)
        cells = d + back * (np.abs(np.gradient(d, axis=1)) < (.86 if green else .72)) <= 0
        # a dark joint where this body rests on the others
        joint = (d > 0) & (d <= 1.15) & (k.m > 0) & (y >= 0)
        rim = nd.distance_transform_cdt(np.pad(k.m > 0, 1), 'taxicab')[1:-1, 1:-1, 1:-1] <= 2
        k.m[joint & rim] = AIR
        k.m[cells] = RED
        zone[cells], owner[cells] = np.broadcast_to(s, k.m.shape)[cells], i
    # level cracks in the sides, stepping down by one block halfway
    deep = nd.distance_transform_cdt(np.pad(k.m > 0, 1), 'taxicab')[1:-1, 1:-1, 1:-1]
    turn = np.arctan2(k.z, k.x)
    gaps = np.zeros(k.m.shape, bool)
    for i, b in enumerate(bodies):
        if min(b[2]) <= 3:
            continue
        for j in range(cracks):
            at = math.radians(light + r.uniform(-95, 95) if j else light + r.uniform(-60, 60))
            here = (np.arctan2(k.z - b[1], k.x - b[0]) - at + math.pi) % (2 * math.pi) - math.pi
            long, level = r.uniform(3.5, 7) / (b[2][0] + b[2][2]), int(round(b[3] + r.uniform(-.45, .5) * b[2][1])) + k.g
            for part, h in ((here * 1. > -long) & (here <= .1 * long), level), ((here > .1 * long) & (here < long), level - int(r.integers(0, 2))):
                if k.g < h < k.Y - 2:
                    cut = part & (owner[:, h, :] == i) & (deep[:, h, :] <= 2)
                    gaps[:, h, :] |= cut
    if green:  # upright slots and holes
        side = np.argwhere((deep == 1) & (y >= 1) & ~np.roll(k.m == AIR, -1, 1))
        for x, h, z in side[r.integers(0, len(side), 5)] if len(side) else ():
            tall, wide = int(r.integers(2, 5)), 2
            part = np.zeros(k.m.shape, bool)
            part[max(x - 1, 0):x + wide, h:h + tall, max(z - 1, 0):z + wide] = True
            gaps |= part & (deep <= 2) & (k.m > 0)
    k.m[gaps] = AIR
    if green:
        k.even()
    # rubble
    foot = nd.distance_transform_edt(~(k.m[:, k.g:k.g + 2, :] > 0).any(1))
    ring = np.argwhere((foot > .5) & (foot < 5.5 * spread) & (np.hypot(k.x, k.z) < size / 2 - 5))
    small = np.zeros(k.m.shape, bool)
    for i in range(rubble):
        if not len(ring):
            break
        px, pz = ring[r.integers(len(ring))]
        mood = r.uniform(-1., .6)
        for j in range(int(r.integers(1, 3))):  # a small stone that goes down in steps on all sides
            top, wide, deep_ = r.uniform(2.2, 5.2) / (1 + .45 * j), r.uniform(1.6, 3.2), r.uniform(1.4, 2.6)
            u, v = (k.x - k.x[px, pz] - 3.2 * j * r.uniform(-1, 1)) / wide, (k.z - k.z[px, pz] - 3.2 * j * r.uniform(-1, 1)) / deep_
            uneven = np.repeat(r.random((k.X // 2 + 1, k.Z)) < .4, 2, 0)[:k.X]
            far = np.hypot(u, v) if green else np.maximum(np.abs(u), np.abs(v))
            tall = np.round(top * (1.35 - .8 * far ** 1.3) - uneven)
            tall[far > 1.25] = 0
            new = (y < tall[:, None, :]) & (y >= 0) & (k.m == AIR) & ~gaps
            k.m[new] = RED
            small |= new
            zone[new] = mood + .3 * j
    k.deepen(ROOT)
    y = np.arange(k.Y)[None, :, None] - k.g
    small, gaps, owner, zone = (np.pad(a, ((0, 0), (ROOT, 0), (0, 0)), mode='edge' if a is zone else 'constant', **({} if a is zone else {'constant_values': -1 if a is owner else 0})) for a in (small, gaps, owner, zone))
    joined = np.logical_and.accumulate(k.m[:, k.g:] > 0, axis=1) & (owner[:, k.g:] >= 0)  # rubble right under the rock is a part of it
    k.root_out(4., ~joined.any(1))
    zone = zone[tuple(nd.distance_transform_edt(owner < 0, return_distances=False, return_indices=True))] * (owner < 0) * ~small + zone * ((owner >= 0) | small)
    # no knobs, no pits
    k.knobs(5)
    solid = k.m > 0
    pit = ~solid & ~gaps & (y >= 0) & (sum(np.roll(solid, q, a).astype(int) for a in range(3) for q in (1, -1)) >= 5)
    k.m[pit] = RED
    k.settle(False)
    every = k.m > 0
    slant = (k.x * math.cos(math.radians(light + 25)) + k.z * math.sin(math.radians(light + 25)))[:, None, :] + r.uniform(0, 13)
    k.m[every] = np.where(small, stones(k, zone, slant, True), stones(k, zone, slant))[every]
    near = nd.binary_dilation(gaps, nd.generate_binary_structure(3, 1)) & every
    inner = near & (nd.binary_erosion(every | gaps, nd.generate_binary_structure(3, 1), iterations=2))
    k.m[inner] = DEEP if green else BROWN
    k.calm(sorted(set(np.unique(k.m[every])) - {AIR}))
    if green:
        k.merge(5)
    for x, h, z in np.argwhere(gaps & (k.m == AIR)):  # corals and dry grass sit in the cracks
        if k.m[x, h - 1, z] and k.m[x, h - 1, z] not in PLANTS and r.random() < .30 and not green:
            k.m[x, h, z] = THORN if r.random() < .55 else DCORAL
    return k


def shape(kind, r):
    """the bodies of a boulder of this kind; every number is drawn, so no two are alike"""
    u = r.uniform
    if kind == 'dome':  # a round head that leans out over the sand, a low back behind it
        a, h, b = u(7.5, 9.5), u(6, 7.5), u(7, 9)
        return [(-a * u(.85, 1.1), u(-2, 2), (a * u(.85, 1.05), h * u(.6, .8), b * u(.8, .95)), h * .2, u(-15, 15), u(4, 14)), (a * .3, u(-1, 1), (a, h, b), h * u(.78, .95), u(-12, 12), u(8, 20))], 0
    if kind == 'stack':  # one heavy stone on another
        a, h, b = u(9, 11.5), u(4.8, 6), u(8, 9.5)
        return [(0, 0, (a, h, b), h * u(.5, .7), u(0, 40), u(0, 6)), (u(1.5, 4), u(-1.5, 1.5), (a * u(.75, .9), h * u(.85, 1.05), b * u(.75, .9)), h * u(1.8, 2.0), u(-10, 30), u(0, 9))], u(-10, 20)
    if kind == 'ridge':  # climbs from a broken tail to the pale head
        a, h, b = u(6.5, 8), u(4.5, 6), u(5.5, 7)
        return [(-a * 1.45, u(-2, 2), (a * .8, h * .75, b * .9), h * .2, u(-20, 20), 0), (-a * .35, u(-1, 1), (a, h, b), h * u(.4, .6), u(-15, 15), u(10, 20)), (a * .85, u(-1.5, 1.5), (a * .8, h * .95, b * .9), h * u(1.0, 1.25), u(-15, 15), u(10, 25))], 0
    if kind == 'table':  # low and wide on a narrow foot
        a, h, b = u(10, 12.5), u(4.2, 5.4), u(8, 9.5)
        return [(-a * .1, 0, (a * .78, h * .8, b * .75), h * .2, u(-10, 10), 0), (0, 0, (a, h, b), h * u(.95, 1.15), u(-10, 10), u(-5, 5))], u(-30, 30)
    if kind == 'egg':  # one tall stone
        a, h, b = u(5.5, 7), u(7.5, 10), u(5.5, 7)
        return [(-a * .6, u(-2, 2), (a * .9, h * .5, b * .9), h * .1, u(0, 90), 0), (0, 0, (a, h, b), h * u(.7, .85), u(0, 90), u(-10, 10))], u(-30, 30)
    if kind == 'pair':  # two stones that lean on each other
        a, h = u(6.5, 8), u(6, 7.5)
        return [(-a * .95, u(-3, 3), (a * u(.8, .95), h * u(.65, .85), a * .85), h * .45, u(0, 60), u(-25, -10)), (a * .55, u(-2, 2), (a, h, a * .95), h * u(.6, .8), u(-20, 20), u(10, 25))], u(-20, 20)
    if kind == 'slab':  # a thick slab, tipped up
        a, h, b = u(10, 12), u(3.8, 4.8), u(7, 8.5)
        return [(-a * .35, u(-2, 2), (a * .6, h, b * .8), h * .2, u(-20, 20), 0), (a * .05, 0, (a, h, b), h * u(1.2, 1.5), u(-10, 10), u(20, 32))], 0
    if kind == 'group':  # four or five middling stones
        out = [(0, 0, (u(5, 6.5), u(5, 6.5), u(5, 6)), 3.2, u(0, 90), u(-10, 10))]
        for i in range(int(r.integers(3, 5))):
            t = i * 1.7 + u(-.4, .4)
            out.append((8.2 * math.cos(t), 7.4 * math.sin(t), (u(3.4, 5), u(3, 4.6), u(3.4, 4.6)), u(1, 2.4), u(0, 90), u(-15, 15)))
        return out, u(-60, 60)
    if kind in ('peak', 'twin', 'crest', 'ramp'):  # steep crags of several buttresses that stand in front of each other; they are cut with a sharp power
        out, h = [], {'peak': u(17, 20), 'twin': u(15, 18), 'crest': u(14, 17), 'ramp': u(12, 15)}[kind]
        cone = lambda x, z, tall, wide: out.append((x, z, (1.34 * tall * wide * u(.9, 1.1), tall, 1.34 * tall * wide * u(.85, 1.05)), -.5, u(0, 90), u(-6, 6)))
        if kind == 'peak':
            cone(0, 0, h, .46)
        elif kind == 'twin':  # a tower, and a lower one apart from it
            cone(-h * .3, 0, h, .44), cone(h * .78, u(-2, 2), h * u(.55, .68), .56)
        elif kind == 'crest':  # a dark round shoulder, the peak, a slope that runs out
            cone(-h * .62, u(-2, 2), h * u(.62, .72), .62), cone(0, 0, h, .44), cone(h * .55, u(-2, 2), h * u(.5, .6), .62)
        elif kind == 'ramp':  # climbs in broad steps to a head that breaks off
            out += [(-h * .52, u(-1, 1), (h * .95, h * .36, h * .55), .5, u(-10, 10), u(16, 22)), (h * .32, 0, (h * .66, h * .88, h * .56), h * .24, u(-10, 10), u(20, 30))]
        for i in range(int(r.integers(4, 7))):  # small buttresses round the foot
            t = i * 2.4 + u(-.5, .5)
            px, pz = h * u(.42, .62) * math.cos(t) * (1.5 if kind in ('crest', 'twin', 'ramp') else 1), h * u(.36, .5) * math.sin(t)
            cone(px, pz, h * u(.26, .5), u(.42, .6))
        return out, u(-40, 40)
    raise ValueError(kind)


def desert_rock(seed, kind, **more):
    bodies, light = shape(kind, np.random.default_rng(seed + 9000))
    return rock(seed, bodies, light, **more)


def mossy_rock(seed, kind, **more):
    bodies, light = shape(kind, np.random.default_rng(seed + 9000))
    if kind in ('peak', 'twin', 'crest', 'ramp'):
        more = {'flat': 1.95 if kind == 'ramp' else 1.62, 'cracks': 4, 'rubble': 10, **more}
    k = rock(seed, bodies, light, mossy, green=True, **more)
    overgrow(k, k.m > 0)
    return k


def overgrow(k, every):
    """moss on the damp part of the tops, hanging down over the edges, a ragged green foot, grass and fern on it"""
    r = k.r
    t = k.tops()
    steep = nd.maximum_filter(t, 3) - t  # how far the rock beside a column stands above it
    damp = k.noise(4) - .34 * steep + 1.1 * np.clip((t / t.max() - .6) / .4, 0, 1)  # most of it on the highest tops
    damp = damp - np.quantile(damp[t >= 1], .62)
    for x, z in np.argwhere((t >= 1) & (damp > 0)):
        y = t[x, z] + k.g
        for i in range(1 + int(min(2.2, damp[x, z] * 1.8) + r.random())):
            if y - i >= k.g and k.m[x, y - i, z]:
                k.m[x, y - i, z] = MOSS
    rock_ = every[:, k.g:].any(1)
    foot = nd.distance_transform_edt(~rock_) + .8 * k.noise(4)
    ring = ~rock_ & (foot < 3.4)
    ring[[0, -1], :] = ring[:, [0, -1]] = False
    k.m[:, k.g, :][ring] = CARPET  # sod() makes the ground under it moss
    k.halves()  # before the grass: nothing grows on a half block
    t = k.tops()
    for x, z in np.argwhere(t >= -1):
        y = t[x, z] + k.g
        on_rock = k.m[x, y, z] == MOSS and not k.half[x, y, z]
        if k.m[x, y, z] == CARPET:
            y -= 1
        elif not on_rock or y + 2 >= k.Y:
            continue
        roll = r.random() * (.50 if on_rock else 1)
        if roll < (.27 if on_rock else .19):
            k.m[x, y + 1, z] = SHORT
        elif roll < .31:
            k.m[x, y + 1, z] = FERN
        elif roll < .35:
            k.m[x, y + 1:y + 3, z] = TALL


def ground_grass(k, share=.16):
    """dry grass in the sand round the foot"""
    rock_, r = (k.m[:, k.g, :] > 0), k.r
    far = nd.distance_transform_edt(~rock_)
    here = ~rock_ & (far < 4.5) & (r.random(far.shape) < share * np.clip(1.3 - far / 5, 0, 1) * (1 + .8 * k.noise(4)))
    here[[0, -1], :] = here[:, [0, -1]] = False
    k.m[:, k.g, :][here] = TUFT
    k.m[:, k.g, :][here & (r.random(far.shape) < .15)] = DCORAL
    k.m[:, k.g - 1, :][here] = SAND
