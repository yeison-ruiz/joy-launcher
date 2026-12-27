import re
s=open('car3.js').read()
def R(a,b,n=None):
    global s
    assert a in s,a[:80]; s=s.replace(a,b)
R("for(var i=0;i<=16;i++){var a=i/16*Math.PI/2;col.push","for(var i=0;i<=11;i++){var a=i/11*Math.PI/2;col.push")
R("for(var i=0;i<=18;i++){var a=i/18*Math.PI;col.push","for(var i=0;i<=12;i++){var a=i/12*Math.PI;col.push")
R("for(i=1;i<16;i++)col.push([XF-RA+(XR+RA-XF+RA)*i/16,0])","for(i=1;i<6;i++)col.push([XF-RA+(XR+RA-XF+RA)*i/6,0])")
R("for(i=0;i<=16;i++){a=(1-i/16)*Math.PI/2;","for(i=0;i<=11;i++){a=(1-i/11)*Math.PI/2;")
R("grid(paint,col.length-1,22,","grid(paint,col.length-1,11,")
s=s.replace("grid(well,24,1","grid(well,10,1")
R("for(i=0;i<=56;i++){var u=i/56;xs","for(i=0;i<=36;i++){var u=i/36;xs"); R("grid(paint,56,16,","grid(paint,36,9,")
R("grid(blk,30,1","grid(blk,12,1")
R("for(i=0;i<=40;i++)cx.push(1.36-3.34*i/40)","for(i=0;i<=24;i++)cx.push(1.36-3.34*i/24)")
R("grid(paint,40,25,function(u,v,i){return cab(cx[i],v)})","var vs=[0,.2,.4,.6,.66,.72,.86,1];grid(paint,24,7,function(u,v,i,j){return cab(cx[i],vs[j])})")
R("grid(m,n,10,function(u,v){var p=cab","grid(m,Math.round(n*.62),4,function(u,v){var p=cab")
R("grid(m,26,6,","grid(m,14,2,"); R("grid(m,n||14,4,","grid(m,Math.max(2,Math.round((n||14)*.5)),1,")
R("n||P.length*2,r,5)","Math.max(3,Math.round((n||P.length*2)*.5)),r*1.1,3)")
R("grid(blk,20,2,","grid(blk,7,1,"); R("(.1,16,10)","(.1,9,6)"); R("(.1,14,8)","(.1,9,6)"); R(",36),m)",",18),m)"); R(".03,16),rimB",".03,8),rimB")
R("return G}","G.userData.nm=[[paint,'pintura'],[glass,'vidrio'],[blk,'negro'],[well,'hueco'],[tire,'llanta'],[rimS,'rin'],[rimB,'rin_negro'],[gray,'gris'],[white,'luz_blanca'],[red,'luz_roja'],[yel,'placa'],[blue,'freno']];return G}")
s=s.replace("var a=i/12*Math.PI;col.push([X+RA*Math.cos(a)","var a=i/12*Math.PI;col.push([X+RA*Math.cos(a)")
open('carlite.js','w').write(s)
t=open('shell.html').read().replace("/*FN*/",s).replace('https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js','node_modules/three/build/three.min.js').replace("s.add(car);","s.add(car);window.CAR=car;",1)
open('e.html','w').write(t)
g=open('glb.py').read()
i=g.index("for k,o in d.items():"); j=g.index("# sombra pintada")
props='''props={'pintura':(.35,0),'vidrio':(.12,.2),'negro':(.55,0),'hueco':(1,0),'llanta':(.95,0),'rin':(.35,.3),'rin_negro':(.5,.2),'gris':(.6,.1),'placa':(.6,0),'freno':(.5,0),'luz_blanca':(1,0),'luz_roja':(1,0)}
col={'pintura':(.80,.82,.85),'rin':(.70,.74,.80),'vidrio':(.012,.02,.035),'negro':(.006,.007,.009),'llanta':(.01,.01,.012)}
'''
new='''for k,o in d.items():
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
'''
g=g[:i]+new+g[j:]
a=g.index("props={"); b=g.index("ROT="); g=g[:a]+props+g[b:]
g=g.replace("doubleSided=nm in('vidrio',)","doubleSided=nm in('hueco','rin','rin_negro','llanta','gris')")
g=g.replace("*.98*s","*1.0*s").replace("*2.2*(1+","*2.3*(1+")
open('glb2.py','w').write(g)
