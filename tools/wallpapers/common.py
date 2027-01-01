"""What the four wallpapers are drawn with. Coordinates are pixels of an 841 x 1870 picture that is exactly what
Home shows; the whole picture reaches from -118 to 1065 across and from -375 to 2254 down, the room the other
pages and the Workspaces move into (docs/adr/0097)."""
import os
import numpy as np
from PIL import Image
from scipy.interpolate import PchipInterpolator, CubicSpline
from scipy.ndimage import gaussian_filter, map_coordinates
HERE=os.path.dirname(os.path.abspath(__file__))
W,H=1620,3600; S=1.369; X0,Y0=162.,514.
X=((np.arange(W)+.5-X0)/S).astype(np.float32); Y=((np.arange(H)+.5-Y0)/S).astype(np.float32)
def hexc(h): return np.array([int(h[i:i+2],16) for i in (1,3,5)],np.float32)
def curve(pts,smooth=True):
    p=np.array(pts,float); f=CubicSpline(p[:,0],p[:,1],bc_type="natural") if smooth else PchipInterpolator(p[:,0],p[:,1])
    xs=np.clip(X,p[0,0],p[-1,0]); return f(xs).astype(np.float32)
def along(pts):
    p=np.array(pts,float); return np.interp(X,p[:,0],p[:,1]).astype(np.float32)
def ramp(stops):
    """colour per row from (y, '#hex') stops, smooth"""
    ys=[s[0] for s in stops]; c=np.array([hexc(s[1]) for s in stops])
    return np.stack([PchipInterpolator(ys,c[:,k])(np.clip(Y,ys[0],ys[-1])) for k in range(3)],1).astype(np.float32)
def noise(seed,cell,octaves=4,shape=(H,W),gain=.5,stretch=(1,1)):
    r=np.random.default_rng(seed); out=np.zeros(shape,np.float32); amp=1;tot=0
    for o in range(octaves):
        cy=cell/2**o*stretch[1]; cx=cell/2**o*stretch[0]
        g=r.standard_normal((int(shape[0]/cy)+4,int(shape[1]/cx)+4)).astype(np.float32)
        im=Image.fromarray(g).resize((int(g.shape[1]*cx),int(g.shape[0]*cy)),Image.BICUBIC)
        out+=amp*np.asarray(im)[:shape[0],:shape[1]]; tot+=amp; amp*=gain
    return out/tot
def line_noise(seed,cell,octaves=5,gain=.5):
    r=np.random.default_rng(seed); out=np.zeros(W,np.float32); amp=1
    for o in range(octaves):
        c=cell/2**o; n=int(W/(c*S))+4; k=r.standard_normal(n)
        out+=amp*CubicSpline(np.arange(n)*c-118-c,k)(X).astype(np.float32); amp*=gain
    return out
def over(img,col,mask): 
    m=mask[...,None]; img*=1-m; img+=col*m
def below(c,img_rows=None):
    """distance under a crest line in old px, square to the slope; and its soft-edged mask"""
    d=(Y[:,None]-c[None,:]); g=np.gradient(c,X); k=1/np.sqrt(1+g*g)
    return d*k[None,:], np.clip(d*k[None,:]*S+.5,0,1)
def grain(img,seed,amount,scale_by_light=False):
    r=np.random.default_rng(seed); n=gaussian_filter(r.standard_normal((H,W)).astype(np.float32),.6); n/=n.std()
    n=n*amount
    if scale_by_light: n=n*np.clip(img.mean(2)/60,0,1)
    img+=n[...,None]
def disc(cx,cy,r):
    d=np.hypot(X[None,:]-cx,Y[:,None]-cy); return d,np.clip((r-d)*S+.5,0,1)
def moon(img,src,sc,sr,cx,cy,r):
    """the moon of the picture from December 2026, its surface enlarged and its edge drawn again"""
    a=np.asarray(Image.open(src).convert("RGB")).astype(np.float32)
    d,m=disc(cx,cy,r); k=(sr-1.5)/r
    f=np.minimum(1,(r*.985)/np.maximum(d,1e-3)); 
    xs=sc[0]+(X[None,:]-cx)*k*f; ys=sc[1]+(Y[:,None]-cy)*k*f
    box=np.where(m>0); y0,y1,x0,x1=box[0].min(),box[0].max()+1,box[1].min(),box[1].max()+1
    sub=[map_coordinates(a[...,c],[ys[y0:y1,x0:x1],xs[y0:y1,x0:x1]],order=3,mode="nearest") for c in range(3)]
    col=np.stack(sub,2); blur=np.stack([gaussian_filter(col[...,c],2.2) for c in range(3)],2); col=np.clip(col+.55*(col-blur),0,255)
    mm=m[y0:y1,x0:x1][...,None]; img[y0:y1,x0:x1]=img[y0:y1,x0:x1]*(1-mm)+col*mm
def finish(img):
    """to whole numbers, with a noise of under one step so that no gradient shows bands"""
    r=np.random.default_rng(9); a=np.clip(img+r.random((H,W,1)).astype(np.float32)-.5,0,255)
    return Image.fromarray(np.round(a).astype(np.uint8))
