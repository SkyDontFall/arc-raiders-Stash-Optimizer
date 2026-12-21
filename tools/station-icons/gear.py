import math, json, numpy as np
from shapely.geometry import Polygon, Point
from shapely.ops import unary_union
from shapely.affinity import rotate, translate
import fit, comps
def gear(p, n):
    cx,cy=p['cx'],p['cy']
    body=Point(cx,cy).buffer(p['rb'],resolution=48)
    teeth=[]
    for i in range(n):
        a=p['ph']+i*360/n
        t=Polygon([(0,-p['w']/2),(p['rt'],-p['w']/2),(p['rt'],p['w']/2),(0,p['w']/2)])
        teeth.append(translate(rotate(t,a,origin=(0,0)),cx,cy))
    return unary_union([body,*teeth]).difference(Point(cx,cy).buffer(p['rh'],resolution=48))
if __name__=="__main__":
    # gun polygon from trace
    ps=comps.polys('weapon_bench',0.18)
    gun=[pts for o,pts,a,c in ps if o and c[0]>12][0]
    gunP=Polygon(gun)
    tgt=fit.compmask('weapon_bench', lambda c: c[0]<11)
    res={}
    for n in (6,7,8):
        model=lambda p: gear(p,n).difference(gunP.buffer(p['gap']))
        p0=dict(cx=9.2,cy=12.6,rb=3.6,rt=4.7,w=1.6,ph=0.0,rh=2.0,gap=0.8)
        best=(None,0)
        for ph in np.arange(0,360/n,6):
            p=dict(p0,ph=ph); s=fit.iou(fit.raster(model(p)),tgt)
            if s>best[1]: best=(p,s)
        p,s=fit.descend(model,best[0],dict(cx=.2,cy=.2,rb=.2,rt=.2,w=.2,ph=3,rh=.2,gap=.1),tgt)
        print(n,round(s,3),{k:round(v,2) for k,v in p.items()}); res[n]=(s,p)
    n=max(res,key=lambda k:res[k][0]); json.dump(dict(n=n,p=res[n][1],gun=gun),open('gear.json','w'))
