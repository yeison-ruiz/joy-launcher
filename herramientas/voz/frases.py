import re,unicodedata
U="cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciséis diecisiete dieciocho diecinueve veinte veintiuno veintidós veintitrés veinticuatro veinticinco veintiséis veintisiete veintiocho veintinueve".split()
D=",,,treinta,cuarenta,cincuenta,sesenta,setenta,ochenta,noventa".split(','); H=",ciento,doscientos,trescientos,cuatrocientos,quinientos,seiscientos,setecientos,ochocientos,novecientos".split(',')
def num(n):
    if n<30: return U[n]
    if n<100: return D[n//10]+(' y '+U[n%10] if n%10 else '')
    if n==100: return 'cien'
    if n<1000: return H[n//100]+(' '+num(n%100) if n%100 else '')
    return ('mil' if n//1000==1 else corto(num(n//1000))+' mil')+(' '+num(n%1000) if n%1000 else '')
def corto(s): return s[:-9]+'veintiún' if s.endswith('veintiuno') else s[:-1] if s.endswith('uno') else s
def clave(s): return re.sub(r'\s+',' ',re.sub(r'[^\wáéíóúüñ ]',' ',s.lower())).strip()
def metros(): return sorted(set(list(range(10,210,10))+list(range(50,1000,50))+list(range(100,1000,100))))
def kms():
    o=['un kilómetro','un kilómetro y medio']
    for k in range(2,10): o+=[num(k)+' kilómetros',num(k)+' kilómetros y medio']
    return o+[corto(num(k))+' kilómetros' for k in list(range(10,61))+list(range(70,301,10))]
L=[]   # (texto, tipo) m=va seguido de algo, f=cierra
def m(*a): L.extend((x,'m') for x in a)
def f(*a): L.extend((x,'f') for x in a)
# giros
lado=['derecha','izquierda']; orden=['primera','segunda','tercera','cuarta','quinta','sexta']
heads=[x for s in lado for x in(f'Gira a la {s}',f'Gira levemente a la {s}',f'Gira cerrado a la {s}',f'Mantente a la {s}',f'Toma la salida a la {s}',f'Tu destino está a la {s}')]
heads+=[f'En la rotonda, toma la {o} salida' for o in orden]+['En la rotonda, continúa','Entra a la rotonda','Sal de la rotonda','Da la vuelta en u','Toma la salida','Incorpórate a la vía','Sigue derecho','Continúa','Arranca','Llegaste a tu destino']
f(*[h+'.' for h in heads]); m(*[h+',' for h in heads if 'destino' not in h])
SUF={'A':'a','B':'be','C':'ce','D':'de','E':'este','F':'efe','G':'ge','H':'hache','N':'norte','BIS':'bis','ESTE':'este','NORTE':'norte','OESTE':'oeste','AN':'a norte','BN':'be norte','CN':'ce norte','AA':'a a'}
def calle(t):
    w=re.match(r'(?i)(calle|carrera|diagonal|transversal) (\d+) ?([A-Za-z]*)((?: [A-Za-z]+)*)$',t)
    if not w: return None
    o=[w[1].capitalize(),num(int(w[2]))]
    for s in ([w[3]] if w[3] else [])+w[4].split():
        if s.upper() not in SUF: return None
        o.append(SUF[s.upper()])
    return ' '.join(o)
vias=set()
for l in open('/tmp/nom.txt'):
    c=calle(re.sub(r'^\s*\d+ ','',l.strip()))
    if c: vias.add(c)
vias|={f'Calle {num(n)}' for n in range(1,106)}|{f'Carrera {num(n)}' for n in range(1,61)}
av=[('Autopista del Café',),('Avenida de las Américas',),('Avenida Simón Bolívar',),('Avenida Bolívar',),('Avenida Centenario',),('Avenida del Ferrocarril',),('Avenida treinta de Agosto',),('Variante Romelia El Pollo',),('Variante Chagualá',),('Variante Condina',),('Avenida del Río',),('Avenida Ancízar López',),('Avenida diecinueve de Enero',),('Avenida de la Independencia',),('Avenida Colón',),('Avenida Guillermo León Valencia',),('Avenida Circunvalar',),('Avenida San Mateo',),('Avenida de Occidente',),('Avenida Belalcázar',),('Avenida Juan B. Gutiérrez',),('Avenida El Edén',),('Avenida Paralela',),('Avenida Santander',),('Variante Cartago',),('Avenida Montecarlo',),('Avenida Santa Mónica',),('Avenida diecinueve norte',),('Avenida del Arriero',),('Avenida Tigreros',),('Avenida Los Colibríes',),('Avenida la Pradera',),('Avenida Sur',),('Avenida treinta de Noviembre',),('Avenida Las Palmas',),('Avenida Cisneros',),('Avenida Los Camellos',),('Avenida Guaduales',),('Vía La Línea',),('Avenida los dos mil quinientos',)]
vias|={a[0] for a in av}
f(*[f'por la {v}.' for v in sorted(vias)])
pueblos='Armenia Salento Filandia Quimbaya Montenegro Circasia Calarcá Pijao Buenavista Córdoba Génova Pereira Dosquebradas Marsella Santuario Apía Quinchía Cartago Alcalá Ulloa Caicedonia Sevilla Zarzal Manizales Chinchiná Cali Bogotá Medellín Ibagué Cajamarca Buga Tuluá Cerritos Barcelona'.split()+['La Tebaida','Santa Rosa de Cabal','Belén de Umbría','La Virginia','La Línea','El Caimo','Pueblo Tapao','el aeropuerto','el centro','La Paila']
f(*[f'hacia {p}.' for p in pueblos])
# distancias
m(*[f'En {num(x)} metros,' for x in metros()]); f(*[f'{num(x)} metros.' for x in metros()])
m(*[f'En {k},' for k in kms()]); f(*[f'{k}.' for k in kms()])
# tiempos
f(*['un minuto.']+[corto(num(n))+' minutos.' for n in range(2,61)]+['una hora.']+[num(n)+' horas.' for n in range(2,13)])
m('Te faltan','Son','Está a','Queda a','El más cerca está a','Encontré una ruta más rápida, te ahorras','Hay más tráfico adelante, llegarías más tarde, unos')
m(*['Llegas a la una']+[f'Llegas a las {num(h)}' for h in range(2,13)])
f(*['en punto.','y cuarto.','y media.']+[('y '+num(n))+'.' for n in range(1,60) if n not in(15,30)],'de la mañana.','de la tarde.','de la noche.')
f(*[f'En unos {corto(num(n))} minutos puede estar lloviendo en el camino.' for n in range(5,65,5)],*[f'Ojo, en unos {corto(num(n))} minutos puede haber un aguacero en el camino.' for n in range(5,65,5)],'Ve con calma.','Ve con cuidado.')
f(*[f'Encontré {num(n)}.' for n in range(2,21)],'Encontré uno.')
f(*[f'Ojo, el límite es {num(n)}.' for n in range(20,130,10)],*[f'Ojo, trancón adelante en {num(n)} metros.' for n in range(50,1000,50)],'Ojo, trancón adelante en un kilómetro.')
t='un buen rato|una hora y media|más de una hora|'+'|'.join(f'{num(h)} horas|{num(h)} horas y media' for h in range(2,11))
f(*[f'Llevas {x} manejando{y}.' for x in t.split('|') for y in('',' sin descansar')],'¿Paramos a descansar un momento?','¿Paramos por un tinto?')
# cámaras
m('Ojo, cámara de fotomultas'); f('Ojo, cámara de fotomultas.','Ojo, zona de fotomultas.',*[f'El límite es {num(n)}.' for n in range(20,130,10)])
f('Listo, guardé la cámara.','Te aviso la próxima vez.','Listo, quité esa cámara.','No tengo cámaras cerca de aquí.','Descargando el mapa de Quindío y Risaralda.','Te aviso cuando termine.','Quindío y Risaralda ya están guardados.','Listo:','Quindío y Risaralda guardados sin internet.')
f('Ojo, batea adelante.','Policía acostado adelante.','Listo, guardé el policía acostado.','Listo, quité ese policía acostado.','No tengo policías acostados cerca de aquí.')
# frases fijas
FIJAS='''Recalculando ruta|Listo|Ruta lista|Destino alcanzado|Excelente manejo|Llegamos|Viaje completado|Buen viaje|Listo, ruta más rápida|Vamos para la casa|Vamos para el trabajo|Listo, cancelé la ruta|No te entendí|Curva cerrada a la derecha|Curva cerrada a la izquierda|Curva muy cerrada a la derecha|Curva muy cerrada a la izquierda|Bájale|Vienen varias curvas cerradas|¿Qué hacemos hoy?|¿Vamos a la casa?|¿Para dónde vamos?|Queda a un minuto|Buenos días, Yeison|Buenas tardes, Yeison|Buenas noches, Yeison|Hola, Yeison|Buenos días|Buenas tardes|Buenas noches|Listo para salir|Qué bueno verte|Hola Yeison, así sueno|A ver|¿A cuál vamos?|Primero conecta Spotify, es una sola vez|No hay ninguna ruta activa|Ahora no hay una ruta más rápida|Listo, te llevo por la ruta más rápida|Todavía no tengo tu ubicación, espera que el GPS la encuentre|Todavía no tengo tu ubicación|No pude buscar lugares, revisa la conexión|No tienes mensajes nuevos|No tengo ningún mensaje para responder|Ese mensaje no se puede responder desde aquí|No pude enviar la respuesta|Listo, no respondo|En este equipo no puedo guardar mapas|Descargando el mapa de tu ruta|Descargando el mapa de tu zona|Te aviso cuando termine|Primero pon una ruta y luego dime, descarga el mapa de la ruta|Ya tienes la última versión|Hay una versión nueva|Toca Actualizar|No pude pensar en eso ahora|Listo, dime otra vez a dónde|Si quieres otra, escógela en la lista|Si es ese, tócalo en la lista|Sin conexión con la inteligencia artificial|Todavía no hay internet|Instala Spotify en esta pantalla y entra con tu cuenta|Spotify sigue dormido en esta pantalla|Toca abrir en Spotify para despertarlo|Todavía no han cargado tus Me gusta|Listo, vamos para allá|Vamos a la más cercana|Solo encontré uno|No encontré eso cerca de aquí|No encontré esa música|No encontré esa aplicación|Ese lugar todavía no está guardado|Cuando estés allá, di, guarda aquí|Listo, quedó guardado|Cuando quieras, me dices que te lleve|¿Qué le respondo?|Listo, ya le respondí|Di, oye Joy, cámbiala|Sigue derecho hasta tu destino|Listo, mapa guardado'''
f(*[x if x[-1] in '?' else x+'.' for x in FIJAS.split('|')])
src=open('/home/claude/joy-launcher/app/src/main/java/com/yeison/joylauncher/data/Towns.kt').read()
def palabras(x):
    x=re.sub(r'(?<=\d)\.(?=\d{3})','',x); return re.sub(r'\d+',lambda g:corto(num(int(g[0]))) if re.match(r'\s+(metros|veces|años)',x[g.end():]) else num(int(g[0])),x)
cuentos=[q for q in re.findall(r'"((?:[^"\\]|\\.)*)"',src) if len(q)>40 and q[0].isupper() and '$' not in q and '%' not in q]
for c in cuentos:
    for s in re.split(r'(?<=[.!?;:])\s+',palabras(c)): f(s)
vis={};
for t,k in L: vis.setdefault((clave(t),k),t)
L=[(c,k,t) for (c,k),t in vis.items()]
if __name__=='__main__':
    print(len(L),sum(len(t) for _,_,t in L)*.066,'s aprox',len(cuentos),'cuentos'); print([t for _,_,t in L if re.search(r'\d',t)]); print(sorted(vias)[:12])
