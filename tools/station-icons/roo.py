import json
from shapely.geometry import Point, Polygon, box
from shapely.affinity import rotate, scale, translate
from shapely.ops import unary_union
import fit
def E(cx,cy,rx,ry,a=0): return translate(rotate(scale(Point(0,0).buffer(1,resolution=48),rx,ry,origin=(0,0)),a,origin=(0,0)),cx,cy)
def model(p):
    body=E(p['bx'],p['by'],p['brx'],p['bry']).intersection(box(0,p['cut'],24,24))
    tail=Point(p['tx'],p['ty']).buffer(p['tr'],resolution=64).intersection(box(p['bx']-p['brx'],0,24,p['by']))
    f2=E(p['fx'],p['fy'],p['frx'],p['fry'],p['fa'])
    head=Point(p['hx'],p['hy']).buffer(p['hr'],resolution=48)
    neck=Polygon([(p['nx'],p['cut']+0.3),(p['nx2'],p['hy']),(p['hx']+p['hr'],p['hy']+0.4),(p['bx']+p['brx'],p['by']-0.2)])
    c1=E(p['c1x'],p['c1y'],p['c1rx'],p['c1ry'],p['c1a']); c2=E(p['c2x'],p['c2y'],p['c2rx'],p['c2ry'],p['c2a'])
    beak=Polygon([(p['hx']+p['hr']-0.6,p['beaky']-0.6),(p['hx']+p['hr']+p['beakl'],p['beaky']),(p['hx']+p['hr']-0.6,p['beaky']+0.6)])
    legs=[box(p['l1'],p['by']+2,p['l1']+0.7,19.16),box(p['l2'],p['by']+2,p['l2']+0.7,19.16)]
    g=unary_union([body,tail,f2,head,neck,c1,c2,beak,*legs])
    return g.difference(Point(p['ex'],p['ey']).buffer(p['er'],resolution=24))
p0=dict(cut=11.5,nx=12.8,nx2=13.2,bx=11.2,by=12.6,brx=6.0,bry=4.6,tx=4.2,ty=13.0,tr=6.0,fx=11.0,fy=10.6,frx=1.4,fry=2.0,fa=-15,hx=14.8,hy=9.6,hr=2.6,
 c1x=14.1,c1y=6.4,c1rx=0.9,c1ry=2.0,c1a=-10,c2x=17.3,c2y=6.2,c2rx=0.65,c2ry=1.2,c2a=25,beaky=9.6,beakl=1.2,l1=9.93,l2=11.9,ex=16.3,ey=8.7,er=0.45)
if __name__=="__main__":
    import cv2, comps
    g=comps.mask('scrappy'); tgt=cv2.resize(g,(24*fit.P,24*fit.P),interpolation=cv2.INTER_AREA)
    st={k:(3 if k.endswith('a') else .3) for k in p0}; st['l1']=st['l2']=0.05
    p,s=fit.descend(model,p0,st,tgt,iters=12); print(round(s,3)); json.dump(p,open('roo.json','w'))
