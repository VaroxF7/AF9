"""Packs raw grids of arctic-maps (heights, then ice, f32) into Novigen's .nam files (format: NovigenArcticMap).
usage: python3 pack_maps.py <output folder> <raw file of map 0> <raw file of map 1> ..."""
import struct
import sys
import zlib

import numpy as np

N = 1024


def differences(a):
    """What the left, upper and upper left neighbours do not predict, zigzag coded."""
    p = np.zeros_like(a)
    p[:, 1:] += a[:, :-1]
    p[1:] += a[:-1]
    p[1:, 1:] -= a[:-1, :-1]
    d = a - p
    return ((d << 1) ^ (d >> 31)).astype(np.uint32)


for index, path in enumerate(sys.argv[2:]):
    raw = np.fromfile(path, '<f4', 2 * N * N).reshape(2, N, N)
    height = np.round((raw[0] - 63) * 8).astype(np.int32)  # eighths of a block over the sea level
    ice = np.round(np.clip(raw[1], 0, 127) * 2).astype(np.int32)  # halves of a block
    planes = []
    for d in (differences(height), differences(ice)):
        assert d.max() < 65536
        planes += [(d & 255).astype('u1').tobytes(), (d >> 8).astype('u1').tobytes()]
    packed = zlib.compress(b''.join(planes), 9)
    with open(f'{sys.argv[1]}/arctic_{index}.nam', 'wb') as out:
        out.write(struct.pack('>4sHH', b'NAM1', N, 8) + packed)
    print(index, path, len(packed) // 1024, 'kB, heights', height.min() / 8, 'to', height.max() / 8, 'ice up to', ice.max() / 2)
