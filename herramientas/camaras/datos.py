# Arma camaras.txt (ANSV, cámaras autorizadas que están operando) y limites.txt (OpenStreetMap, Quindío y Risaralda)
# Entrada: sast.json de fotodeteccion.ansv.gov.co/data, mon.json y max.json (Overpass), osm.txt (cámaras de OSM)
import json,math,sys
T=sys.argv[1]; A=sys.argv[2]
def D(a,b,c,e): return math.hypot((a-c)*110540,(b-e)*111320*math.cos(math.radians(a)))
def B(a,b,c,e): return (math.degrees(math.atan2((e-b)*math.cos(math.radians(a)),c-a))+360)%360
osm=[]
for l in open(T+'/osm.txt',errors='ignore'):
    if 'Z CAM ' in l:
        p=l.split('Z CAM ')[1].split(' ',2)
        if 'no se ha instalado' not in p[2]: osm.append((float(p[0]),float(p[1])))
out=[]
for s in json.load(open(T+'/sast.json'))['results']:
    for u in s['ubicaciones']:
        a,b,e=u['latitud'],u['longitud'],u['estado_operacion']
        if not(-4.3<a<13.5 and -79.1<b<-66.8 or 12<a<13.6 and b<-81): continue
        # Autorizada pero sin operar: solo si alguien ya la vio puesta
        if not(e in('Operando','Prorrogada','Vigente') or e=='Autorizada instalar' and any(D(a,b,*o)<120 for o in osm)): continue
        v=str(u['velocidad_maxima_permitida']); inf=' '.join(map(str,u['lista_infracciones'])); v=v if v.isdigit() and 20<=int(v)<=120 and ('C29' in inf or not inf) else ''
        lados=[]
        for x in u['senales']:
            if x['latitud'] and 90<D(a,b,x['latitud'],x['longitud'])<900:
                g=B(a,b,x['latitud'],x['longitud'])
                if all(min(abs(g-h),360-abs(g-h))>40 for h in lados): lados.append(g)
        out.append(f"{a:.5f}|{b:.5f}|{v}|{','.join(str(round(g)) for g in lados)}")
out=sorted(set(out))
# La de Montenegro (km 6, sector Gasoducto): la pone la Alcaldía y no está en la lista nacional. Sin punto exacto: va el tramo de 60
for e in json.load(open(T+'/mon.json'))['elements']:
    g=e.get('geometry') or []
    if g and abs(g[0]['lat']-4.5406818)<1e-6 and e['tags'].get('maxspeed')=='60': out.append('zona|60|'+' '.join(f"{p['lat']:.5f},{p['lon']:.5f}" for p in g))
open(A+'/camaras.txt','w').write('\n'.join(out)+'\n')
def simp(P,tol=4):
    if len(P)<3: return P
    a,b=P[0],P[-1]; kx=111320*math.cos(math.radians(a[0])); ux,uy=(b[1]-a[1])*kx,(b[0]-a[0])*110540; L=ux*ux+uy*uy; m=0;k=0
    for i in range(1,len(P)-1):
        px,py=(P[i][1]-a[1])*kx,(P[i][0]-a[0])*110540; t=0 if L==0 else max(0,min(1,(px*ux+py*uy)/L)); d=math.hypot(px-t*ux,py-t*uy)
        if d>m: m,k=d,i
    return [a,b] if m<=tol else simp(P[:k+1],tol)[:-1]+simp(P[k:],tol)
n=0;rows=[]
for v,h,o,P in json.load(open(T+'/max.json')):
    if not v.isdigit() or not 20<=int(v)<=120: continue
    P=simp([tuple(p) for p in P]); n+=len(P); I=[(round(a*1e5),round(b*1e5)) for a,b in P]
    rows.append(v+' '+' '.join(f"{x-(I[i-1][0] if i else 0)},{y-(I[i-1][1] if i else 0)}" for i,(x,y) in enumerate(I)))
open(A+'/limites.txt','w').write('\n'.join(rows)+'\n'); print(len(out),'camaras',sum('zona' in x for x in out),'zona',len(rows),'tramos',n,'puntos')
