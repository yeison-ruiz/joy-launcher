const {chromium}=require('playwright'),fs=require('fs');(async()=>{const b=await chromium.launch({executablePath:'/usr/bin/google-chrome',args:['--no-sandbox','--use-gl=swiftshader','--enable-webgl','--ignore-gpu-blocklist','--allow-file-access-from-files']});
const p=await b.newPage({viewport:{width:1100,height:760}});p.on('pageerror',e=>console.log('ERR',e.message));await p.goto('file:///tmp/sal/rec.html');
for(let k=0;k<3;k++){fs.mkdirSync('v'+k,{recursive:true});await p.evaluate(k=>API.tone(k),k);
for(let i=0;i<135;i++){const d=await p.evaluate(t=>{API.frame(t);return document.querySelector('canvas').toDataURL('image/jpeg',.95)},i/30);fs.writeFileSync(`v${k}/${String(i).padStart(3,'0')}.jpg`,Buffer.from(d.split(',')[1],'base64'))}}
await b.close()})()
