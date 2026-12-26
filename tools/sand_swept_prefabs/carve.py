"""The chisel for the Sand Swept Savanna's rock prefabs.

A rock starts as a few rough masses. Then thousands of shards are set on its walls and grooves are cut into them, big ones first, each with its own stone, its own depth and a
pointed end; dark slits, sand steps, ledges, fins, fallen blocks and stacked beds follow. At the end every block that shows gets its stone from where it sits (dark in the
hollows, speckled on the edges, dusky at the foot), and edges are broken with stairs and slabs. Everything depends on the seed alone, so a run always gives the same files.

Axes are [x, y, z]; plans are given in blocks from the middle of the rock; self.g is the first layer above the ground, below it the rock goes on as a footing.
"""
import math

import numpy as np
from scipy import ndimage as nd

AIR, RED, SPECK, LAYER, DARK, DUSKY, PALE, SAND, STEP, HALF, GRASS, COARSE, GREY, COREL, ORANGE, MUDDY, BONE, TUFT, THORN, BUSH, CACTUS, DCORAL, SLIT, \
    MOSS, COBBLE, MOSSY, STONE, ANDESITE, TUFF, DEEP, PALEST, WARM, FERN, SHORT, TALL, CARPET = range(36)
PLANTS = (TUFT, THORN, BUSH, CACTUS, DCORAL, FERN, SHORT, TALL, CARPET)
SIDES = ((1, 0, 'west'), (-1, 0, 'east'), (0, 1, 'north'), (0, -1, 'south'))  # the open side, and where the high side of a stair there looks


class Rock:
    def __init__(self, size, height, depth, seed, ground=10):
        self.X, self.Z, self.g = size, depth, ground
        self.Y = height + ground
        self.r = np.random.default_rng(seed)
        self.m = np.zeros((self.X, self.Y, self.Z), np.uint8)
        self.on_table = False  # fins and heaps are set on the table instead of at the foot
        self.floor = np.zeros((size, depth), int)  # no shard hangs lower than this over the ground (under a prow)
        self.x, self.z = np.meshgrid(np.arange(self.X) - self.X / 2 + .5, np.arange(self.Z) - self.Z / 2 + .5, indexing='ij')

    # ---------------------------------------------------------------- plans

    def noise(self, scale, dims=2, stretch=1.):
        """smooth noise, about -2..2, with bumps this many blocks wide (3D: stretch times as high)"""
        shape = (self.X, self.Z) if dims == 2 else (self.X, self.Y, self.Z)
        s = (scale, scale) if dims == 2 else (scale, scale * stretch, scale)
        grid = self.r.normal(size=[int(math.ceil(n / q)) + 4 for n, q in zip(shape, s)])
        at = [np.arange(n) / q + 1 + self.r.random() for n, q in zip(shape, s)]
        for axis, a in enumerate(at):  # one axis at a time: quick
            i = np.floor(a).astype(int)
            f = a - i
            f = f * f * (3 - 2 * f)
            f = f.reshape([-1 if k == axis else 1 for k in range(dims)])
            grid = np.take(grid, i, axis) * (1 - f) + np.take(grid, i + 1, axis) * f
        return (grid / grid.std()).astype(np.float32)

    def plan(self, lobes, wobble=2.5, scale=16):
        """how deep each column lies inside the outline made of these ellipses (x, z, half length, half width, angle in degrees); below 0 outside"""
        wx, wz = self.x + self.noise(scale) * wobble, self.z + self.noise(scale) * wobble
        best = np.full(self.x.shape, 9.)
        for cx, cz, a, b, turn in lobes:
            c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
            u, v = (wx - cx) * c + (wz - cz) * s, -(wx - cx) * s + (wz - cz) * c
            best = np.minimum(best, np.sqrt((u / a) ** 2 + (v / b) ** 2))
        inside = best < 1
        return np.where(inside, nd.distance_transform_edt(inside) - .5, .5 - nd.distance_transform_edt(~inside))

    def poly(self, points, wobble=1.):
        """the same for a polygon"""
        wx, wz = self.x + self.noise(9) * wobble, self.z + self.noise(9) * wobble
        inside = np.zeros(wx.shape, bool)
        for (ax, az), (bx, bz) in zip(points, points[1:] + points[:1]):
            cross = (az > wz) != (bz > wz)
            inside ^= cross & (wx < (bx - ax) * (wz - az) / ((bz - az) or 1e-9) + ax)
        return np.where(inside, nd.distance_transform_edt(inside) - .5, .5 - nd.distance_transform_edt(~inside))

    # ---------------------------------------------------------------- masses

    def fill(self, where, low, high, what):
        """columns from low to high (heights above the ground, both included)"""
        y = np.arange(self.Y)[None, :, None] - self.g
        low, high = np.broadcast_to(low, self.x.shape), np.broadcast_to(high, self.x.shape)
        cells = where[:, None, :] & (y >= low[:, None, :]) & (y <= high[:, None, :])
        self.m[cells & (self.m == AIR)] = what

    def body(self, d, top, profile, rough=1.2, what=RED, low=None):
        """a mass with walls: profile(t) is how far the wall stands back (blocks) at this share of its height"""
        y = np.arange(self.Y) - self.g
        off = np.array([profile(min(1., max(0., v / max(1., float(np.max(top)))))) for v in y])
        n = self.noise(7, 3, 2.2) * rough
        cells = (d[:, None, :] > off[None, :, None] + n) & (y[None, :, None] <= np.asarray(top)[:, None, :])
        cells |= (d[:, None, :] > off[self.g]) & (y[None, :, None] < 0)
        if low is not None:
            cells &= y[None, :, None] >= np.asarray(low)[:, None, :]
        self.m[cells & (self.m == AIR)] = what

    def tops(self):
        """height of the highest rock of each column above the ground (below 0: none)"""
        solid = self.m > 0
        t = self.Y - 1 - solid[:, ::-1, :].argmax(1) - self.g
        return np.where(solid.any(1), t, -self.g - 1)

    # ---------------------------------------------------------------- shards

    def _walls(self, low, high):
        s = np.pad(self.m > 0, ((1, 1), (0, 0), (1, 1)), mode='edge')
        c = s[1:-1, :, 1:-1]
        open_ = ~(s[2:, :, 1:-1] & s[:-2, :, 1:-1] & s[1:-1, :, 2:] & s[1:-1, :, :-2])
        w = c & open_
        w[:, :max(0, self.g + int(low))] = False
        w[:, max(0, self.g + int(high)) + 1:] = False
        return np.argwhere(w)

    def shards(self, count, wide, deep, up, down, stones, low=1, high=999, hang=.6, taper=1.6, cut=0., near=None):
        """
        Sets upright pieces on the walls: this wide and deep, reaching up and down from where they sit (ranges in blocks). hang: share that ends in a point below, the
        others end in one above. cut: share that is cut out of the wall instead. near(x, z): only there.
        """
        r = self.r
        walls = self._walls(low, high)
        if near is not None:
            walls = walls[near[walls[:, 0], walls[:, 2]]]
        if not len(walls):
            return
        soft = nd.gaussian_filter((self.m > 0).astype(np.float32), (2.5, 2., 2.5))
        gx, gz = np.gradient(soft, axis=(0, 2))
        kinds, share = list(stones), np.array(list(stones.values()), float)
        share /= share.sum()
        tops = self.tops() + self.g
        for x0, y0, z0 in walls[r.integers(0, len(walls), count)]:
            nx, nz = -gx[x0, y0, z0], -gz[x0, y0, z0]
            k = math.hypot(nx, nz)
            if k < 1e-4:
                continue
            nx, nz = nx / k, nz / k
            half, dep = r.uniform(*wide) / 2, r.uniform(*deep)
            u, d = r.uniform(*up), r.uniform(*down)
            hanging, cutting = r.random() < hang, r.random() < cut
            what = kinds[r.choice(len(kinds), p=share)]
            reach = int(max(half, dep, 1.) + 1.5)
            for i in range(-reach, reach + 1):
                for j in range(-reach, reach + 1):
                    x, z = x0 + i, z0 + j
                    if not (0 <= x < self.X and 0 <= z < self.Z):
                        continue
                    a, b = abs(-i * nz + j * nx), i * nx + j * nz
                    if a > half or b > dep or b < (-1.6 if not cutting else -dep):
                        continue
                    lean = a * taper + max(0., b) * (.9 if not cutting else 0.) + r.integers(0, 3) * .8
                    if hanging:
                        lo, hi = y0 - d + lean, y0 + u - r.integers(0, 2)
                    else:
                        lo, hi = y0 - d + r.integers(0, 2), y0 + u - lean
                    lo, hi = int(math.ceil(lo)), int(min(hi, tops[x0, z0]))
                    lo = max(lo, self.g + self.floor[x, z] if self.floor[x, z] > 0 else 0)
                    if hi < lo:
                        continue
                    run = self.m[x, lo:hi + 1, z]
                    if cutting:
                        if lo > self.g + 1:
                            run[(run != SAND) & (run != STEP)] = AIR
                    else:
                        run[run != SLIT] = what

    def slits(self, count, length, low, high, deep=2):
        """dark gaps that run along the wall for a stretch, always at one height"""
        for _ in range(count):
            walls = self._walls(low, high)
            if not len(walls):
                return
            x0, y0, z0 = walls[self.r.integers(0, len(walls))]
            slab = self.m[:, y0, :] > 0
            rim = slab & (nd.distance_transform_edt(np.pad(slab, 1, mode='edge'))[1:-1, 1:-1] <= deep + .6)
            near = np.hypot(self.x - self.x[x0, z0], self.z - self.z[x0, z0]) < self.r.uniform(*length) / 2
            at = rim & near
            behind = slab & ~at & nd.binary_dilation(at)
            self.m[:, y0, :][at] = AIR
            self.m[:, y0, :][behind] = SLIT
            for dy in (-1, 1):  # the lips are the hardest stone and stand out a little
                layer = self.m[:, y0 + dy, :]
                layer[(layer > 0) & near & rim & (self.r.random(rim.shape) < .6)] = SPECK

    # ---------------------------------------------------------------- tops and foot

    def cover(self, where, bed=2, roll=1.5, scale=15, soil=0., climb=0.):
        """sand steps on the tops of these columns: gently rolling, in half blocks. soil: share of dry grass, climb: how much higher the middle lies"""
        t = self.tops()
        rise = np.clip(nd.gaussian_filter(self.noise(scale) * roll + roll * .6, 1.2), 0, None)
        edge = nd.distance_transform_edt(np.pad(where, 1))[1:-1, 1:-1]
        rise = rise * np.clip((edge - 1) / 5, 0, 1) + climb * (1 - np.exp(-np.clip(edge - 1, 0, None) / 9))
        beds = bed - (self.noise(4) > .5) if bed > 1 else np.full(where.shape, bed)
        halves = np.round(rise * 2).astype(int)
        green = self.noise(11) + .5 * self.noise(4)
        limit = np.quantile(green[where], 1 - soil) if soil and where.any() else 99
        for x, z in np.argwhere(where):
            top = t[x, z] + self.g
            if top < 1:
                continue
            for i in range(beds[x, z]):
                if self.m[x, max(0, top - i), z]:
                    self.m[x, max(0, top - i), z] = STEP
            n = halves[x, z]
            for i in range(n // 2):
                if top + 1 + i < self.Y:
                    self.m[x, top + 1 + i, z] = STEP
            last = top + n // 2
            if green[x, z] > limit and edge[x, z] > 3:
                self.m[x, last, z] = GRASS if green[x, z] > limit + .25 else COARSE
            elif n % 2 and last + 1 < self.Y:
                self.m[x, last + 1, z] = HALF

    def fans(self, fans, ragged=1.6):
        """slopes of sand steps at the foot: (x, z, height, reach, squash, angle)"""
        h = np.zeros(self.x.shape)
        wx, wz = self.x + self.noise(8) * ragged, self.z + self.noise(8) * ragged
        for cx, cz, high, reach, squash, turn in fans:
            c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
            u, v = (wx - cx) * c + (wz - cz) * s, (-(wx - cx) * s + (wz - cz) * c) / squash
            q = np.clip(1 - np.hypot(u, v) / reach, 0, 1)
            h = np.maximum(h, high * q ** 1.15 + .9 * (q > 0) - .4)
        halves = np.round(h * 2 + self.noise(5) * .35 * (h > .3)).astype(int)
        halves = np.where((halves % 4 == 3), halves - 1, halves)  # some steps are whole blocks
        for x, z in np.argwhere(halves > 0):
            n = halves[x, z]
            column = self.m[x, :, z]
            for y in range(0, self.g + n // 2):
                if column[y] == AIR:
                    column[y] = STEP
            if n % 2 and column[self.g + n // 2] == AIR and n > 1:
                column[self.g + n // 2] = HALF

    def ledge(self, x, z, a, b, turn, top, thick=3, slit=True):
        """a flat bed at the foot with a dark seam under its edge and sand on it"""
        d = self.plan([(x, z, a, b, turn)], 1.6, 7) + self.r.random(self.x.shape) * .8
        self.fill(d > 1.2, -self.g, top - thick - (1 if slit else 0), SPECK)
        if slit:
            self.fill(d > 2.6, top - thick, top - thick, SLIT)
        self.fill(d > .2, top - thick + 1, top - 1, RED)
        self.fill(d > .2, top, top, SPECK)
        lid = (d > 1.7) & (self.tops() == top)
        self.m[:, self.g + top, :][lid] = STEP
        half = lid & (d > 3.2) & (self.noise(6) > .3)
        layer = self.m[:, self.g + top + 1, :]
        layer[half & (layer == AIR)] = HALF

    def fin(self, x, z, wide, high, lean=None, what=RED, low=None):
        """a broken piece that stands on its own, pointed, its top cut in steps"""
        turn = self.r.uniform(0, math.pi)
        c, s = math.cos(turn), math.sin(turn)
        u, v = (self.x - x) * c + (self.z - z) * s, -(self.x - x) * s + (self.z - z) * c
        far = np.maximum(np.abs(u) / wide, np.abs(v) / (wide * self.r.uniform(.55, .9)))
        slope = self.r.uniform(-.5, .5)
        base = self.tops()[int(np.clip(x + self.X / 2, 0, self.X - 1)), int(np.clip(z + self.Z / 2, 0, self.Z - 1))] if low is None else low
        base = min(base, 10) if low is None and base < 60 and not self.on_table else base
        top = base + high * (1 - .5 * far ** 1.5) + slope * u - self.r.integers(0, 3, self.x.shape)
        self.fill(far < 1, base - 3 if self.on_table else -self.g, np.round(top), what)
        tip = (far < 1)
        y = np.arange(self.Y)[None, :, None] - self.g
        self.m[(self.m == what) & tip[:, None, :] & (y >= np.round(top)[:, None, :] - 1) & (self.r.random(self.m.shape) < .75)] = SPECK

    def heap(self, x, z, pieces):
        """fallen blocks"""
        for _ in range(pieces):
            px, pz = x + self.r.normal(0, 2.6), z + self.r.normal(0, 2.6)
            a, b, h = self.r.uniform(.9, 2.1), self.r.uniform(.8, 1.8), self.r.integers(1, 4)
            box = (abs(self.x - px) < a) & (abs(self.z - pz) < b)
            self.fill(box, -2, h - 1 - (self.r.random(self.x.shape) < .25), SPECK if self.r.random() < .5 else RED)

    def beds(self, d, base, thick, back, cracks=.12, soil=0., tilt=(0., 0.)):
        """thick beds one on the other, a dark slit under each, sand on each, split by upright cracks. tilt: how much they climb along x and z"""
        low = np.round(base + tilt[0] * self.x + tilt[1] * self.z)
        y = np.arange(self.Y)[None, :, None] - self.g
        for k, (h, b) in enumerate(zip(thick, back)):
            tooth = self.r.random(self.x.shape)
            block = nd.zoom(self.r.random((self.X // 3 + 2, self.Z // 3 + 2)), 3, order=0)[:self.X, :self.Z]
            split = np.abs(self.noise(9)) < cracks
            e = d - b + 1.6 * block + .7 * tooth - np.where(split, 3.2, 0)
            grown = h * np.clip(1 + (tilt[0] * self.x + tilt[1] * self.z) / 9, .6, 1.5)
            high = np.round(low + grown + self.noise(14) * .5)
            self.fill(e > .8, base - 3, low - 1, RED)
            self.fill(e > 2.4, low, low, SLIT)
            self.fill(e > .8, low + 1, high, RED)
            shell = (e > .8)[:, None, :] & (self.m == RED)
            self.m[shell & (y >= high[:, None, :] - 1 - (self.noise(3)[:, None, :] > .6)) & (y > low[:, None, :])] = SPECK
            lip = (e > .8) & (self.tops() >= low)
            last = k + 1 == len(thick)
            self.cover(lip, bed=1, roll=1.6 if last else .8, soil=soil if last else 0)
            low = high + 1
        self.shards(int(len(self._walls(base, 999)) / 40), (1.4, 4), (.4, 1.4), (0, 2), (1, 5), {RED: 6, SPECK: 3, DARK: 1, LAYER: 1}, base, 999, .6, 1.4, .3, d > -4)

    def spire(self, x, z, r, high, base=None):
        """a stack of beds, each narrower and a little beside the one below"""
        rnd = self.r
        i, j = int(np.clip(x + self.X / 2, 0, self.X - 1)), int(np.clip(z + self.Z / 2, 0, self.Z - 1))
        y = self.tops()[i, j] if base is None else base
        y0, ox, oz = y, 0., 0.
        self.fill(np.hypot(self.x - x, self.z - z) + rnd.random(self.x.shape) < r * 1.35, y - 3, y + 2 + rnd.integers(0, 3, self.x.shape), RED)
        while y < y0 + high:
            t = (y - y0) / high
            w = max(.9, r * (1.08 - .8 * t) * rnd.uniform(.92, 1.1))
            h = int(rnd.integers(3, 6 + int(3 * (1 - t))))
            ox, oz = ox + rnd.uniform(-.35, .35), oz + rnd.uniform(-.35, .35)
            far = np.maximum(np.abs(self.x - x - ox), np.abs(self.z - z - oz)) * .55 + np.hypot(self.x - x - ox, self.z - z - oz) * .5
            far = far + rnd.random(self.x.shape) * .5
            self.fill(far < max(1.2, w - .7), y + 1, y + 1, SLIT if w > 1.8 and rnd.random() < .6 else SPECK)
            self.fill(far < w, y + 2, y + 1 + h, RED if rnd.random() < .75 else SPECK)
            self.fill(far < w + .3, y + 1 + h, y + 1 + h, SPECK)
            if rnd.random() < .5 and w > 1.6:
                self.m[:, self.g + y + 1 + h, :][far < w] = STEP
            y += h + 1
        near = np.hypot(self.x - x, self.z - z) < r + 2.5
        self.shards(int(r * high * .22), (1., 2.6), (.3, 1.2), (0, 4), (1, 5), {RED: 6, SPECK: 3, DARK: 1, LAYER: 1}, y0 + 2, y0 + high * .85, .55, 1.6, .2, near)

    # ---------------------------------------------------------------- boulders

    def boulder(self, x, z, size, middle=0., turn=0., planes=7, rough=.09, blocky=1.2):
        """
        A heavy boulder: a rounded body (half axes: along, up, across) cut by flat faces, its surface in blocks that stand out or lie back.
        middle: height of its middle over the ground. Returns the cells.
        """
        r = self.r
        along, up, across = size
        y = np.arange(self.Y)[None, :, None] - self.g - middle
        jut = [nd.zoom(r.random((self.X // q + 2, self.Y // h + 2, self.Z // q + 2), np.float32), (q, h, q), order=0)[:self.X, :self.Y, :self.Z] - .5 for q, h in ((3, 2), (2, 1), (1, 3))]
        c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
        u, v = ((self.x - x) * c + (self.z - z) * s)[:, None, :] / along, (-(self.x - x) * s + (self.z - z) * c)[:, None, :] / across
        w = y / up
        far = (np.abs(u) ** 2.4 + np.abs(v) ** 2.4 + np.abs(w) ** 2.4) ** (1 / 2.4)
        for _ in range(planes):
            a, tip = r.uniform(0, 2 * math.pi), r.uniform(-.35, .85)
            n = np.array((math.cos(a) * math.sqrt(1 - tip * tip), tip, math.sin(a) * math.sqrt(1 - tip * tip)))
            far = np.maximum(far, (u * n[0] + w * n[1] + v * n[2]) / r.uniform(.68, .86))
        step = blocky / min(along, up, across)
        return far + rough * self.noise(5, 3) + step * (1.1 * jut[0] + .8 * jut[1] + .4 * jut[2]) < 1

    def crack(self, cells, height, lean=(0., 0.), deep=2, thick=1, where=None):
        """cuts a gap into the sides of a boulder: level or leaning, open to the air"""
        level = np.round(height + lean[0] * self.x + lean[1] * self.z + .5 * self.noise(7))
        y = np.arange(self.Y)[None, :, None] - self.g
        rim = cells & (nd.distance_transform_edt(np.pad(cells, 1))[1:-1, 1:-1, 1:-1] <= deep + .7)
        gap = rim & (y >= level[:, None, :]) & (y < level[:, None, :] + thick)
        if where is not None:
            gap &= where[:, None, :]
        self.m[gap] = AIR
        cells &= ~gap

    def paint(self, cells, zone, zones, big=3, fine=.5):
        """gives cells their stones: zone runs through the rock, each stretch of it (from, to, ((stone, share), ...)) has its own mixture, in patches of a few blocks;
        fine: the share of the cells that belong to the smaller patches"""
        r = self.r
        patch = [nd.zoom(r.random((self.X // q + 2, self.Y // h + 2, self.Z // q + 2)), (q, h, q), order=0)[:self.X, :self.Y, :self.Z] for q, h in ((big, 2), (2, 1), (1, 1))]
        which = r.random(self.m.shape)
        pick = np.where(which >= fine, patch[0], np.where(which >= fine / 2, patch[1], patch[2]))
        edge = zone + .22 * (patch[0][::-1] - .5) + .10 * self.noise(4, 3)
        for a, b, stones in zones:
            here, at = cells & (edge >= a) & (edge < b), 0.
            whole = sum(share for _, share in stones)
            for stone, share in stones:
                self.m[here & (pick >= at) & (pick < at + share / whole + 1e-6)] = stone
                at += share / whole

    # ---------------------------------------------------------------- finish

    def settle(self):
        """takes away what hangs in the air and what sticks out as a single block"""
        solid = self.m > 0
        around = nd.convolve(solid.astype(np.uint8), nd.generate_binary_structure(3, 1).astype(np.uint8), mode='nearest')
        self.m[solid & (around <= 2) & (np.arange(self.Y)[None, :, None] > self.g)] = AIR
        label, _ = nd.label(self.m > 0)
        held = np.unique(label[:, 0, :])
        self.m[~np.isin(label, held[held > 0])] = AIR

    def underpin(self):
        """columns that stand on the ground go on below it"""
        stands = self.m[:, self.g, :] > 0
        for y in range(self.g):
            layer = self.m[:, y, :]
            layer[stands & (layer == AIR)] = RED
            layer[~stands] = AIR

    def root(self, plain):
        """the part in the ground mirrors the stones above it, so the foot looks the same where the ground falls away; plain: for what is no stone"""
        last = np.full(self.m[:, 0, :].shape, plain, self.m.dtype)
        rock = self.m[:, self.g, :] > 0
        for i in range(self.g):
            above = self.m[:, self.g + i, :]
            last = np.where(np.isin(above, (AIR, MOSS, CARPET, STEP, HALF) + tuple(PLANTS)), last, above)
            self.m[:, self.g - 1 - i, :][rock] = last[rock]

    def sod(self):
        """where only plants stand on the ground, the ground is moss"""
        soft = np.isin(self.m[:, self.g, :], PLANTS)
        self.m[:, self.g - 1, :][soft] = MOSS
        for y in range(self.g - 1):
            self.m[:, y, :][soft] = STONE

    def grow(self, tufts=.10, thorns=.0, bushes=.012, cactus=.004, coral=.0):
        """dry plants: thick along the steps and in the hollows, thin on the open tables"""
        t = self.tops()
        patch = self.noise(6)
        for x, z in np.argwhere(t >= -1):
            y = t[x, z] + self.g
            what = self.m[x, y, z]
            if y + 4 >= self.Y or what == HALF or what in PLANTS or not 0 < x < self.X - 1 or not 0 < z < self.Z - 1:
                continue
            roll, many = self.r.random(), max(.15, 1 + .9 * patch[x, z])
            sandy = what in (STEP, SAND, GRASS, COARSE, PALE)
            if sandy and roll < cactus and not self.m[x - 1:x + 2, y + 1:y + 4, z - 1:z + 2].any():
                self.m[x, y, z] = SAND
                self.m[x, y + 1:y + 1 + self.r.integers(1, 4), z] = CACTUS
            elif sandy and roll < cactus + bushes * many:
                self.m[x, y, z] = SAND if what not in (GRASS, COARSE) else what
                self.m[x, y + 1, z] = BUSH
            elif roll < cactus + (bushes + tufts) * many * (1 if sandy else .12):
                self.m[x, y + 1, z] = TUFT
            elif roll > 1 - thorns * many:
                self.m[x, y + 1, z] = THORN
            elif not sandy and roll > 1 - thorns * many - coral:
                self.m[x, y + 1, z] = DCORAL

    def texture(self, high, dusk=.11, dark=.63):
        """the stone of every block that shows, from where it sits"""
        m, r = self.m, self.r
        solid = (m > 0) & ~np.isin(m, PLANTS)
        ao = nd.gaussian_filter(solid.astype(np.float32), 2.2)
        y = (np.arange(self.Y)[None, :, None] - self.g) / high
        patch, fine, roll = self.noise(5, 3, 2.4), self.noise(2.2, 3, 1.6), r.random(m.shape, np.float32)
        red = m == RED
        low = y + .05 * patch
        m[red & (ao < .40) & (roll < .30)] = SPECK
        m[red & (patch + .6 * fine > 1.75)] = SPECK
        m[red & (patch - .6 * fine < -2.25)] = LAYER
        m[(m == RED) & (low < dusk) & (roll < (dusk - low) / dusk * 1.6) & (y > -.2)] = DUSKY
        # shade: the deeper a block sits, the darker its stone, with a ragged border
        shade = ao + .035 * fine
        m[np.isin(m, (RED, LAYER)) & (shade > dark)] = DARK
        m[(m == SPECK) & (shade > dark + .05) & (roll < .8)] = DARK
        m[(m == SPECK) & (roll > .9)] = RED
        m[(m == LAYER) & (roll > .93)] = SPECK
        m[m == SLIT] = DARK

    def states(self, edges=.20, unders=.30):
        """(volume of indexes, palette of block states)"""
        m, r = self.m, self.r
        P = lambda *a: a
        stones = {
            RED: P('novigen:red_rock'), SPECK: P('novigen:speckled_red_rock', 'novigen:speckled_red_rock', 'novigen:speckled_red_rock', 'minecraft:granite'), LAYER: P('novigen:layered_red_rock'),
            DARK: P('novigen:dark_red_rock'), DUSKY: P('novigen:dusky_rock'), PALE: P('novigen:pale_rock', 'novigen:pale_rock', 'minecraft:sandstone'),
            GREY: P('minecraft:andesite', 'minecraft:stone', 'minecraft:tuff', 'minecraft:andesite'), COREL: P('minecraft:dead_bubble_coral_block', 'minecraft:dead_brain_coral_block', 'minecraft:dead_tube_coral_block'),
            ORANGE: P('minecraft:orange_terracotta'), MUDDY: P('minecraft:packed_mud'), BONE: P('minecraft:smooth_sandstone'),
            COBBLE: P('minecraft:cobblestone'), MOSSY: P('minecraft:mossy_cobblestone'), STONE: P('minecraft:stone'), ANDESITE: P('minecraft:andesite'),
            TUFF: P('minecraft:tuff'), DEEP: P('minecraft:cobbled_deepslate', 'minecraft:tuff', 'minecraft:deepslate[axis=y]'), PALEST: P('novigen:gneiss', 'novigen:gneiss', 'novigen:dacite'),
            WARM: P('minecraft:packed_mud', 'novigen:claystone'),
        }
        whole = {SAND: 'minecraft:sand', GRASS: 'minecraft:grass_block[snowy=false]', COARSE: 'minecraft:coarse_dirt', TUFT: 'novigen:dry_tuft', THORN: 'novigen:thorn_tuft',
                 MOSS: 'minecraft:moss_block', FERN: 'minecraft:fern', SHORT: 'minecraft:grass', CARPET: 'minecraft:moss_carpet', BUSH: 'minecraft:dead_bush', CACTUS: 'minecraft:cactus[age=0]'}
        corals = [f'minecraft:dead_{c}_coral[waterlogged=false]' for c in ('horn', 'fire', 'bubble')]
        with_steps = {'novigen:red_rock', 'novigen:speckled_red_rock', 'novigen:layered_red_rock', 'novigen:dark_red_rock', 'novigen:dusky_rock', 'novigen:pale_rock', 'minecraft:granite',
                      'minecraft:andesite', 'minecraft:stone', 'minecraft:cobblestone', 'minecraft:mossy_cobblestone', 'minecraft:diorite', 'minecraft:cobbled_deepslate', 'minecraft:sandstone', 'minecraft:smooth_sandstone'}
        palette, index = ['minecraft:air'], {'minecraft:air': 0}

        def of(state):
            if state not in index:
                index[state] = len(palette)
                palette.append(state)
            return index[state]

        solid = (m > 0) & ~np.isin(m, PLANTS)
        full = np.pad(solid & (m != HALF), 1)
        open_ = np.pad(m == AIR, 1, constant_values=True)
        c = (slice(1, -1),) * 3
        up, down = open_[1:-1, 2:, 1:-1], open_[1:-1, :-2, 1:-1]
        seen = up | down | open_[2:, 1:-1, 1:-1] | open_[:-2, 1:-1, 1:-1] | open_[1:-1, 1:-1, 2:] | open_[1:-1, 1:-1, :-2]
        # a cell that touches a plant or a half step counts as seen too
        seen |= nd.binary_dilation((m == HALF) | np.isin(m, PLANTS), nd.generate_binary_structure(3, 1))
        out = np.zeros(m.shape, np.uint16)
        for what, names in stones.items():  # inside too: the foot shifts with the ground and shows some of it
            if (m == what).any():
                out[m == what] = of(names[0])
        for what in (MOSS, SAND, GRASS, COARSE, STEP):
            if (m == what).any():
                out[m == what] = of(whole.get(what, 'minecraft:sandstone'))
        steps = self.noise(6)
        for x, y, z in np.argwhere(seen & (m > 0)):
            k = m[x, y, z]
            roll = r.random()
            if k == DCORAL:
                out[x, y, z] = of(corals[int(roll * 3)])
                continue
            if k == TALL:
                out[x, y, z] = of(f"minecraft:tall_grass[half={'upper' if m[x, y - 1, z] == TALL else 'lower'}]")
                continue
            if k in whole:
                out[x, y, z] = of(whole[k])
                continue
            if k in (STEP, HALF):  # the sand steps: broad patches of the pale stones, sand between
                s = steps[x, z] + .8 * (roll - .5)
                name = 'novigen:pale_rock' if s > .55 else ('minecraft:smooth_sandstone' if s > -.35 else ('minecraft:sand' if s < -.9 and k == STEP and up[x, y, z] and not down[x, y, z] else 'minecraft:sandstone'))
                if k == HALF:
                    out[x, y, z] = of(f'{name}_slab[type=bottom,waterlogged=false]')
                    continue
            else:
                name = stones[k][int(roll * len(stones[k]))]
            state = name
            above_plant = y + 1 < self.Y and m[x, y + 1, z] != AIR
            if name in with_steps:
                sides = [s for s in SIDES if open_[x + 1 + s[0], y + 1, z + 1 + s[1]] and full[x + 1 - s[0], y + 1, z + 1 - s[1]]]
                bare = sum(open_[x + 1 + s[0], y + 1, z + 1 + s[1]] for s in SIDES)
                chance = r.random()
                if up[x, y, z] and not above_plant and not down[x, y, z] and sides and bare <= 2 and chance < edges:
                    state = f'{name}_stairs[facing={sides[r.integers(len(sides))][2]},half=bottom,shape=straight,waterlogged=false]'
                elif down[x, y, z] and not up[x, y, z] and sides and chance < unders:
                    state = f'{name}_stairs[facing={sides[r.integers(len(sides))][2]},half=top,shape=straight,waterlogged=false]'
                elif up[x, y, z] and not above_plant and not down[x, y, z] and bare >= 3 and chance < edges * 1.6:
                    state = f'{name}_slab[type=bottom,waterlogged=false]'
                elif down[x, y, z] and not up[x, y, z] and bare >= 3 and chance < unders:
                    state = f'{name}_slab[type=top,waterlogged=false]'
            out[x, y, z] = of(state)
        return out, palette

    def trimmed(self):
        """cuts the empty borders off, the same on both sides so the middle stays where it is"""
        used = self.m.any((1, 2)), self.m.any((0, 2)), self.m.any((0, 1))
        a = min(used[0].argmax(), used[0][::-1].argmax())
        c = min(used[2].argmax(), used[2][::-1].argmax())
        top = self.Y - used[1][::-1].argmax()
        self.m = self.m[a:self.X - a, :top, c:self.Z - c]
        self.X, self.Y, self.Z = self.m.shape
        self.x, self.z = self.x[a:self.x.shape[0] - a, c:self.x.shape[1] - c], self.z[a:self.z.shape[0] - a, c:self.z.shape[1] - c]
