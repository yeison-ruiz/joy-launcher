import json,struct,numpy as np
d=json.load(open('car.json'))
props={'pintura':(.35,0),'vidrio':(.12,.2),'negro':(.55,0),'hueco':(1,0),'llanta':(.95,0),'rin':(.35,.3),'rin_negro':(.5,.2),'gris':(.6,.1),'placa':(.6,0),'freno':(.5,0),'luz_blanca':(1,0),'luz_roja':(1,0)}
col={'pintura':(.80,.82,.85),'rin':(.70,.74,.80),'vidrio':(.012,.02,.035),'negro':(.006,.007,.009),'llanta':(.01,.01,.012)}
ROT=np.array([[0,0,-1],[0,1,0],[1,0,0]],float)
prims=[];tot=0
def add(name,P,N,I,c,rough,metal,emis,alpha=1):
    global tot
    # une vertices repetidos
    key=np.round(np.hstack([P,N]),3); u,inv=np.unique(key,axis=0,return_inverse=True); inv=inv.reshape(-1)
    I=inv[I].reshape(-1,3); I=I[(I[:,0]!=I[:,1])&(I[:,1]!=I[:,2])&(I[:,0]!=I[:,2])]
    P,N=u[:,:3],u[:,3:].copy()
    ar=np.cross(P[I[:,1]]-P[I[:,0]],P[I[:,2]]-P[I[:,0]]); keep=np.linalg.norm(ar,axis=1)>1e-8; I=I[keep]; ar=ar[keep]
    bad=np.linalg.norm(N,axis=1)<.5
    for t,f in zip(I,ar):
        for v in t:
            if bad[v]: N[v]+=f/np.linalg.norm(f)
    N[np.linalg.norm(N,axis=1)<1e-3]=[0,1,0]
    us=np.unique(I); mp=np.full(len(P),-1); mp[us]=np.arange(len(us)); P,N,I=P[us],N[us],mp[I]
    N=N/np.maximum(np.linalg.norm(N,axis=1,keepdims=True),1e-6)
    tot+=len(I); prims.append((name,P.astype('<f4'),N.astype('<f4'),I.astype('<u2').ravel(),c,rough,metal,emis,alpha)); assert len(P)<65535
for k,o in d.items():
    Ps,Ns,Is,off=[],[],[],0
    for q in o['parts']:
        P=np.array(q['p']).reshape(-1,3);N=np.array(q['n']).reshape(-1,3);I=np.array(q['i'] if q['i'] else range(len(P))).reshape(-1,3)
        f=np.cross(P[I[:,1]]-P[I[:,0]],P[I[:,2]]-P[I[:,0]])
        if (f*N[I[:,0]]).sum()<0: I=I[:,::-1]; f=-f
        if q['t']=='BufferGeometry' and k in('pintura','vidrio','negro','luz_blanca','luz_roja','placa'):
            c=np.array([np.clip(P[:,0].mean(),-1.2,1.2),.45,0])      # hacia afuera del carro
            if (f*(P[I].mean(1)-c)).sum()<0: N=-N; I=I[:,::-1]
        Ps.append(P);Ns.append(N);Is.append(I+off);off+=len(P)
    P=np.vstack(Ps);N=np.vstack(Ns)
    if k=='pintura':        # une las dos mitades sin raya en el centro
        g={}
        for a,key in enumerate(map(tuple,np.round(P,3))): g.setdefault(key,[]).append(a)
        M_=N.copy()
        for v in g.values():
            for a in v: M_[a]=sum(N[b] for b in v if N[a]@N[b]>.75)
        N=M_/np.linalg.norm(M_,axis=1,keepdims=True)
    I=np.vstack(Is).ravel();luz=k.startswith('luz');r,m=props[k]
    add(k,P@ROT.T,N@ROT.T,I,col.get(k,o['col']),r,m,o['col'] if luz else None)
# sombra pintada bajo el carro (mucho mas barata que calcularla): 3 capas suaves
for g,(a,h) in enumerate([(.16,.012),(.2,.016),(.26,.02)]):
    s=[1.22,1.1,.98][g]; n=28; P=[[0,h,0]];
    for t in range(n):
        an=2*np.pi*t/n; f=lambda v:np.sign(v)*abs(v)**.55
        P.append([f(np.cos(an))*1.0*s,h,f(np.sin(an))*2.3*(1+(s-1)*.6)])
    I=[[0,1+(t+1)%n,1+t] for t in range(n)]
    P=np.array(P);add('sombra%d'%g,P,np.tile([0,1,0],(len(P),1)).astype(float),np.array(I).ravel(),(0,0,.01),1,0,None,a)
buf=b'';acc=[];bv=[];mats=[];pr=[]
def push(arr,target,ct,ty,mm):
    global buf
    while len(buf)%4: buf+=b'\0'
    bv.append(dict(buffer=0,byteOffset=len(buf),byteLength=arr.nbytes,target=target));buf+=arr.tobytes()
    a=dict(bufferView=len(bv)-1,componentType=ct,count=len(arr),type=ty)
    if mm:a.update(min=arr.min(0).tolist(),max=arr.max(0).tolist())
    acc.append(a);return len(acc)-1
for nm,P,N,I,c,r,m,e,al in prims:
    mt=dict(name=nm,doubleSided=nm in('hueco','rin','rin_negro','llanta','gris'),pbrMetallicRoughness=dict(baseColorFactor=[*map(float,c),al],roughnessFactor=r,metallicFactor=m))
    if e: mt['emissiveFactor']=list(map(float,e))
    if al<1: mt['alphaMode']='BLEND'
    mats.append(mt)
    pr.append(dict(attributes=dict(POSITION=push(P,34962,5126,'VEC3',1),NORMAL=push(N,34962,5126,'VEC3',0)),indices=push(I,34963,5123,'SCALAR',0),material=len(mats)-1))
while len(buf)%4: buf+=b'\0'
nodes=[dict(mesh=0,name='sedan')]
g=dict(asset=dict(version='2.0',generator='Joy'),scene=0,scenes=[dict(nodes=[0])],nodes=nodes,meshes=[dict(name='sedan',primitives=pr)],materials=mats,accessors=acc,bufferViews=bv,buffers=[dict(byteLength=len(buf))])
js=json.dumps(g,separators=(',',':')).encode();js+=b' '*(-len(js)%4)
out=b'glTF'+struct.pack('<II',2,12+8+len(js)+8+len(buf))+struct.pack('<I',len(js))+b'JSON'+js+struct.pack('<I',len(buf))+b'BIN\0'+buf
import os;os.makedirs('/home/claude/joy-launcher/app/src/main/assets',exist_ok=True)
open('/home/claude/joy-launcher/app/src/main/assets/joy_sedan.glb','wb').write(out);open('sedan.glb','wb').write(out)
print(len(out)//1024,'KB',tot,'triangulos',len(prims),'materiales');A=np.vstack([p[1] for p in prims]);print(A.min(0),A.max(0))
for p in prims:print(p[0],len(p[3])//3)
