"""Generate Forest Crossing's three Unity FBX props and optional Blender arena study."""
import argparse
import json
import math
from pathlib import Path
import random
import sys

import bpy
from mathutils import Vector

p = argparse.ArgumentParser()
p.add_argument("--out", type=Path, required=True)
p.add_argument("--study", type=Path)
args = p.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else [])
out = args.out.resolve()
layout = json.loads((out / "layout.json").read_text())
s = bpy.context.scene
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
s.unit_settings.system = "METRIC"
rng = random.Random(331104)
palette = {
    "f_wood": "735644", "f_end": "C28D56", "f_bark": "503B31", "f_moss": "69845A",
    "f_stone": "697679", "f_shale": "464F55", "f_roof": "2E5A59", "f_trim":"AC875F",
    "f_glass":"82A6A1", "f_iron":"333936", "earth":"394639", "trail":"756052",
    "needle":"324337", "dry":"A88B55", "hull":"D9A653",
}
materials = {}

def linear(v):
    return v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4

for name, code in palette.items():
    c = tuple(linear(int(code[i:i+2],16)/255) for i in range(0,6,2)) + (1,)
    m = bpy.data.materials.new(name)
    m.diffuse_color = c
    m.use_nodes = True
    b = m.node_tree.nodes.get("Principled BSDF")
    b.inputs["Base Color"].default_value = c
    b.inputs["Roughness"].default_value = .95 if name in {"earth","trail","f_bark","f_moss"} else .76
    materials[name] = m

def group(name):
    c = bpy.data.collections.new(name)
    s.collection.children.link(c)
    return c

def keep(c, name, mat):
    ob = bpy.context.object
    ob.name = name
    for old in list(ob.users_collection):
        old.objects.unlink(ob)
    c.objects.link(ob)
    ob.data.materials.append(materials[mat])
    return ob

def box(c,name,location,size,mat,bevel=0,rot=(0,0,0)):
    bpy.ops.mesh.primitive_cube_add(size=1,location=location)
    ob=keep(c,name,mat)
    ob.scale = size
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    ob.rotation_euler=rot
    if bevel:
        b=ob.modifiers.new("Worn edges","BEVEL")
        b.width=bevel
        b.segments=1
        bpy.ops.object.modifier_apply(modifier=b.name)
    return ob

def cone(c,name,a,b,r1,r2,mat,n=8):
    a,b=Vector(a),Vector(b)
    v=b-a
    bpy.ops.mesh.primitive_cone_add(vertices=n,radius1=r1,radius2=r2,depth=v.length,location=(a+b)/2)
    ob=keep(c,name,mat)
    ob.rotation_euler=v.to_track_quat("Z","Y").to_euler()
    return ob

def iso(c,name,loc,dimensions,mat,seed):
    rock_rng=random.Random(seed)
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=1, location=loc)
    ob=keep(c,name,mat)
    for v in ob.data.vertices:
        v.co *= rock_rng.uniform(.84,1.17)
    ob.scale=dimensions
    ob.rotation_euler[2] = rock_rng.random() * math.pi
    return ob

def pine(c,origin,height,spread,material="f_moss"):
    x,y,z=origin
    cone(c,"Trunk",(x,y,z),(x+.012,y,z+height),spread*.18,spread*.05,"f_bark",6)
    for j in range(3):
        q = j * .132
        cone(c,"Staggered evergreen crown",(x,y,z+height*(.35+q)),(x+.01,y,z+height*(.72+q)),
             spread*(1-.18*j),.008,material,7)

rock=group("KIT • split rock and evergreens")
iso(rock,"Weathered boulder",(-.10,.026,.13),(.36,.34,.15),"f_stone",19)
iso(rock,"Dark cleavage stone",(.23,-.14,.11),(.20,.24,.14),"f_shale",36)
iso(rock,"Moss cap",(-.13,.061,.215),(.30,.23,.065),"f_moss",21)
iso(rock,"Loose edge stone",(.34,.18,.04),(.13,.15,.07),"f_stone",78)
pine(rock,(.07,.15,0),.99,.23)
pine(rock,(-.29,.19,0),.73,.19,"f_roof")

log=group("KIT • moss-covered fallen timber")
cone(log,"Fallen trunk",(-.46,0,.40),(.46,0,.49),.30,.24,"f_bark",10)
cone(log,"Split end",(.45,0,.49),(.475,0,.493),.233,.212,"f_end",10)
cone(log,"Growth ring",(.474,0,.493),(.480,0,.493),.124,.122,"f_trim",10)
cone(log,"Inner growth ring",(.480,0,.493),(.485,0,.493),.066,.062,"f_end",9)
for i in range(9):
    t=(i+1)*math.pi/5
    cone(log,"Long split bark",(-.42,.288*math.cos(t),.4+.287*math.sin(t)),
         (.435,.235*math.cos(t),.49+.231*math.sin(t)),.012,.003,
         "f_wood" if i%2==0 else "f_iron",4)
cone(log,"Broken branch",(-.16,.11,.57),(-.28,.28,.81),.10,.041,"f_bark",7)
cone(log,"Exposed branch tip",(-.275,.278,.802),(-.296,.307,.836),.048,.025,"f_end",7)
cone(log,"Exposed root",(-.36,-.09,.34),(-.53,-.42,.13),.089,.018,"f_wood",6)
for i, (x,y,z) in enumerate([(-.27,-.11,.58),(-.13,-.04,.67),(.03,.07,.69),(.18,.13,.66)]):
    iso(log,"Ragged moss pad",(x,y,z),(.15,.16,.058),"f_moss",i+8)

hut=group("KIT • shuttered ranger shelter")
box(hut,"Fieldstone footing",(0,0,.065),(.87,.86,.13),"f_shale",.028)
box(hut,"Timber wall envelope",(0,0,.34),(.78,.74,.50),"f_wood",.012)
for side in (-1,1):
    for i in range(7):
        a=.15+i*.059
        box(hut,"Overlapping horizontal back board",(0,side*.375,a),(.78,.029,.052),
            "f_wood" if (i+side)%3 else "f_trim",.004)
        box(hut,"Overlapping horizontal side board",(side*.394,0,a),(.024,.76,.052),"f_wood",.004)
    for y in (-.371,.371):
        box(hut,"Frame column",(side*.389,y,.36),(.055,.058,.45),"f_trim",.007)
    box(hut,"Roof panel",(side*.239,0,.724),(.535,.975,.061),"f_roof",.014,
        (0,side*math.radians(26),0))
    for j in range(6):
        box(hut,"Standing roof seam",(side*.241,-.438+.172*j,.751),
            (.484,.011,.018),"f_iron",.003,(0,side*math.radians(26),0))
    for y in (-.380,.380):
        box(hut,"Gable fascia",(side*.238,y,.674),(.51,.036,.039),"f_trim",.004,
            (0,side*math.radians(26),0))
box(hut,"Ridge cap",(0,0,.856),(.076,.976,.032),"f_iron",.008)
box(hut,"Derelict chimney",(.264,.209,.800),(.097,.107,.253),"f_shale",.01)
box(hut,"Chimney rim",(.264,.209,.934),(.116,.124,.037),"f_iron",.005)
box(hut,"Boarded doorway",(-.16,-.401,.301),(.218,.071,.335),"f_bark",.01)
for z in (.19,.385):
    box(hut,"Door brace",(-.16,-.444,z),(.211,.018,.036),"f_trim",.004)
for y in (-.395,.395):
    box(hut,"Window frame",(.186,y,.365),(.263,.039,.159),"f_trim",.005)
    box(hut,"Dusty glazing",(.186,y*1.07,.365),(.210,.012,.105),"f_glass",.003)
    box(hut,"Window muntin",(.186,y*1.10,.365),(.015,.011,.115),"f_iron",.002)

def merged(c, ident):
    bpy.ops.object.select_all(action="DESELECT")
    for o in c.objects:
        o.select_set(True)
    bpy.context.view_layer.objects.active=c.objects[0]
    bpy.ops.object.join()
    ob=bpy.context.object
    ob.name="Forest_"+ident
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
    # Normalize geometry itself; same loader and art AABB are then interchangeable.
    minv=[min(v.co[i] for v in ob.data.vertices) for i in range(3)]
    maxv=[max(v.co[i] for v in ob.data.vertices) for i in range(3)]
    center=[(minv[0]+maxv[0])/2,(minv[1]+maxv[1])/2,minv[2]]
    for v in ob.data.vertices:
        for i in range(3):
            v.co[i]=(v.co[i]-center[i])/(maxv[i]-minv[i])
    return ob

kits={"moss_rock":rock,"fallen_log":log,"ranger_hut":hut}
models={}
for n,c in kits.items():
    models[n]=merged(c,n)
    status=bpy.ops.export_scene.fbx(filepath=str(out/(n+".fbx")),use_selection=True,
        object_types={"MESH"},bake_anim=False,axis_forward="-Z",axis_up="Y")
    if status!={"FINISHED"}:
        raise RuntimeError(n)

if args.study:
    folder=args.study.resolve()
    folder.mkdir(parents=True,exist_ok=True)
    world=group("01 • Forest Crossing: editable map")
    colliders=group("02 • Collision hulls: wire only")
    for i,a in enumerate(layout["obstacles"],1):
        ob=models[a["kit"]].copy()
        ob.name=f'{i:02} {a["kit"]}'
        world.objects.link(ob)
        ob.location=(a["x"],-a["z"],0)
        ob.scale=(a["width"],a["depth"],a["height"])
        ob.rotation_euler.z=math.radians(a.get("yaw",0))
        hull=box(colliders,f"Box {i:02}",(a["x"],-a["z"],a["height"]/2),
            (a["width"],a["depth"],a["height"]),"hull")
        hull.rotation_euler.z=math.radians(a.get("yaw",0))
        hull.display_type="WIRE"
    for c in kits.values():
        c.hide_render=True
        c.hide_viewport=True
    colliders.hide_render=True
    colliders.hide_viewport=True
    ground=group("03 • Presentation terrain and distant foliage")
    box(ground,"Forest floor",(0,0,-.17),(152,152,.33),"earth")
    for i in range(70):
        x,y=rng.uniform(-37,37),rng.uniform(-43,43)
        if abs(x-math.sin(y*.08)*3)<4:
            continue
        if any(abs(x-a["x"])<a["width"]/2+1 and abs(y+a["z"])<a["depth"]/2+1
               for a in layout["obstacles"]):
            continue
        rad=rng.uniform(.26,1.05)
        iso(ground,"Low woodland groundcover",(x,y,.04),(rad,rad*.66,rad*.21),
            rng.choice(["needle","f_moss","dry"]),i+40)
    verts=[]
    for i in range(45):
        y=-66+3*i
        c=math.sin(y*.091)*2.8+math.sin(y*.03)*1.3
        w=2.7+.47*math.sin(i*1.9)
        verts.extend([(c-w,y,.012),(c+w,y,.012)])
    faces=[(i,i+1,i+3,i+2) for i in range(0,len(verts)-2,2)]
    mesh=bpy.data.meshes.new("Forest trail")
    mesh.from_pydata(verts,[],faces)
    mesh.update()
    trail_ob=bpy.data.objects.new("Meandering trail study",mesh)
    ground.objects.link(trail_ob)
    mesh.materials.append(materials["trail"])
    for i in range(42):
        x=rng.choice((-1,1))*rng.uniform(34,58)
        y=rng.uniform(-55,55)
        z=rng.uniform(4.0,8.0)
        pine(ground,(x,y,0),z,z*.26,rng.choice(("needle","f_roof","f_moss")))
    def point(ob,target):ob.rotation_euler=(Vector(target)-ob.location).to_track_quat("-Z","Y").to_euler()
    rig=group("04 • Lighting and view")
    d=bpy.data.cameras.new("Forest crossing overview")
    d.type="ORTHO"
    d.ortho_scale=52
    camera=bpy.data.objects.new(d.name,d)
    rig.objects.link(camera)
    camera.location=(20,38,38)
    point(camera,(0,-4,0))
    s.camera=camera
    for name,pos,power,color,size in [
        ("Gold sunset",(-30,20,35),41000,(1,.72,.44),22),
        ("Canopy bounce",(9,-20,32),23000,(.61,.76,1),30)
    ]:
        d=bpy.data.lights.new(name,"AREA")
        d.energy=power
        d.size=size
        d.color=color
        ob=bpy.data.objects.new(name,d)
        rig.objects.link(ob)
        ob.location=pos
        point(ob,(0,0,0))
    s.world.use_nodes=True
    s.world.node_tree.nodes.get("Background").inputs[0].default_value=(.19,.24,.28,1)
    s.render.engine="CYCLES"
    s.cycles.samples=24
    s.cycles.use_denoising=False
    s.render.resolution_x=960
    s.render.resolution_y=720
    s.render.image_settings.file_format="JPEG"
    s.render.image_settings.quality=93
    for screen in bpy.data.screens:
        for a in screen.areas:
            if a.type=="VIEW_3D":
                a.spaces.active.region_3d.view_perspective="CAMERA"
    bpy.ops.wm.save_as_mainfile(filepath=str(folder/"Forest_Crossing.blend"),compress=True)
    s.render.filepath=str(folder/"Forest_Crossing_Blender.jpg")
    bpy.ops.render.render(write_still=True)
