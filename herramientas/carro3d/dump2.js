const {chromium}=require('playwright');(async()=>{const b=await chromium.launch({executablePath:'/usr/bin/google-chrome',args:['--use-gl=swiftshader','--enable-webgl','--ignore-gpu-blocklist','--allow-file-access-from-files','--no-sandbox']});
const p=await b.newPage();p.on('pageerror',e=>console.log('ERR',e.message));await p.goto('file:///tmp/car/e.html');await p.waitForTimeout(1500);
const d=await p.evaluate(()=>{const g={};CAR.updateMatrixWorld(true);CAR.traverse(m=>{if(!m.isMesh)return;const c=m.material.color.getHexString();const nm=(CAR.userData.nm.find(x=>x[0]===m.material)||[0,'c_'+c+(m.material.isMeshBasicMaterial?'_luz':'')])[1];
const q=m.geometry.clone().applyMatrix4(m.matrixWorld);const o=g[nm]||(g[nm]={col:[m.material.color.r,m.material.color.g,m.material.color.b],parts:[]});
o.parts.push({p:Array.from(q.attributes.position.array),n:Array.from(q.attributes.normal.array),i:q.index?Array.from(q.index.array):null,t:m.geometry.type})});return g});
require('fs').writeFileSync('car.json',JSON.stringify(d));await b.close()})()
