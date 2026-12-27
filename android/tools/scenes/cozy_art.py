import re
src=open('art.py',encoding='utf8').read(); exec(src[:src.index('# 1 night highway')])
def shade(m,r,dx,dy): return np.roll(np.roll(blur(m,r),int(dy*N),0),int(dx*N),1)
# table lamp in a quiet room
wall=ramp(Y,[(0,h('3a2a22')),(1,h('4a352a'))]); lx,ly=.60,.40
g1=np.exp(-(((X-lx)/.34)**2+((Y-.60)/.26)**2)); g2=np.exp(-(((X-lx)/.40)**2+((Y-.14)/.26)**2))
im=wall*.62+g1[...,None]*np.array(h('f0a661'))*.55+g2[...,None]*np.array(h('f3ae6c'))*.50
tb=sm(.765,.768,Y); wood=ramp((Y-.765)/.235,[(0,h('a8683d')),(.25,h('6d4028')),(1,h('2c1a12'))])*(.86+.2*noise(3,4,5,.4,9))[...,None]; pool=np.exp(-(((X-lx)/.30)**2+((Y-.79)/.07)**2))
im=im*(1-tb[...,None])+(wood*.8+pool[...,None]*np.array(h('ffc98c'))*.5)*tb[...,None]
stem=((np.abs(X-lx)<.011)&(Y>.5)&(Y<.74)).astype(float); base=(((X-lx)/.082)**2+((Y-.755)/.026)**2<1).astype(float); sd=blur(np.maximum(stem,base),1.2)
im=im*(1-sd[...,None])+(np.array(h('2a1c15'))+.35*np.clip(1-np.abs(X-lx-.006)/.012,0,1)[...,None]*np.array(h('e0a070')))*sd[...,None]
t=np.clip((Y-.24)/.28,0,1); hw=.115+.085*t; sh=blur(((np.abs(X-lx)<hw)&(Y>.24)&(Y<.52)).astype(float),1.4); u=(X-lx)/hw
lampc=ramp(.30+.62*np.exp(-((Y-.45)/.16)**2)*(1-.42*u**2),[(0,h('b8683a')),(.5,h('f2b777')),(1,h('fff0d2'))])*(.96+.06*noise(90,8,2,1,.2))[...,None]; im=im*(1-sh[...,None])+lampc*sh[...,None]
bk=[(.12,.225,.700,'8d8f78'),(.10,.25,.727,'d8c3a5'),(.13,.215,.7475,'7a4a3c')]
for x0,w,y0,c in [(.12,.24,.692,'8c8f79'),(.105,.265,.717,'dcc9ae'),(.13,.225,.742,'7d4b3c')]:
    m=blur(((X>x0)&(X<x0+w)&(Y>y0)&(Y<y0+.0235)).astype(float),1); l=.42+.62*np.exp(-((X-.42)/.22)**2); im=im*(1-m[...,None])+np.array(h(c))*l[...,None]*m[...,None]
save(im,'lampu',.028,.5)
# tea seen from above on linen, light from a window
lin=np.array(h('cdbfae'))*(.90+.10*noise(160,3,2,1,.15)+.10*noise(160,5,2,.15,1))[...,None]
fold=blur(sm(.42,.62,noise(2.2,61,3)),20); gy,gx=np.gradient(fold); lin*= (1+np.clip((gx+gy)*26,-.22,.16))[...,None]
def ring(cx,cy,r,s=.004): return sm(r,r-s,np.hypot(X-cx,Y-cy))
im=lin; cx,cy=.50,.52
for R,dx,a in [(.335,.05,.55),]: im=im*(1-a*shade(ring(cx,cy,R),16,dx,dx*1.1)[...,None])
d=np.hypot(X-cx,Y-cy); an=((X-cx)*.7+(Y-cy)*.72)/(d+1e-3)
sau=np.array(h('8f9a86'))*(1.0-.10*an*sm(.18,.33,d)+.10*np.exp(-((d-.318)/.007)**2)-.16*np.exp(-((d-.225)/.02)**2))[...,None]; m=ring(cx,cy,.335); im=im*(1-m[...,None])+sau*m[...,None]
cs=shade(ring(cx,cy,.205),13,.036,.040); im=im*(1-.6*(cs*m)[...,None])
hm=blur((((X-(cx+.215))/.062)**2+((Y-(cy-.05))/.045)**2<1).astype(float)-(((X-(cx+.207))/.036)**2+((Y-(cy-.05))/.021)**2<1).astype(float),1.3); im=im*(1-hm[...,None])+np.array(h('a5af9b'))*hm[...,None]
m=ring(cx,cy,.205); cup=np.array(h('aab4a0'))*(1.02+.14*np.where(d>.188,-an,an*.9))[...,None]; im=im*(1-m[...,None])+cup*m[...,None]
m=ring(cx,cy,.168); tea=ramp(d/.168,[(0,h('b4622c')),(.7,h('8e431d')),(1,h('5a2a14'))])*(.84+.34*sm(-.6,.9,an))[...,None]; tea+=np.exp(-((d-.150)/.006)**2)[...,None]*np.clip(-an,0,1)[...,None]*.35; im=im*(1-m[...,None])+tea*m[...,None]
im+= (ring(cx-.055,cy-.07,.030,.02)*.30)[...,None]
band=blur((((X*.8+Y*.62)%.42)<.30).astype(float),16); im=im*(.70+.42*band)[...,None]*np.array([1.06,1.0,.92]); save(im,'teh',.026,.25)
# knit
k=26; u=X*k; v=Y*k*.95; col=np.floor(u); fx=u-col-.5; s_=np.where(fx<0,1,-1); a=np.abs(fx); vv=(v+a*1.05)%1-.5; w=1-(np.abs(vv)/.46)**2.4; w=np.clip(w,0,1)*np.clip(1-((a-.25)/.265)**4,0,1)
fib=.5+.5*np.sin((vv*5+a*9)*6.28*1.2); hl=np.clip(.40+.62*w-.22*vv+.07*fib*w,0,1.1); row=np.floor(v+a*1.05)
pal=[h('d9cbb8'),h('d9cbb8'),h('a86f55'),h('d9cbb8')]; stripe=((row//5)%4).astype(int); base=np.array([h('dccfbd'),h('9aa58f'),h('dccfbd'),h('b57d62')])[stripe]
im=base*(hl*(.86+.22*noise(3,9,3)))[...,None]; save(blur(im,.8),'kait',.022,.3)
