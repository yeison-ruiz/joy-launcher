# Junta los clips en voz7.sonido (Opus: largo de 2 bytes + paquete) y voz7.lista
import json,glob,subprocess,struct,sys
sys.path.insert(0,'/tmp/voz'); import frases,hashlib
from concurrent.futures import ThreadPoolExecutor
A='/home/claude/joy-launcher/app/src/main/assets/'
def pk(f):
    d=subprocess.run(['ffmpeg','-v','error','-i',f,'-af','apad=pad_dur=0.06','-ar','48000','-ac','1','-c:a','libopus','-b:a','32k','-application','voip','-frame_duration','20','-f','ogg','-'],capture_output=True,check=True).stdout
    i=0;out=[];cur=b''
    while i<len(d):
        n=d[i+26]; seg=d[i+27:i+27+n]; j=i+27+n
        for s in seg:
            cur+=d[j:j+s]; j+=s
            if s<255: out.append(cur); cur=b''
        i=j
    return out[2:]
def samples(f):
    return int(round(float(subprocess.run(['ffprobe','-v','error','-show_entries','stream=duration','-of','csv=p=0',f],capture_output=True,text=True).stdout)*48000))
L=[];seen=set()
for k,d,t in frases.L:
    if (k,d) in seen: continue
    seen.add((k,d)); L.append((k,d,f"/tmp/voz/pk/{hashlib.sha1((k+'|'+d).encode()).hexdigest()[:16]}"))
import os
L=[x for x in L if os.path.exists(x[2]+'.json')]
with ThreadPoolExecutor(4) as e: R=list(e.map(lambda x:(pk(x[2]+'.wav'),samples(x[2]+'.wav')),L))
at=0;rows=[]
with open(A+'voz7.sonido','wb') as o:
    for (k,d,f),(p,n) in zip(L,R):
        b=b''.join(struct.pack('>H',len(q))+q for q in p); assert len(p)*960>=n+312,(k,len(p),n)
        o.write(b); rows.append(f'{k}|{d}|{at}|{len(b)}|{n}'); at+=len(b)
open(A+'voz7.lista','w').write('\n'.join(rows)+'\n'); print(len(rows),'clips',at//1024,'KB')
