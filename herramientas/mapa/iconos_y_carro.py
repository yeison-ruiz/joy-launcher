import base64,os,json,re,http.server,threading,functools
from playwright.sync_api import sync_playwright
from PIL import Image
import io
A='/home/claude/joy-launcher/app/src/main/assets/mapa';os.makedirs(A+'/carro',exist_ok=True)
H=type('H',(http.server.SimpleHTTPRequestHandler,),{'log_message':lambda *a:0})
sv=http.server.ThreadingHTTPServer(('127.0.0.1',8178),functools.partial(H,directory='/tmp/m3'));threading.Thread(target=sv.serve_forever,daemon=True).start()
src=open('/home/claude/joy-launcher/herramientas/mapa/vista.js').read()
cols=dict(re.findall(r"(COMER|COMPRA|SALUD|VERDE|OTRO|SERV)='(#\w+)'",src))
IC=re.findall(r"(\w+):\['([\w-]+)',(\w+)\]",src[src.index('const IC='):src.index('const KEY')])
with sync_playwright() as p:
    b=p.chromium.launch(args=['--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']);g=b.new_page()
    g.goto('http://127.0.0.1:8178/car.html');o=g.evaluate('go()')
    for k,v in o.items(): open(f'{A}/carro/{k}.webp','wb').write(base64.b64decode(v.split(',')[1]))
    for sc,suf in((1,''),(2,'@2x')):
        cell=44*sc;cw=10;items=[*[(k,i,cols[c]) for k,i,c in IC],('flecha',None,'#2b3566'),('flecha_dia',None,'#8a93ab')]
        rows=-(-len(items)//cw);svg='';js={}
        for n,(k,i,c) in enumerate(items):
            x,y=n%cw*44,n//cw*44
            if i:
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
