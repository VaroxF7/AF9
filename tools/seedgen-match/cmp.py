import sys, collections
def load(p):
    d={}
    for l in open(p):
        a=l.rstrip('\n').split(' ',3)
        d[(int(a[0]),int(a[1]))]=(int(a[2]) if a[2]!='None' else None, a[3].split(';') if len(a)>3 else [])
    return d
r=load(sys.argv[1]); s=load(sys.argv[2])
# the real world only has the forceloaded area: its border chunks never got the trees and plants that neighbours outside it would have spilled in; --margin N leaves
# the outer N blocks of the area out of the comparison
margin=int(sys.argv[sys.argv.index('--margin')+1]) if '--margin' in sys.argv else 0
if margin:
    xs=[k[0] for k in r]; zs=[k[1] for k in r]
    x0,x1,z0,z1=min(xs)+margin,max(xs)-margin,min(zs)+margin,max(zs)-margin
    r={k:v for k,v in r.items() if x0<=k[0]<=x1 and z0<=k[1]<=z1}
n=0; eqfull=0; eqtop=0; eqy=0
diff=collections.Counter(); ydiff=collections.Counter()
ex=collections.defaultdict(list)
for k in r:
    if k not in s: continue
    n+=1
    ry,rb=r[k]; sy,sb=s[k]
    if rb==sb and ry==sy: eqfull+=1
    if ry==sy: eqy+=1
    else: ydiff[min(abs((ry or 0)-(sy or 0)),99)]+=1
    if rb[:1]==sb[:1]: eqtop+=1
    else:
        key=(rb[0] if rb else None, sb[0] if sb else None)
        diff[key]+=1
        if len(ex[key])<3: ex[key].append((k,ry,sy))
print('columns',n,'full8 equal %.1f%%'%(100*eqfull/n),'top y equal %.1f%%'%(100*eqy/n),'top block equal %.1f%%'%(100*eqtop/n))
print('y diff hist',sorted(ydiff.items())[:12])
for k,v in diff.most_common(25): print(v,k,ex[k][:2])
