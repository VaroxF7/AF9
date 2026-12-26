#!/usr/bin/env python3
"""Carves the rock prefabs of the Sand Swept Savanna and the mossy boulders of the green country, and saves them as schematics.
Run from the repo root: python3 tools/sand_swept_prefabs/prefabs.py [name ...]"""
import os
import sys
from concurrent.futures import ProcessPoolExecutor

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import schem
from carve import *  # noqa: F403 the stones and the chisel

OUT = "novigen/src/main/resources/data/novigen/prefabs"
WALL = {RED: 66, SPECK: 17, LAYER: 6, DARK: 8, DUSKY: 1}


def dress(k, high, dense=1., low=1, near=None):
    """the walls of a big rock: buttresses, then shards, then splinters and grooves"""
    area = len(k._walls(low, high))
    k.shards(int(area / 330 * dense), (9, 17), (2.5, 6), (3, high * .5), (high * .3, high * .75), {RED: 14, DARK: 1}, low, high, .55, 1.0, .35, near)
    k.shards(int(area / 75 * dense), (3.5, 7), (1.2, 3.4), (2, high * .35), (high * .2, high * .55), WALL, low, high, .62, 1.6, .25, near)
    k.shards(int(area / 40 * dense), (2.4, 4.6), (.8, 2.2), (1, high * .22), (high * .1, high * .36), WALL, low, high, .6, 2.0, .22, near)
    k.shards(int(area / 55 * dense), (.9, 2.4), (.4, 1.5), (0, 5), (2, 9), WALL, low, high, .62, 2., .3, near)


def prow_mesa(seed=1):
    """the great red mesa: a long prow to the east, a hooked shoulder over steps to the west, two beds and a pair of spires on the table"""
    k = Rock(190, 92, 120, seed)
    high = 38
    d = k.plan([(-6, 0, 44, 24, 4), (14, 4, 28, 20, -12), (-34, 6, 20, 18, 30)], 3.5, 18)
    d = d + 3.2 * k.noise(9) * (np.abs(d) < 14) - 2
    top = np.round(high + 1.5 * k.noise(26) + np.clip(k.x, -40, 40) * .05)
    k.body(d, top, lambda t: 1.5 - 4.5 * (1 - t) ** 2.2 + 3.0 * math.exp(-((t - .33) / .16) ** 2) - 1.5 * t)
    # the prow
    p = k.poly([(12, -24), (48, -15), (93, -1), (56, 11), (14, 24)], 1.6)
    out = np.clip((k.x - 40) / 52, 0, 1)
    under = high - 1.5 - (high * .95) * (1 - out) ** 1.6 + 2.2 * k.noise(5) + 1.5 * k.noise(12)
    k.fill(p > 0, np.where(under < 3, -k.g, np.round(under + .05 * (p < 2))), np.round(top - 1 + out * 1.5), RED)
    k.floor = np.where((k.x > 38) & (d < -2), np.maximum(3, np.round(under - 1 - 9 * k.r.random(k.x.shape) ** 5)), 0).astype(int)
    # the shoulder in the west: a ridge of steps, a hollow, a head that leans out over it
    ridge = k.plan([(-62, 2, 24, 14, 8)], 3, 10)
    k.body(ridge, np.round(np.clip(15 + (k.x + 62) * .42, 3, 26) + 1.6 * k.noise(5)), lambda t: -2 + 3 * t, 1.5)
    head = k.plan([(-58, -1, 13, 9, 14)], 2, 8)
    k.fill(head > 0, np.round(25 - (k.x + 58) * .22 + 1.8 * k.noise(4)), np.round(37 - (k.x + 58) * .28 + k.noise(6)), RED)
    k.fill(k.plan([(-42, 1, 14, 8, 10)], 2, 8) > 0, 20, 31, RED)
    dress(k, high, 1.0, 1, near=k.x < 62)
    k.slits(12, (14, 36), 4, 12)
    k.slits(10, (10, 26), 18, high - 4)
    # hanging teeth under the prow
    k.shards(520, (1, 3.2), (.3, 1.3), (1, 4), (3, 10), WALL, 8, high - 3, 1., 2.4, 0., k.x > 34)
    k.settle()
    table = nd.binary_opening(k.tops() >= high - 3, iterations=1)
    k.cover(table, 2, 1.6, 16, .16, 3.5)
    low_tops = (k.x < -44) & (k.tops() > 6) & ~table
    k.cover(low_tops & (k.noise(7) > -.2), 1, 1.0, 8)
    k.beds(k.plan([(8, -3, 34, 13, 2), (26, -2, 17, 12, 0)], 2.5, 12), high + 3, (9, 6, 5), (0, 2.5, 8), .10, .25, (.07, 0))
    k.spire(-31, -4, 5.2, 27)
    k.spire(-22, -8, 3.4, 12)
    k.on_table = True
    for x, z, w, h in ((52, -4, 2.2, 6), (62, 1, 1.8, 5), (44, 8, 2.4, 6), (-12, 15, 2., 4)):
        k.fin(x, z, w, h)
    k.on_table = False
    foot(k, d, high, [(-70, 16, 6, 24, .8, 20), (-20, 30, 7, 28, .6, 0), (16, 27, 8, 26, .7, -10), (-30, -28, 7, 30, .6, 5), (12, -26, 6, 26, .7, 0), (38, 18, 6, 20, .8, 30), (-78, -6, 4, 18, 1, 0)],
         [(-14, 31, 14, 7, 6, 6), (22, 31, 15, 7, -8, 8), (-44, 24, 11, 6, 15, 5), (-6, -29, 13, 6, 0, 6), (-52, -18, 9, 6, 30, 5)])
    return k, high


def foot(k, d, high, fans, ledges, fins=60, heaps=13):
    """what lies round a big rock: ledges, slopes of sand steps, broken fins that lean on the wall, fallen blocks"""
    for l in ledges:
        k.ledge(*l)
    k.fans(fans)
    ring = np.argwhere((d < -1) & (d > -13))
    for i in range(fins):
        x, z = ring[k.r.integers(len(ring))]
        near = 1 - min(1., -d[x, z] / 13)
        k.fin(k.x[x, z], k.z[x, z], k.r.uniform(1.4, 3.6), k.r.uniform(3, 5) + near * high * k.r.uniform(.05, .38))
    ring = np.argwhere((d < -10) & (d > -30))
    for i in range(heaps):
        x, z = ring[k.r.integers(len(ring))]
        k.heap(k.x[x, z], k.z[x, z], int(k.r.integers(2, 6)))


def around(k, d, high, fans=7, ledges=5, tall=(4, 8), reach=(18, 30), size=1.):
    """a foot whose slopes and ledges find their own places round the outline"""
    edge = np.argwhere((d < 0) & (d > -3))
    turn = np.degrees(np.arctan2(k.z, k.x))
    f, l = [], []
    for i in range(fans + ledges):
        want = (i * 360 / (fans + ledges) * 5 + k.r.uniform(-20, 20)) % 360 - 180
        near = edge[np.argsort(np.abs((turn[edge[:, 0], edge[:, 1]] - want + 180) % 360 - 180))[:12]]
        x, z = near[k.r.integers(len(near))]
        a = turn[x, z] + 90
        if i < fans:
            f.append((k.x[x, z], k.z[x, z], k.r.uniform(*tall), k.r.uniform(*reach), k.r.uniform(.6, .9), a))
        else:
            l.append((k.x[x, z] * 1.05, k.z[x, z] * 1.05, k.r.uniform(8, 15) * size, k.r.uniform(5, 8) * size, a, int(k.r.integers(3 + int(1.5 * size), 3 + int(6 * size)))))
    foot(k, d, high, f, l, int(60 * size ** 1.5), int(13 * size))


def crown(k, high, soil=.18, climb=3., roll=1.6):
    """sand steps on the table, red pieces breaking through"""
    k.settle()
    table = nd.binary_opening(k.tops() >= high - 3)
    k.cover(table, 2, roll, 16, soil, climb)
    k.on_table = True
    rim = np.argwhere(table & (nd.distance_transform_edt(table) < 9) & (nd.distance_transform_edt(table) > 2.5))
    for i in range(len(rim) // 220 + 1):
        x, z = rim[k.r.integers(len(rim))]
        k.fin(k.x[x, z], k.z[x, z], k.r.uniform(1.4, 2.8), k.r.uniform(3, 8))
    k.on_table = False
    return table


def broken_table(seed=2):
    """two tables of different height with a gorge between them, a long wall of buttresses, a group of spires where the gorge ends"""
    k = Rock(170, 86, 140, seed)
    d = k.plan([(-30, -8, 34, 30, 20), (-46, 14, 22, 20, 0)], 4, 18) + 3 * k.noise(9) - 1
    e = k.plan([(36, 6, 30, 34, -25), (22, 26, 20, 16, 10)], 4, 18) + 3 * k.noise(9) - 1
    gorge = np.abs(k.x - 4 - .35 * k.z - 5 * k.noise(20)) - 4.5
    d, e = np.minimum(d, gorge), np.minimum(e, gorge)
    foot_out = lambda t: 1 - 5 * (1 - t) ** 2 + 3 * math.exp(-((t - .4) / .15) ** 2) - 1.5 * t
    k.body(d, np.round(42 + 1.5 * k.noise(24) - .06 * k.x), foot_out)
    k.body(e, np.round(29 + 1.5 * k.noise(24) + .05 * k.x), foot_out)
    dress(k, 40, 1., 1)
    k.slits(14, (14, 36), 4, 14)
    k.slits(10, (10, 26), 16, 38)
    k.settle()
    t = k.tops()
    west, east = nd.binary_opening((t >= 38) & (k.x < 12)), nd.binary_opening((t >= 24) & (d < -2) & (k.x > -14))
    k.cover(west, 2, 1.6, 16, .16, 3.)
    k.cover(east, 2, 1.6, 16, .30, 3.)
    k.beds(k.plan([(-34, -4, 22, 15, 25)], 2.5, 12), 46, (7, 6), (0, 4), .12, .25, (-.06, .03))
    k.beds(k.plan([(42, 10, 15, 13, -20)], 2.5, 12), 33, (6, 5), (0, 3.5), .12, 0, (.05, .05))
    k.spire(-8, 28, 5.5, 40, 0)
    k.spire(-1, 36, 4.2, 28, 0)
    k.spire(8, 41, 3.0, 17, 0)
    k.spire(26, -14, 3.4, 12)
    around(k, np.maximum(d, e), 36, 9, 6)
    return k, 42


def castle(seed=3):
    """a tall, narrow rock like a castle: a wide lower storey with a broad ledge, a steep keep on it, towers at the corners"""
    k = Rock(130, 104, 124, seed)
    low = k.plan([(0, 0, 40, 34, 25), (-18, 16, 22, 18, 0)], 4, 16) + 3 * k.noise(9) - 1
    k.body(low, np.round(22 + 1.6 * k.noise(18)), lambda t: 1 - 5 * (1 - t) ** 2 - 1.5 * t)
    keep = k.plan([(4, -3, 25, 19, 25), (12, 6, 16, 14, 0)], 3, 14) + 2.4 * k.noise(8)
    k.body(keep, np.round(60 + 1.4 * k.noise(18) + .08 * k.x), lambda t: 1.5 - 4 * (1 - t) ** 2 + 2.6 * math.exp(-((t - .62) / .1) ** 2) - 1.5 * t)
    dress(k, 34, .9, 1, near=keep < 3)
    dress(k, 50, 1., 20, near=keep > -5)
    k.slits(9, (12, 30), 4, 16)
    k.slits(12, (10, 26), 28, 56)
    k.settle()
    t = k.tops()
    k.cover(nd.binary_opening((t >= 18) & (t < 34)), 2, 1.8, 14, .2, 2.5)
    k.cover(nd.binary_opening(t >= 56), 2, 1.4, 14, .15, 2.5)
    k.beds(k.plan([(6, -2, 15, 11, 25)], 2, 10), 63, (6, 5), (0, 3.5), .12, .2, (.05, 0))
    k.spire(-30, 4, 5., 34)
    k.spire(-24, 19, 4., 23)
    k.spire(-34, 14, 2.8, 14)
    k.spire(-9, -14, 3.2, 12)
    around(k, low, 30, 8, 6, (5, 9))
    return k, 60


def horseshoe(seed=4):
    """a crescent round a hollow with sand steps like a theatre, the wall leaning over it"""
    k = Rock(156, 80, 140, seed)
    ring = np.hypot(k.x * 1.0, (k.z - 6) * 1.12) + 3.5 * k.noise(16)
    wide = 17 + 5 * k.noise(22)
    a = np.degrees(np.arctan2(k.z - 6, k.x))
    mouth = np.clip((np.abs((a - 80 + 180) % 360 - 180) - 38) / 26, 0, 1)
    d = wide * np.sqrt(mouth) - np.abs(ring - 42) + 2.6 * k.noise(9) - 1 - 25 * (mouth <= 0)
    top = np.round(24 + 13 * mouth + 1.5 * k.noise(24))
    k.body(d, top, lambda t: 1 - 5 * (1 - t) ** 2 - 1.5 * t + 3 * math.exp(-((t - .4) / .15) ** 2))
    dress(k, 36, 1., 1)
    k.slits(14, (14, 36), 4, 13)
    k.slits(12, (12, 30), 17, 33)
    k.settle()
    t = k.tops()
    k.cover(nd.binary_opening((t >= top - 3) & (d > -2)), 2, 1.6, 16, .2, 3.)
    k.beds(k.plan([(-26, -30, 21, 12, -40), (-38, -14, 12, 11, 0)], 2.5, 12), 40, (7, 6), (0, 3.5), .12, .2, (-.04, -.05))
    k.spire(30, -28, 4.6, 22)
    k.spire(37, -20, 3.2, 13)
    around(k, d, 34, 9, 6)
    k.fans([(-6, -6, 13, 34, .8, 30), (12, 4, 8, 28, .8, -20)])
    return k, 38


def window_mesa(seed=5):
    """a mesa whose prow comes down to the ground again: a great window between the two"""
    k = Rock(170, 84, 110, seed)
    high = 40
    d = k.plan([(-34, 0, 34, 27, 10), (-20, 12, 24, 18, -20)], 4, 18) + 3 * k.noise(9) - 1
    pier = k.plan([(58, 4, 13, 15, 10)], 3, 10) + 2 * k.noise(7)
    walls = lambda t: 1 - 5 * (1 - t) ** 2 - 1.5 * t + 2.6 * math.exp(-((t - .4) / .15) ** 2)
    k.body(d, np.round(high + 1.5 * k.noise(26)), walls)
    k.body(pier, np.round(high - 5 + 1.5 * k.noise(12)), walls)
    span = k.poly([(-6, -13), (30, -9), (66, -7), (66, 13), (30, 11), (-6, 17)], 2)
    arch = np.abs((k.x - 25) / 24)
    under = np.where(arch < 1, 28 * np.sqrt(np.clip(1 - arch ** 2.2, 0, 1)), 0) + 1.4 * k.noise(5)
    k.fill(span > 0, np.where(arch < 1, np.maximum(1, np.round(under)), -k.g), np.round(high - 3 + 1.2 * k.noise(14) - 3 * np.clip(1 - arch, 0, 1)), RED)
    inside = (arch < 1) & (d < -1) & (pier < -1)
    k.floor = np.where(inside, np.maximum(4, np.round(under - 1 - 6 * k.r.random(k.x.shape) ** 4)), 0).astype(int)
    dress(k, high, 1., 1)
    k.slits(12, (14, 34), 4, 13)
    k.slits(9, (10, 26), 18, high - 4)
    crown(k, high - 5, .2)
    k.beds(k.plan([(-36, -2, 23, 15, 10)], 2.5, 12), high + 3, (8, 6, 4), (0, 3, 9), .12, .2, (-.06, 0))
    k.spire(-2, 2, 4.2, 17)
    k.spire(58, 4, 5.0, 16)
    around(k, np.maximum(d, pier), 34, 9, 6)
    return k, high


def shelf(seed=6):
    """a middling mesa: a long shelf leans out over the sand on one side, broad red steps climb the other"""
    k = Rock(116, 74, 104, seed)
    high = 33
    d = k.plan([(-4, 4, 27, 20, 15), (8, -4, 20, 17, -20)], 3, 14) + 2.6 * k.noise(8) - 1
    k.body(d, np.round(high + 1.4 * k.noise(20) - .06 * k.z), lambda t: 1 - 4.5 * (1 - t) ** 2 - 1.5 * t + 3 * math.exp(-((t - .45) / .15) ** 2))
    s = k.plan([(6, -22, 24, 15, 8)], 2.4, 11)
    out = np.clip((-k.z - 14) / 24, 0, 1)
    under = high - 2 - high * .8 * (1 - out) ** 1.7 + 1.5 * k.noise(5)
    k.fill(s > 0, np.where((under < 3) | (d > 0), -k.g, np.round(under)), np.round(high - 1 + 1.5 * out + k.noise(10) * .7), RED)
    k.floor = np.where((k.z < -14) & (d < -2), np.maximum(3, np.round(under - 1 - 8 * k.r.random(k.x.shape) ** 5)), 0).astype(int)
    for i, (z, top) in enumerate(((20, 22), (28, 13), (35, 7))):
        k.ledge(-6 + 5 * i, z, 17 - i, 9, 8 * i, top, 4)
    dress(k, high, 1., 1, near=(k.z > -34) & ((k.z < 16) | (d > -2)))
    k.shards(260, (1, 3), (.3, 1.3), (1, 4), (3, 8), WALL, 8, high - 3, 1., 2.4, 0., k.z < -16)
    k.slits(9, (12, 30), 4, 12)
    k.slits(7, (10, 24), 15, high - 4)
    crown(k, high, .2, 2.5)
    k.beds(k.plan([(-6, 2, 16, 11, 15)], 2, 10), high + 2, (7, 5), (0, 3), .12, .2, (-.05, 0))
    k.spire(18, 3, 4.2, 18)
    k.spire(23, 9, 2.8, 9)
    around(k, d, 30, 7, 3, (4, 7), (16, 25), .85)
    return k, high


def leaning_mesa(seed=7):
    """a wedge: the table climbs from a low broken end to a high brow that hangs over the foot of the wall"""
    k = Rock(124, 86, 96, seed)
    d = k.plan([(-8, 0, 34, 19, 0), (14, 2, 22, 21, 10)], 3.2, 15) + 2.8 * k.noise(8) - 1
    top = np.round(30 + .36 * k.x + 1.5 * k.noise(18))
    k.body(d + np.clip((k.x - 12) * .10, 0, 3), top, lambda t: 2 - 3 * (1 - t) ** 2.4 - 3.6 * t ** 2 + 2.4 * math.exp(-((t - .35) / .15) ** 2))
    dress(k, 38, 1.05, 1)
    k.slits(10, (12, 30), 4, 14)
    k.slits(10, (10, 26), 16, 38)
    k.settle()
    table = nd.binary_opening(k.tops() >= top - 3)
    k.cover(table, 2, 1.6, 14, .22, 2.)
    k.beds(k.plan([(16, 1, 14, 12, 0)], 2, 10), 37, (6, 5), (0, 3), .12, .2, (.16, 0))
    k.spire(-22, 3, 4.4, 24)
    k.spire(-15, -5, 3.0, 13)
    around(k, d, 32, 8, 5, (4, 8), (16, 26), .85)
    return k, 40


def butte(seed, high, a, b, tiers=1):
    """a lone tower of rock with a flared foot"""
    k = Rock(int(a * 2 + 64), high + 40, int(b * 2 + 64), seed)
    d = k.plan([(0, 0, a, b, 20), (a * .3, b * .3, a * .6, b * .6, 0)], 2.6, 11) + 2 * k.noise(7) - .5
    k.body(d, np.round(high + 1.2 * k.noise(12) + .1 * k.x), lambda t: 1 - 4.5 * (1 - t) ** 2 - 2 * t + 2.2 * math.exp(-((t - .45) / .15) ** 2))
    dress(k, high, 1., 1)
    k.slits(6, (8, 20), 3, high * .4)
    k.slits(6, (8, 20), high * .4, high - 3)
    crown(k, high, .15, 1.6, 1.2)
    if tiers:
        k.beds(k.plan([(1, 0, a * .55, b * .5, 20)], 1.6, 8), high + 1, (6, 4), (0, 3), .12, 0, (.06, 0))
    k.spire(-a * .55, b * .1, 3.4, high * .45)
    around(k, d, high * .8, 5, 3, (3, 6), (13, 22), .65)
    return k, high


def arch(seed, half, thick, high, holes):
    """a fin of rock with one or two windows"""
    k = Rock(int(half * 2 + 44), high + 26, int(thick * 2 + 50), seed)
    bend = 4 * k.noise(22)
    u, v = k.x / half, k.z + bend
    d = np.minimum(thick - np.abs(v), (1 - np.abs(u)) * half) + 1.6 * k.noise(6)
    top = np.round(high * (1 - .55 * np.abs(u) ** 2.6) + 1.6 * k.noise(9))
    k.body(d, top, lambda t: 1.2 - 4 * (1 - t) ** 2 - 1. * t + 1.8 * math.exp(-((t - .5) / .2) ** 2), 1.)
    y = np.arange(k.Y)[None, :, None] - k.g
    ragged = .16 * k.noise(4, 3)
    clear = np.zeros(k.x.shape, bool)
    for at, wide, tall in holes:
        q = ((k.x - at) / wide)[:, None, :] ** 2 + (np.clip(y - 2, 0, None) / tall) ** 2 + ragged
        k.m[(q < 1) & (y > 0)] = AIR
        roof = np.where(np.abs(k.x - at) < wide, tall * np.sqrt(np.clip(1 - ((k.x - at) / wide) ** 2, 0, 1)), 0)
        k.floor = np.maximum(k.floor, np.round(roof - 1 - 3 * k.r.random(k.x.shape)).astype(int))
    dress(k, high, 1.1, 1)
    k.slits(5, (8, 20), 4, high - 4)
    k.settle()
    t = k.tops()
    k.cover((t >= top - 3) & (t > 5), 2, .8, 9, 0, .8)
    around(k, d, high * .5, 6, 3, (2, 5), (12, 20), .6)
    for at, wide, tall in holes:  # what fell from the roof lies under it, but the way through stays open
        q = ((k.x - at) / wide)[:, None, :] ** 2 + (np.clip(y - 2, 0, None) / tall) ** 2 + ragged
        k.m[(q < .72) & (y > 1)] = AIR
        k.heap(at + k.r.uniform(-4, 4), k.r.uniform(-4, 4), 3)
    return k, high


def spires(seed, plan):
    """a group of stacked spires on a common foot"""
    k = Rock(84, 74, 84, seed)
    d = k.plan([(x, z, r * 1.7, r * 1.5, 0) for x, z, r, h in plan], 2.5, 8) + 1.2 * k.noise(6)
    k.body(d, np.round(5 + 1.6 * k.noise(8)), lambda t: 1 - 3 * (1 - t) ** 2)
    k.shards(160, (2, 5), (1, 2.5), (1, 5), (2, 6), WALL, 0, 9, .3)
    for x, z, r, h in plan:
        k.spire(x, z, r, h, 3)
    k.shards(int(26 * sum(p[2] for p in plan)), (1.4, 3.4), (.5, 1.6), (1, 5), (2, 9), WALL, 6, 70, .6, 2., .15)
    k.settle()
    t = k.tops()
    k.cover((t > 2) & (t < 11) & (k.noise(6) > -.3), 1, 1., 8)
    around(k, d, 12, 6, 3, (2, 5), (12, 20), .6)
    return k, max(p[3] for p in plan)


def balanced(seed):
    """a heavy cap on a thin neck"""
    k = Rock(80, 52, 76, seed)
    neck = k.plan([(0, 0, 9, 7.5, 20)], 2, 8) + 1.2 * k.noise(5)
    k.body(neck, np.full(k.x.shape, 17), lambda t: 1.5 - 7 * (1 - t) ** 2)
    cap = k.plan([(2, 0, 17, 13, 20), (8, 4, 12, 9, -10)], 2.4, 9) + 1.4 * k.noise(6)
    lift = np.clip(6 - cap, 0, 9) * .55
    k.fill(cap > 0, np.round(15 + lift + .8 * k.noise(4)), np.round(28 + 1.2 * k.noise(9) + .08 * k.x), RED)
    k.floor = np.where(neck < -1, np.round(12 + lift - 4 * k.r.random(k.x.shape) ** 3), 0).astype(int)
    dress(k, 26, 1.2, 1)
    k.slits(4, (8, 20), 18, 26)
    crown(k, 27, .15, 1.5, 1.2)
    k.beds(k.plan([(3, 1, 9, 7, 20)], 1.5, 8), 30, (5,), (0,), .1, 0)
    around(k, neck, 12, 5, 3, (2, 5), (14, 22), .6)
    return k, 28


def desert_rock(seed, long, wide, high, lean=1., cream=.5):
    """
    A low rock of blocks: grey and broken at the tail, red in the middle, cream at the head, which leans out over the sand; a hollow under one flank, loose pieces all round,
    every block its own stone.
    """
    k = Rock(int(long * 2 + 26), high + 16, int(wide * 2 + 24), seed)
    r = k.r
    u, v = k.x / long, (k.z + 1.5 * k.noise(9)) / wide
    jag = nd.zoom(r.random((k.X // 2 + 2, k.Z // 2 + 2)), 2, order=0)[:k.X, :k.Z] - .5 + .5 * (r.random(k.x.shape) - .5)
    climb = .34 + .66 * np.clip((u + .8) / 1.35, 0, 1) ** 1.3
    top = high * climb * (1 - .34 * v ** 2) + 2.2 * jag + .9 * k.noise(4)
    shape = np.maximum(np.abs(v) + .10 * k.noise(4), np.abs(u) + .06 * k.noise(4))
    y = np.arange(k.Y)[None, :, None] - k.g
    t = y / high
    head = .56 + .46 * lean * np.clip((t - .30) / .45, 0, 1) + .10 * jag[:, None, :]
    body = (shape < 1)[:, None, :] & (y <= np.round(top)[:, None, :]) & (u[:, None, :] < head)
    hollow = (v[:, None, :] > .25 + .35 * np.abs(u[:, None, :] - .1) * 3 + .12 * jag[:, None, :]) & (t < .44 + .12 * jag[:, None, :]) & (y > 0) & (np.abs(u - .08) < .42)[:, None, :]
    k.m[body & ~hollow] = RED
    # a skirt of broken slabs, higher toward the rock
    round_ = np.sqrt((u / 1.18) ** 2 + (v / 1.65) ** 2)
    plate = nd.zoom(r.random((k.X // 3 + 2, k.Z // 2 + 2)), (3, 2), order=0)[:k.X, :k.Z]
    skirt = np.round(high * .40 * (1.12 - round_) * (.35 + 1.5 * plate) + .5 * jag)
    front = (np.abs(u - .1) < .2) & (v > .3) & (v < 1.1)  # the hollow stays open
    k.fill((round_ < 1.05) & (skirt >= 1) & ~front, -2, skirt - 1, RED)
    for _ in range(5):
        a = r.uniform(0, 2 * math.pi)
        k.heap(math.cos(a) * (long + 5), math.sin(a) * (wide + 5), int(r.integers(1, 4)))
    k.shards(int(long * wide * .5), (.9, 2.4), (.4, 1.3), (0, 3), (0, 4), {RED: 1}, 1, high, .5, 1., .45)
    k.settle()
    # the stones: zones along the rock with a ragged border, in pieces of one to three blocks
    piece = nd.zoom(r.random((k.X // 2 + 2, k.Y // 2 + 2, k.Z // 2 + 2)), 2, order=0)[:k.X, :k.Y, :k.Z]
    single = r.random(k.m.shape)
    pick = np.where(single < .45, r.random(k.m.shape), piece)
    zone = u[:, None, :] + .32 * (piece[::-1] - .5) + .10 * k.noise(4, 3) + .12 * (t - .5)
    zones = ((-9, -.52, ((COREL, .38), (GREY, .30), (DUSKY, .20), (SPECK, .12))),
             (-.52, -.18, ((SPECK, .34), (DUSKY, .22), (COREL, .10), (RED, .12), (MUDDY, .08), (LAYER, .06), (GREY, .08))),
             (-.18, cream, ((SPECK, .46), (DUSKY, .16), (RED, .13), (ORANGE, .13), (MUDDY, .05), (LAYER, .04), (PALE, .03))),
             (cream, 9, ((PALE, .62), (BONE, .22), (DUSKY, .06), (SPECK, .10))))
    solid = k.m == RED
    for a, b, stones in zones:
        here, at = solid & (zone >= a) & (zone < b), 0.
        for stone, share in stones:
            k.m[here & (pick >= at) & (pick < at + share + 1e-6)] = stone
            at += share
    ao = nd.gaussian_filter((k.m > 0).astype(np.float32), 2.)
    k.m[solid & (ao > .70) & (y > 0) & (single < .75) & (zone < cream)] = DARK
    return k, high


def rubble(seed, pieces, size, pale=.2):
    """a few heavy blocks that lie as they fell"""
    k = Rock(48, 24, 48, seed)
    r = k.r
    for i in range(pieces):
        a, far = r.uniform(0, 6.28), r.uniform(0, 1) * size * 1.7
        x, z = math.cos(a) * far, math.sin(a) * far
        d = k.plan([(x, z, r.uniform(.6, 1.1) * size, r.uniform(.5, .9) * size, r.uniform(0, 90))], 1., 4)
        k.fill(d + .5 * r.random(k.x.shape) > 0, -k.g, np.round(size * r.uniform(.6, 1.5) + r.uniform(-.5, .5) * (k.x - x) + .8 * k.noise(3)), RED if r.random() < .7 else SPECK)
    k.shards(int(14 * size), (1, 3), (.4, 1.4), (0, 3), (1, 4), WALL, 0, 20, .4, 1.6, .3)
    k.settle()
    t = k.tops()
    k.cover((t > 1) & (k.noise(4) > .5 - pale), 1, .4, 5)
    k.fans([(0, 0, 2.2, size * 2.6, .8, r.uniform(0, 90))])
    return k, size * 2


def ledges(seed):
    """low red beds that come out of a sand slope, sand on them, broken blocks before them"""
    k = Rock(70, 30, 60, seed)
    r = k.r
    k.fans([(0, -4, 7, 28, .7, 10), (8, 4, 5, 22, .7, -10)])
    k.ledge(-2, 0, 17, 9, 8, 6, 3)
    k.ledge(5, -5, 11, 7, -6, 10, 3)
    k.ledge(-15, 6, 7, 5, 20, 4, 2)
    k.shards(120, (1, 3), (.4, 1.4), (0, 3), (1, 4), WALL, 0, 12, .5, 1.6, .25)
    for i in range(7):
        k.fin(r.uniform(-20, 20), r.uniform(-12, 12), r.uniform(1.3, 2.6), r.uniform(3, 6))
    for i in range(4):
        k.heap(r.uniform(-24, 24), r.uniform(10, 18), 3)
    return k, 12


# from the weathered grey side through the red to the pale side
DESERT = ((-9, -.72, ((COREL, 40), (GREY, 22), (DUSKY, 30), (SPECK, 8))),
          (-.72, -.42, ((DUSKY, 34), (SPECK, 30), (COREL, 12), (MUDDY, 6), (RED, 10), (LAYER, 5))),
          (-.42, .16, ((SPECK, 60), (RED, 16), (DUSKY, 8), (ORANGE, 11), (LAYER, 5))),
          (.16, 9, ((PALE, 68), (BONE, 24), (SPECK, 6), (DUSKY, 2))))
# from the dark, damp side to the light one
MOSSY_STONES = ((-9, -.45, ((DEEP, 46), (TUFF, 26), (COBBLE, 18), (STONE, 10))),
                (-.45, .10, ((COBBLE, 38), (STONE, 24), (TUFF, 22), (MOSSY, 12), (WARM, 2))),
                (.10, .55, ((STONE, 34), (ANDESITE, 28), (COBBLE, 20), (PALEST, 12), (MOSSY, 5), (WARM, 2))),
                (.55, 9, ((PALEST, 60), (ANDESITE, 26), (STONE, 14))))


def boulders(seed, size, bodies, zones, light, cracks=(), small=6, spread=1.25, green=False):
    """
    A great boulder, or two or three that lean on each other, with cracks through them, a hollow under their edges and small ones all round.
    bodies: (x, z, (along, up, across), middle, turn); light: angle toward the pale side; cracks: (height, lean x, lean z, depth, thickness)
    """
    k = Rock(size, 44, size, seed)
    r = k.r
    c, s = math.cos(math.radians(light)), math.sin(math.radians(light))
    y = np.arange(k.Y)[None, :, None] - k.g
    every = np.zeros(k.m.shape, bool)
    zone = np.zeros(k.m.shape, np.float32)
    for x, z, (a, up, b), middle, turn in bodies:
        cells = k.boulder(x, z, (a, up, b), middle, turn)
        k.m[cells] = RED
        for h, lx, lz, deep, thick in cracks:
            k.crack(cells, h, (lx, lz), deep, thick)
        new = cells & ~every
        zone[new] = np.broadcast_to(((k.x - x) * c + (k.z - z) * s)[:, None, :] / max(a, b) + .15 * (y - middle) / up, new.shape)[new]
        every |= cells
    reach = max(math.hypot(x, z) + max(q[0], q[2]) for x, z, q, _, _ in bodies)
    for i in range(small):
        a, far, q = i * 2.4 + r.uniform(-.5, .5), reach * r.uniform(.85, spread), r.uniform(1.8, 4.2)
        x, z = math.cos(a) * far, math.sin(a) * far
        cells = k.boulder(x, z, (q * r.uniform(1., 1.5), q * r.uniform(.7, 1.1), q), 0, r.uniform(0, 180), 4, .05, .8)
        new = cells & (k.m == AIR)
        k.m[new] = RED
        zone[new] = r.uniform(-.9, .7)
        every |= cells
    k.underpin()
    k.settle()
    every &= k.m > 0
    k.paint(every, zone, zones, 5, .5 if green else .16)
    solid = k.m > 0
    ao = nd.gaussian_filter(solid.astype(np.float32), 1.8)
    shade = every & (ao > .66 + .10 * r.random(k.m.shape)) & (y > 0)
    k.m[shade] = DEEP if green else DARK
    if green:
        k.m[k.m == RED] = STONE
        overgrow(k, every)
    return k, 20


def overgrow(k, every):
    """moss on what faces the sky, hanging a little over the edges, a ragged green foot, grass and fern on it"""
    r = k.r
    t = k.tops()
    damp = k.noise(6) + .5 * k.noise(2.5)
    for x, z in np.argwhere((t >= 1) & (damp > .05)):
        y = t[x, z] + k.g
        k.m[x, y, z] = MOSS
        for i in range(1, int(r.integers(1, 4 if damp[x, z] > .9 else 3))):  # it hangs down the side
            if k.m[x, y - i, z]:
                k.m[x, y - i, z] = MOSS if r.random() < .6 else MOSSY
    rock = every.any(1)
    foot = nd.distance_transform_edt(~rock) + .8 * k.noise(4)
    ring = ~rock & (foot < 3.2)
    k.m[:, k.g, :][ring & (r.random(ring.shape) < .8)] = CARPET  # sod() makes the ground under it moss
    t = k.tops()
    for x, z in np.argwhere(t >= -1):
        y = t[x, z] + k.g
        if k.m[x, y, z] == CARPET:
            y -= 1
        elif k.m[x, y, z] != MOSS or y + 2 >= k.Y:
            continue
        roll = r.random()
        if roll < .34:
            k.m[x, y + 1, z] = SHORT
        elif roll < .42:
            k.m[x, y + 1, z] = FERN
        elif roll < .47:
            k.m[x, y + 1:y + 3, z] = TALL
        elif roll < .53:
            k.m[x, y + 1, z] = CARPET


SET = {
    'sand_swept/large/prow_mesa': prow_mesa, 'sand_swept/large/broken_table': broken_table, 'sand_swept/large/castle': castle, 'sand_swept/large/horseshoe': horseshoe, 'sand_swept/large/window_mesa': window_mesa, 'sand_swept/large/shelf': shelf, 'sand_swept/large/leaning_mesa': leaning_mesa,
    'sand_swept/medium/butte': lambda: butte(11, 34, 20, 15), 'sand_swept/medium/tower': lambda: butte(12, 46, 14, 12, 0), 'sand_swept/medium/arch': lambda: arch(13, 32, 7.5, 27, ((2, 14, 19),)),
    'sand_swept/medium/double_arch': lambda: arch(14, 40, 8, 25, ((-15, 10, 17), (14, 12, 15))),
    'sand_swept/medium/spires': lambda: spires(15, ((-6, -4, 6.5, 40), (8, 3, 5.2, 28), (-2, 12, 4.2, 20), (14, -8, 3.4, 13), (-17, 6, 3.2, 11))),
    'sand_swept/medium/twin_spires': lambda: spires(16, ((-7, 0, 6.8, 33), (8, 2, 5.6, 44))), 'sand_swept/medium/balanced': lambda: balanced(17),
    'sand_swept/small/desert_rock_1': lambda: desert_rock(21, 15, 8, 12), 'sand_swept/small/desert_rock_2': lambda: desert_rock(22, 19, 9, 14, 1.1), 'sand_swept/small/desert_rock_3': lambda: desert_rock(23, 11, 7, 9, .8),
    'sand_swept/small/desert_rock_4': lambda: desert_rock(24, 14, 9, 15, 1.2, .3), 'sand_swept/small/desert_rock_5': lambda: desert_rock(25, 17, 7, 10, .9, .7),
    'sand_swept/small/cracked_boulder': lambda: boulders(41, 72, ((0, 0, (15, 10, 11), 7, 15), (-11, 3, (9, 6, 8), 3, -20)), DESERT, 10, ((9, .10, 0, 3, 1), (4, -.06, .05, 2, 1))),
    'sand_swept/small/wide_boulder': lambda: boulders(42, 80, ((0, 0, (18, 8, 13), 6, -10), (13, 4, (9, 6, 9), 4, 30)), DESERT, 160, ((7, .05, .04, 3, 1),), 7),
    'sand_swept/small/stacked_boulders': lambda: boulders(43, 72, ((0, 0, (13, 7, 11), 4, 40), (3, -1, (11, 7, 9), 15, 5)), DESERT, -40, ((15, .04, -.05, 2, 1),), 6),
    'sand_swept/small/twin_boulders': lambda: boulders(44, 76, ((-9, -2, (9, 11, 9), 7, 70), (9, 3, (11, 7, 8), 4, 10)), DESERT, 60, ((10, -.08, .06, 2, 1),), 7),
    'sand_swept/small/rubble_1': lambda: rubble(31, 5, 4.5), 'sand_swept/small/rubble_2': lambda: rubble(32, 4, 3.2, .5), 'sand_swept/small/rubble_3': lambda: rubble(33, 7, 5),
    'sand_swept/small/ledges_1': lambda: ledges(34), 'sand_swept/small/ledges_2': lambda: ledges(35),
    'mossy_rocks/crag': lambda: boulders(51, 80, ((3, 0, (12, 15, 10), 8, 60), (-12, 3, (10, 9, 9), 5, 0), (13, 4, (8, 7, 8), 3, 20)), MOSSY_STONES, 10, ((11, .1, 0, 2, 1),), 7, 1.3, True),
    'mossy_rocks/brow': lambda: boulders(52, 80, ((0, 0, (16, 10, 12), 8, 10), (-10, 6, (10, 8, 8), 4, -30)), MOSSY_STONES, 30, ((10, .12, .03, 3, 2), (5, 0, .08, 2, 1)), 8, 1.3, True),
    'mossy_rocks/pair': lambda: boulders(53, 80, ((-9, 0, (11, 14, 10), 9, 80), (12, 3, (9, 9, 8), 5, 20)), MOSSY_STONES, -20, ((13, -.08, .1, 2, 1),), 6, 1.2, True),
    'mossy_rocks/low': lambda: boulders(54, 80, ((0, 0, (17, 7, 12), 4, -20), (8, -4, (9, 8, 8), 6, 10)), MOSSY_STONES, 120, ((6, .05, .05, 2, 1),), 8, 1.3, True),
}


def make(name):
    k, high = SET[name]()
    k.settle()
    k.underpin()
    k.trimmed()
    if 'mossy' in name:
        k.root(STONE)
        k.sod()
    elif 'desert_rock' in name or 'boulder' in name:
        k.root(RED)
        k.grow(.08, .07, .02, 0, .06)
    else:
        k.texture(high)
        k.grow()
    volume, palette = k.states()
    path = f'{OUT}/{name}.schem'
    os.makedirs(os.path.dirname(path), exist_ok=True)
    schem.write(path, volume, palette, k.g)
    return f'{name}: {volume.shape}, {int((volume > 0).sum())} blocks, {len(palette)} states, {os.path.getsize(path) // 1024} KB'


if __name__ == '__main__':
    names = [n for n in SET if len(sys.argv) < 2 or any(a in n for a in sys.argv[1:])]
    with ProcessPoolExecutor() as pool:
        for line in pool.map(make, names):
            print(line, flush=True)
