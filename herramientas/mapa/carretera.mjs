// Pinta el piso de la ruta (asfalto, sardinel, rayas y flechas) para noche y día.
// Uso: node carretera.mjs <carpeta assets/mapa>   (necesita playwright-core y Chrome)
// El carril de la mitad va transparente: por ahí se ve el color de la ruta o del trancón.
import fs from 'fs'
import {createRequire} from 'module'
const {chromium}=createRequire(process.cwd()+'/')('playwright-core')
const out=process.argv[2]
const pinta=dia=>{
 const V=2,W1=160,H=96,g=document.createElement('canvas');g.width=W1*V;g.height=H*V;const x=g.getContext('2d');x.scale(V,V)
 let sd=11;const rnd=()=>(sd=sd*16807%2147483647)/2147483647
 const pint='#F6F2E6'
 x.fillStyle='#2B303C';x.fillRect(0,0,W1,H)
 // Grano suave: con mucho contraste la vía titila a lo lejos cuando el carro anda
 for(let i=0;i<W1*H*.5;i++){const v=rnd();x.fillStyle=v<.5?'rgba(0,0,0,.14)':v<.92?'rgba(190,200,225,.07)':'rgba(230,236,255,.14)';const q=.5+rnd()*.6;x.fillRect(rnd()*W1,rnd()*H,q,q)}
 const huella=(c,r,a)=>{const l=x.createLinearGradient(0,c-4,0,c+4);l.addColorStop(0,`rgba(${r},0)`);l.addColorStop(.5,`rgba(${r},${a})`);l.addColorStop(1,`rgba(${r},0)`);x.fillStyle=l;x.fillRect(0,c-4,W1,8)}
 for(const c of [18,28,68,78])huella(c,'8,10,18',.38)
 const tonos=dia?['#C9CCD6','#A3A8B8','#6B7188']:['#F3F0E8','#CFCFD6','#8D92A3']
 const sardinel=(y,arriba)=>{const l=x.createLinearGradient(0,y,0,y+6);(arriba?tonos:tonos.slice().reverse()).forEach((k,i)=>l.addColorStop(i/2,k));x.fillStyle=l;x.fillRect(0,y,W1,6);x.fillStyle='rgba(40,46,66,.55)';for(let i=0;i<W1;i+=16)x.fillRect(i,y,.9,6)}
 const sombra=(y,arriba)=>{const l=x.createLinearGradient(0,y,0,y+5);l.addColorStop(arriba?0:1,'rgba(4,6,14,.55)');l.addColorStop(arriba?1:0,'rgba(4,6,14,0)');x.fillStyle=l;x.fillRect(0,y,W1,5)}
 sardinel(0,true);sardinel(H-6,false);sombra(6,true);sombra(H-11,false)
 x.fillStyle=pint;x.fillRect(0,10.5,W1,1.8);x.fillRect(0,H-12.3,W1,1.8)
 x.clearRect(0,33,W1,30)
 for(const c of [41,55])huella(c,'5,14,50',.2)
 for(let i=0;i<1100;i++){x.fillStyle=i%2?'rgba(255,255,255,.09)':'rgba(5,14,50,.11)';x.fillRect(rnd()*W1,33+rnd()*29,.7,.7)}
 x.fillStyle=pint;for(const i of [6,46,86,126]){x.fillRect(i,31.4,24,2.6);x.fillRect(i,62,24,2.6)}
 x.translate(80,48);x.scale(1.15,1.15);x.beginPath();x.moveTo(-26,-2.2);x.lineTo(4,-2.2);x.lineTo(4,-8);x.lineTo(26,0);x.lineTo(4,8);x.lineTo(4,2.2);x.lineTo(-26,2.2);x.closePath();x.fill()
 return g.toDataURL('image/png')}
const b=await chromium.launch({executablePath:process.env.CHROME||'/usr/bin/google-chrome',args:['--no-sandbox']}),p=await b.newPage()
for(const[n,d]of[['noche',false],['dia',true]])fs.writeFileSync(`${out}/carretera_${n}.png`,Buffer.from((await p.evaluate(pinta,d)).split(',')[1],'base64'))
await b.close()
