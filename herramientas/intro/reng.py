import bpy,math,sys,mathutils
name,cam,tgt,lens,W,H,S,mode=sys.argv[1],eval(sys.argv[2]),eval(sys.argv[3]),float(sys.argv[4]),int(sys.argv[5]),int(sys.argv[6]),int(sys.argv[7]),sys.argv[8]
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath='/home/claude/joy-launcher/app/src/main/assets/joy_sedan.glb')
car=bpy.data.objects['sedan']
M=bpy.data.materials
def P(n,**k):
    b=M[n].node_tree.nodes['Principled BSDF']
    for a,v in k.items():
        i=b.inputs[a.replace('_',' ')]
        for l in list(i.links): M[n].node_tree.links.remove(l)
        i.default_value=v
P('pintura',Base_Color=(.62,.65,.70,1),Metallic=.35,Roughness=.28,Coat_Weight=1,Coat_Roughness=.03)
P('vidrio',Base_Color=(.004,.006,.01,1),Metallic=0,Roughness=.04,Specular_IOR_Level=.9)
for n in('negro','hueco'): P(n,Base_Color=(.006,.006,.008,1),Roughness=.35)
P('rin',Base_Color=(.5,.53,.58,1),Metallic=1,Roughness=.25); P('gris',Metallic=.6,Roughness=.4)
P('llanta',Roughness=.75); P('placa',Base_Color=(.02,.02,.025,1),Roughness=.4)
P('freno',Base_Color=(.5,.01,.02,1))
warm=mode=='b'
P('luz_roja',Emission_Color=(1,.03,.05,1),Emission_Strength=14); P('luz_blanca',Emission_Color=(.8,.9,1,1),Emission_Strength=18)
for i,s in enumerate(car.material_slots):
    if s.name.startswith('sombra'):
        m=s.material; nt=m.node_tree; nt.nodes.clear(); o=nt.nodes.new('ShaderNodeOutputMaterial'); t=nt.nodes.new('ShaderNodeBsdfTransparent'); nt.links.new(t.outputs[0],o.inputs[0])
minz=min((car.matrix_world@v.co).z for v in car.data.vertices)
sc=bpy.context.scene
# piso mojado
bpy.ops.mesh.primitive_plane_add(size=80,location=(0,0,minz-.002)); f=bpy.context.object; m=bpy.data.materials.new('piso'); m.use_nodes=True; f.data.materials.append(m)
nt=m.node_tree; b=nt.nodes['Principled BSDF']; b.inputs['Base Color'].default_value=(.006,.007,.011,1); b.inputs['Metallic'].default_value=0
n=nt.nodes.new('ShaderNodeTexNoise'); n.inputs['Scale'].default_value=2.2; n.inputs['Detail'].default_value=6; r=nt.nodes.new('ShaderNodeMapRange'); r.inputs['To Min'].default_value=.05; r.inputs['To Max'].default_value=.34 if mode=='c' else .32
nt.links.new(n.outputs[0],r.inputs[0]); nt.links.new(r.outputs[0],b.inputs['Roughness'])
def area(loc,rot,sx,sy,e,c):
    l=bpy.data.lights.new('l','AREA'); l.shape='RECTANGLE'; l.size=sx; l.size_y=sy; l.energy=e; l.color=c; o=bpy.data.objects.new('l',l); o.location=loc; sc.collection.objects.link(o)
    d=mathutils.Vector(rot)-o.location; o.rotation_euler=d.to_track_quat('-Z','Y').to_euler(); o.visible_camera=False
if warm:
    area((0,0,5.2),(0,0,0),1.0,7,420,(1,.86,.76)); area((-6,1,2.2),(0,0,.6),5,1.4,520,(1,.22,.42)); area((6,-1,2.2),(0,0,.6),5,1.4,520,(.12,.42,1)); area((0,9,2.5),(0,0,.5),7,1,260,(.6,.4,1))
elif mode=='c':
    area((0,2.5,5.6),(0,2.5,0),2.6,6,330,(.95,.95,1))
    for sx,col in ((1,(1,.02,.22)),(-1,(.01,.16,1))):
        area((7*sx,-2,2.6),(0,0,.7),3,2,260,col); bpy.data.objects[-1]
        for k,(x,y,h) in enumerate(((2.5,3.6,3.3),(3.7,2.4,2.7),(5.3,1.0,3.6),(7.2,-.6,2.4),(4.4,7,4.6),(7.6,6,5.2))):
            bpy.ops.mesh.primitive_cylinder_add(radius=.035,depth=h,location=(x*sx,y,minz+h/2+.12)); o=bpy.context.object
            mm=bpy.data.materials.new('n'); mm.use_nodes=True; q=mm.node_tree.nodes['Principled BSDF']; q.inputs['Emission Color'].default_value=(*col,1); q.inputs['Emission Strength'].default_value=9; o.data.materials.append(mm)
    for l in bpy.data.objects:
        if l.type=='LIGHT' and (abs(l.location.x)>5 or l.location.z>5): l.visible_glossy=False
else:
    area((0,0,5),(0,0,0),1.3,8,560,(.93,.96,1)); area((-5,-3,2.4),(0,0,.6),4,.5,170,(.85,.92,1)); bpy.data.objects[0]; area((5,3,2.6),(0,0,.7),6,.5,240,(.75,.86,1)); area((0,-9,1.6),(0,0,.5),4,.4,90,(1,.9,.85))
w=bpy.data.worlds.new('w'); sc.world=w; w.use_nodes=True; w.node_tree.nodes['Background'].inputs[0].default_value=(.004,.006,.012,1)
c=bpy.data.cameras.new('c'); co=bpy.data.objects.new('c',c); sc.collection.objects.link(co); sc.camera=co; co.location=cam; co.rotation_euler=(mathutils.Vector(tgt)-co.location).to_track_quat('-Z','Y').to_euler(); c.lens=lens; c.shift_x=float(sys.argv[9]) if len(sys.argv)>9 else 0

G=sys.argv[10]
for m in bpy.data.materials:
    if m.name in('luz_roja','luz_blanca') and G!='farolas': m.node_tree.nodes['Principled BSDF'].inputs['Emission Strength'].default_value=0
tubes=[o for o in bpy.data.objects if o.name.startswith('Cylinder')]
order=sorted({round(abs(o.location.x),1) for o in tubes})
for o in tubes:
    k=order.index(round(abs(o.location.x),1))
    g={0:'t1',1:'t2',2:'t2',3:'t3',4:'t3',5:'t3'}[k]
    if g!=G: o.data.materials[0].node_tree.nodes['Principled BSDF'].inputs['Emission Strength'].default_value=0
for l in [o for o in bpy.data.objects if o.type=='LIGHT']:
    g='techo' if l.location.z>5 else 'lados'
    if g!=G: bpy.data.objects.remove(l)
if G!='techo': w.node_tree.nodes['Background'].inputs[1].default_value=0
sc.render.engine='CYCLES'; sc.cycles.samples=S; sc.cycles.use_denoising=True; sc.cycles.max_bounces=6; sc.render.resolution_x=W; sc.render.resolution_y=H; sc.view_settings.view_transform='AgX'; sc.view_settings.look='AgX - Medium High Contrast'; sc.view_settings.exposure=.4
sc.render.image_settings.file_format='OPEN_EXR'; sc.render.image_settings.color_depth='32'; sc.render.filepath=f'/tmp/intro/{name}.exr'; bpy.ops.render.render(write_still=True)
