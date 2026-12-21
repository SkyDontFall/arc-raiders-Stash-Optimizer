import cv2, numpy as np, math, json
from shapely.geometry import Polygon, Point, box
from shapely.affinity import rotate, scale, translate
from shapely.ops import unary_union
import comps
P=8  # px per unit
def raster(g):
    m=np.zeros((24*P,24*P),np.uint8)
    polys=[g] if g.geom_type=='Polygon' else list(g.geoms)
    for p in polys:
        if p.is_empty: continue
        cv2.fillPoly(m,[(np.array(p.exterior.coords)*P).astype(np.int32)],1)
        for r in p.interiors: cv2.fillPoly(m,[(np.array(r.coords)*P).astype(np.int32)],0)
    return m
def compmask(n, pick):
    g=comps.mask(n); g=cv2.resize(g,(24*P,24*P),interpolation=cv2.INTER_AREA)
    k,lab=cv2.connectedComponents(g)
    best=None
    for i in range(1,k):
        ys,xs=np.nonzero(lab==i)
        if len(xs)<20: continue
        c=(xs.mean()/P, ys.mean()/P)
        if pick(c): return (lab==i).astype(np.uint8)
def iou(a,b): return (a&b).sum()/max(1,(a|b).sum())
def descend(model, p, steps, target, iters=6):
    best=iou(raster(model(p)),target)
    for it in range(iters):
        improved=False
        for k in list(p):
            for d in (steps[k],-steps[k]):
                q=dict(p); q[k]=p[k]+d
                try: s=iou(raster(model(q)),target)
                except Exception: continue
                while s>best:
                    best,p,improved=s,q,True
                    q=dict(p); q[k]=p[k]+d
                    try: s=iou(raster(model(q)),target)
                    except Exception: break
        if not improved: steps={k:v/2 for k,v in steps.items()}
    return p,best
