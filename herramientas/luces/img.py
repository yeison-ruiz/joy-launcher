import numpy as np
from PIL import Image
N=512; D=300.0  # dp que ocupa
y,x=np.mgrid[0:N,0:N].astype('f4'); X=(x-N/2+.5)*D/N; Y=-(y-N/2+.5)*D/N   # Y adelante, dp
def sm(a,b,v): t=np.clip((v-a)/(b-a),0,1); return t*t*(3-2*t)
def save(a,rgb,f):
    a=np.clip(a,0,1); r=np.zeros((N,N,4),'u1'); r[...,:3]=rgb; r[...,3]=(a*255).astype('u1'); r[r[...,3]==0]=0
    Image.fromarray(r).save(f,optimize=False)
# farolas: dos haces largos que se abren
A=np.zeros((N,N),'f4')
for s in(-1,1):
    d=np.maximum(Y-34,0); c=s*(10.5+d*.05); w=4.5+d*.17
    A=1-(1-A)*(1-.80*np.exp(-np.abs((X-c)/w)**2.4)*sm(24,40,Y)*np.exp(-d/62)*(1-sm(100,148,Y)))
save(A,(255,244,214),'luz_farolas.png')
# freno: resplandor de cada luz trasera y una linea fina entre las dos
B=np.zeros((N,N),'f4')
for s in(-1,1):
    r2=((X-s*11)/13)**2+((Y+42)/17)**2
    B=1-(1-B)*(1-.62*np.exp(-r2*1.1))
B=1-(1-B)*(1-.42*np.exp(-((X/21)**2+((Y+44)/30)**2)))
B*=sm(-22,-36,Y)*(1-sm(-80,-112,Y))
save(B,(255,22,40),'luz_freno.png')
