"""Generate Blizzard Relay kits; Blender -b --python Tools/build_glacier_arena.py -- --out .../Glacier --study /tmp/glacier."""
import argparse, json, math, sys
from pathlib import Path
import bpy
from mathutils import Vector

p=argparse.ArgumentParser()
p.add_argument('--out',type=Path,required=True)
p.add_argument('--study',type=Path)
args=p.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
out=args.out.resolve()
layout=json.loads((out/'layout.json').read_text())
bpy.ops.object.select_all(action='SELECT'); bpy.ops.object.delete(use_global=False)
s=bpy.context.scene
s.unit_settings.system='METRIC'
colors={'g_ice':'74BDD8','g_frost':'D6EDF4','g_blue':'355D83','g_steel':'677A86',
        'g_teal':'376F7B','g_orange':'D88E4C','g_snow':'B4CED7','g_dark':'233647'}

def srgb(a):
    return a/12.92 if a<=.04045 else ((a+.055)/1.055)**2.4

mats={}
for n,h in colors.items():
    c=[srgb(int(h[i:i+2],16)/255) for i in [0,2,4]]
    m=bpy.data.materials.new(n);m.diffuse_color=(*c,1);m.use_nodes=True
    b=m.node_tree.nodes.get('Principled BSDF')
    b.inputs['Base Color'].default_value=(*c,1)
    b.inputs['Roughness'].default_value=.44 if n in ['g_ice','g_blue'] else .72
    if n=='g_orange':
        b.inputs['Metallic'].default_value=.20
    mats[n]=m

def group(n):
    c=bpy.data.collections.new(n); s.collection.children.link(c); return c
def bind(o,c,n,m):
    o.name=n
    for old in list(o.users_collection): old.objects.unlink(o)
    c.objects.link(o);o.data.materials.append(mats[m]);return o
def cube(c,n,loc,size,m,bevel=.014,angle=0):
    bpy.ops.mesh.primitive_cube_add(size=1,location=loc)
    o=bind(bpy.context.object,c,n,m);o.dimensions=size
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    o.rotation_euler.z=angle
    if bevel:
        b=o.modifiers.new('Molded edges','BEVEL');b.width=bevel;b.segments=1
        bpy.ops.object.modifier_apply(modifier=b.name)
    return o
def prism(c,n,bottom,top,m,cap):
    faces=[]
    length=len(bottom)
    for i in range(length): faces.append((i,(i+1)%length,(i+1)%length+length,i+length))
    faces.extend((tuple(reversed(range(length))),tuple(range(length,2*length))))
    d=bpy.data.meshes.new(n);d.from_pydata(bottom+top,[],faces);d.update()
    o=bpy.data.objects.new(n,d); c.objects.link(o)
    d.materials.append(mats[m]);d.materials.append(mats[cap]);d.polygons[-1].material_index=1
    return o
def shard(c,n,cx,cy,rx,ry,h,twist,mat):
    polygon=[(-1,-.38),(-.49,-1),(.41,-.94),(1,-.17),(.65,.87),(-.56,1)]
    bottom=[(cx+x*rx,cy+y*ry,.02+.027*(i%3)) for i,(x,y) in enumerate(polygon)]
    top=[(cx+(x*.68+twist*y)*rx,cy+(y*.70-.17*x)*ry,h*(.78+.22*((i+2)%5)/4))
         for i,(x,y) in enumerate(polygon)]
    o=prism(c,n,bottom,top,mat,'g_frost')
    o.data.materials.append(mats['g_blue'])
    for k in (0,2,4): o.data.polygons[k].material_index=2
    return o

ice=group('KIT / pressure ice shelf')
shard(ice,'Shelf mass',0,0,.50,.50,.64,.18,'g_ice')
shard(ice,'Fractured peak',-.23,.076,.24,.31,1,.25,'g_ice')
shard(ice,'Shelf ridge',.219,-.08,.24,.37,.79,-.21,'g_ice')
shard(ice,'Calved low tongue',.26,.28,.20,.20,.41,.13,'g_ice')
shard(ice,'Basal front fragment',-.17,-.28,.30,.21,.38,-.16,'g_ice')

hut=group('KIT / ridge survey hut')
for side in [-1,1]:
    cube(hut,'Anchor skid',(side*.415,0,.061),(.16,1,.122),'g_steel')
    for corner in [-1,1]:
        cube(hut,'Suspension shoe',(side*.42,corner*.38,.148),(.14,.16,.17),'g_dark')
cube(hut,'Insulated module',(0,0,.44),(.86,.82,.59),'g_teal',.036)
cube(hut,'Pale ice-shedding roof',(0,0,.785),(1,.95,.16),'g_frost',.038)
for x in [-.30,0,.30]:
    cube(hut,'Roof grip',(x,0,.879),(.06,.72,.034),'g_steel')
cube(hut,'Roof raised pack',(.23,.20,.935),(.26,.26,.13),'g_orange')
for side in [-1,1]:
    cube(hut,'Clearance orange stripe',(0,side*.42,.31),(.78,.02,.055),'g_orange')
    for x in [-.27,0,.27]:
        cube(hut,'Dark window seals',(x,side*.42,.55),(.19,.035,.15),'g_dark')
        cube(hut,'Deep sky windows',(x,side*.441,.55),(.154,.018,.112),'g_blue',.008)
cube(hut,'End airlock',(.444,0,.42),(.039,.28,.38),'g_orange',.01)
cube(hut,'End tread',(.467,0,.18),(.065,.38,.085),'g_steel',.008)

rig=group('KIT / drilling pump and reel')
cube(rig,'De-icer base',(0,0,.074),(1,1,.148),'g_steel',.029)
for y in [-.375,.375]: cube(rig,'Ribbed track',(0,y,.147),(.94,.16,.13),'g_dark')
cube(rig,'Heated generator',(-.22,0,.405),(.46,.69,.52),'g_orange',.041)
for y in [-.35,.35]:
    for k in range(5): cube(rig,'Vent grill',(-.372+k*.068,y,.45),(.037,.022,.21),'g_dark',.004)
cube(rig,'Apparatus stem',(.264,0,.47),(.19,.25,.72),'g_teal',.022)
cube(rig,'Wheel carriage',(.25,0,.78),(.45,.44,.17),'g_steel',.024)
for y in [-.274,.274]:
    bpy.ops.mesh.primitive_cylinder_add(vertices=12,radius=.163,depth=.054,location=(.22,y,.78),rotation=(math.pi/2,0,0))
    bind(bpy.context.object,rig,'Hose reel','g_blue')
    cube(rig,'Visible reel flange',(.22,y,.78),(.12,.067,.067),'g_frost',.008)
cube(rig,'Beacon hood',(.27,.19,.95),(.12,.13,.10),'g_orange',.016)

kits={'ice_shelf':ice,'survey_hut':hut,'thermal_rig':rig}
asset={}
def normalize(o):
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
    for ax in range(3):
        q=[v.co[ax] for v in o.data.vertices];low,high=min(q),max(q)
        for v in o.data.vertices: v.co[ax]=(v.co[ax]-low)/(high-low)-(.5 if ax<2 else 0)
    o.data.update()
for n,c in kits.items():
    bpy.ops.object.select_all(action='DESELECT')
    for o in c.objects:o.select_set(True)
    bpy.context.view_layer.objects.active=c.objects[0];bpy.ops.object.join()
    o=bpy.context.object;o.name='Glacier_'+n
    normalize(o);asset[n]=o
    status=bpy.ops.export_scene.fbx(filepath=str(out/(n+'.fbx')),use_selection=True,
        object_types={'MESH'},bake_anim=False,axis_forward='-Z',axis_up='Y')
    if status!={'FINISHED'}: raise RuntimeError(n)

if args.study:
    folder=args.study.resolve();folder.mkdir(parents=True,exist_ok=True)
    assembly=group('01 / Blizzard Relay · models')
    hulls=group('02 / Runtime collision boxes · wire')
    decor=group('03 / Illustrative terrain and lighting')
    for i,row in enumerate(layout['obstacles']):
        source=asset[row['kit']]
        ob=source.copy();assembly.objects.link(ob)
        ob.name=f"{i+1:02} · {row['kit']}"
        ob.location=(row['x'],-row['z'],0)
        ob.scale=(row['width'],row['depth'],row['height'])
        ob.rotation_euler.z=math.radians(row.get("yaw",0))
        col=cube(hulls,f'COLLISION {i+1:02}',(row['x'],-row['z'],row['height']/2),
            ob.scale,'g_orange',0)
        col.rotation_euler.z=math.radians(row.get('yaw',0));col.display_type='WIRE';col.hide_render=True
    hulls.hide_viewport=True
    for c in kits.values():c.hide_viewport=True;c.hide_render=True
    cube(decor,'Glacier plateau',(0,0,-.17),(142,142,.31),'g_snow',0)
    # This paint and snow relief visualizes an expedition lane only; the engine supplies its own terrain.
    for y in range(-27,29,3):
        for x in (-3.0,3.0):
            cube(decor,'Ice lane reflective dash',(x,y,-.012),(.13,1.31,.012),'g_frost',0)
    for y in (-10,-7,8,11):cube(decor,'Landing pad stripe',(0,y,-.009),(2.6,.13,.01),'g_orange',0)
    def target(o,t):o.rotation_euler=(Vector(t)-o.location).to_track_quat('-Z','Y').to_euler()
    ca=bpy.data.cameras.new('Glacier overview');ca.type='ORTHO';ca.ortho_scale=57
    cam=bpy.data.objects.new('Glacier overview',ca);decor.objects.link(cam);cam.location=(16,-34,47);target(cam,(0,0,0));s.camera=cam
    for n,loc,power,col,sz in [('Cold key',(-19,-24,31),43000,(.7,.84,1),20),
           ('Low ridge sun',(21,15,20),28000,(1,.86,.68),14)]:
        d=bpy.data.lights.new(n,'AREA');d.energy=power;d.color=col;d.shape='DISK';d.size=sz
        o=bpy.data.objects.new(n,d);decor.objects.link(o);o.location=loc;target(o,(0,0,0))
    s.world.use_nodes=True;s.world.node_tree.nodes.get('Background').inputs[0].default_value=(.13,.19,.28,1)
    s.render.engine='CYCLES';s.cycles.samples=20;s.cycles.use_denoising=False
    s.render.resolution_x=960;s.render.resolution_y=720;s.render.resolution_percentage=100
    s.render.image_settings.file_format='JPEG';s.render.image_settings.quality=93
    for sc in bpy.data.screens:
        for a in sc.areas:
            if a.type=='VIEW_3D':a.spaces.active.region_3d.view_perspective='CAMERA'
    bpy.ops.wm.save_as_mainfile(filepath=str(folder/'Glacier_Relay.blend'),compress=True)
    s.render.filepath=str(folder/'Glacier_Relay_Blender.jpg')
    bpy.ops.render.render(write_still=True)
