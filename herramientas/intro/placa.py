import cv2,numpy as np,subprocess
c=cv2.VideoCapture('/mnt/user-data/uploads/e4361b15-Car_in_dark_studio_edb33cd6.mp4'); F=[]
while True:
    ok,f=c.read()
    if not ok: break
    F.append(f)
idx=[];box=[]
for i in range(36,120):
    h=cv2.cvtColor(F[i],cv2.COLOR_BGR2HSV); m=cv2.morphologyEx(cv2.inRange(h,(15,110,60),(35,255,255)),cv2.MORPH_CLOSE,np.ones((9,9),'u1'))
    n,l,s,_=cv2.connectedComponentsWithStats(m[:560]); k=max(range(1,n),key=lambda k:s[k][4]); idx.append(i); box.append(s[k][:4])
box=np.array(box,float); P=[np.polyfit(idx,v,3) for v in (box[:,0],box[:,1],box[:,0]+box[:,2],box[:,1]+box[:,3])]
sh=cv2.imread('shade.png',cv2.IMREAD_UNCHANGED).astype('f4'); sa=sh[...,3:]/255
p=subprocess.Popen('ffmpeg -v error -y -f rawvideo -pix_fmt bgr24 -s 1280x720 -r 24 -i - -an -c:v libx264 -pix_fmt yuv420p -profile:v high -level 3.1 -preset slow -crf 22 -g 24 -movflags +faststart mi_joy.mp4'.split(),stdin=subprocess.PIPE)
rng=np.random.default_rng(1)
for i,f in enumerate(F):
    f=f.astype('f4'); t=max(i,33); x0,y0,x1,y1=[np.polyval(q,t) for q in P]; w=x1-x0; h=y1-y0
    if i>=24:
        a,b=int(x0+.27*w),int(x0+.745*w); r0,r1=int(y0+.735*h),int(y0+.925*h)
        L=f[r0:r1,a-3:a+1].mean(1,keepdims=True); R=f[r0:r1,b:b+4].mean(1,keepdims=True)
        # la franja se rellena con el amarillo de los lados, mas un poco de grano
        u=np.linspace(0,1,b-a)[None,:,None]; fill=cv2.GaussianBlur((L*(1-u)+R*u),(5,5),0)+rng.normal(0,1.2,(r1-r0,b-a,1))
        m=np.zeros((r1-r0,b-a),'f4'); m[1:-1,3:-3]=1; m=cv2.GaussianBlur(m,(3,3),0)[...,None]
        f[r0:r1,a:b]=f[r0:r1,a:b]*(1-m)+fill*m
    m=np.zeros((720,1280),'f4'); cv2.rectangle(m,(round(x0),round(y0)),(round(x1),round(y1)),1,-1); m=cv2.GaussianBlur(m,(0,0),1.6)
    hsv=cv2.cvtColor(f.clip(0,255).astype('u1'),cv2.COLOR_BGR2HSV); ref=np.zeros_like(m); q=(hsv[...,0]>12)&(hsv[...,0]<38)&(hsv[...,1]>70); ref[560:,520:760]=q[560:,520:760]; ref=cv2.GaussianBlur(ref,(0,0),4)
    m=np.clip(m+ref*.8,0,1)[...,None]
    g=f.mean(2,keepdims=True); dim=(f*.82+g*.18)*.5
    f=f*(1-m)+dim*m
    f=f*(1-sa)+sh[...,:3]*sa
    p.stdin.write(f.clip(0,255).astype('u1').tobytes())
p.stdin.close(); p.wait()
