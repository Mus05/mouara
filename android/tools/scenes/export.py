import numpy as np, os
from PIL import Image, ImageFilter
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../app/src/main/res/drawable-nodpi'); os.makedirs(R,exist_ok=True)
for a,b in dict(teh='teh',lampu='lampu',kait='kait',seribu='bukit',pagi='tingkap',ombak='ombak',bulan='bulan',hujan='hujan',lebuh='lebuh',penjaga='sutera',rindu='dakwat',awan='awan',lilin='lilin',rekod='rekod').items():
    Image.open(f'art/{a}.jpg').resize((560,560),Image.LANCZOS).save(f'{R}/scene_{b}.webp',quality=80,method=6)
src=open('icon.py',encoding='utf8').read(); exec(src[:src.index('# icon: the record')])
P=.143; cy=.49
p,pm=pearl(.5,cy,P); p=np.clip(p*np.array([1.06,1.0,.94])+.03,0,1)
d=np.hypot((X-.523)/1.12,(Y-.610)/.62); sh=.62*np.exp(-(d/.127)**2.2)*np.clip((1-np.hypot(X-.5,Y-.5)*2)*4,0,1)
al=pm+(1-pm)*sh; col=p*pm[...,None]/np.maximum(al,1e-4)[...,None]; col=np.where((pm>0)[...,None],col,np.array([.10,.055,.03]))
Image.fromarray((np.clip(np.concatenate([col,al[...,None]],-1),0,1)*255).astype(np.uint8),'RGBA').resize((432,432),Image.LANCZOS).save(f'{R}/icon_fg_pearl.webp',quality=92,method=6)
print(sum(os.path.getsize(f'{R}/{f}') for f in os.listdir(R))//1024,'KB')
