# Genera las letras del mapa (SDF) a partir de Outfit, la letra de Joy.
import sys,io,os,numpy as np
from PIL import Image,ImageDraw,ImageFont
from scipy.ndimage import distance_transform_edt as edt
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
def vi(n):
    o=b''
    while n>127:o+=bytes([n&127|128]);n>>=7
    return o+bytes([n])
F=lambda k,w:vi(k<<3|w)
LB=lambda k,b:F(k,2)+vi(len(b))+b
V=lambda k,n:F(k,0)+vi(n)
Z=lambda n:n*2 if n>=0 else -n*2-1
S=8;E=24;B=3
for name,w in(('joy600',600),('joy500',500)):
    f=TTFont(sys.argv[1]);f=instantiateVariableFont(f,{'wght':w});b=io.BytesIO();f.save(b);cm=f.getBestCmap()
    b.seek(0);ft=ImageFont.truetype(b,E*S,layout_engine=ImageFont.Layout.BASIC)
    for st in range(0,65536,256):
        out=LB(1,name.encode())+LB(2,f'{st}-{st+255}'.encode())
        for c in range(st,st+256):
            if c not in cm or c<32:continue
            ch=chr(c);adv=round(ft.getlength(ch)/S);x0,y0,x1,y1=ft.getbbox(ch,anchor='ls');g=V(1,c)
            if x1>x0 and y1>y0:
                l=int(np.floor(x0/S));t=int(np.floor(y0/S));W=int(np.ceil(x1/S))-l;H=int(np.ceil(y1/S))-t
                im=Image.new('L',((W+2*B)*S,(H+2*B)*S));ImageDraw.Draw(im).text(((B-l)*S,(B-t)*S),ch,font=ft,fill=255,anchor='ls')
                a=np.array(im)>127;d=(edt(~a)-edt(a))/S;d=d.reshape(H+2*B,S,W+2*B,S).mean((1,3))
                v=np.clip(255-255*(d/8+.25),0,255).astype('uint8').tobytes()
                g+=LB(2,v)+V(3,W)+V(4,H)+V(5,Z(l))+V(6,Z(-t-26))
            else:g+=V(3,0)+V(4,0)+V(5,0)+V(6,0)
            out+=LB(3,g+V(7,adv))
        os.makedirs(f'{sys.argv[2]}/{name}',exist_ok=True);open(f'{sys.argv[2]}/{name}/{st}-{st+255}.pbf','wb').write(LB(1,out))
