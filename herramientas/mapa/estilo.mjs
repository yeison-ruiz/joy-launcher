// Arma los dos estilos del mapa (noche y día). Uso: node estilo.mjs <carpeta assets/mapa>
import fs from 'fs'
const out=process.argv[2]
const W=(a,b,c,d)=>['interpolate',['exponential',1.6],['zoom'],12,a,15,b,17,c,19,d]
const cls=(...c)=>['match',['get','class'],c,true,false]
const minor=cls('minor','service','busway'),mid=cls('tertiary','secondary'),big=cls('primary','trunk'),mot=cls('motorway')
const nom=['coalesce',['get','name:es'],['get','name']]
const iconos=Object.keys(JSON.parse(fs.readFileSync(out+'/iconos.json'))).filter(k=>!/^(flecha|flecha_dia|trancon|lento|lluvia|aguacero)$/.test(k))
const KEY=['case',['in',['get','subclass'],['literal',iconos]],['get','subclass'],['in',['get','class'],['literal',iconos]],['get','class'],'x']
const vacio={type:'geojson',data:{type:'FeatureCollection',features:[]}}
const P={
 noche:{piso:'#333e72',verde:'#28636b',uso:'#3b477f',agua:'#1c3a78',rio:'#1f4288',borde:'#262f5a',sendero:'#5a659f',c1:'#7f88c3',c2:'#8c95cf',c3:'#a0a9de',c4:'#adb5ea',flecha:'flecha',calle:'#ffffff',barrio:'#bcc7ff',lugar:'#e4e8ff',ciudad:'#ffffff',halo:'#1d2550',vo:.7,bo:1,sombra:.6},
 dia:{piso:'#eceff5',verde:'#c4e3cd',uso:'#e2e6ef',agua:'#a3c9ee',rio:'#a3c9ee',borde:'#cbd2e0',sendero:'#c9cfdd',c1:'#ffffff',c2:'#ffffff',c3:'#ffeec0',c4:'#ffdc8f',flecha:'flecha_dia',calle:'#1f2533',barrio:'#4c5a86',lugar:'#3a4256',ciudad:'#1f2533',halo:'#ffffff',vo:.8,bo:1,sombra:.3}}
for(const[n,p]of Object.entries(P)){
 const halo={'text-halo-color':p.halo,'text-halo-width':1.5,'text-halo-blur':.4}
 const line=(id,f,color,w,extra={})=>({id,type:'line',source:'calles','source-layer':'transportation',filter:f,layout:{'line-cap':'round','line-join':'round'},paint:{'line-color':color,'line-width':w,...extra}})
 // La ruta es una carretera: sombra, canto, asfalto, el carril pintado (azul, o del color del trancón) y encima la textura.
 // De lejos no se alcanza a ver la textura: queda el asfalto con el carril de color.
 const via=(id,src,paint)=>({id,type:'line',source:src,layout:{'line-cap':'round','line-join':'round'},paint})
 const baja=(a,b,c)=>({'line-translate':['interpolate',['linear'],['zoom'],14,['literal',[0,a]],17,['literal',[0,b]],19,['literal',[0,c]]],'line-translate-anchor':'viewport'})
 const ANCHO=W(13,20,60,172)
 const carretera=[via('via-sombra','via',{'line-color':'#030612','line-width':W(17,28,80,226),'line-blur':W(4,8,22,60),'line-opacity':p.sombra,...baja(2,8,20)}),
  via('via-canto','via',{'line-color':'#5C6275','line-width':ANCHO,...baja(1,6,16)}),
  via('via-piso','via',{'line-color':'#2F3543','line-width':ANCHO}),
  via('via-carril','carril',{'line-color':['to-color',['get','k'],'#2F80FF'],'line-width':W(7,9.5,20.5,59)}),
  via('via-pinta','via',{'line-pattern':'carretera','line-width':ANCHO,'line-opacity':['interpolate',['linear'],['zoom'],14.6,0,15.4,1]})]
 // Nada se escribe encima de la ruta: un letrero invisible le aparta el puesto. Los semáforos y las cámaras sí salen
 const libre={id:'via-libre',type:'symbol',source:'via',minzoom:15.5,layout:{'symbol-placement':'line','symbol-spacing':34,'icon-image':'nada','icon-allow-overlap':true,'icon-padding':0}}
 const s={version:8,name:'Joy '+n,glyphs:'asset://mapa/letras/{fontstack}/{range}.pbf',sprite:'asset://mapa/iconos',
 sources:{calles:'__CALLES__',via:vacio,carril:vacio,destino:vacio,lugares:vacio,avisos:vacio,senales:vacio},
 layers:[{id:'piso',type:'background',paint:{'background-color':p.piso}},
 {id:'verde',type:'fill',source:'calles','source-layer':'landcover',filter:cls('grass','wood','farmland'),paint:{'fill-antialias':false,'fill-color':p.verde,'fill-opacity':['interpolate',['linear'],['zoom'],10,.35,15,p.vo]}},
 {id:'uso',type:'fill',source:'calles','source-layer':'landuse',filter:cls('commercial','retail','school','university','hospital','industrial','stadium'),paint:{'fill-antialias':false,'fill-color':p.uso}},
 {id:'parque',type:'fill',source:'calles','source-layer':'park',paint:{'fill-antialias':false,'fill-color':p.verde,'fill-opacity':.45}},
 {id:'agua',type:'fill',source:'calles','source-layer':'water',paint:{'fill-antialias':false,'fill-color':p.agua}},
 {id:'rio',type:'line',source:'calles','source-layer':'waterway',paint:{'line-color':p.rio,'line-width':W(1,2,4,8)}},
 line('b1',minor,p.borde,W(.8,5.5,21,68),{'line-opacity':['interpolate',['linear'],['zoom'],13,0,15,p.bo]}),line('b2',mid,p.borde,W(2,8.5,29,86)),line('b3',big,p.borde,W(4,12,38,106)),line('b4',mot,p.borde,W(4.5,13,39,108)),
 line('sendero',cls('path','track'),p.sendero,W(.3,1,2.2,5),{'line-dasharray':[2,2]}),
 line('c1',minor,p.c1,W(.4,3.8,17.5,60)),line('c2',mid,p.c2,W(1.2,6.5,25,77)),line('c3',big,p.c3,W(2.6,9.5,33,96)),line('c4',mot,p.c4,W(3,10,34,98)),
 {id:'sentido',type:'symbol',source:'calles','source-layer':'transportation',minzoom:16,filter:['all',['==',['get','oneway'],1],cls('minor','tertiary','secondary','primary','trunk')],layout:{'symbol-placement':'line','symbol-spacing':150,'icon-image':p.flecha,'icon-size':['interpolate',['linear'],['zoom'],16,.25,18,.42],'icon-rotation-alignment':'map','icon-pitch-alignment':'map'},paint:{'icon-opacity':.75}},
 ...carretera,
// Sin orden por letrero: ordenar obliga al motor a dibujar cada uno por aparte (10 veces mas trabajo). Los importantes van en su propia capa
 {id:'negocios-mas',type:'symbol',source:'calles','source-layer':'poi',minzoom:15.5,filter:['all',['has','name'],['>',['get','rank'],12],['<=',['get','rank'],30],['!=',KEY,'x']],layout:{'icon-image':KEY,'icon-size':.5,'text-field':nom,'text-font':['joy500'],'text-size':13,'text-anchor':'left','text-offset':[1.05,0],'text-max-width':8,'text-justify':'left','icon-padding':8,'text-padding':7},paint:{'text-color':p.lugar,...halo}},
 {id:'negocios',type:'symbol',source:'calles','source-layer':'poi',minzoom:15.5,filter:['all',['has','name'],['<=',['get','rank'],12],['!=',KEY,'x']],layout:{'icon-image':KEY,'icon-size':.5,'text-field':nom,'text-font':['joy500'],'text-size':13,'text-anchor':'left','text-offset':[1.05,0],'text-max-width':8,'text-justify':'left','icon-padding':8,'text-padding':7},paint:{'text-color':p.lugar,...halo}},
 {id:'nombres',type:'symbol',source:'calles','source-layer':'transportation_name',minzoom:12,filter:cls('minor','service','tertiary','secondary','primary','trunk','motorway'),layout:{'symbol-placement':'line','text-field':nom,'text-font':['joy600'],'text-size':['interpolate',['linear'],['zoom'],14,13,17,17,19,20],'text-pitch-alignment':'viewport','symbol-spacing':400,'text-max-angle':28,'text-padding':9},paint:{'text-color':p.calle,...halo}},
 {id:'barrios',type:'symbol',source:'calles','source-layer':'place',minzoom:11.5,filter:cls('suburb','quarter','neighbourhood','hamlet','village','town'),layout:{'text-field':nom,'text-font':['joy600'],'text-size':['interpolate',['linear'],['zoom'],13,15,17,21],'text-max-width':8,'text-padding':8},paint:{'text-color':p.barrio,...halo}},
 {id:'ciudades',type:'symbol',source:'calles','source-layer':'place',maxzoom:14,filter:cls('city'),layout:{'text-field':nom,'text-font':['joy600'],'text-size':24},paint:{'text-color':p.ciudad,...halo}},
 libre,
 {"id": "senales", "type": "symbol", "source": "senales", "minzoom": 15, "filter": ["!=", ["get", "i"], "via-c"], "layout": {"icon-image": ["get", "i"], "icon-anchor": "bottom", "icon-padding": 13, "icon-size": ["interpolate", ["linear"], ["zoom"], 15, 0.5, 17, 0.78, 19, 1.05]}},
 {"id": "camaras", "type": "symbol", "source": "senales", "minzoom": 11, "filter": ["==", ["get", "i"], "via-c"], "layout": {"icon-image": ["get", "i"], "icon-anchor": "bottom", "icon-allow-overlap": true, "icon-size": ["interpolate", ["linear"], ["zoom"], 11, 0.6, 16, 1]}},
 {id:'destino-halo',type:'circle',source:'destino',paint:{'circle-radius':16,'circle-color':'#ff4d5e','circle-opacity':.25}},
 {id:'destino',type:'circle',source:'destino',paint:{'circle-radius':8,'circle-color':'#ff4d5e','circle-stroke-color':'#ffffff','circle-stroke-width':3}},
 {id:'avisos',type:'symbol',source:'avisos',layout:{'icon-image':['get','i'],'icon-anchor':'bottom','icon-allow-overlap':true,'icon-padding':2,'icon-size':['interpolate',['linear'],['zoom'],11,.8,16,1]}},
 {id:'lugares',type:'circle',source:'lugares',paint:{'circle-radius':13,'circle-color':'#10141b','circle-stroke-color':'#6ee7b7','circle-stroke-width':2.5,'circle-pitch-alignment':'viewport'}},
 {id:'lugares-num',type:'symbol',source:'lugares',layout:{'text-field':['get','n'],'text-font':['joy600'],'text-size':13,'text-allow-overlap':true,'text-ignore-placement':true},paint:{'text-color':'#ffffff'}}]}
 fs.writeFileSync(`${out}/${n}.json`,JSON.stringify(s))}
