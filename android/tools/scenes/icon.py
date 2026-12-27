import numpy as np
from PIL import Image, ImageFilter
S=1024; ss=np.arange(S)/S
Y,X=np.mgrid[0:S,0:S]/S; x=X-.5; y=Y-.5; r=np.hypot(x,y); th=np.arctan2(y,x)
rng=np.random.default_rng(3)
def sm(a,b,v): t=np.clip((v-a)/(b-a),0,1); return t*t*(3-2*t)
def disc(R):
    """vinyl seen from above, light from the upper left"""
    k=np.zeros((S,S)); ang=th+np.pi*.28
    fan=np.abs(np.cos(ang))**18*.95+np.abs(np.cos(ang+1.05))**40*.35
    gro=.5+.5*np.sin(r*S*.42); lane=np.interp(r,np.linspace(0,.75,400),np.convolve(rng.random(420),np.ones(21)/21,'valid'))
    base=.030+.018*gro+fan*(.10+.17*gro)*(.55+.9*lane)
    for g in (.245,.318,.392): base*=1-.75*np.exp(-((r-g)/.0022)**2)
    col=np.stack([base*1.02,base*.985,base*1.03],-1); m=sm(R,R-.004,r); return col,m
def pearl(cx,cy,R):
    nx=(X-cx)/R; ny=(Y-cy)/R; rr=nx*nx+ny*ny; nz=np.sqrt(np.clip(1-rr,0,1))
    fres=(1-nz)**2.2; path=nz*.9+.25*ny-.18*nx
    film=np.stack([.5+.5*np.cos(2*np.pi*(path*1.05+o)) for o in (.02,.36,.63)],-1)
    lum=np.clip(.30+.62*np.clip(-nx*.50-ny*.62+nz*.60,0,1),0,1)
    body=lum[...,None]*np.array([.93,.90,.925]); body=body*(.90+.15*film)
    rim=(fres*sm(1,.94,np.sqrt(rr)))[...,None]*np.array([.55,.60,.66])*np.clip(.35+nx*.5+ny*.6,0,1)[...,None]
    h1=np.exp(-(((nx+.34)/.20)**2+((ny+.42)/.13)**2)); h2=np.exp(-(((nx+.34)/.42)**2+((ny+.42)/.34)**2))*.28
    dark=1-.55*sm(.62,1,np.sqrt(rr))*np.clip(.55+nx*.5+ny*.6,0,1)
    c=body*dark[...,None]+rim*.7+(h1*.75+h2)[...,None]*np.array([1,.985,.97]); return np.clip(c,0,1),sm(1,.985,np.sqrt(rr))
# icon: the record fills the tile, the pearl is its centre
c,m=disc(.80); P=.185
occ=np.exp(-((np.hypot(x-.018,y-.030)/(P*1.18))**5)); c=c*(1-.80*occ)[...,None]
c+= (np.exp(-((r-P)/.10)**2)*.05*(r>P))[...,None]*np.array([1,.93,.97])
c*= (1.10-.75*np.clip((X+Y-.6),0,1))[...,None]
p,pm=pearl(.5,.5,P); c=c*(1-pm[...,None])+p*pm[...,None]
c=c**.92+rng.normal(0,.006,(S,S))[...,None]
Image.fromarray((np.clip(c,0,1)*255).astype(np.uint8)).save('art/ikon.png')
# the record alone (transparent), without a pearl: artwork is its label
c,m=disc(.497); c=np.clip(c**.9*1.15,0,1); a=np.concatenate([c,m[...,None]],-1)
Image.fromarray((a*255).astype(np.uint8),'RGBA').resize((720,720),Image.LANCZOS).save('art/piring.png')
# the pearl alone (play button, needle)
p,pm=pearl(.5,.5,.49); a=np.concatenate([p,pm[...,None]],-1); Image.fromarray((a*255).astype(np.uint8),'RGBA').resize((420,420),Image.LANCZOS).save('art/mutiara.png')
