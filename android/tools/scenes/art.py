# Draws the app's own scene pictures. In this folder: mkdir art, then run art.py, cozy_art.py, scenes.py and export.py (needs numpy and Pillow).
import numpy as np
from PIL import Image, ImageFilter, ImageDraw
N=900
rng=np.random.default_rng(7)
Y,X=np.mgrid[0:N,0:N]/N
def noise(n,seed,oct=5,ax=1.0,ay=1.0,p=.5):
    r=np.random.default_rng(seed); out=np.zeros((N,N)); a=1; t=0; f=n
    for _ in range(oct):
        h=max(2,int(f*ay))+1; w=max(2,int(f*ax))+1
        g=(r.random((h,w))*255).astype(np.uint8)
        out+=a*np.asarray(Image.fromarray(g).resize((N,N),Image.BICUBIC),float)/255; t+=a; a*=p; f*=2
    return out/t
def samp(img,x,y):
    xi=np.clip(x*N,0,N-1).astype(int); yi=np.clip(y*N,0,N-1).astype(int); return img[yi,xi]
def ramp(t,stops):
    t=np.clip(t,0,1); ps=[s[0] for s in stops]; return np.stack([np.interp(t,ps,[s[1][k] for s in stops]) for k in range(3)],-1)
def h(c): return tuple(int(c[i:i+2],16)/255 for i in (0,2,4))
def blur(a,r):
    if a.ndim==2: return np.asarray(Image.fromarray((np.clip(a,0,1)*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(r)),float)/255
    return np.asarray(Image.fromarray((np.clip(a,0,1)*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(r)),float)/255
def save(a,name,grain=.035,vig=.35):
    d=((X-.5)**2+(Y-.5)**2); a=a*(1-vig*d*1.6)[...,None]
    a=a+(rng.normal(0,grain,(N,N)))[...,None]*(.35+.65*np.sqrt(np.clip(a.mean(-1),0,1)))[...,None]
    Image.fromarray((np.clip(a,0,1)*255).astype(np.uint8)).save(f'art/{name}.jpg',quality=88)
def sm(a,b,x): t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)

# 1 night highway, long exposure
hz=.50
sky=ramp(Y/hz,[(0,h('050914')),(.45,h('0c1c33')),(.8,h('27405a')),(.95,h('9a6a4a')),(1,h('e0a068'))])
cl=noise(4,3,5,1,3); sky*= (0.72+.55*cl)[...,None]
hill=hz-.035-.05*noise(5,9,4,1,.3)
land=np.broadcast_to(np.array(h('05070c')),(N,N,3))
img=np.where((Y<hill)[...,None],sky,land).copy()
g=np.clip((Y-hz)/(1-hz),0,1); vx=.56
road=ramp(g,[(0,h('2a2324')),(.3,h('14141a')),(1,h('08090d'))])
edge=np.abs(X-vx)<(.008+.62*g); img=np.where((edge&(Y>hz))[...,None],road,img)
glow=np.zeros((N,N,3))
def trail(off,wid,col,amp,seed):
    global glow
    u=(X-vx)/(g+1e-3); wob=.012*np.sin(g*7+seed)
    d=np.abs(u-off-wob); w=wid*(.35+g*.9)
    glow+= (np.exp(-(d/w)**2)*(Y>hz)*amp*(.45+.55*g))[...,None]*np.array(col)
for i,o in enumerate([-.44,-.40,-.335,-.29,-.215,-.18]): trail(o,.0065,h('fff0d2'),1.0-.08*i,i)
for i,o in enumerate([.10,.145,.215,.255,.36,.395]): trail(o,.006,h('ff3b22'),1.05-.07*i,i+9)
img=img+glow+blur(glow,9)*1.0+blur(glow,34)*.9
r=np.random.default_rng(4)
for _ in range(46):
    x=r.random()*N; y=(hz-.012-.02*r.random())*N; dd=(X*N-x)**2+(Y*N-y)**2; img+=np.exp(-dd/6)[...,None]*np.array(h('ffd9a0'))*(.4+.6*r.random())
save(img,'lebuh')

# 2 silk
def silk(name,stops,seed,fr=2.2):
    a=noise(2,seed,3); b=noise(2,seed+1,3)
    x2=np.clip(X+.45*(a-.5),0,1); y2=np.clip(Y+.45*(b-.5),0,1)
    q=samp(noise(3,seed+2,3),x2,y2); hgt=np.sin((x2*1.0+y2*1.35+q*1.5)*fr*np.pi*2)*.5+.5
    hgt=blur(hgt,5); gy,gx=np.gradient(hgt); gx*=N/14; gy*=N/14
    nz=1/np.sqrt(gx**2+gy**2+1); l=np.clip((-gx*.55-gy*.62+.55)*nz,0,1)
    sp=np.clip((-gx*.38-gy*.45+.82)*nz,0,1)**26
    t=np.clip(.12+.75*l*(.45+.55*hgt),0,1); im=ramp(t,stops)+sp[...,None]*.30*np.array(stops[-1][1]); save(im,name,.028)
silk('penjaga',[(0,h('0f0206')),(.35,h('43091a')),(.65,h('8c1f33')),(1,h('e58a86'))],21)
silk('akar',[(0,h('04080a')),(.4,h('0d2a2c')),(.7,h('2c5e5b')),(1,h('b9d6c8'))],55,1.7)

# 3 rain on a window, city bokeh
im=ramp(Y,[(0,h('07080d')),(.55,h('141726')),(1,h('07060a'))])
bk=np.zeros((N,N,3)); r=np.random.default_rng(12); cols=['ffb066','ff7d4d','ffd9a8','7ea6ff','c9d8ff','ff5a5a','ffe9c9']
for _ in range(70):
    x=r.random(); y=.32+.45*r.beta(2,2); rad=.022+.05*r.random(); d=np.sqrt((X-x)**2+(Y-y)**2)
    disc=sm(rad,rad*.90,d)*(.62+.38*sm(rad*.55,rad*.95,d)); bk+=disc[...,None]*np.array(h(cols[r.integers(7)]))*(.12+.34*r.random())
base=im+blur(np.clip(bk,0,1),3); src=np.clip(base,0,1); out=blur(src,5)
fl=src[::-1,::-1]
for _ in range(430):
    x=r.random(); y=r.random(); rad=.0035+.017*r.random()**3.2; x0,x1=int(max(0,(x-rad*1.1)*N)),int(min(N,(x+rad*1.1)*N)+1); y0,y1=int(max(0,(y-rad*1.5)*N)),int(min(N,(y+rad*1.5)*N)+1)
    xx=X[y0:y1,x0:x1]; yy=Y[y0:y1,x0:x1]; d=np.sqrt(((xx-x)/rad)**2+((yy-y)/(rad*1.25))**2); m=sm(1,.86,d)
    sx=np.clip(((x+(xx-x)*7)*N),0,N-1).astype(int); sy=np.clip(((1-y+(yy-y)*7)*N),0,N-1).astype(int)
    c=fl[sy,sx]*1.25*(1-.55*sm(.5,1,d))[...,None]+np.exp(-(((xx-x+rad*.35)/rad)**2+((yy-y+rad*.5)/rad)**2)*22)[...,None]*.8
    out[y0:y1,x0:x1]=out[y0:y1,x0:x1]*(1-m[...,None])+c*m[...,None]
save(out,'hujan')

# 4 misty mountains at dawn
im=ramp(Y,[(0,h('2b3b52')),(.3,h('7a7f92')),(.5,h('d9a98d')),(.62,h('f0cfae')),(1,h('f0cfae'))])
d=np.sqrt((X-.66)**2+(Y-.40)**2); im+=np.exp(-(d/.05)**4)[...,None]*.7*np.array(h('fff0d8'))+np.exp(-(d/.2)**2)[...,None]*.28*np.array(h('ffd8b0'))
L=6
for i in range(L):
    t=i/(L-1); prof=.44+.085*i-.20*(1-.35*t)*(noise(2.4+i*.5,40+i,6,1,.02)[0]-.42); prof=np.broadcast_to(prof,(N,N))
    col=np.array(h('c39c90'))*(1-t)**1.2+np.array(h('0d141f'))*(1-(1-t)**1.2); mist=np.clip((Y-prof)/.17,0,1)
    lay=col+(np.array(h('e8c4a8'))-col)*(mist*.55*(1-t)**.7)[...,None]; m=sm(0,.0025,Y-prof); im=im*(1-m[...,None])+lay*m[...,None]
save(im,'seribu')

# 5 half moon
im=ramp(Y,[(0,h('08070d')),(1,h('1c1a2b'))]); cx,cy,R=.52,.46,.29
dx=(X-cx)/R; dy=(Y-cy)/R; rr=dx**2+dy**2; z=np.sqrt(np.clip(1-rr,0,1)); lit=np.clip(dx*.86-dy*.18+z*.10,0,1)**.62
s=noise(5,70,6); cr=np.zeros((N,N)); r=np.random.default_rng(5)
for _ in range(150):
    x,y=r.uniform(-1,1,2); q=.02+.10*r.random()**3; dd=np.sqrt((dx-x)**2+(dy-y)**2)/q; cr+=np.exp(-((dd-1)/.16)**2)*.10-sm(1,.6,dd)*.07
sf=.62+.55*(s-.4)+cr; m=sm(1.0,.985,np.sqrt(rr)); moon=(lit*sf)[...,None]*np.array(h('f3ead9'))*1.15+.012
halo=np.exp(-(np.clip(np.sqrt(rr)-1,0,9)/.55))*.13; im=im*(1+0)+halo[...,None]*np.array(h('b9b2d8')); im=im*(1-m[...,None])+moon*m[...,None]
r=np.random.default_rng(8)
for _ in range(120):
    x,y=r.random(2)*N; a=r.random()**4
    if (x/N-cx)**2+(y/N-cy)**2>(R*1.12)**2: im+=(np.exp(-((X*N-x)**2+(Y*N-y)**2)/1.8)*a)[...,None]
save(im,'bulan',.03)

# 6 last wave: sea at dusk
hz=.40; sky=ramp(Y/hz,[(0,h('131a30')),(.5,h('4a4766')),(.85,h('d08870')),(1,h('ffc48e'))]); sky*=(.8+.4*noise(3,81,5,1,5))[...,None]
q=np.clip((Y-hz)/(1-hz),1e-3,1); u=(X-.5)/(q*.9+.06); v=1/(q+.055)
w=sum(a*np.sin(v*f+u*k+ph+1.7*noise(4,90+i,3)) for i,(a,f,k,ph) in enumerate([(1,5,1.1,0),(.7,9,-1.6,2),(.5,15,2.4,1),(.35,27,-3.1,4)]))
sl=np.gradient(blur(w*.16+.5,2),axis=0)*N/18; refl=np.exp(-((X-.5)/(.05+.24*q))**2); sea=ramp(np.clip(.32-q*.26+sl*.30,0,1),[(0,h('060a14')),(.4,h('1d2a44')),(.7,h('8a6470')),(1,h('ffc79a'))])
sea+=(refl*np.clip(sl*1.5+.12,0,1))[...,None]*np.array(h('ffba80'))*.9
im=np.where((Y<hz)[...,None],sky,sea); d=np.sqrt((X-.5)**2+((Y-hz+.012)*1.0)**2); sun=sm(.062,.056,d)*(Y<hz); im=im*(1-sun[...,None])+sun[...,None]*np.array(h('fff2da')); im+=np.exp(-(d/.16)**2)[...,None]*.38*np.array(h('ff9c66'))
save(im,'ombak')

# 7 window light on a wall
wall=np.array(h('b98a63'))*(.80+.22*noise(60,31,3))[...,None]
xx=X*1.0+Y*.34-.16; yy=Y-.22*X; mk=np.zeros((N,N))
for a in range(2):
    for b in range(3):
        mk=np.maximum(mk,(xx>.26+a*.235)&(xx<.26+a*.235+.21)&(yy>.02+b*.225)&(yy<.02+b*.225+.205))
r=np.random.default_rng(3); pim=Image.new('L',(N,N),0); dr=ImageDraw.Draw(pim)
for k in range(17):
    ang=-np.pi*(.10+.8*k/16); ln=(.34+.2*r.random())*N; x,y=.30*N,1.02*N; pts=[]
    for s_ in np.linspace(0,1,24): pts.append((x+np.cos(ang)*ln*s_*1.25,y+np.sin(ang)*ln*s_*1.35+ln*.45*s_**2.4))
    for (p0,p1),s_ in zip(zip(pts,pts[1:]),np.linspace(0,1,23)): dr.line([p0,p1],fill=255,width=int(2+26*np.sin(np.pi*min(1,s_*.97+.02))**.8))
leaf=np.asarray(pim.filter(ImageFilter.GaussianBlur(6)),float)/255
lt=blur(mk.astype(float),6)*(1-.86*leaf); im=wall*(.13+.0*X)[...,None]*np.array([.85,.8,1.0])+wall*lt[...,None]*np.array([1.45,1.12,.80])
save(im,'pagi')

# 8 ink in water
def warp(seed):
    a=noise(2.5,seed,4); b=noise(2.5,seed+1,4); a2=samp(noise(3,seed+2,4),np.clip(X+.7*(a-.5),0,1),np.clip(Y+.7*(b-.5),0,1)); b2=samp(noise(3,seed+3,4),np.clip(X+.7*(b-.5),0,1),np.clip(Y+.7*(a-.5),0,1))
    return samp(noise(4,seed+4,6),np.clip(X+.8*(a2-.5),0,1),np.clip(Y+.8*(b2-.5),0,1))
t=warp(130); t=(t-t.min())/(t.max()-t.min()); body=np.exp(-(((X-.5)/.34)**2+((Y-.46)/.42)**2)**1.4); dens=np.clip(sm(.30,.72,t)*body*1.5,0,1)
im=ramp(dens,[(0,h('dcd9d6')),(.25,h('a9a6b8')),(.6,h('4a4468')),(1,h('15101f'))]); save(im,'rindu',.03)
