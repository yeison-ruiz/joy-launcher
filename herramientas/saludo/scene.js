(function(){var $=function(i){return document.getElementById(i)},cur=0,tm=[],t0=0,el=$('sjc'),T=window.THREE;
var D=[['Buenos días,','6:42 · Lunes','¿Vamos al trabajo?','18 min con trancón · 19°','#ffb27a','#5b4a86'],['Buenas tardes,','2:15 · Lunes','¿Vamos a la casa?','14 min · 26° · va a llover','#ff8a4a','#7a3f4a'],['Buenas noches,','8:30 · Lunes','¿Vamos a la casa?','11 min · vía libre · 17°','#5f9bff','#1d3f8a']];
var api=null;if(T)try{api=stage()}catch(e){console.log(e)}
function stage(){
var W=el.clientWidth||340,H=W*600/1024,r=new T.WebGLRenderer({antialias:true});r.setPixelRatio(Math.min(window.devicePixelRatio||1,2));r.setSize(W,H);r.outputEncoding=T.sRGBEncoding;r.toneMapping=T.ACESFilmicToneMapping;el.insertBefore(r.domElement,el.firstChild);
var s=new T.Scene(),cam=new T.PerspectiveCamera(26,W/H,.1,100),pm=new T.PMREMGenerator(r),car=null,mir=null,ms=[];s.fog=new T.Fog('#030407',9,20);s.background=new T.Color('#030407');
function env(a,b){var e=new T.Scene();e.background=new T.Color('#06080d');
[[0,5.5,2.6,9,.1,.7,9,'#ffffff'],[0,5.5,-2.6,9,.1,.7,9,'#ffffff'],[0,2.2,7,12,1.1,.1,2.6,a],[0,2.6,-7,12,1.6,.1,2.2,b],[-8,3.4,0,.1,.8,8,3.2,'#dfe8ff'],[8,2,0,.1,2,8,1.2,b]].forEach(function(q){var m=new T.Mesh(new T.BoxGeometry(q[3],q[4],q[5]),new T.MeshBasicMaterial({color:new T.Color(q[7]).convertSRGBToLinear().multiplyScalar(q[6])}));m.position.set(q[0],q[1],q[2]);e.add(m)});
return pm.fromScene(e,.015).texture}
function glow(c,w,h,x,y,z,o,flat){var k=document.createElement('canvas');k.width=k.height=128;var g=k.getContext('2d'),q=g.createRadialGradient(64,64,0,64,64,64);q.addColorStop(0,c);q.addColorStop(1,'rgba(0,0,0,0)');g.fillStyle=q;g.fillRect(0,0,128,128);
var m=new T.Mesh(new T.PlaneGeometry(w,h),new T.MeshBasicMaterial({map:new T.CanvasTexture(k),transparent:true,blending:T.AdditiveBlending,depthWrite:false,fog:false,opacity:0}));m.position.set(x,y,z);if(flat)m.rotation.x=-Math.PI/2;else m.rotation.y=-Math.PI/2;m.userData.o=o;s.add(m);return m}
var gl=[glow('rgba(255,40,60,1)',2.9,.75,-2.33,.86,0,.24),glow('rgba(255,40,60,1)',4.4,3.4,-3.0,.012,0,.30,1)],back=null;
var fl=new T.Mesh(new T.PlaneGeometry(60,60),new T.MeshBasicMaterial({color:'#04050a',transparent:true,opacity:.76}));fl.rotation.x=-Math.PI/2;fl.position.y=.004;s.add(fl);
var key=new T.DirectionalLight('#fff',.0);key.position.set(-5,6,4);s.add(key);var rim=new T.DirectionalLight('#fff',0);rim.position.set(3,4,-6);s.add(rim);
function tone(i){[car,mir,back].forEach(function(o){if(o)s.remove(o)});var ev=env(D[i][4],D[i][5]);car=buildCar(T,ev);mir=buildCar(T,ev);mir.scale.y=-1;s.add(car);s.add(mir);ms=[];[car,mir].forEach(function(o){o.traverse(function(m){if(m.isMesh&&ms.indexOf(m.material)<0){m.material.userData.e=m.material.envMapIntensity||0;m.material.userData.c=m.material.color.clone();ms.push(m.material)}})});
back=glow(D[i][5],22,8,9,1.5,-5.6,.75);rim.color.set(D[i][4])}
function ease(x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x)}
function frame(t){var a=ease((t-.15)/.6),b=ease((t-.7)/1.5),z=ease((t-3.9)/.8);
ms.forEach(function(m){if(m.isMeshBasicMaterial)m.color.copy(m.userData.c).multiplyScalar(a*1.25);else{m.envMapIntensity=m.userData.e*.98*b}});key.intensity=.16*b;rim.intensity=.55*b;gl.forEach(function(g){g.material.opacity=g.userData.o*a});back.material.opacity=.6*b;
var az=Math.PI-.50-.16*ease(t/4.4),d=7.9-.7*ease(t/4)+z*4;cam.position.set(Math.cos(az)*d,1.18+z*2.5,Math.sin(az)*d);cam.lookAt(-.1,.56,0);cam.setViewOffset(W,H,-W*.155*(1-z),-H*.055,W,H);r.render(s,cam)}
window.addEventListener('resize',function(){W=el.clientWidth;if(!W)return;H=W*600/1024;r.setSize(W,H);cam.aspect=W/H;cam.updateProjectionMatrix()});
return {tone:tone,frame:frame}}
var last=-1;function play(){var d=D[cur];$('sjh').textContent=d[0];$('sjt').textContent=d[1];$('sjq').textContent=d[2];$('sjm').textContent=d[3];
if(api&&last!==cur){api.tone(cur);last=cur}
var g=$('sjx');g.classList.remove('go','ride');void g.getBoundingClientRect();g.classList.add('go');t0=performance.now();tm.forEach(clearTimeout);
tm=[[0,'Prendes el carro: sale de una, sin internet'],[4400,'A los 4 segundos queda el mapa'],[6000,'Cogió el internet: te ofrece la ruta. Toca Vamos']].map(function(x){return setTimeout(function(){$('sjn').textContent=x[1]},x[0])});
document.querySelectorAll('#sj button').forEach(function(b){b.classList.toggle('on',b.dataset.m==cur)})}
document.querySelector('#sj .r').onclick=function(e){var b=e.target.closest('button');if(!b)return;if(b.dataset.m!='r')cur=+b.dataset.m;play()};
$('sjv').onclick=function(){tm.forEach(clearTimeout);$('sjx').classList.add('ride');$('sjn').textContent='Un toque y arranca la ruta'};
play();(function loop(){requestAnimationFrame(loop);var t=(performance.now()-t0)/1000;if(window.FZ!=null)t=window.FZ;if(api&&t<5.4)api.frame(t)})();
})();
