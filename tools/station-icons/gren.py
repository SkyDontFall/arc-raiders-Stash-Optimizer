import math, json
from shapely.geometry import Polygon, Point, box
from shapely.affinity import rotate, translate
from shapely.ops import unary_union
import fit, comps
def body(p):
    hw,L=p['hw'],p['L']
    g=box(-hw,0,hw,L).union(Point(0,L).buffer(hw,resolution=48))
    return translate(rotate(g,p['a'],origin=(0,0)),p['x'],p['y'])
if __name__=="__main__":
    tgt=fit.compmask('explosives_bench', lambda c: c[0]>12)
    p0=dict(x=12.3,y=10.6,a=-30.0,hw=4.2,L=4.5)
    p,s=fit.descend(body,p0,dict(x=.3,y=.3,a=3,hw=.2,L=.3),tgt,iters=10)
    print(round(s,3),p)
    lever=[pts for o,pts,a,c in comps.polys('explosives_bench',0.15) if o and c[0]<12][0]
    json.dump(dict(p=p,lever=lever),open('gren.json','w'))
