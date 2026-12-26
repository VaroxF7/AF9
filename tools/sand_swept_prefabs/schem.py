"""Reads and writes Sponge schematics (version 2, .schem), the format WorldEdit and most builders use. Arrays are [x, y, z]; the offset's y says how deep the rock stands in the ground."""
import gzip
import io
import struct

import numpy as np

DATA_VERSION = 3465  # 1.20.1


def _name(out, kind, name):
    raw = name.encode()
    out.write(struct.pack('>bH', kind, len(raw)) + raw)


def write(path, volume, palette, ground):
    """palette: block state strings, index 0 is air"""
    width, height, length = volume.shape
    out = io.BytesIO()
    _name(out, 10, 'Schematic')
    for key, value in (('Version', 2), ('DataVersion', DATA_VERSION)):
        _name(out, 3, key)
        out.write(struct.pack('>i', value))
    for key, value in (('Width', width), ('Height', height), ('Length', length)):
        _name(out, 2, key)
        out.write(struct.pack('>H', value))
    _name(out, 11, 'Offset')
    out.write(struct.pack('>iiii', 3, -(width // 2), -ground, -(length // 2)))
    _name(out, 3, 'PaletteMax')
    out.write(struct.pack('>i', len(palette)))
    _name(out, 10, 'Palette')
    for i, state in enumerate(palette):
        _name(out, 3, state)
        out.write(struct.pack('>i', i))
    out.write(b'\0')
    flat = volume.transpose(1, 2, 0).ravel().astype(np.uint16)  # y, z, x
    if flat.max(initial=0) < 128:
        data = flat.astype(np.uint8).tobytes()
    else:  # varints of one or two bytes
        two = np.empty((flat.size, 2), np.uint8)
        big = flat > 127
        two[:, 0] = (flat & 127) | (big * 128)
        two[:, 1] = flat >> 7
        keep = np.ones_like(two, bool)
        keep[:, 1] = big
        data = two[keep].tobytes()
    _name(out, 7, 'BlockData')
    out.write(struct.pack('>i', len(data)) + data)
    out.write(b'\0')
    with open(path, 'wb') as f:
        f.write(gzip.compress(out.getvalue(), 9, mtime=0))


def read(path):
    """(volume, palette, ground) of a file written by write()"""
    with gzip.open(path) as f:
        raw = f.read()
    at = 0

    def take(form):
        nonlocal at
        got = struct.unpack_from('>' + form, raw, at)
        at += struct.calcsize('>' + form)
        return got if len(got) > 1 else got[0]

    def text():
        nonlocal at
        n = take('H')
        at += n
        return raw[at - n:at].decode()

    def value(kind):
        nonlocal at
        if kind == 2:
            return take('H')
        if kind == 3:
            return take('i')
        if kind == 7:
            n = take('i')
            at += n
            return raw[at - n:at]
        if kind == 11:
            return [take('i') for _ in range(take('i'))]
        if kind == 10:
            tag = {}
            while (k := take('b')) != 0:
                name = text()
                tag[name] = value(k)
            return tag
        raise ValueError(f'tag {kind}')

    take('b')
    text()
    tag = value(10)
    data = np.frombuffer(tag['BlockData'], np.uint8).astype(np.uint16)
    more = data > 127
    first = np.ones(data.size, bool)
    first[1:] = ~more[:-1]
    ids = data[first] & 127
    if more.any():
        ids[more[first]] |= data[~first] << 7
    palette = [n for n, _ in sorted(tag['Palette'].items(), key=lambda e: e[1])]
    return ids.reshape(tag['Height'], tag['Length'], tag['Width']).transpose(2, 0, 1), palette, -tag['Offset'][1]
