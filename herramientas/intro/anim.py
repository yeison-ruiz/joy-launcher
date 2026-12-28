import os; os.environ['OPENCV_IO_ENABLE_OPENEXR']='1'
import bpy,numpy as np,cv2,subprocess,math
G={}
for g in('techo','lados','t1','t2','t3','farolas'):
    im=bpy.data.images.load(f'/tmp/intro/g_{g}.exr'); w,h=im.size; a=np.empty(w*h*4,'f'); im.pixels.foreach_get(a); G[g]=a.reshape(h,w,4)[::-1,:,:3].copy()
sc=bpy.context.scene; sc.view_settings.view_transform='AgX'; sc.view_settings.look='AgX - Medium High Contrast'; sc.view_settings.exposure=.85; sc.render.image_settings.file_format='PNG'; sc.render.image_settings.color_depth='8'
out=bpy.data.images.new('o',1024,600,float_buffer=True)
def ss(a,b,t): x=min(1,max(0,(t-a)/(b-a))); return x*x*(3-2*x)
def neon(t,s):   # titila y prende
    u=t-s
    if u<0: return 0
    if u<.05: return .9
    if u<.12: return .1
    if u<.18: return .8
    if u<.24: return .25
    return .25+.75*ss(.24,.42,u)+.35*math.exp(-((u-.42)/.12)**2)
yy,xx=np.mgrid[0:600,0:1024].astype('f'); 
# sombras para que se lea el texto (van en el video: la app no gasta pintandolas)
v=yy/600; shade=1-.62*np.clip((v-.62)/.38,0,1); d=np.sqrt((xx-512)**2+(yy-84)**2)/232; shade*=1-.72*np.clip(1-d,0,1)**.8; shade=shade[...,None]
N=138; p=subprocess.Popen('ffmpeg -y -v error -f rawvideo -pix_fmt bgr24 -s 1024x600 -r 30 -i - -an -c:v libx264 -preset veryslow -crf 16 -profile:v high -level 3.1 -pix_fmt yuv420p -color_primaries bt709 -color_trc bt709 -colorspace bt709 -vf scale=out_color_matrix=bt709 -movflags +faststart intro_neon.mp4'.split(),stdin=subprocess.PIPE)
buf=np.ones((600,1024,4),'f')
for i in range(N):
    t=i/30; k={'t1':neon(t,.2),'t2':neon(t,.42),'t3':neon(t,.64),'lados':ss(.3,1.3,t),'farolas':neon(t,1.15)*1.0,'techo':.12*ss(0,.5,t)+.88*ss(1.3,2.6,t)}
    L=sum(G[g]*k[g] for g in G)
    e=1-(1-min(1,t/4.5))**3; z=1.10-.10*e; W=1024/ (1024/w)/z  # ancho visto
    cw=w*.985/z; ch=cw*600/1024; cx,cy=w/2,h*.5+ (h-ch)*.0
    M=np.float32([[1024/cw,0,-(cx-cw/2)*1024/cw],[0,600/ch,-(cy-ch/2)*600/ch]]); F=cv2.warpAffine(L,M,(1024,600),flags=cv2.INTER_AREA if z<1.02 else cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE).clip(0)
    buf[...,:3]=F; out.pixels.foreach_set(buf[::-1].ravel()); out.save_render('/tmp/intro/fr/x.png',scene=sc)
    b=cv2.imread('/tmp/intro/fr/x.png').astype('f'); th=np.clip((b-150)*2.4,0,255); m=th.mean(2,keepdims=True); 
    sm=cv2.resize(th,(256,150),interpolation=cv2.INTER_AREA); o=1-b/255
    for r,q in((3,.5),(10,.6),(28,.45)):
        g=cv2.resize(cv2.GaussianBlur(sm,(0,0),r),(1024,600),interpolation=cv2.INTER_CUBIC); gm=g.mean(2,keepdims=True); g=np.clip(gm+(g-gm)*2.4,0,255)*q; o*=1-np.clip(g/255,0,1)
    f=(1-o)*255*shade+np.random.default_rng(i).normal(0,.8,(600,1024,1))
    f=f.clip(0,255).astype('uint8'); p.stdin.write(f.tobytes())
    if i in(10,24,37,48,N-1): cv2.imwrite(f'/tmp/intro/fr/k{i}.png',f)
p.stdin.close(); p.wait()
