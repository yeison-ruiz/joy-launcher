import maplibregl from 'maplibre-gl'
import * as THREE from 'three'
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js'
const T='https://tiles.openfreemap.org', H=location.origin
const W=(a,b,c,d)=>['interpolate',['exponential',1.6],['zoom'],12,a,15,b,17,c,19,d]
const cls=(...c)=>['match',['get','class'],c,true,false]
const line=(id,f,color,w,extra={})=>({id,type:'line',source:'o','source-layer':'transportation',filter:f,layout:{'line-cap':'round','line-join':'round'},paint:{'line-color':color,'line-width':w,...extra}})
const minor=cls('minor','service','busway'),mid=cls('tertiary','secondary'),big=cls('primary','trunk'),mot=cls('motorway')
const nom=['coalesce',['get','name:es'],['get','name']], halo={'text-halo-color':'#1d2550','text-halo-width':1.5,'text-halo-blur':.4}
// clase del mapa -> [icono, color]
const COMER='#E8894A',COMPRA='#5AA0E6',SALUD='#E2606B',VERDE='#4FA88A',OTRO='#8C97CF',SERV='#D9A93B'
const IC={restaurant:['restaurant',COMER],fast_food:['fast-food',COMER],cafe:['cafe',COMER],bar:['bar',COMER],beer:['beer',COMER],ice_cream:['ice-cream',COMER],bakery:['bakery',COMER],shop:['shop',COMPRA],grocery:['grocery',COMPRA],clothing_store:['clothing-store',COMPRA],alcohol_shop:['alcohol-shop',COMPRA],hospital:['hospital',SALUD],pharmacy:['pharmacy',SALUD],doctors:['doctor',SALUD],clinic:['hospital',SALUD],dentist:['dentist',SALUD],park:['park',VERDE],stadium:['stadium',VERDE],pitch:['soccer',VERDE],garden:['garden',VERDE],bank:['bank',SERV],atm:['bank',SERV],fuel:['fuel',SERV],car:['car-repair',SERV],police:['police',OTRO],school:['school',OTRO],college:['college',OTRO],library:['library',OTRO],lodging:['lodging',OTRO],place_of_worship:['place-of-worship',OTRO],museum:['museum',OTRO],attraction:['attraction',OTRO],art_gallery:['art-gallery',OTRO],town_hall:['town-hall',OTRO],post:['post',OTRO],bus:['bus',OTRO],railway:['rail',OTRO],theatre:['theatre',OTRO],cinema:['cinema',OTRO]}
const KEY=['case',['in',['get','subclass'],['literal',Object.keys(IC)]],['get','subclass'],['in',['get','class'],['literal',Object.keys(IC)]],['get','class'],'x']
const style={version:8,glyphs:H+'/letras/{fontstack}/{range}.pbf',sources:{o:{type:'vector',url:T+'/planet'},ruta:{type:'geojson',data:{type:'FeatureCollection',features:[]}}},
 sky:{'sky-color':'#161e42','horizon-color':'#27325f','fog-color':'#27325f','fog-ground-blend':.7,'horizon-fog-blend':.7,'sky-horizon-blend':.8},
 layers:[{id:'bg',type:'background',paint:{'background-color':'#333e72'}},
 {id:'verde',type:'fill',source:'o','source-layer':'landcover',filter:cls('grass','wood','farmland'),paint:{'fill-color':'#28636b','fill-opacity':['interpolate',['linear'],['zoom'],10,.35,15,.7]}},
 {id:'uso',type:'fill',source:'o','source-layer':'landuse',filter:cls('commercial','retail','school','university','hospital','industrial','stadium'),paint:{'fill-color':'#3b477f'}},
 {id:'parque',type:'fill',source:'o','source-layer':'park',paint:{'fill-color':'#28636b','fill-opacity':.45}},
 {id:'agua',type:'fill',source:'o','source-layer':'water',paint:{'fill-color':'#1c3a78'}},
 {id:'rio',type:'line',source:'o','source-layer':'waterway',paint:{'line-color':'#1f4288','line-width':W(1,2,4,8)}},
 line('b1',minor,'#262f5a',W(.8,5.5,21,68),{'line-opacity':['interpolate',['linear'],['zoom'],13,0,15,1]}),line('b2',mid,'#262f5a',W(2,8.5,29,86)),line('b3',big,'#262f5a',W(4,12,38,106)),line('b4',mot,'#262f5a',W(4.5,13,39,108)),
 line('sendero',cls('path','track'),'#5a659f',W(.3,1,2.2,5),{'line-dasharray':[2,2]}),
 line('c1',minor,'#7f88c3',W(.4,3.8,17.5,60)),line('c2',mid,'#8c95cf',W(1.2,6.5,25,77)),line('c3',big,'#a0a9de',W(2.6,9.5,33,96)),line('c4',mot,'#adb5ea',W(3,10,34,98)),
 {id:'r1',type:'line',source:'ruta',layout:{'line-cap':'round','line-join':'round'},paint:{'line-color':'#4A97FF','line-width':W(5,8,22,64)}},
 {id:'sentido',type:'symbol',source:'o','source-layer':'transportation',minzoom:16,filter:['all',['==',['get','oneway'],1],cls('minor','tertiary','secondary','primary','trunk')],layout:{'symbol-placement':'line','symbol-spacing':150,'icon-image':'flecha','icon-size':['interpolate',['linear'],['zoom'],16,.5,18,.9],'icon-rotation-alignment':'map','icon-pitch-alignment':'map'},paint:{'icon-opacity':.75}},
 {id:'n',type:'symbol',source:'o','source-layer':'transportation_name',minzoom:12,filter:cls('minor','service','tertiary','secondary','primary','trunk','motorway'),layout:{'symbol-placement':'line','text-field':nom,'text-font':['Joy Fuerte'],'text-size':['interpolate',['linear'],['zoom'],14,13,17,17,19,20],'text-pitch-alignment':'viewport','symbol-spacing':420,'text-max-angle':28,'text-padding':9},paint:{'text-color':'#fff',...halo}},
 {id:'poi',type:'symbol',source:'o','source-layer':'poi',minzoom:15.5,filter:['all',['has','name'],['!=',KEY,'x']],layout:{'symbol-sort-key':['get','rank'],'icon-image':KEY,'icon-size':.5,'text-field':nom,'text-font':['Joy'],'text-size':13,'text-anchor':'left','text-offset':[1.05,0],'text-max-width':8,'text-justify':'left','icon-padding':4,'text-padding':4,'text-optional':false},paint:{'text-color':'#e4e8ff',...halo}},
 {id:'barrio',type:'symbol',source:'o','source-layer':'place',minzoom:11.5,filter:cls('suburb','quarter','neighbourhood','hamlet','village','town'),layout:{'symbol-sort-key':['get','rank'],'text-field':nom,'text-font':['Joy Fuerte'],'text-size':['interpolate',['linear'],['zoom'],13,15,17,21],'text-max-width':8,'text-padding':8},paint:{'text-color':'#bcc7ff',...halo}},
 {id:'ciudad',type:'symbol',source:'o','source-layer':'place',maxzoom:14,filter:cls('city'),layout:{'text-field':nom,'text-font':['Joy Fuerte'],'text-size':24},paint:{'text-color':'#fff',...halo}}]}
const rad=d=>d*Math.PI/180
const brg=(a,b)=>{const y=Math.sin(rad(b[0]-a[0]))*Math.cos(rad(b[1])),x=Math.cos(rad(a[1]))*Math.sin(rad(b[1]))-Math.sin(rad(a[1]))*Math.cos(rad(b[1]))*Math.cos(rad(b[0]-a[0]));return Math.atan2(y,x)*180/Math.PI}
const dist=(a,b)=>Math.hypot((b[0]-a[0])*110900,(b[1]-a[1])*110540)
function along(l,m){let i=0;while(i<l.length-2){const d=dist(l[i],l[i+1]);if(m<=d)break;m-=d;i++}const d=dist(l[i],l[i+1])||1,t=Math.min(1,m/d);return{p:[l[i][0]+(l[i+1][0]-l[i][0])*t,l[i][1]+(l[i+1][1]-l[i][1])*t],b:brg(l[i],l[i+1]),i}}
const cv=(w,h,f)=>{const c=document.createElement('canvas');c.width=w;c.height=h;const x=c.getContext('2d');f(x);return x.getImageData(0,0,w,h)}
async function iconos(map){
 map.addImage('flecha',cv(40,40,x=>{x.strokeStyle='#2b3566';x.lineWidth=4.5;x.lineCap=x.lineJoin='round';x.beginPath();x.moveTo(8,20);x.lineTo(32,20);x.moveTo(23,11);x.lineTo(32,20);x.lineTo(23,29);x.stroke()}),{pixelRatio:2})
 for(const[k,[ic,col]]of Object.entries(IC)){const r=await fetch(`${H}/node_modules/@mapbox/maki/icons/${ic}.svg`);if(!r.ok){console.log('sin icono',ic);continue}
  const s=(await r.text()).replace(/<svg /,'<svg fill="#fff" ').replace(/width="15"/,'width="60"').replace(/height="15"/,'height="60"');const im=new Image();im.src='data:image/svg+xml;charset=utf-8,'+encodeURIComponent(s);await im.decode()
  map.addImage(k,cv(88,88,x=>{x.fillStyle='#1d2550';x.beginPath();x.arc(44,44,43,0,7);x.fill();x.fillStyle=col;x.beginPath();x.arc(44,44,38,0,7);x.fill();x.drawImage(im,21,21,46,46)}),{pixelRatio:2})}}
let map
window.escena=async o=>{
 const r=await(await fetch(`https://router.project-osrm.org/route/v1/driving/${o.de};${o.a}?overview=full&geometries=geojson`)).json(), L=r.routes[0].geometry.coordinates, c=along(L,o.m)
 if(o.pitch)c.b=brg(c.p,along(L,o.m+22).p)
 map=new maplibregl.Map({container:'m',style,center:c.p,zoom:o.z,pitch:o.pitch,bearing:o.pitch?c.b:0,maxPitch:70,fadeDuration:0,attributionControl:false,canvasContextAttributes:{antialias:true,preserveDrawingBuffer:true}})
 const errs=[];map.on('error',e=>errs.push(String(e.error&&e.error.message).slice(0,160)))
 await new Promise(s=>map.once('load',s)); await iconos(map)
 if(o.pitch)map.jumpTo({center:c.p,padding:{top:innerHeight*.64,bottom:0,left:0,right:0}})
 if(o.ruta)map.getSource('ruta').setData({type:'Feature',properties:{},geometry:{type:'LineString',coordinates:[c.p,...L.slice(c.i+1)]}})
 const g=await new GLTFLoader().loadAsync('joy_sedan.glb'), scene=new THREE.Scene(), cam=new THREE.Camera(); let ren
 scene.add(new THREE.HemisphereLight(0xffffff,0x6570b0,2.1)); const s1=new THREE.DirectionalLight(0xffffff,2.1); s1.position.set(-200,260,120); scene.add(s1,g.scene)
 const mc=maplibregl.MercatorCoordinate.fromLngLat(c.p,0), k=mc.meterInMercatorCoordinateUnits()*o.carro
 map.addLayer({id:'carro',type:'custom',renderingMode:'3d',onAdd(m,gl){ren=new THREE.WebGLRenderer({canvas:m.getCanvas(),context:gl,antialias:true});ren.autoClear=false},
  render(gl,a){const M=new THREE.Matrix4().fromArray(a.defaultProjectionData.mainMatrix), l=new THREE.Matrix4().makeTranslation(mc.x,mc.y,mc.z).scale(new THREE.Vector3(k,-k,k)).multiply(new THREE.Matrix4().makeRotationX(Math.PI/2)).multiply(new THREE.Matrix4().makeRotationY(Math.PI-rad(c.b)));cam.projectionMatrix=M.multiply(l);ren.resetState();ren.clearDepth();ren.render(scene,cam)}})
 map.addImage('hueco',{width:60,height:84,data:new Uint8Array(60*84*4)})
 map.addSource('yo',{type:'geojson',data:{type:'Feature',properties:{},geometry:{type:'Point',coordinates:c.p}}})
 map.addLayer({id:'hueco',type:'symbol',source:'yo',layout:{'icon-image':'hueco','icon-allow-overlap':true,'icon-padding':0}})
 await new Promise(s=>{map.once('idle',s);setTimeout(s,40000);map.triggerRepaint()})
 const q=l=>[...new Set(map.queryRenderedFeatures({layers:[l]}).map(f=>f.properties.name))]
 return{errs:[...new Set(errs)].slice(0,5),pos:c.p,calles:q('n'),barrios:q('barrio'),poi:q('poi')}
}
