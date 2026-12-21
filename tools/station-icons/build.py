import json, math, sys
import numpy as np, cv2
from PIL import Image
from shapely.geometry import Polygon, Point, box, LineString
from shapely.affinity import rotate, scale, translate
from shapely.ops import unary_union
R=48
def circ(cx,cy,r): return Point(cx,cy).buffer(r, resolution=R)
def ell(cx,cy,a,b,ang): return rotate(scale(Point(0,0).buffer(1,resolution=R),a,b),ang,origin=(0,0)).__class__ and translate(rotate(scale(Point(0,0).buffer(1,resolution=R),a,b,origin=(0,0)),ang,origin=(0,0)),cx,cy)
def seg(p0,u,t0,t1,hw):
    ux,uy=u; n=math.hypot(ux,uy); ux/=n; uy/=n; vx,vy=-uy,ux
    pts=[(p0[0]+ux*t+vx*s*hw, p0[1]+uy*t+vy*s*hw) for t,s in ((t0,-1),(t1,-1),(t1,1),(t0,1))]
    return Polygon(pts)
def sector(cx,cy,r0,r1,a0,a1,n=64):
    a=np.linspace(math.radians(a0),math.radians(a1),n)
    outer=[(cx+r1*math.cos(t),cy+r1*math.sin(t)) for t in a]
    inner=[(cx+r0*math.cos(t),cy+r0*math.sin(t)) for t in a[::-1]]
    return Polygon(outer+inner)
G={}
# workbench
G['workbench']=box(6.4,5.8,17.6,10.8).union(box(6.4,12.6,17.6,18.8).difference(box(8.8,15.0,15.2,19)))
# equipment
shield=box(9.4,8.6,14.6,14.2).union(circ(12,14.2,2.6))
outer=box(5.6,4,18.4,13.8).union(circ(12,13.8,6.4)); inner=box(7.4,4,16.6,13.8).union(circ(12,13.8,4.6))
ring=outer.difference(inner).difference(box(11.0,15,13.0,21))
sl=1.1/1.8
cutL=Polygon([(0,0),(12,0),(12,6.8+(12-5.6)*sl),(0,6.8-5.6*sl)]); cutR=scale(cutL,-1,1,origin=(12,12))
ring=ring.difference(cutL).difference(cutR)
G['equipment_bench']=unary_union([Polygon([(6.8,5),(17.2,5),(15.8,7),(8.2,7)]),shield,ring])
# medical
sq=box(5.5,5.7,18.5,18.3).buffer(0.7,join_style=1,resolution=12)
G['med_station']=sq.difference(box(10.6,7.9,13.4,16.1)).difference(box(7.8,10.6,16.2,13.4))
# refiner
big_o=ell(12,12,10.5,3.4,45); big_i=ell(12,12,8.5,1.45,45)
sm_o=ell(12,12,10.5,3.4,-45); sm_i=ell(12,12,8.5,1.45,-45)
import roo as RO
G['scrappy']=RO.model(json.load(open('roo.json')))
import refi as RF
G['refiner']=RF.model(json.load(open('refi.json')))
_unused=unary_union([big_o.difference(big_i), sm_o.difference(sm_i).difference(big_o.buffer(0.85,resolution=R)), circ(12,12,1.4)])
# research
P0=(8.6,13.9); u=(4.9,-7.3)
tube=unary_union([seg(P0,u,0,0.55,0.75),seg(P0,u,0.9,3.3,0.85),seg(P0,u,3.3,7.75,1.15),seg(P0,u,8.1,9.0,1.35)])
arm=unary_union([sector(12.1,13.4,3.0,4.5,-112,0),box(15.1,13.3,16.6,17.6)])
fil=box(13.6,16.2,15.2,17.6).difference(circ(13.6,16.2,1.4))
base=box(6.6,17.4,17.4,19.2)
G['research_station']=unary_union([tube,arm,fil,base])
# utility
c=(11.8,12.1); d=(1,1)
G['utility_bench']=unary_union([seg(c,d,-5.4,5.4,1.0),seg(c,d,-6.0,-5.4,1.05),seg(c,d,5.4,6.0,1.05),seg(c,d,-7.8,-6.0,0.5),seg(c,d,6.0,7.8,0.5),seg(c,d,-9.0,-7.6,1.45),seg(c,d,7.6,9.0,1.45),
  seg((5.2,19.0),(1,-1),-0.6,7.5,1.05),
  circ(17.6,6.4,2.4).difference(circ(17.6,6.4,1.0)).union(seg((17.6,6.4),(-1,1),1.8,5.8,1.15).difference(circ(17.6,6.4,1.0)))])
import gear as GR
from shapely.geometry import Polygon as _P
gj=json.load(open('gear.json')); gunP=_P(gj['gun'])
import gren as GN
gn=json.load(open('gren.json'))
G['explosives_bench']=GN.body(gn['p']).union(_P(gn['lever']))
G['weapon_bench']=GR.gear(gj['p'],gj['n']).difference(gunP.buffer(gj['p']['gap'],join_style=2)).union(gunP.difference(circ(13.8,14.0,0.72)))

def topath(g):
    polys=[g] if g.geom_type=='Polygon' else list(g.geoms)
    out=[]
    from shapely.geometry.polygon import orient
    for p in polys:
        p=orient(p,1.0)
        for ring in [p.exterior,*p.interiors]:
            cs=list(ring.coords)[:-1]
            out.append("M"+" L".join(f"{x:.2f} {y:.2f}" for x,y in cs)+"Z")
    return " ".join(out)
old=json.load(open('/tmp/trace/paths.json'))
paths={k:(topath(G[k].simplify(0.02)) if k in G else old[k]) for k in old}
json.dump(paths,open('paths.json','w'),indent=1)
# overlay
im=np.asarray(Image.open('/home/user/arc-raiders-stash-optimizer/docs/reference/ingame-station-icons.png').convert('RGB'))
names=list(old); cy=[51,117.5,184,251,317.5,384,451,517.5,584]; cx=68.0; D=58.0; S=10
tiles=[]
for n,c0 in zip(names,cy):
    M=np.float32([[S,0,-(cx-D/2)*S],[0,S,-(c0-D/2)*S]])
    big=cv2.warpAffine(im,M,(int(D*S),int(D*S)),flags=cv2.INTER_CUBIC).copy()
    if n in G:
        k=D*S/24; g=G[n]; polys=[g] if g.geom_type=='Polygon' else list(g.geoms)
        for p in polys:
            for r in [p.exterior,*p.interiors]:
                pts=(np.array(r.coords)*k).astype(np.int32); cv2.polylines(big,[pts],True,(255,40,40),2)
    tiles.append(big)
rows=[np.hstack(tiles[i:i+3]) for i in (0,3,6)]
Image.fromarray(np.vstack(rows)).resize((1200,1200)).save('overlay.png')
