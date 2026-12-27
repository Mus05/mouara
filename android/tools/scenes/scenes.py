src=open('art.py',encoding='utf8').read(); exec(src[:src.index('# 1 night highway')])
# soft clouds at first light
im=ramp(Y,[(0,h('6f86a3')),(.45,h('c9b4b0')),(.8,h('f1cfb0')),(1,h('f6dcc0'))])
for i,(yy,s,a) in enumerate([(.30,3.2,.55),(.52,2.6,.75),(.76,2.2,.95)]):
    n=noise(s,200+i,6,1,1.9); d=np.exp(-((Y-yy)/.15)**2); m=sm(.44,.66,n*(.72+.42*d))*a; lit=np.clip(.55+.9*(n-np.roll(n,18,0))*3+.25,0,1)
    col=np.array(h('b89aa0'))*(1-lit)[...,None]+np.array(h('fff1df'))*lit[...,None]; im=im*(1-m[...,None])+col*m[...,None]
save(blur(im,1.2),'awan',.02,.2)
# a candle
im=ramp(Y,[(0,h('1c1310')),(1,h('2a1a12'))]); fx,fy=.5,.40
r_=np.hypot((X-fx),(Y-fy)*.9); im+=np.exp(-(r_/.30)**2)[...,None]*np.array(h('c9743a'))*.62+np.exp(-(r_/.12)**2)[...,None]*np.array(h('ffb765'))*.5
w=(np.abs(X-.5)<.155)&(Y>.545); u=(X-.5)/.155; wax=ramp(np.clip(.98-.62*(Y-.545)/.30-.35*u**2,0,1),[(0,h('5a3524')),(.5,h('c98a5c')),(1,h('ffe6bf'))]); m=blur(w.astype(float),1.4); im=im*(1-m[...,None])+wax*m[...,None]
top=(((X-.5)/.155)**2+((Y-.548)/.030)**2<1).astype(float); pool=ramp(1-np.hypot((X-.5)/.155,(Y-.548)/.03),[(0,h('e8b685')),(1,h('fff3d6'))]); m=blur(top,1.2); im=im*(1-m[...,None])+pool*m[...,None]
wk=blur(((np.abs(X-.5)<.0035)&(Y>.485)&(Y<.548)).astype(float),1); im*=(1-wk*.9)[...,None]
t=np.clip((Y-.235)/.265,0,1); hw=.060*np.sin(np.pi*np.clip(t,0,1)**1.55)**.9+1e-4; fl=blur((np.abs(X-.5-.010*np.sin(t*3))<hw).astype(float)*(Y>.235)*(Y<.50),5); core=ramp(t,[(0,h('ffb04d')),(.55,h('fff0c0')),(.9,h('fff9e8')),(1,h('7fa0e0'))]); im=im*(1-fl[...,None])+core*fl[...,None]*1.05
save(im,'lilin',.02,.45)
# a record on oak
wood=np.array(h('a8744c'))*(.80+.20*noise(3,301,6,.5,14)+.10*noise(8,302,4,.3,30))[...,None]; im=wood
cx,cy,R=.56,.52,.40; d=np.hypot(X-cx,Y-cy); th=np.arctan2(Y-cy,X-cx)
sh=sm(R,R-.004,np.hypot(X-cx-.022,Y-cy-.028)); im=im*(1-.62*blur(sh,16)[...,None])
fan=np.abs(np.cos(th+np.pi*.28))**16*.9+np.abs(np.cos(th-.75))**40*.3; gro=.5+.5*np.sin(d*N*.85); b=.04+.02*gro+fan*(.11+.16*gro)
for g in (.20,.265,.33): b*=1-.7*np.exp(-((d-g)/.002)**2)
m=sm(R,R-.003,d); im=im*(1-m[...,None])+np.stack([b*1.06,b,b*.96],-1)*m[...,None]
lab=sm(.135,.132,d); lc=np.array(h('d9b07c'))*(1.02-.18*sm(.0,.13,d))[...,None]; lc=np.where(((d>.095)&(d<.099))[...,None],np.array(h('8a5a35')),lc); im=im*(1-lab[...,None])+lc*lab[...,None]; im*= (1-sm(.013,.010,d))[...,None]
save(im,'rekod',.022,.3)
