from shapely.geometry import Point
from shapely.affinity import rotate, scale, translate
from shapely.ops import unary_union
import fit, json
def ell(a,b,ang,c=(12,12)): return translate(rotate(scale(Point(0,0).buffer(1,resolution=48),a,b,origin=(0,0)),ang,origin=(0,0)),*c)
def model(p):
    bo=ell(p['A'],p['B'],45,(p['cx'],p['cy'])); bi=ell(p['ai'],p['bi'],45,(p['cx'],p['cy']))
    so=ell(p['A2'],p['B2'],-45,(p['cx'],p['cy'])); si=ell(p['A2']-p['t2'],p['B2']-p['t2'],-45,(p['cx'],p['cy']))
    return unary_union([bo.difference(bi), so.difference(si).difference(bo.buffer(p['gap'])), Point(p['cx'],p['cy']).buffer(p['r'],resolution=32)])
if __name__=="__main__":
    import numpy as np, cv2, comps
    g=comps.mask('refiner'); tgt=cv2.resize(g,(24*fit.P,24*fit.P),interpolation=cv2.INTER_AREA)
    p0=dict(cx=12,cy=12,A=10.5,B=3.6,ai=8.6,bi=1.6,A2=10.5,B2=3.6,t2=1.9,gap=0.8,r=1.4)
    p,s=fit.descend(model,p0,{k:.3 for k in p0},tgt,iters=10); print(round(s,3),{k:round(v,2) for k,v in p.items()})
    json.dump(p,open('refi.json','w'))
