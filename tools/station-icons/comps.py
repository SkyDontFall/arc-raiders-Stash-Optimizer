import cv2, numpy as np, json, sys, potrace
from PIL import Image
from shapely.geometry import Polygon
im = np.asarray(Image.open('/home/user/arc-raiders-stash-optimizer/docs/reference/ingame-station-icons.png').convert('RGB')).astype(np.float32)
names = ["scrappy","workbench","equipment_bench","weapon_bench","explosives_bench","utility_bench","refiner","med_station","research_station"]
cy = dict(zip(names,[51,117.5,184,251,317.5,384,451,517.5,584])); cx=68.0; D=58.0; S=16
def mask(n, blur=0.4):
    M=np.float32([[S,0,-(cx-D/2)*S],[0,S,-(cy[n]-D/2)*S]])
    big=cv2.warpAffine(im,M,(int(D*S),int(D*S)),flags=cv2.INTER_CUBIC)
    big=cv2.GaussianBlur(big,(0,0),S*blur)
    lum=big@np.array([0.299,0.587,0.114],np.float32)
    g=((lum<85) if n=='scrappy' else (lum>112)).astype(np.uint8)
    yy,xx=np.mgrid[0:g.shape[0],0:g.shape[1]]; r=D*S/2
    g[(xx-r)**2+(yy-r)**2>(r*0.9)**2]=0
    return g
K=24.0/(D*S)
def polys(n, eps):
    g=mask(n); cs,h=cv2.findContours(g,cv2.RETR_CCOMP,cv2.CHAIN_APPROX_NONE)
    out=[]
    for i,c in enumerate(cs):
        if cv2.contourArea(c)<S*S*1.2: continue
        ap=cv2.approxPolyDP(c,eps/K,True).reshape(-1,2)*K
        out.append((h[0][i][3]==-1, [tuple(p) for p in ap], cv2.contourArea(c)*K*K, tuple((c.reshape(-1,2).mean(0)*K).round(1))))
    return out
if __name__=='__main__':
    for n in sys.argv[1:]:
        for outer,pts,a,cen in polys(n,0.2): print(n, 'outer' if outer else 'hole', round(a,1), cen, len(pts))
