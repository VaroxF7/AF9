import sys, struct, zlib, math, collections
def parse(data):
    pos = 0
    def rd_payload(t):
        nonlocal pos
        if t == 1: v = struct.unpack_from('>b', data, pos)[0]; pos += 1; return v
        if t == 2: v = struct.unpack_from('>h', data, pos)[0]; pos += 2; return v
        if t == 3: v = struct.unpack_from('>i', data, pos)[0]; pos += 4; return v
        if t == 4: v = struct.unpack_from('>q', data, pos)[0]; pos += 8; return v
        if t == 5: v = struct.unpack_from('>f', data, pos)[0]; pos += 4; return v
        if t == 6: v = struct.unpack_from('>d', data, pos)[0]; pos += 8; return v
        if t == 7:
            n = struct.unpack_from('>i', data, pos)[0]; pos += 4; v = data[pos:pos+n]; pos += n; return v
        if t == 8:
            n = struct.unpack_from('>H', data, pos)[0]; pos += 2; v = data[pos:pos+n].decode('utf8', 'replace'); pos += n; return v
        if t == 9:
            it = data[pos]; pos += 1
            n = struct.unpack_from('>i', data, pos)[0]; pos += 4
            return [rd_payload(it) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                tt = data[pos]; pos += 1
                if tt == 0: return d
                n = struct.unpack_from('>H', data, pos)[0]; pos += 2
                name = data[pos:pos+n].decode('utf8'); pos += n
                d[name] = rd_payload(tt)
        if t == 11:
            n = struct.unpack_from('>i', data, pos)[0]; pos += 4
            v = struct.unpack_from('>%di' % n, data, pos); pos += 4*n; return v
        if t == 12:
            n = struct.unpack_from('>i', data, pos)[0]; pos += 4
            v = struct.unpack_from('>%dq' % n, data, pos); pos += 8*n; return v
        raise ValueError(t)
    t = data[pos]; pos += 1
    n = struct.unpack_from('>H', data, pos)[0]; pos += 2 + n
    return rd_payload(t)

def chunks(path):
    raw = open(path, 'rb').read()
    for i in range(1024):
        off = struct.unpack_from('>I', raw, i*4)[0]
        if off == 0: continue
        sector = off >> 8
        ln = struct.unpack_from('>I', raw, sector*4096)[0]
        comp = raw[sector*4096+4]
        body = raw[sector*4096+5: sector*4096+4+ln]
        data = zlib.decompress(body) if comp == 2 else body
        yield parse(data)

def blocks(chunk):
    """yield dict (x,y,z)->(name, props) for the chunk"""
    cx, cz = chunk['xPos'], chunk['zPos']
    out = {}
    for sec in chunk['sections']:
        y0 = sec['Y'] * 16
        bs = sec.get('block_states')
        if not bs: continue
        pal = bs['palette']
        if len(pal) == 1 and 'data' not in bs:
            for i in range(4096):
                out[(i & 15, y0 + (i >> 8), (i >> 4) & 15)] = pal[0]
            continue
        bits = max(4, math.ceil(math.log2(len(pal)))) if len(pal) > 1 else 4
        per = 64 // bits
        longs = bs['data']
        mask = (1 << bits) - 1
        for i in range(4096):
            l = longs[i // per] & 0xFFFFFFFFFFFFFFFF
            idx = (l >> ((i % per) * bits)) & mask
            out[(i & 15, y0 + (i >> 8), (i >> 4) & 15)] = pal[idx]
    return cx, cz, out
