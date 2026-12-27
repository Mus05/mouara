# Artwork for the demo songs: drawn here, so no real artist's cover appears on the site.
import numpy as np, sys, os
from PIL import Image, ImageFilter
N=1000; out=sys.argv[1]; os.makedirs(out,exist_ok=True)
y,x=np.mgrid[0:N,0:N]/N; rng=np.random.default_rng(7)
h=lambda s: np.array([int(s[i:i+2],16) for i in (0,2,4)],float)/255
def grad(t,*stops):
    r=np.zeros((N,N,3)); ps=[p for p,_ in stops]; cs=np.array([h(c) for _,c in stops])
    for k in range(3): r[...,k]=np.interp(t,ps,cs[:,k])
    return r
def mix(a,b,m): return a*(1-m[...,None])+b*m[...,None]
def soft(d,w): return np.clip(.5-d/w,0,1)
def disc(cx,cy,r,w=.004): return soft(np.hypot(x-cx,y-cy)-r,w)
def glow(cx,cy,r): return np.exp(-(np.hypot(x-cx,y-cy)/r)**2)
def noise1(seed,octs=6,base=2.):
    g=np.random.default_rng(seed); v=np.zeros(N); X=np.arange(N)/N
    for o in range(octs): f=base*2**o; v+=np.sin(2*np.pi*(f*X*g.uniform(.7,1.3)+g.random()))/2**(o*1.05)
    return v/1.8
def ridge(img,base,amp,seed,col,w=.003,octs=6,b=1.3):
    line=base-amp*noise1(seed,octs,b); return mix(img,np.broadcast_to(h(col),(N,N,3)),soft(line[None,:]-y,w))
def done(img,i,grain=.022,vig=.35):
    img=img*(1-vig*np.clip(np.hypot(x-.5,y-.5)-.35,0,1)[...,None])
    img=img+rng.normal(0,grain,(N,N,1)); Image.fromarray((np.clip(img,0,1)*255).astype('uint8')).save(f'{out}/c{i}.png')
# 0 Langit Malam: a pearl moon over black water, its light broken by ripples
hz=.64
def sky(yy,xx):
    t=grad(yy/hz,(0,'14060c'),(.45,'4a1826'),(.82,'9a4350'),(1,'d99a8f'))
    d=np.hypot(xx-.57,yy-.36); t=mix(t,np.broadcast_to(h('f3c9bd'),(N,N,3)),.55*np.exp(-(d/.24)**2)); return mix(t,np.broadcast_to(h('fbeee6'),(N,N,3)),soft(d-.135,.004))
top=sky(np.clip(y,0,hz),x); dep=np.clip((y-hz)/(1-hz),0,1)
wob=.012*(1+3*dep)*np.sin(2*np.pi*(9/(dep*.9+.12))*1.0+6*np.sin(5*x))*np.clip(dep*6,0,1)
ry=np.clip(hz-(y-hz)*1.25+wob*1.2,0,hz); wat=sky(ry,x+wob)*(.80-.45*dep)[...,None]*np.array([.92,.86,.95])
img=np.where((y<hz)[...,None],top,wat)
line=hz-.018-.032*np.clip(noise1(4,7,1.1),-.6,1); m=soft(line[None,:]-y,.003)*(y<hz+.002); img=mix(img,np.broadcast_to(h('1d0911'),(N,N,3)),m)
done(img,0)
# 1 teal mist
img=grad(y,(0,'dfe9e4'),(.45,'9dbfbb'),(1,'4d8080')); img=mix(img,np.broadcast_to(h('ffffff'),(N,N,3)),.7*glow(.3,.22,.2))
for k,(b,a,c) in enumerate([(.46,.07,'86aeac'),(.56,.08,'5f8f90'),(.67,.09,'3b6b6e'),(.79,.09,'1d454a'),(.93,.07,'0b2327')]): img=ridge(img,b,a,20+k,c)
done(img,1)
# 2 indigo dunes
img=grad(y,(0,'171330'),(.5,'4c4474'),(.75,'c08fa8'),(1,'f0c9b8')); img=mix(img,np.broadcast_to(h('ffe9d6'),(N,N,3)),disc(.7,.55,.055)+.4*glow(.7,.55,.16))
for k,(b,a,c) in enumerate([(.68,.05,'6a5a8c'),(.77,.07,'453c69'),(.88,.08,'262044')]): img=ridge(img,b,a,41+k,c,octs=2,b=.7)
done(img,2)
# 3 bronze sun
img=grad(y,(0,'33251a'),(.6,'a8683a'),(1,'e9b77c')); img=mix(img,np.broadcast_to(h('f6dcb0'),(N,N,3)),disc(.5,.52,.29)); 
for k in range(7): img=mix(img,grad(y,(0,'33251a'),(.6,'a8683a'),(1,'e9b77c')),(np.abs(y-(.60+.033*k))<.003+.0022*k)*disc(.5,.52,.292))
img=ridge(img,.90,.05,60,'1d140d',octs=3); done(img,3)
# 4 slate rain on glass
img=grad(y,(0,'0d1522'),(.6,'2a3f60'),(1,'16233a'))
for k in range(60):
    cx,cy,r=rng.random(),rng.uniform(.25,.95),rng.uniform(.015,.06); c=h(['f2c27c','8ca3c7','e58f7a','d9e4f2'][k%4]); img=mix(img,np.broadcast_to(c,(N,N,3)),disc(cx,cy,r,.012)*rng.uniform(.10,.42))
b=Image.fromarray((np.clip(img,0,1)*255).astype('uint8')).filter(ImageFilter.GaussianBlur(5)); img=np.asarray(b)/255.
for k in range(260):
    cx,cy,r=rng.random(),rng.random(),rng.uniform(.002,.007); m=disc(cx,cy,r,.003); img=mix(img,img[::-1]*1.25+.05,m*.8)
done(img,4,.016)
# 5 rosewood currents
f=y+.10*np.sin(2*np.pi*(x*.9+.1))+.05*np.sin(2*np.pi*(x*2.1+y*1.2)); s=(f*13)%1; lv=np.floor(f*13)/13
img=grad(np.clip(lv,0,1),(0,'f0cdd0'),(.35,'c0788e'),(.7,'62304a'),(1,'22101a')); img*= (1-.28*np.clip(1-s*5,0,1))[...,None]; done(img,5)
# 6 moss forest
img=grad(y,(0,'e8e6cf'),(.5,'a7b98f'),(1,'55704f')); img=mix(img,np.broadcast_to(h('fffbe6'),(N,N,3)),disc(.68,.27,.075,.004)+.5*glow(.68,.27,.2))
for k,(b0,a,c) in enumerate([(.5,.03,'8aa27c'),(.62,.035,'5e7d5a'),(.75,.04,'36543a'),(.9,.045,'172a1c')]):
    g=np.random.default_rng(80+k); L=np.full(N,b0)-a*noise1(90+k,3,1.); X=np.arange(N)/N
    for t in range(46-6*k): c0,w0,hh=g.random(),g.uniform(.008,.018)*(1+.35*k),g.uniform(.04,.10)*(1+.3*k); L=np.minimum(L,L*0+b0+.01-hh*np.clip(1-np.abs(X-c0)/w0,0,1))
    img=mix(img,np.broadcast_to(h(c),(N,N,3)),soft(L[None,:]-y,.003))
done(img,6)
# 7 graphite orbit
img=grad(np.hypot(x-.5,y-.5)*1.3,(0,'3e3b47'),(1,'121115'))
for r in (.12,.2,.285,.375,.47): img=mix(img,np.broadcast_to(h('d9d4e0'),(N,N,3)),soft(np.abs(np.hypot(x-.5,(y-.5)*1.0)-r)-.0011,.0016)*.65)
for r,a,s,c in ((.2,.8,.018,'eae5e8'),(.375,3.9,.034,'c97f82'),(.47,5.5,.012,'eae5e8')): img=mix(img,np.broadcast_to(h(c),(N,N,3)),disc(.5+r*np.cos(a),.5+r*np.sin(a),s))
img=mix(img,np.broadcast_to(h('f6f2f4'),(N,N,3)),disc(.5,.5,.05)); done(img,7)
