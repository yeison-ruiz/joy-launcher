import {chromium} from 'playwright'; import http from 'http'; import fs from 'fs'
const sv=http.createServer((q,r)=>{const f='.'+decodeURIComponent(q.url.split('?')[0]);if(!fs.existsSync(f)){r.writeHead(f.endsWith('.pbf')?204:404);return r.end()}r.writeHead(200,{'content-type':f.endsWith('html')?'text/html':f.endsWith('js')?'text/javascript':f.endsWith('css')?'text/css':'application/octet-stream'});r.end(fs.readFileSync(f))}).listen(8123)
const b=await chromium.launch({args:['--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']})
const E=JSON.parse(fs.readFileSync('escenas.json'))
for(const[n,o]of Object.entries(E)){const p=await b.newPage({viewport:{width:1024,height:600},deviceScaleFactor:1.5});p.on('pageerror',e=>console.log('ERR',String(e).slice(0,300)));p.on('console',m=>{if(m.type()!='warning')console.log('CON',m.text().slice(0,160))})
 await p.goto('http://localhost:8123/vista.html');try{console.log('INFO',n,JSON.stringify(await p.evaluate(o=>window.escena(o),o)))}catch(e){console.log('FALLA',n,String(e).slice(0,400))}
 const j=(await p.screenshot({type:'jpeg',quality:86})).toString('base64');for(let i=0;i<j.length;i+=3000)console.log('SHOT:'+n+':'+j.slice(i,i+3000));await p.close()}
await b.close();sv.close()
