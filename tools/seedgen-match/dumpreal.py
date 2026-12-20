import sys, math
sys.path.insert(0,'/tmp')
from readregion import *
# usage: dumpreal.py region.mca x0 z0 x1 z1 out
path,x0,z0,x1,z1,out=sys.argv[1],*map(int,sys.argv[2:6]),sys.argv[6]
AIR=('minecraft:air','minecraft:cave_air','minecraft:void_air')
o=open(out,'a')
def fmt(st):
    n=st['Name']
    p=st.get('Properties')
    if p and 'layers' in p: n+='['+p['layers']+']'
    return n
for ch in chunks(path):
    cx,cz=ch['xPos'],ch['zPos']
    if not (x0<=cx*16+15 and cx*16<=x1 and z0<=cz*16+15 and cz*16<=z1): continue
    if ch.get('Status')!='minecraft:full': continue
    secs={}
    for sec in ch['sections']:
        bs=sec.get('block_states')
        if bs: secs[sec['Y']]=bs
    cache={}
    def sec_blocks(sy):
        if sy in cache: return cache[sy]
        bs=secs[sy]; pal=bs['palette']
        if len(pal)==1 and 'data' not in bs: arr=None; res=(pal,None)
        else:
            bits=max(4,math.ceil(math.log2(len(pal)))); per=64//bits; mask=(1<<bits)-1; longs=bs['data']
            idx=[0]*4096
            for i in range(4096):
                idx[i]=(longs[i//per]&0xFFFFFFFFFFFFFFFF)>>((i%per)*bits)&mask
            res=(pal,idx)
        cache[sy]=res; return res
    def at(x,y,z):
        sy=y>>4
        if sy not in secs: return None
        pal,idx=sec_blocks(sy)
        i=((y&15)<<8)|(z<<4)|x
        return pal[0] if idx is None else pal[idx[i]]
    top_sy=max(secs) if secs else -5
    for x in range(16):
        for z in range(16):
            wx,wz=cx*16+x,cz*16+z
            if not (x0<=wx<=x1 and z0<=wz<=z1): continue
            names=[]; ytop=None
            for y in range(top_sy*16+15,-97,-1):
                st=at(x,y,z)
                if st is None or st['Name'] in AIR: continue
                if ytop is None: ytop=y
                names.append(fmt(st))
                if len(names)>=8: break
            o.write('%d %d %s %s\n'%(wx,wz,ytop,';'.join(names)))
