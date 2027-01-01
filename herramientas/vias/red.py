# De OpenStreetMap (Overpass) a la red de vías, los sitios y las señales que van dentro de Joy.  uso: red.py carpeta_datos carpeta_assets
import json,math,sys,collections,re,unicodedata
D,A=sys.argv[1],sys.argv[2]
def dist(a,b): return math.hypot((a[0]-b[0])*110540,(a[1]-b[1])*111320*math.cos(math.radians(a[0])))
W=json.load(open(D+'/w.json'))['elements']; P=json.load(open(D+'/p.json'))['elements']; R=json.load(open(D+'/r.json'))['elements']; N=json.load(open(D+'/n.json'))['elements']
RANK={'motorway':0,'trunk':0,'primary':1,'secondary':2,'tertiary':3,'unclassified':4,'residential':5,'living_street':6,'service':7}
VEL={'motorway':80,'trunk':62,'primary':44,'secondary':39,'tertiary':31,'unclassified':19,'residential':20,'living_street':12,'service':11}
malo={'track','dirt','earth','mud','ground','grass','sand'}
sem={e['id'] for e in P if e['type']=='node' and e['tags'].get('highway')=='traffic_signals'}
res={e['id'] for e in P if e['type']=='node' and 'traffic_calming' in e['tags']}
uso=collections.Counter()
for w in W:
    for n in w['nodes']: uso[n]+=1
    uso[w['nodes'][0]]+=1; uso[w['nodes'][-1]]+=1
def simp(Q,tol=2.5):
    if len(Q)<3: return Q
    a,b=Q[0],Q[-1]; kx=111320*math.cos(math.radians(a[0])); ux,uy=(b[1]-a[1])*kx,(b[0]-a[0])*110540; L=ux*ux+uy*uy; m=0;k=0
    for i in range(1,len(Q)-1):
        px,py=(Q[i][1]-a[1])*kx,(Q[i][0]-a[0])*110540; t=0 if L==0 else max(0,min(1,(px*ux+py*uy)/L)); d=math.hypot(px-t*ux,py-t*uy)
        if d>m: m,k=d,i
    return [a,b] if m<=tol else simp(Q[:k+1],tol)[:-1]+simp(Q[k:],tol)
E=[];pos={}
for w in W:
    t=w['tags']; h=t['highway']; link=h.endswith('_link'); base=h.replace('_link','')
    rb=t.get('junction') in('roundabout','circular'); ow=t.get('oneway'); uno=1 if ow in('yes','1','true') or rb or base=='motorway' else -1 if ow=='-1' else 0
    v=VEL[base]; mx=t.get('maxspeed','')
    if mx.isdigit() and 20<=int(mx)<=120: v=min(max(v,int(mx)*.8),int(mx)*.92) if int(mx)>=40 else min(v,int(mx)*.95) if base not in('trunk','primary') else max(int(mx)*.95,30)
    if link: v=min(v,35)
    if rb: v=min(v,25)
    if t.get('surface') in malo: v=min(v,18)
    nom=re.sub(r'\s+',' ',(t.get('name') or '')).strip()[:60]
    ns,g=w['nodes'],[(round(p['lat'],5),round(p['lon'],5)) for p in w['geometry']]
    if uno==-1: ns,g=ns[::-1],g[::-1]
    i=0
    for j in range(1,len(ns)):
        if uso[ns[j]]>1 or j==len(ns)-1:
            if ns[i]!=ns[j] or j-i>2:
                L=sum(dist(g[k],g[k+1]) for k in range(i,j)); mid=ns[i+1:j]
                ex=7*sum(n in sem for n in mid)+3.5*((ns[i] in sem)+(ns[j] in sem))+2*sum(n in res for n in mid+[ns[j]])
                pos[ns[i]]=g[i];pos[ns[j]]=g[j]
                cortes=[(i,j)] if ns[i]!=ns[j] else [(i,(i+j)//2),((i+j)//2,j)]      # un lazo se parte en dos
                for a,b in cortes:
                    pos[ns[a]]=g[a];pos[ns[b]]=g[b]; E.append([ns[a],ns[b],abs(uno),RANK[base],link,rb,max(5,min(120,round(v))),min(60,round(ex/len(cortes))),nom,simp(g[a:b+1]),w['id']])
            i=j
# solo la red grande: pedazos sueltos no llevan a ninguna parte
pa={}
def f(x):
    while pa.setdefault(x,x)!=x: pa[x]=pa[pa[x]]; x=pa[x]
    return x
for e in E: pa[f(e[0])]=f(e[1])
G=collections.Counter(f(e[0]) for e in E); top=G.most_common(1)[0][0]; E=[e for e in E if f(e[0])==top]
ids=sorted({x for e in E for x in e[:2]},key=lambda n:(int(pos[n][0]*50),pos[n][1],pos[n][0])); ix={n:i for i,n in enumerate(ids)}
E.sort(key=lambda e:(ix[e[0]],ix[e[1]]))
noms=[n for n,_ in collections.Counter(e[8] for e in E).most_common()]; 
if '' in noms: noms.remove('')
noms=['']+noms; nx={n:i for i,n in enumerate(noms)}
B=bytearray()
def u(x):
    while x>127: B.append(x&127|128); x>>=7
    B.append(x)
def z(x): u(x*2 if x>=0 else -x*2-1)
# restricciones por esquina
porw=collections.defaultdict(list)
for k,e in enumerate(E): porw[e[10]].append(k)
T=[]
for r in R:
    t=r['tags']; k=t.get('restriction') or t.get('restriction:motorcar') or ''
    if 'motorcar' in t.get('except','') or not k.startswith(('no_','only_')): continue
    m={q:[x for x in r['members'] if x['role']==q] for q in('from','via','to')}
    if len(m['via'])!=1 or m['via'][0]['type']!='node' or not m['from'] or not m['to'] or m['via'][0]['ref'] not in ix: continue
    v=m['via'][0]['ref']; 
    for a in m['from']:
        for b in m['to']:
            for x in porw[a['ref']]:
                for y in porw[b['ref']]:
                    if v in E[x][:2] and v in E[y][:2] and (x!=y or 'u_turn' in k): T.append((x,ix[v],y,int(k.startswith('only_'))))
T=sorted(set(T))
u(len(noms)); 
for n in noms: b=n.encode(); u(len(b)); B.extend(b)
u(len(ids)); a=o=0
for n in ids: x,y=round(pos[n][0]*1e5),round(pos[n][1]*1e5); z(x-a); z(y-o); a,o=x,y
u(len(E)); l=0
for e in E:
    i,j=ix[e[0]],ix[e[1]]; u(i-l); l=i; z(j-i); B.append(e[2]|e[4]<<1|e[5]<<2|e[3]<<3); B.append(e[6]); B.append(e[7]); u(nx[e[8]])
    Q=[(round(p*1e5),round(q*1e5)) for p,q in e[9]]; u(len(Q)-2); p=Q[0]
    for q in Q[1:-1]: z(q[0]-p[0]); z(q[1]-p[1]); p=q
u(len(T)); l=0
for x,v,y,k in T: u(x-l); l=x; u(v); u(y); B.append(k)
open(A+'/vias.red','wb').write(B)
import zlib; print('red',len(ids),'esquinas',len(E),'tramos',sum(len(e[9]) for e in E),'puntos',len(noms),'nombres',len(T),'prohibiciones',len(B)//1024,'KB, comprimida',len(zlib.compress(bytes(B),9))//1024)
# señales: un cruce tiene varios semáforos; se dibuja uno
def juntar(L,r):
    o=[]
    for p in L:
        for c in o:
            if dist(c[0],p)<r: c[1].append(p); c[0]=(sum(q[0] for q in c[1])/len(c[1]),sum(q[1] for q in c[1])/len(c[1])); break
        else: o.append([p,[p]])
    return [c[0] for c in o]
pt=lambda e:(e.get('lat') or e['center']['lat'],e.get('lon') or e['center']['lon'])
S=juntar([pt(e) for e in P if e['tags'].get('highway')=='traffic_signals'],38)
bach={'hump','bump','table','cushion','yes','mini_bumps','rumble_strip'}
H=juntar([pt(e) for e in P if e['tags'].get('traffic_calming') in bach],9); K=juntar([pt(e) for e in P if e['tags'].get('traffic_calming')=='dip'],9)
open(A+'/senales.txt','w').write(''.join(f'{k}|{a:.5f}|{b:.5f}\n' for k,L in(('s',S),('r',H),('b',K)) for a,b in L)); print('señales',len(S),len(H),len(K))
# sitios
CAT={'fuel':'bomba','restaurant':'restaurante','fast_food':'comida rápida','cafe':'café','bar':'bar','pub':'bar','bank':'banco','atm':'cajero','hospital':'hospital','clinic':'clínica','doctors':'consultorio','pharmacy':'farmacia','police':'policía','school':'colegio','college':'colegio','university':'universidad','parking':'parqueadero','place_of_worship':'iglesia','hotel':'hotel','hostel':'hotel','guest_house':'hotel','motel':'motel','supermarket':'supermercado','convenience':'tienda','bakery':'panadería','car_repair':'taller','tyres':'llantería','car_parts':'repuestos','motorcycle':'motos','mall':'centro comercial','park':'parque','stadium':'estadio','sports_centre':'cancha','pitch':'cancha','attraction':'sitio turístico','museum':'museo','viewpoint':'mirador','theme_park':'parque','bus_station':'terminal','aerodrome':'aeropuerto','car_wash':'lavadero','veterinary':'veterinaria','ice_cream':'heladería','townhall':'alcaldía','dentist':'odontología','gym':'gimnasio','fitness_centre':'gimnasio','chalet':'finca','camp_site':'camping','cinema':'cine','marketplace':'plaza de mercado','hardware':'ferretería','hairdresser':'peluquería','clothes':'ropa','city':'ciudad','town':'pueblo','village':'pueblo','hamlet':'vereda','suburb':'barrio','neighbourhood':'barrio','quarter':'barrio','locality':'sector','residential':'conjunto'}
pueblo=[(e['tags']['name'],pt(e)) for e in N if e['tags'].get('place') in('city','town')]
o={}
for e in N:
    t=e['tags']; n=re.sub(r'[|\n\r]+',' ',t['name']).strip()
    if not 2<=len(n)<=60: continue
    k=next((CAT[t[x]] for x in('amenity','shop','tourism','leisure','place','healthcare','aeroway','landuse') if t.get(x) in CAT),''); a,b=pt(e); m=min(pueblo,key=lambda p:dist(p[1],(a,b)))
    q=(n.lower(),round(a,3),round(b,3))
    if q not in o: o[q]=f"{n}|{k}|{a:.5f}|{b:.5f}|{m[0] if dist(m[1],(a,b))<15000 and k not in('ciudad','pueblo') else ''}\n"
# los que el mapa no tiene con su nombre conocido (ubicados por su parqueadero, sus flotas y su caserío)
for n,k,a,b,m in(('Parque Nacional del Café','parque',4.53972,-75.77394,'Montenegro'),('Terminal de Transportes de Pereira','terminal',4.80200,-75.69360,'Pereira'),('Valle de Cocora','sitio turístico',4.63757,-75.48746,'Salento')): o[n]=f"{n}|{k}|{a:.5f}|{b:.5f}|{m}\n"
open(A+'/sitios.txt','w').writelines(sorted(o.values())); print('sitios',len(o),sum(map(len,o.values()))//1024,'KB')
