import sys,os,glob,re,difflib,unicodedata,hashlib,json,numpy as np,soundfile as sf
import frases,sherpa_onnx as s
k,n=int(sys.argv[1]),int(sys.argv[2])
d='d_sherpa-onnx-supertonic-3-tts-int8-2026-05-11/'
t=s.OfflineTts(s.OfflineTtsConfig(model=s.OfflineTtsModelConfig(supertonic=s.OfflineTtsSupertonicModelConfig(d+'duration_predictor.int8.onnx',d+'text_encoder.int8.onnx',d+'vector_estimator.int8.onnx',d+'vocoder.int8.onnx',d+'tts.json',d+'unicode_indexer.bin',d+'voice.bin'),num_threads=1)))
asr=s.OfflineRecognizer.from_whisper(*[glob.glob(f'w/*{q}.int8.onnx')[0] for q in('encoder','decoder')],tokens=glob.glob('w/*tokens.txt')[0],language='es',num_threads=1)
def lat(x):
    for p,r in((r'(?<=[cx])c(?=[eiéí])','s'),(r'(?<=s)c(?=[eiéí])',''),(r'c(?=[eiéí])','s'),('z','s')): x=re.sub(p,lambda m:r.upper() if m[0][0].isupper() else r,x,flags=re.I)
    return x
def plano(x):
    x=re.sub(r'(\d+)[,.](\d+)',r'\1 coma \2',x.lower()); x=re.sub(r'\d+',lambda g:' '+frases.num(int(g[0])%1000000)+' ',x); x=lat(x)
    x=''.join(c for c in unicodedata.normalize('NFD',x) if c.isalpha()); return x.replace('b','v').replace('h','').replace('y','i').replace('ll','i').replace('uno','un')
def trim(a):
    e=abs(a); w=np.convolve(e,np.ones(441)/441,'same'); i=np.where(w>.012*e.max())[0]; return a[max(0,i[0]-900):i[-1]+1800]
for j,(c,kind,txt) in enumerate(frases.L):
    if j%n!=k: continue
    f='pk/'+hashlib.sha1((c+'|'+kind).encode()).hexdigest()[:16]
    if os.path.exists(f+'.json'): continue
    best=None
    for z in range(5):
        g=s.GenerationConfig(); g.sid=4; g.num_steps=8; g.speed=1.0; g.extra={'lang':'es'}
        a=np.array(t.generate(lat(txt),g).samples)
        st=asr.create_stream(); st.accept_waveform(44100,np.concatenate([np.zeros(8000),a,np.zeros(8000)]).astype('float32')); asr.decode_stream(st); o=st.result.text
        r=difflib.SequenceMatcher(None,plano(txt),plano(o)).ratio(); x=trim(a); dur=len(x)/44100; esp=len(txt)*.062+.25
        r2=r-max(0,dur/esp-1.5)*.3-max(0,.55-dur/esp)*.5
        if best is None or r2>best[0]: best=(r2,r,o,x)
        if r2>=.93: break
    r2,r,o,x=best; act=x[abs(x)>.05*abs(x).max()]; x=x*min(.11/np.sqrt((act**2).mean()),.97/abs(x).max())
    sf.write(f+'.wav',x,44100,subtype='PCM_16'); json.dump([c,kind,txt,round(r2,3),o,round(len(x)/44100,2),z],open(f+'.json','w'),ensure_ascii=False)
