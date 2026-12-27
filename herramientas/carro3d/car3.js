function buildCar(T,env){
var G=new T.Group(),V=function(x,y,z){return new T.Vector3(x,y,z)};
function K(c){return new T.Color(c).convertSRGBToLinear()}
function M(c,r,m,o){return new T.MeshStandardMaterial(Object.assign({color:K(c),roughness:r,metalness:m||0,envMap:env,envMapIntensity:.8,side:T.DoubleSide},o||{}))}
var paint=new T.MeshPhysicalMaterial({color:K('#eceff3'),roughness:.34,clearcoat:1,clearcoatRoughness:.05,envMap:env,envMapIntensity:.72,side:T.DoubleSide}),
glass=M('#0a0f16',.07,.5,{envMapIntensity:1}),blk=M('#0d0f12',.45),well=M('#050607',1,0,{envMapIntensity:0}),tire=M('#141519',.9,0,{envMapIntensity:.25}),
rimS=M('#d5dae1',.28,.6),rimB=M('#1b1e24',.4,.5),gray=M('#7d8590',.6,.2),
white=new T.MeshBasicMaterial({color:K('#ffffff')}),red=new T.MeshBasicMaterial({color:K('#ff2233')}),dred=M('#5c0712',.2,.1),yel=M('#f4c21f',.6),blue=M('#1d63ff',.4);
/* curva suave por puntos (x de mayor a menor) */
function smooth(t,x){var n=t.length;if(x>=t[0][0])return t[0][1];if(x<=t[n-1][0])return t[n-1][1];for(var i=0;x<t[i+1][0];i++);
var g=function(j){return t[Math.max(0,Math.min(n-1,j))]},a=g(i),b=g(i+1),h=b[0]-a[0],s=function(j){var p=g(j-1),q=g(j+1);return (q[1]-p[1])/((q[0]-p[0])||1)},k=(x-a[0])/h,k2=k*k,k3=k2*k;
return (2*k3-3*k2+1)*a[1]+(k3-2*k2+k)*h*s(i)+(3*k2-2*k3)*b[1]+(k3-k2)*h*s(i+1)}
function grid(m,A,B,f,mir){[1,mir===0?0:-1].forEach(function(s){if(!s)return;var p=[],q=[];for(var i=0;i<=A;i++)for(var j=0;j<=B;j++){var v=f(i/A,j/B,i,j);p.push(v[0],v[1],v[2]*s)}
for(i=0;i<A;i++)for(j=0;j<B;j++){var a=i*(B+1)+j,b=a+B+1;s>0?q.push(a,a+1,b,b,a+1,b+1):q.push(a,b,a+1,b,b+1,a+1)}
var g=new T.BufferGeometry();g.setAttribute('position',new T.Float32BufferAttribute(p,3));g.setIndex(q);g.computeVertexNormals();var o=new T.Mesh(g,m);o.castShadow=o.receiveShadow=true;G.add(o)})}
function tube(m,P,r,n,mir){[1,mir===0?0:-1].forEach(function(s){if(!s)return;var o=new T.Mesh(new T.TubeGeometry(new T.CatmullRomCurve3(P.map(function(p){return V(p[0],p[1],p[2]*s)})),n||P.length*2,r,5),m);G.add(o)})}
/* ---- carroceria ---- */
var XF=1.48,XR=-1.44,RA=.425,YW=.365,F0=1.25,FL=1.02,R0=-1.4,RL=.83;
var SH=[[2.27,.672],[2.2,.69],[2.08,.728],[1.9,.785],[1.5,.85],[.9,.862],[0,.868],[-.8,.89],[-1.45,.935],[-1.95,.965],[-2.23,.965]];
function yS(x){return smooth(SH,x)}
function plan(x){var w=.90+.022*Math.cos((x-.05)*2.15);if(x>F0)return w*Math.pow(Math.max(0,1-Math.pow((x-F0)/FL,3.2)),1/2.5);if(x<R0)return w*Math.pow(Math.max(0,1-Math.pow((R0-x)/RL,3.1)),1/2.6);return w}
var PR=[[1,.90],[.95,.945],[.86,.985],[.8,1],[.76,.99],[.55,.955],[.38,.94],[.22,.965],[.12,.985],[.05,.97],[0,.93]];
function dw(x,y){return Math.min(Math.hypot(x-XF,y-YW),Math.hypot(x-XR,y-YW))}
/* punto de la piel: x de planta, altura y, separacion o */
function skin(x,y,o){var t=(y-.19)/(yS(x)-.19),z=plan(x)*smooth(PR,t),d=dw(x,y);z+=.028*Math.exp(-Math.pow((d-RA)/.075,2))*(x>F0+.9||x<R0-.7?0:1);
var e=Math.max(0,(x-1.6)/.65),r=Math.max(0,(-1.68-x)/.55),X=x;
X-=e*e*(y>.5?.55*Math.pow(y-.5,1.5)*1.6:.5*Math.pow(.5-y,2));X+=r*r*(y>.86?.1*(y-.86):y<.6?.25*Math.pow(.6-y,1.6):.02);
return [X,y,z+(o||0)*(plan(x)>.3?1:.2)]}
function nose(a,y,o){var c=Math.cos(a),x=F0+(FL+(o||0))*Math.pow(Math.max(c,1e-4),2/2.5),s=skin(Math.min(x,F0+FL-1e-4),y);return [s[0]+(o||0)*2*c,y,a<.001?0:s[2]+(o||0)*Math.sin(a)]}
function tail(a,y,o){var c=Math.cos(a),x=R0-RL*Math.pow(Math.max(c,1e-4),2/2.8),s=skin(Math.max(x,R0-RL+1e-4),y);return [s[0]-(o||0)*2*c,y,a<.001?0:s[2]+(o||0)*Math.sin(a)]}
var col=[];for(var i=0;i<=16;i++){var a=i/16*Math.PI/2;col.push([F0+FL*Math.pow(Math.max(Math.cos(a),0),2/2.5),0])}
col=col.filter(function(c){return c[0]>XF+RA+.02});
function arch(X){col.push([X+RA,0]);for(var i=0;i<=18;i++){var a=i/18*Math.PI;col.push([X+RA*Math.cos(a),YW+RA*Math.sin(a)])}col.push([X-RA,0])}
arch(XF);for(i=1;i<16;i++)col.push([XF-RA+(XR+RA-XF+RA)*i/16,0]);arch(XR);
var tl=[];for(i=0;i<=16;i++){a=(1-i/16)*Math.PI/2;var x=R0-RL*Math.pow(Math.max(Math.cos(a),0),2/2.8);if(x<XR-RA-.02)tl.push([x,0])}col=col.concat(tl);
grid(paint,col.length-1,22,function(u,v,i){var c=col[i],b=c[1]||.19,h=yS(c[0]);return skin(c[0],b+(h-b)*v)});
[XF,XR].forEach(function(X){grid(well,24,1,function(u,v){var a=u*Math.PI,s=skin(X+RA*Math.cos(a),YW+RA*Math.sin(a));return v?[s[0],s[1],.5]:s});
grid(well,24,1,function(u,v){var a=u*Math.PI;return v?[X,YW,.55]:[X+RA*Math.cos(a),YW+RA*Math.sin(a),.55]});});
/* capo, baul y hombro */
var DK=[[2.27,.0],[2.0,.02],[1.5,.035],[.9,.03],[-1,.03],[-1.6,.02],[-2.2,.004]];
var xs=[];for(i=0;i<=56;i++){var u=i/56;xs.push(u<.25?F0+FL*Math.pow(Math.cos(u*4*Math.PI/2),2/2.5):u>.75?R0-RL*Math.pow(Math.max(0,Math.sin((u-.75)*4*Math.PI/2)),2/2.8):F0+(R0-F0)*(u-.25)*2)}
grid(paint,56,16,function(u,v,i){var x=xs[i],h=yS(x),s=skin(x,h),k=1-v,z=s[2]*k;
var cr=x>.8?.014*Math.exp(-Math.pow((k-.62)/.09,2))*Math.min(1,(2.15-x)*2):0;return [s[0]+(x>1.5?.05*(x-1.5)*(1-k*k)*Math.max(0,Math.min(1,(2.24-x)*5)):0),h+smooth(DK,x)*(1-Math.pow(k,2.4))+cr,z]});
grid(blk,30,1,function(u,v){var x=1.85-3.8*u,s=skin(x,.19);return [s[0],.19,v?0:s[2]]});
/* ---- cabina ---- */
var RF=[[1.36,.875],[1.1,.965],[.75,1.095],[.4,1.205],[.05,1.28],[-.3,1.312],[-.65,1.3],[-1.0,1.245],[-1.35,1.16],[-1.7,1.058],[-1.98,.972]];
function yR(x){return smooth(RF,x)}
function cz(y){return .79-.235*Math.pow(Math.max(0,(y-.88)/.5),1.25)}
function bend(x,z){return x+(x>.0?-.24*z*z*Math.min(1,x/.4):x<-.8?.2*z*z*Math.min(1,(-.8-x)/.4):0)}
function cab(x,v){var h=yR(x),k=cz(h),b=yS(x)-.02;/* v: 0 centro, .6 orilla techo, 1 cintura */
if(v<.6){var t=v/.6,z=k*.93*t;return [bend(x,z),h-.028*t*t,z]}
if(v<.72){t=(v-.6)/.12;var a=t*Math.PI/2*.8;z=k*.93+k*.07*Math.sin(a)/Math.sin(1.257);return [bend(x,z),h-.028-.034*(1-Math.cos(a)),z]}
t=(v-.72)/.28;var y0=h-.052,y=y0+(Math.min(b,y0)-y0)*t;z=k+(cz(y)-k)*t;return [bend(x,z),y,z]}
var cx=[];for(i=0;i<=40;i++)cx.push(1.36-3.34*i/40);
grid(paint,40,25,function(u,v,i){return cab(cx[i],v)});
function pane(m,x0,x1,v1,n,o){grid(m,n,10,function(u,v){var p=cab(x0+(x1-x0)*u,v*v1);return [p[0],p[1]+o,p[2]]})}
pane(blk,1.34,.12,.6,18,.004);pane(glass,1.31,.16,.575,18,.008);pane(blk,-.70,-1.95,.6,18,.004);pane(glass,-.74,-1.90,.565,18,.008);
/* vidrios laterales */
function top(x){var h=yR(x);return h-.082}
function side(x,y,o){return [bend(x,cz(y)),y,cz(y)+o]}
function win(m,x0,x1,e,o){grid(m,26,6,function(u,v){var x=x0+(x1-x0)*u,l=yS(x)+.028-e,h=Math.max(l,top(x)+e);return side(x,l+(h-l)*v,o)})}
win(blk,1.08,-1.72,.016,.007);win(glass,1.0,-.30,0,.012);win(glass,-.33,-1.62,0,.012);
/* ---- detalles pegados a la piel ---- */
function patch(m,f,a0,a1,lo,hi,o,n,mir){grid(m,n||14,4,function(u,v){var a=a0+(a1-a0)*u,l=lo(u),h=hi(u);return f(a,l+(h-l)*v,o)},mir)}
function c(v){return function(){return v}}function L(a,b){return function(u){return a+(b-a)*u}}
/* frente: barra de luz delgada, sin parrilla */
patch(blk,nose,0,1.0,L(.560,.615),L(.628,.70),.006,24);
tube(white,[0,.2,.4,.6,.72,.84,.95].map(function(a,i){return nose(a,.601+(i<4?i*.002:.006+(i-3)*.016),.016)}),.0125,34);
[.62,.735,.85].forEach(function(a){patch(white,nose,a,a+.075,c(.578+(a-.62)*.16),c(.596+(a-.62)*.17),.012,3)});
patch(blk,nose,0,.70,c(.235),L(.37,.34),.006,18);tube(gray,[0,.2,.4,.6,.66].map(function(a){return nose(a,.30,.012)}),.006,14);
patch(blk,nose,.77,.86,L(.27,.29),L(.46,.48),.006,5);tube(white,[nose(.835,.33,.012),nose(.838,.39,.012),nose(.842,.45,.012)],.008,6);
patch(blk,nose,0,.92,c(.195),c(.222),.035,20);
patch(blk,nose,0,.28,c(.405),c(.505),.012,8);patch(yel,nose,0,.258,c(.415),c(.495),.018,8);
/* atras: barra roja de lado a lado y difusor limpio */
patch(blk,tail,0,1.30,L(.815,.835),L(.89,.905),.006,24);
tube(red,[0,.2,.4,.6,.8,1,1.12,1.24].map(function(a,i){return tail(a,.862+i*.0022,.016)}),.0135,34);
[.66,.80,.94].forEach(function(a){patch(red,tail,a,a+.09,c(.832),c(.846),.013,3)});
patch(blk,tail,0,1.0,c(.205),L(.41,.35),.008,18);[.12,.3,.5,.7].forEach(function(a){tube(gray,[tail(a,.215,.022),tail(a,.33,.022)],.006,4)});
tube(red,[tail(0,.372,.014),tail(.12,.372,.014)],.008,4);
patch(blk,tail,0,.27,c(.50),c(.62),.008,8);patch(yel,tail,0,.245,c(.512),c(.608),.014,8);
/* puertas */
[[.93,.90],[-.31,-.31],[-1.12,-.96]].forEach(function(d){var P=[];for(var i=0;i<=9;i++){var y=.27+(yS(d[0])-.275)*i/9;P.push(skin(d[0]+(d[1]-d[0])*Math.pow(1-i/9,1.5),y,.001))}tube(gray,P,.0045,14)});
[.05,-.80].forEach(function(x){tube(blk,[skin(x+.09,.735,.003),skin(x,.737,.004),skin(x-.09,.739,.003)],.0085,8)});
grid(blk,20,2,function(u,v){var x=XF-RA-.01+(XR+RA+.02-XF+RA)*u;return skin(x,.188+.085*v,.008)});
/* espejos delgados */
[1,-1].forEach(function(s){var o=new T.Mesh(new T.SphereGeometry(.1,16,10),blk);o.scale.set(.95,.36,1.0);o.position.set(.86,.965,.93*s);o.rotation.y=.25*s;o.castShadow=true;G.add(o);
o=new T.Mesh(new T.SphereGeometry(.1,14,8),paint);o.scale.set(.9,.30,.95);o.position.set(.87,.985,.93*s);o.rotation.y=.25*s;G.add(o);
o=new T.Mesh(new T.BoxGeometry(.06,.022,.16),blk);o.position.set(.87,.935,.83*s);G.add(o)});
/* ---- llantas ---- */
[XF,XR].forEach(function(X){[1,-1].forEach(function(s){var w=new T.Group();w.position.set(X,YW,.785*s);w.scale.set(1.09,1.09,s);G.add(w);
function lathe(P,m){var o=new T.Mesh(new T.LatheGeometry(P.map(function(p){return new T.Vector2(p[0],p[1])}),36),m);o.rotation.x=Math.PI/2;o.castShadow=true;w.add(o)}
lathe([[.24,-.1],[.31,-.1],[.333,-.075],[.335,.07],[.322,.098],[.285,.108],[.278,.104]],tire);
lathe([[.278,.104],[.274,.112],[.262,.108],[.235,.07],[.225,-.02]],rimS);lathe([[.225,-.02],[0,-.02]],well);lathe([[.165,.02],[.165,.035],[.06,.04]],gray);
var cp=new T.Mesh(new T.BoxGeometry(.07,.15,.05),blue);cp.position.set(-.13,.03,.04);w.add(cp);
for(var n=0;n<5;n++){var a=n*Math.PI*2/5+.2;
function pt(r,t,z){return [Math.sin(t)*r,Math.cos(t)*r,z]}
[[rimS,[pt(.05,a-.35,.092),pt(.05,a+.35,.092),pt(.262,a+.47,.109),pt(.262,a+.16,.109)]],[rimB,[pt(.05,a-.35,.09),pt(.262,a+.16,.107),pt(.262,a-.10,.094),pt(.05,a-.6,.086)]]].forEach(function(e){var g=new T.BufferGeometry(),f=[];[0,2,1,0,3,2].forEach(function(k){f.push.apply(f,e[1][k])});g.setAttribute('position',new T.Float32BufferAttribute(f,3));g.computeVertexNormals();w.add(new T.Mesh(g,e[0]))})}
var hb=new T.Mesh(new T.CylinderGeometry(.045,.05,.03,16),rimB);hb.rotation.x=Math.PI/2;hb.position.z=.085;w.add(hb)})});
return G}
