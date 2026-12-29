import base64,os,json,re,http.server,threading,functools
from playwright.sync_api import sync_playwright
from PIL import Image
import io
A='/home/claude/joy-launcher/app/src/main/assets/mapa';os.makedirs(A+'/carro',exist_ok=True)
H=type('H',(http.server.SimpleHTTPRequestHandler,),{'log_message':lambda *a:0})
sv=http.server.ThreadingHTTPServer(('127.0.0.1',8178),functools.partial(H,directory='/tmp/m3'));threading.Thread(target=sv.serve_forever,daemon=True).start()
cols={'COMER': '#E8894A', 'COMPRA': '#5AA0E6', 'SALUD': '#E2606B', 'VERDE': '#4FA88A', 'OTRO': '#8C97CF', 'SERV': '#D9A93B'}
IC=[('restaurant', 'restaurant', 'COMER'), ('fast_food', 'fast-food', 'COMER'), ('cafe', 'cafe', 'COMER'), ('bar', 'bar', 'COMER'), ('beer', 'beer', 'COMER'), ('ice_cream', 'ice-cream', 'COMER'), ('bakery', 'bakery', 'COMER'), ('shop', 'shop', 'COMPRA'), ('grocery', 'grocery', 'COMPRA'), ('clothing_store', 'clothing-store', 'COMPRA'), ('alcohol_shop', 'alcohol-shop', 'COMPRA'), ('hospital', 'hospital', 'SALUD'), ('pharmacy', 'pharmacy', 'SALUD'), ('doctors', 'doctor', 'SALUD'), ('clinic', 'hospital', 'SALUD'), ('dentist', 'dentist', 'SALUD'), ('park', 'park', 'VERDE'), ('stadium', 'stadium', 'VERDE'), ('pitch', 'soccer', 'VERDE'), ('garden', 'garden', 'VERDE'), ('bank', 'bank', 'SERV'), ('atm', 'bank', 'SERV'), ('fuel', 'fuel', 'SERV'), ('car', 'car-repair', 'SERV'), ('police', 'police', 'OTRO'), ('school', 'school', 'OTRO'), ('college', 'college', 'OTRO'), ('library', 'library', 'OTRO'), ('lodging', 'lodging', 'OTRO'), ('place_of_worship', 'place-of-worship', 'OTRO'), ('museum', 'museum', 'OTRO'), ('attraction', 'attraction', 'OTRO'), ('art_gallery', 'art-gallery', 'OTRO'), ('town_hall', 'town-hall', 'OTRO'), ('post', 'post', 'OTRO'), ('bus', 'bus', 'OTRO'), ('railway', 'rail', 'OTRO'), ('theatre', 'theatre', 'OTRO'), ('cinema', 'cinema', 'OTRO')]
with sync_playwright() as p:
    b=p.chromium.launch(args=['--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']);g=b.new_page()
    g.goto('http://127.0.0.1:8178/car.html');o=g.evaluate('go()')
    for k,v in o.items(): open(f'{A}/carro/{k}.webp','wb').write(base64.b64decode(v.split(',')[1]))
    for sc,suf in((1,''),(2,'@2x')):
        cell=44*sc;cw=10;items=[*[(k,i,cols[c]) for k,i,c in IC],('trancon','car','#E5404D'),('lento','car','#EE9A2C'),('lluvia','*2','#3F86D8'),('aguacero','*4','#2F62B8'),('flecha',None,'#2b3566'),('flecha_dia',None,'#8a93ab')]
        rows=-(-len(items)//cw);svg='';js={}
        for n,(k,i,c) in enumerate(items):
            x,y=n%cw*44,n//cw*44
            if i and i[0]=='*':
                gotas=''.join(f'<path d="M{gx} 27l-2.2 5" stroke="#fff" stroke-width="2.4" stroke-linecap="round"/>' for gx in((18,28) if i=='*2' else (14,20.5,27,33)))
                svg+=f'<g transform="translate({x} {y})"><circle cx="22" cy="22" r="21.5" fill="#1d2550"/><circle cx="22" cy="22" r="19" fill="{c}"/><path d="M15.5 24a5 5 0 0 1 .3-10a7 7 0 0 1 13.3 1.6a4.3 4.3 0 0 1 .2 8.4z" fill="#fff"/>{gotas}</g>'
            elif i:
                s=open(f'node_modules/@mapbox/maki/icons/{i}.svg').read();inner=re.sub(r'<\?xml.*?\?>|<!--.*?-->','',s,flags=re.S);inner=re.sub(r'<svg[^>]*>|</svg>','',inner)
                svg+=f'<g transform="translate({x+22} {y+22})"><circle r="21.5" fill="#1d2550"/><circle r="19" fill="{c}"/><g fill="#fff" transform="translate(-11.5 -11.5) scale(1.533)">{inner}</g></g>'
            else: svg+=f'<path transform="translate({x+2} {y+2})" d="M8 20H32M23 11L32 20L23 29" fill="none" stroke="{c}" stroke-width="4.5" stroke-linecap="round" stroke-linejoin="round"/>'
            js[k]=dict(x=n%cw*cell,y=n//cw*cell,width=cell,height=cell,pixelRatio=sc)
        g.set_viewport_size(dict(width=440*sc,height=rows*44*sc));g.set_content(f'<body style="margin:0;background:transparent"><svg width="{440*sc}" height="{rows*44*sc}" viewBox="0 0 440 {rows*44}">{svg}</svg>')
        g.screenshot(path=f'{A}/iconos{suf}.png',omit_background=True);json.dump(js,open(f'{A}/iconos{suf}.json','w'))
    b.close()
sh=Image.new('RGB',(288*6,288*2),'#8189c4')
for n,k in enumerate(['000','010','040','090','130','180','plano','220','270','300','340','350']):
    i=Image.open(f'{A}/carro/{k}.webp');sh.paste(i,(n%6*288,n//6*288),i)
sh.resize((864,288)).save('/tmp/m3/r.png')
