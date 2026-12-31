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
    MOSS, COBBLE, MOSSY, STONE, ANDESITE, TUFF, DEEP, PALEST, WARM, FERN, SHORT, TALL, CARPET, GRANITE, TERRA, LILAC, WHITE, BROWN, DRIP, CUT, SLATE = range(44)
PLANTS = (TUFT, THORN, BUSH, CACTUS, DCORAL, FERN, SHORT, TALL, CARPET)


class Rock:
    def __init__(self, size, height, depth, seed, ground=10):
        self.X, self.Z, self.g = size, depth, ground
        self.Y = height + ground
        self.r = np.random.default_rng(seed)
        self.m = np.zeros((self.X, self.Y, self.Z), np.uint8)
        self.half = np.zeros(self.m.shape, np.uint8)  # 1: only the lower half of the block, 2: only the upper half
        self.least, self.flat = 3, 5  # no patch of a wall, no patch of a top is smaller
        self.hold = np.zeros(self.m.shape, bool)  # what the smoothing leaves alone: slits, the necks of the spires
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

    def chunks(self, size):
        """a random number 0..1 for every box of this size"""
        out = self.r.random([n // s + 2 for n, s in zip(self.m.shape, size)])
        for axis, s in enumerate(size):
            out = np.repeat(out, s, axis)
        return out[:self.X, :self.Y, :self.Z]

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
                    lean = a * taper + max(0., b) * (.9 if not cutting else 0.)
                    if hanging:
                        lo, hi = y0 - d + lean, y0 + u
                    else:
                        lo, hi = y0 - d, y0 + u - lean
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
            self.hold[:, y0 - 1:y0 + 2, :] |= (at | behind)[:, None, :]
            self.m[:, y0, :][behind] = SLIT
            for dy in (-1, 1):  # the lips are the hardest stone and stand out a little
                layer = self.m[:, y0 + dy, :]
                layer[(layer > 0) & near & rim] = SPECK

    # ---------------------------------------------------------------- tops and foot

    def cover(self, where, bed=2, roll=1.5, scale=15, soil=0., climb=0.):
        """sand steps on the tops of these columns: gently rolling, in half blocks. soil: share of dry grass, climb: how much higher the middle lies"""
        t = self.tops()
        rise = np.clip(nd.gaussian_filter(self.noise(scale) * roll + roll * .6, 1.2), 0, None)
        edge = nd.distance_transform_edt(np.pad(where, 1))[1:-1, 1:-1]
        rise = rise * np.clip((edge - 1) / 5, 0, 1) + climb * (1 - np.exp(-np.clip(edge - 1, 0, None) / 9))
        beds = bed - (self.noise(9) > .6) if bed > 1 else np.full(where.shape, bed)
        halves = np.round(rise * 2).astype(int)
        green = self.noise(11)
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

    def fans(self, fans, ragged=2.2):
        """slopes of sand steps at the foot: (x, z, height, reach, squash, angle)"""
        h = np.zeros(self.x.shape)
        wx, wz = self.x + self.noise(15) * ragged, self.z + self.noise(15) * ragged
        for cx, cz, high, reach, squash, turn in fans:
            c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
            u, v = (wx - cx) * c + (wz - cz) * s, (-(wx - cx) * s + (wz - cz) * c) / squash
            q = np.clip(1 - np.hypot(u, v) / reach, 0, 1)
            h = np.maximum(h, high * q ** 1.15 + .9 * (q > 0) - .4)
        halves = np.round(nd.gaussian_filter(h, .8) * 2).astype(int)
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
        d = self.plan([(x, z, a, b, turn)], 1.8, 10) + .4
        self.fill(d > 1.2, -self.g, top - thick - (1 if slit else 0), SPECK)
        if slit:
            self.fill(d > 2.6, top - thick, top - thick, SLIT)
        self.fill(d > .2, top - thick + 1, top - 1, RED)
        self.fill(d > .2, top, top, SPECK)
        lid = (d > 1.7) & (self.tops() == top)
        self.m[:, self.g + top, :][lid] = STEP
        half = lid & (d > 3.2) & (self.noise(9) > .3)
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
        top = base + high * (1 - .5 * far ** 1.5) + slope * u - 1
        self.fill(far < 1, base - 3 if self.on_table else -self.g, np.round(top), what)
        tip = (far < 1)
        y = np.arange(self.Y)[None, :, None] - self.g
        self.m[(self.m == what) & tip[:, None, :] & (y >= np.round(top)[:, None, :] - 1)] = SPECK

    def heap(self, x, z, pieces):
        """fallen blocks"""
        for _ in range(pieces):
            px, pz = x + self.r.normal(0, 2.6), z + self.r.normal(0, 2.6)
            a, b, h = self.r.uniform(.9, 2.1), self.r.uniform(.8, 1.8), self.r.integers(1, 4)
            box = (abs(self.x - px) < a) & (abs(self.z - pz) < b)
            self.fill(box, -2, h - 1, SPECK if self.r.random() < .5 else RED)

    def beds(self, d, base, thick, back, cracks=.12, soil=0., tilt=(0., 0.)):
        """thick beds one on the other, a dark slit under each, sand on each, split by upright cracks. tilt: how much they climb along x and z"""
        low = np.round(base + tilt[0] * self.x + tilt[1] * self.z)
        y = np.arange(self.Y)[None, :, None] - self.g
        for k, (h, b) in enumerate(zip(thick, back)):
            block = nd.zoom(self.r.random((self.X // 3 + 2, self.Z // 3 + 2)), 3, order=0)[:self.X, :self.Z]
            split = np.abs(self.noise(9)) < cracks
            e = d - b + 1.3 * block + .3 - np.where(split, 3.2, 0)
            grown = h * np.clip(1 + (tilt[0] * self.x + tilt[1] * self.z) / 9, .6, 1.5)
            high = np.round(low + grown + self.noise(14) * .5)
            self.fill(e > .8, base - 3, low - 1, RED)
            self.fill(e > 2.4, low, low, SLIT)
            self.fill(e > .8, low + 1, high, RED)
            shell = (e > .8)[:, None, :] & (self.m == RED)
            self.m[shell & (y >= high[:, None, :] - 1) & (y > low[:, None, :])] = SPECK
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
        self.fill(np.hypot(self.x - x, self.z - z) + .5 < r * 1.35, y - 3, y + 2, RED)
        while y < y0 + high:
            t = (y - y0) / high
            w = max(.9, r * (1.08 - .8 * t) * rnd.uniform(.92, 1.1))
            h = int(rnd.integers(3, 6 + int(3 * (1 - t))))
            ox, oz = ox + rnd.uniform(-.35, .35), oz + rnd.uniform(-.35, .35)
            far = np.maximum(np.abs(self.x - x - ox), np.abs(self.z - z - oz)) * .55 + np.hypot(self.x - x - ox, self.z - z - oz) * .5
            self.fill(far < max(1.2, w - .7), y + 1, y + 1, SLIT if w > 1.8 and rnd.random() < .6 else SPECK)
            self.fill(far < w, y + 2, y + 1 + h, RED if rnd.random() < .75 else SPECK)
            self.fill(far < w + .3, y + 1 + h, y + 1 + h, SPECK)
            if rnd.random() < .5 and w > 1.6:
                self.m[:, self.g + y + 1 + h, :][far < w] = STEP
            self.hold[:, self.g + y:self.g + y + 2 + h, :] |= (far < w + 1.6)[:, None, :]
            y += h + 1
        near = np.hypot(self.x - x, self.z - z) < r + 2.5
        self.shards(int(r * high * .06), (2.2, 3.2), (.6, 1.2), (0, 4), (1, 5), {RED: 6, SPECK: 3, DARK: 1, LAYER: 1}, y0 + 2, y0 + high * .85, .55, 1.6, .2, near)

    # ---------------------------------------------------------------- boulders

    def bricks(self, wide=(2, 5), high=(1, 3)):
        """a number 0..1 for every plate of a wall of uneven bricks"""
        r, out, y = self.r, np.zeros(self.m.shape, np.float32), 0
        while y < self.Y:
            h = int(r.integers(high[0], high[1] + 1))
            cuts = []
            for n in (self.X, self.Z):
                steps = r.integers(wide[0], wide[1] + 1, n)
                cuts.append(np.searchsorted(np.cumsum(steps), np.arange(n) + r.integers(0, 4), side='right'))
            table = r.random((cuts[0].max() + 1, cuts[1].max() + 1), np.float32)
            out[:, y:y + h, :] = table[cuts[0]][:, cuts[1]][:, None, :]
            y += h
        return out

    # ---------------------------------------------------------------- finish

    def plates(self, rounds=5, low=1):
        """
        Makes the surface of flat plates: every face that shows belongs to a patch of at least self.least blocks in one plane (self.flat on the tops).
        A smaller patch that stands out is taken away, one that lies back is filled up.
        """
        least, flat = self.least, self.flat
        soft = PLANTS + (HALF,)
        fixed = self.hold | np.isin(self.m, soft + (STEP, SLIT, SAND, GRASS, COARSE))
        for turn in range(rounds):
            changed = 0
            for axis, way in ((0, 1), (2, 1), (0, -1), (2, -1), (1, 1), (1, -1)):
                solid = (self.m > 0) & ~np.isin(self.m, soft)
                outer = np.roll(solid, -way, axis)
                edge = [slice(None)] * 3
                edge[axis] = -1 if way > 0 else 0
                outer[tuple(edge)] = True
                shows = solid & ~outer
                shows[:, :self.g + low, :] = False
                plane = nd.generate_binary_structure(3, 1).copy()
                cut = [slice(None)] * 3
                for q in (0, 2):
                    cut[axis] = q
                    plane[tuple(cut)] = False
                label, n = nd.label(shows, plane)
                if not n:
                    continue
                area = np.bincount(label.ravel(), minlength=n + 1)
                small = (area < (flat if axis == 1 else least)) & (np.arange(n + 1) > 0)
                if not small.any():
                    continue
                # round each patch: is there more rock beside the gap before it (it lies back) or more air beside itself (it stands out)?
                back, out = np.zeros(n + 1), np.zeros(n + 1)
                for other in {0, 1, 2} - {axis}:
                    for q in (1, -1):
                        back += np.bincount(label.ravel(), (np.roll(outer, q, other) & shows).ravel(), n + 1)
                        out += np.bincount(label.ravel(), (~np.roll(solid, q, other) & shows).ravel(), n + 1)
                if axis == 1:  # a small hollow in a top is filled only if it is a hole
                    back = np.where(area > 2, 0, back)
                gone = small[label] & (out >= back)[label] & ~fixed
                filled = np.roll(small[label] & (back > out)[label], way, axis) & (self.m == AIR) & ~fixed
                stone = np.roll(self.m, way, axis)
                self.m[filled] = stone[filled]
                self.m[gone] = AIR
                changed += int(gone.sum() + filled.sum())
            if not changed:
                break

    def knobs(self, least=14):
        """takes the small knobs off the crowns: a layer with nothing on it needs this many blocks and must not be a mere ridge"""
        for y in range(self.Y - 2, self.g + 2, -1):
            label, n = nd.label(self.m[:, y, :] > 0)
            area = np.bincount(label.ravel(), minlength=n + 1)
            loaded = np.bincount(label.ravel(), (self.m[:, y + 1, :] > 0).ravel(), n + 1) > 0
            body = np.bincount(label.ravel(), nd.binary_erosion(label > 0).ravel(), n + 1)
            self.m[:, y, :][(((area < least) | (body < 2)) & ~loaded)[label] & (label > 0)] = AIR

    def calm(self, stones, rounds=2):
        """a single block that differs from all blocks beside it takes the stone most of them have"""
        for _ in range(rounds):
            near = [np.roll(self.m, q, axis) for axis in range(3) for q in (1, -1)]
            mine, best, most = np.zeros(self.m.shape, int), self.m.copy(), np.zeros(self.m.shape, int)
            for stone in stones:
                n = sum((a == stone).astype(int) for a in near)
                mine += np.where(self.m == stone, n, 0)
                best, most = np.where(n > most, stone, best), np.maximum(n, most)
            lone = np.isin(self.m, stones) & (mine < 2) & (most > 1)
            self.m[lone] = best[lone]

    def halves(self, reach=1.0, least=.12, under=True):
        """
        rounds every ledge, edge and overhang with half blocks: where the rock beside a top goes on upward the corner is filled, where it falls away the edge is taken down.
        reach: how far around a block counts; least: how clearly it must rise or fall
        """
        soft = PLANTS + (HALF, STEP, SAND, GRASS, COARSE)  # what has no half blocks
        around = np.exp(-(np.arange(-2, 3) ** 2) / (2 * reach * reach))
        around /= around.sum()
        ys = np.arange(self.Y)[None, :, None]
        for way in (1, -1) if under else (1,):  # tops, then undersides (the same upside down)
            whole = (slice(None), slice(None, None, way), slice(None))
            m, half = self.m[whole], self.half[whole]
            solid = (m > 0) & ~np.isin(m, PLANTS)
            near = nd.convolve1d(nd.convolve1d(solid.astype(np.float32), around, 0), around, 2)
            above, below = np.roll(near, -1, 1), np.roll(near, 1, 1)
            higher = np.roll(near, -2, 1)
            rise = (above + .5 * higher - (1 - near) - .5 * (1 - below)) / 1.5
            open_ = np.zeros(m.shape, bool)
            open_[:, 2:-3] = solid[:, 2:-3] & (m[:, 3:-2] == AIR)
            open_ &= ys > self.g if way > 0 else ys < self.Y - 1 - self.g - 1
            open_ &= ~np.isin(m, soft) & (half == 0)
            level = np.zeros((3, 3, 3), bool)
            level[:, 1, :] = True  # beside each other at the same height
            fill, cut = open_ & (rise > least) & (np.roll(m, -2, 1) == AIR), open_ & (rise < -least) & np.roll(solid, 1, 1)
            for mark in (fill, cut):  # no lone half block
                label, n = nd.label(mark, level)
                mark &= np.bincount(label.ravel(), minlength=n + 1)[label] > 1
            half[cut] = 1 if way > 0 else 2
            x, y, z = np.nonzero(fill)
            m[x, y + 1, z] = m[x, y, z]
            half[x, y + 1, z] = 1 if way > 0 else 2

    def settle(self, plates=True):
        """lays the surface in flat plates and takes away what hangs in the air"""
        if plates:
            self.plates()
            for y in range(1, self.Y):  # sand whose rock was taken away
                self.m[:, y, :][(self.m[:, y - 1, :] == AIR) & np.isin(self.m[:, y, :], (STEP, HALF, SAND, GRASS, COARSE) + PLANTS)] = AIR
        solid = self.m > 0
        around = nd.convolve(solid.astype(np.uint8), nd.generate_binary_structure(3, 1).astype(np.uint8), mode='nearest')
        self.m[solid & (around <= 2) & (np.arange(self.Y)[None, :, None] > self.g)] = AIR
        label, _ = nd.label(self.m > 0)
        held = np.unique(label[:, [0] if plates else [0, self.g - 1], :])  # the small stones that lie on the ground too
        self.m[~np.isin(label, held[held > 0])] = AIR

    def even(self, rounds=1):
        """takes away what stands out one block wide and fills the grooves one block wide: a block goes with most of those around it"""
        y = np.arange(self.Y)[None, :, None]
        for _ in range(rounds):
            near = nd.uniform_filter((self.m > 0).astype(np.float32), 3)
            self.m[(near > .56) & (self.m == AIR) & (y >= self.g)] = RED
            self.m[(near < .41) & (y >= self.g)] = AIR

    def merge(self, least):
        """a patch of fewer blocks than this takes the stone most of its neighbours have; only the blocks that show count"""
        solid = (self.m > 0) & ~np.isin(self.m, PLANTS)
        shell = solid & ~nd.binary_erosion(solid, nd.generate_binary_structure(3, 1), border_value=1)
        for _ in range(4):
            changed = 0
            for stone in np.unique(self.m[shell]):
                label, n = nd.label(shell & (self.m == stone), nd.generate_binary_structure(3, 2))
                area = np.bincount(label.ravel(), minlength=n + 1)
                for i, where in enumerate(nd.find_objects(label), 1):
                    if area[i] >= least:
                        continue
                    box = tuple(slice(max(0, a.start - 1), a.stop + 1) for a in where)
                    mine = label[box] == i
                    beside = self.m[box][nd.binary_dilation(mine, nd.generate_binary_structure(3, 2)) & shell[box] & ~mine]
                    if len(beside):
                        self.m[box][mine] = np.bincount(beside).argmax()
                        changed += 1
            if not changed:
                break

    def loose(self, big=60, tall=7):
        """columns of what only lies on the ground: sand, and stones that are not joined to the rock and smaller than this"""
        layer = self.m[:, self.g, :]
        stands = (layer > 0) & ~np.isin(layer, PLANTS + (STEP, HALF, SAND, GRASS, COARSE))
        label, n = nd.label(stands)
        area = np.bincount(label.ravel(), minlength=n + 1)
        high = nd.maximum(self.tops(), label, np.arange(n + 1)) if n else np.zeros(1)
        return ~stands | ((area < big) & (high < tall))[label]

    def deepen(self, layers):
        """more room below the ground"""
        self.m, self.half, self.hold = (np.pad(a, ((0, 0), (layers, 0), (0, 0))) for a in (self.m, self.half, self.hold))
        self.g += layers
        self.Y += layers

    def root_out(self, steep, loose=None):
        """
        The rock goes on below the ground as rock, wider the deeper it gets (steep: blocks down for one block out), so it stands on a mountain side in one piece.
        What only lies on the ground keeps one layer under it and a gap below that: NovigenPrefab lets it follow the ground.
        """
        loose = self.loose() if loose is None else loose
        body = ~loose
        if not body.any():
            body = self.m[:, self.g, :] < 0
        far = nd.distance_transform_edt(~body) - nd.distance_transform_edt(body) if body.any() else np.full(body.shape, 99.)
        smooth = nd.gaussian_filter(far, 1.6)
        under = self.g - np.arange(self.Y)[None, :, None]
        fade = np.clip((under - 1) / 5, 0, 1)  # the grooves of the wall over the ground run out
        d = (far[:, None, :] * (1 - fade) + smooth[:, None, :] * fade) - np.clip(under - 1, 0, None) / steep + 1.1 * fade * self.noise(5, 3, 1.3)
        d = d + 2.0 * fade * (self.chunks((4, 6, 4)) - .5)  # and make room for broad steps
        d[[0, -1]] = d[:, :, [0, -1]] = 9
        root = d <= 0
        near = nd.uniform_filter(root.astype(np.float32), 3)
        root = np.where(under > 2, near > .5, root)
        stands = self.m[:, self.g, :] > 0
        for y in range(self.g):
            low = self.g - y
            layer = self.m[:, y, :]
            keep = body | root[:, y, :] & (body | ~stands | (low > 2)) | loose & stands & (low == 1)  # with a gap between the rock and what lies over it
            layer[...] = np.where(keep, np.where(layer > 0, layer, RED), AIR)

    def sod(self):
        """where only plants stand on the ground, the ground is moss"""
        self.m[:, self.g - 1, :][np.isin(self.m[:, self.g, :], PLANTS)] = MOSS

    def part(self, tall=7):
        """
        Every column is either rock down to the lowest layer, which stays where it is, or has a gap two layers below the ground, so NovigenPrefab lets what is over the gap follow the
        ground: plants, sand, small stones. Sand and stones under an overhang that have grown together with it are a part of the rock.
        """
        g = self.g
        self.m[:, g - 2, :][np.isin(self.m[:, g, :], PLANTS)] = AIR
        joined = np.logical_and.accumulate((self.m[:, g:] > 0) & ~np.isin(self.m[:, g:], PLANTS), axis=1) & ~np.isin(self.m[:, g:], (STEP, HALF, SAND, GRASS, COARSE))
        for x, z in np.argwhere(joined[:, tall:].any(1)):
            column = self.m[x, :, z]
            stone = column[g + np.flatnonzero(joined[x, :, z])[0]]
            column[:g][column[:g] == AIR] = stone
            column[:g + 24][np.isin(column[:g + 24], (STEP, HALF, SAND)) & (np.arange(min(g + 24, self.Y)) < g + np.flatnonzero(joined[x, :, z])[0])] = stone
        # what hangs over the ground must hang on the rock itself, not on a loose stone that moves away from it
        solid = (self.m > 0) & ~np.isin(self.m, PLANTS)
        lies = np.zeros(solid.shape, bool)
        lies[:, g - 1:] = np.logical_and.accumulate(self.m[:, g - 1:] > 0, axis=1) & (self.m[:, g - 2] == AIR)[:, None, :]
        label, _ = nd.label(solid & ~lies)
        held = np.unique(label[:, 0, :])
        self.m[(label > 0) & ~np.isin(label, held[held > 0]) & (np.arange(self.Y)[None, :, None] >= g)] = AIR
        for y in range(g + 1, self.Y):
            self.m[:, y, :][np.isin(self.m[:, y, :], PLANTS) & (self.m[:, y - 1, :] == AIR)] = AIR

    def grow(self, tufts=.10, thorns=.0, bushes=.012, cactus=.004, coral=.0):
        """dry plants: thick along the steps and in the hollows, thin on the open tables"""
        t = self.tops()
        patch = self.noise(6)
        for x, z in np.argwhere(t >= -1):
            y = t[x, z] + self.g
            what = self.m[x, y, z]
            if y + 4 >= self.Y or what == HALF or self.half[x, y, z] or what in PLANTS or not 0 < x < self.X - 1 or not 0 < z < self.Z - 1:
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
        patch, tint = self.noise(7, 3, 2.0), self.bricks((2, 4), (3, 7))
        red = np.isin(m, (RED, SPECK, LAYER, DARK, DUSKY))
        m[red] = RED
        streak = self.noise(3, 2)[:, None, :] + .5 * self.noise(9, 3)  # upright seams of mud
        m[red & (streak > 2.35)] = LAYER
        m[red & (patch + 1.2 * (tint - .5) > 1.5)] = SPECK
        # granite under the sand: a rim of two to four blocks with a ragged lower edge
        rim, deep = np.zeros(m.shape, bool), 2.6 + 1.1 * self.noise(4) + 1.2 * (np.repeat(np.repeat(r.random((self.X // 2 + 1, self.Z // 2 + 1)), 2, 0), 2, 1)[:self.X, :self.Z] - .5)
        for i in range(1, 6):
            rim[:, :-i, :] |= np.isin(m[:, i:, :], (STEP, HALF, GRASS, COARSE, SAND)) & (deep >= i)[:, None, :]
        m[red & rim] = SPECK
        m[red & (y + .05 * patch < dusk) & (y > -.2) & ~rim] = DUSKY
        self.calm((RED, SPECK, LAYER, DARK, DUSKY))
        m[m == SLIT] = DARK

    def states(self):
        """(volume of indexes, palette of block states)"""
        m, r = self.m, self.r
        P = lambda *a: a
        stones = {
            RED: P('minecraft:terracotta'), SPECK: P('minecraft:granite'), LAYER: P('minecraft:packed_mud'),
            DARK: P('minecraft:brown_terracotta'), DUSKY: P('minecraft:light_gray_terracotta'), PALE: P('novigen:pale_rock', 'novigen:pale_rock', 'minecraft:sandstone'),
            GREY: P('minecraft:andesite', 'minecraft:stone', 'minecraft:tuff', 'minecraft:andesite'), COREL: P('minecraft:dead_bubble_coral_block', 'minecraft:dead_brain_coral_block', 'minecraft:dead_tube_coral_block'),
            ORANGE: P('minecraft:orange_terracotta'), MUDDY: P('minecraft:packed_mud'), BONE: P('minecraft:smooth_sandstone'),
            COBBLE: P('minecraft:cobblestone'), MOSSY: P('minecraft:mossy_cobblestone'), STONE: P('minecraft:stone'), ANDESITE: P('minecraft:andesite'),
            TUFF: P('minecraft:tuff'), DEEP: P('minecraft:cobbled_deepslate'), PALEST: P('novigen:gneiss', 'novigen:gneiss', 'novigen:dacite'),
            WARM: P('minecraft:packed_mud', 'novigen:claystone'),
            GRANITE: P('minecraft:granite'), TERRA: P('minecraft:terracotta'), LILAC: P('minecraft:light_gray_terracotta'), WHITE: P('minecraft:white_terracotta'),
            BROWN: P('minecraft:brown_terracotta'), DRIP: P('minecraft:dripstone_block'), CUT: P('minecraft:sandstone'), SLATE: P('minecraft:deepslate_bricks'),
        }
        whole = {SAND: 'minecraft:sand', GRASS: 'minecraft:grass_block[snowy=false]', COARSE: 'minecraft:coarse_dirt', TUFT: 'novigen:dry_tuft', THORN: 'novigen:thorn_tuft',
                 MOSS: 'minecraft:moss_block', FERN: 'minecraft:fern', SHORT: 'minecraft:grass', CARPET: 'minecraft:moss_carpet', BUSH: 'minecraft:dead_bush', CACTUS: 'minecraft:cactus[age=0]'}
        corals = [f'minecraft:dead_{c}_coral[waterlogged=false]' for c in ('horn', 'fire', 'bubble')]
        # the slab of a stone, where it is not simply called stone_slab
        slab = {'minecraft:orange_terracotta': 'novigen:red_rock', 'minecraft:deepslate_bricks': 'minecraft:deepslate_brick', 'minecraft:tuff': 'novigen:cave_tuff',
                'minecraft:dripstone_block': 'novigen:cave_dripstone_block', 'minecraft:moss_block': 'novigen:cave_moss_block'}
        slab |= {f'novigen:{n}': f'novigen:cave_tfc_{n}' for n in ('gneiss', 'dacite', 'claystone')}
        slab |= {f'minecraft:{n}': f'novigen:{n}' for n in ('terracotta', 'light_gray_terracotta', 'white_terracotta', 'brown_terracotta', 'packed_mud', 'dead_tube_coral_block', 'dead_brain_coral_block',
                                                           'dead_bubble_coral_block')}
        tint = self.bricks((2, 5), (1, 3))
        palette, index = ['minecraft:air'], {'minecraft:air': 0}

        def of(state):
            if state not in index:
                index[state] = len(palette)
                palette.append(state)
            return index[state]

        solid = (m > 0) & ~np.isin(m, PLANTS)
        open_ = np.pad(m == AIR, 1, constant_values=True)
        c = (slice(1, -1),) * 3
        up, down = open_[1:-1, 2:, 1:-1], open_[1:-1, :-2, 1:-1]
        seen = up | down | open_[2:, 1:-1, 1:-1] | open_[:-2, 1:-1, 1:-1] | open_[1:-1, 1:-1, 2:] | open_[1:-1, 1:-1, :-2]
        # a cell that touches a plant or a half step counts as seen too
        seen |= nd.binary_dilation((m == HALF) | (self.half > 0) | np.isin(m, PLANTS), nd.generate_binary_structure(3, 1))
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
            if k in whole and not self.half[x, y, z]:
                out[x, y, z] = of(whole[k])
                continue
            if k in (STEP, HALF):  # the sand steps: broad patches of the pale stones, sand between
                s = steps[x, z] + .8 * (tint[x, y, z] - .5)
                name = 'novigen:pale_rock' if s > .55 else ('minecraft:smooth_sandstone' if s > -.35 else ('minecraft:sand' if s < -.9 and k == STEP and up[x, y, z] and not down[x, y, z] else 'minecraft:sandstone'))
                if k == HALF:
                    out[x, y, z] = of(f'{name}_slab[type=bottom,waterlogged=false]')
                    continue
            else:
                name = whole[k] if k in whole else stones[k][int(tint[x, y, z] * .999 * len(stones[k]))]
            state = name
            if self.half[x, y, z]:
                state = f"{slab.get(name, name)}_slab[type={'bottom' if self.half[x, y, z] == 1 else 'top'},waterlogged=false]"
            out[x, y, z] = of(state)
        return out, palette

    def trimmed(self):
        """cuts the empty borders off, the same on both sides so the middle stays where it is"""
        used = self.m.any((1, 2)), self.m.any((0, 2)), self.m.any((0, 1))
        a = min(used[0].argmax(), used[0][::-1].argmax())
        c = min(used[2].argmax(), used[2][::-1].argmax())
        top = self.Y - used[1][::-1].argmax()
        self.m = self.m[a:self.X - a, :top, c:self.Z - c]
        self.half = self.half[a:self.X - a, :top, c:self.Z - c]
        self.hold = self.hold[a:self.X - a, :top, c:self.Z - c]
        self.X, self.Y, self.Z = self.m.shape
        self.x, self.z = self.x[a:self.x.shape[0] - a, c:self.x.shape[1] - c], self.z[a:self.z.shape[0] - a, c:self.z.shape[1] - c]
