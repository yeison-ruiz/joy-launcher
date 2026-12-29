import * as THREE from 'three'
import {GLTFLoader} from 'three/examples/jsm/loaders/GLTFLoader.js'
const N=288,M=6.4 // metros que caben en la imagen
window.go=async()=>{const s=new THREE.Scene(),g=(await new GLTFLoader().loadAsync('joy_sedan.glb')).scene;s.add(g)
 s.add(new THREE.HemisphereLight(0xffffff,0x6570b0,2.1));const d=new THREE.DirectionalLight(0xffffff,2.1);s.add(d)
 const r=new THREE.WebGLRenderer({antialias:true,alpha:true,preserveDrawingBuffer:true});r.setSize(N*3,N*3);r.setClearColor(0,0)
 const D=60,cam=new THREE.PerspectiveCamera(2*Math.atan(M/2/D)*180/Math.PI,1,1,200),out={}
 const shot=(n,p,a)=>{const t=p*Math.PI/180;cam.position.set(0,D*Math.cos(t),D*Math.sin(t)+.0001);cam.up.set(0,p?1:0,p?0:-1);cam.lookAt(0,0,0);d.position.set(-120,260,200);g.rotation.y=Math.PI-a*Math.PI/180;r.render(s,cam);const c=document.createElement('canvas');c.width=c.height=N;const x=c.getContext('2d');x.imageSmoothingQuality='high';x.drawImage(r.domElement,0,0,N,N);out[n]=c.toDataURL('image/webp',.9)}
 for(let a=0;a<360;a+=10)shot(String(a).padStart(3,'0'),62,a);shot('plano',0,0);return out}
