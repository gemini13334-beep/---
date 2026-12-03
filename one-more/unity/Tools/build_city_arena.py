"""Blender 4.3: model kit, export Unity meshes, and build an editable arena study."""
import argparse, json, math, sys
from pathlib import Path
import bpy
from mathutils import Vector

p=argparse.ArgumentParser()
p.add_argument('--out',type=Path,required=True)
p.add_argument('--study',type=Path)
argv=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []
args=p.parse_args(argv); out=args.out.resolve(); out.mkdir(parents=True,exist_ok=True)
layout=json.loads((out/'layout.json').read_text())
bpy.ops.object.select_all(action='SELECT'); bpy.ops.object.delete(use_global=False)
s=bpy.context.scene
s.unit_settings.system='METRIC'
palette={'concrete':(.275,.303,.293),'dark':(.058,.093,.106),'sage':(.112,.247,.223),
         'rust':(.416,.136,.060),'amber':(.74,.37,.075),'steel':(.15,.193,.204),
         'ivory':(.65,.62,.48),'glass':(.11,.29,.33),'blacktop':(.052,.073,.080)}
materials={}
for n,c in palette.items():
    m=bpy.data.materials.new(n);m.diffuse_color=(*c,1);m.use_nodes=True
    shader=m.node_tree.nodes.get('Principled BSDF')
    shader.inputs['Base Color'].default_value=(*c,1)
    shader.inputs['Roughness'].default_value=.82 if n!='glass' else .37
    if n=='glass':
        shader.inputs['Emission Color'].default_value=(.101,.36,.41,1)
        shader.inputs['Emission Strength'].default_value=.23
    materials[n]=m

def group(n):
    c=bpy.data.collections.new(n);s.collection.children.link(c);return c

def part(c,n,loc,dimensions,mat,rounding=.008):
    bpy.ops.mesh.primitive_cube_add(size=1,location=loc)
    ob=bpy.context.object; ob.name=n;ob.dimensions=dimensions
    for old in list(ob.users_collection):old.objects.unlink(ob)
    c.objects.link(ob)
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    ob.data.materials.append(materials[mat])
    if rounding:
        bevel=ob.modifiers.new('Cast or folded edges','BEVEL');bevel.width=rounding;bevel.segments=1
        bpy.ops.object.modifier_apply(modifier=bevel.name)
    return ob

# All kits share X [-.5,.5], Y [-.5,.5], and up Z [0,1]. Unity sizes come from the layout.
barrier=group('KIT / precast road block')
part(barrier,'Base casting',(0,0,.115),(1,1,.23),'concrete',.032)
part(barrier,'Body casting',(0,0,.50),(.987,.66,.72),'concrete',.047)
part(barrier,'Top casting',(0,0,.86),(.981,.46,.28),'concrete',.024)
for side in [-1,1]:
    part(barrier,'Road marker',(0,side*.341,.53),(.95,.023,.34),'dark',.002)
    for i in range(7):
        a=part(barrier,'Amber reflector',(-.40+.133*i,side*.358,.53),(.085,.01,.20),'amber',.003)
        a.rotation_euler.y=math.radians(26)
    for x in [-.36,.36]:
        part(barrier,'Bolt housing',(x,side*.405,.117),(.085,.082,.084),'steel',.006)

cargo=group('KIT / ribbed freight container')
part(cargo,'Steel cargo shell',(0,0,.5),(.92,.94,.91),'sage',.017)
for z in [.046,.956]:
    part(cargo,'Weld frame',(0,0,z),(1,1,.088),'steel',.012)
for side in [-1,1]:
    for j in range(9):
        part(cargo,'Corrugation',(side*.473,-.40+j*.10,.501),(.04,.04,.84),'sage',.005)
    for x in [-.457,.457]:
        part(cargo,'Corner lock',(x,side*.452,.5),(.077,.095,.99),'dark',.011)
for x in [-.21,.21]:
    part(cargo,'Split cargo door',(x,-.477,.5),(.39,.038,.82),'rust',.012)
    for l in [-.12,.12]:
        part(cargo,'Lock bar',(x+l,-.496,.5),(.014,.007,.77),'steel',.002)
    part(cargo,'Latch',(x,-.495,.48),(.055,.007,.018),'ivory',.002)
part(cargo,'Old customs strip',(0,.473,.59),(.74,.012,.06),'ivory',.002)

station=group('KIT / service substation')
part(station,'Raised concrete pad',(0,0,.065),(1,1,.13),'concrete',.027)
part(station,'Panel-clad core',(0,0,.46),(.91,.88,.72),'dark',.018)
part(station,'Slab roof',(0,0,.835),(1,1,.12),'concrete',.029)
for side in [-1,1]:
    part(station,'Horizontal fascia',(0,side*.447,.712),(.86,.023,.12),'sage',.008)
    for x in [-.41,.41]:
        part(station,'Structural column',(x,side*.46,.445),(.09,.065,.69),'concrete',.012)
    for x in [-.24,0,.24]:
        part(station,'Recessed glass',(x,side*.450,.60),(.18,.020,.11),'glass',.004)
        part(station,'Window sill',(x,side*.460,.545),(.196,.025,.025),'steel',.005)
    for z in [.285,.33,.375,.42]:
        part(station,'Vent slat',(0,side*.456,z),(.46,.036,.023),'steel',.003)
for x in [-.49,.49]:
    part(station,'Service wall stripe',(x,.11,.44),(.018,.58,.073),'amber',.005)
for x in [-.23,.23]:
    part(station,'Roof HVAC',(x,.085,.942),(.22,.40,.115),'steel',.014)
    for z in range(3):
        part(station,'Cooling fins',(x,-.02+z*.088,.995),(.15,.025,.01),'dark',.001)

kits={'barrier':barrier,'cargo':cargo,'station':station}
for n,c in kits.items():
    bpy.ops.object.select_all(action='DESELECT')
    for o in c.objects:o.select_set(True)
    bpy.context.view_layer.objects.active=c.objects[0]
    bpy.ops.object.join()
    bpy.context.object.name='Depot_'+n
    status=bpy.ops.export_scene.fbx(filepath=str(out/(n+'.fbx')),use_selection=True,object_types={'MESH'},
            bake_anim=False,axis_forward='-Z',axis_up='Y')
    if status!={'FINISHED'}: raise RuntimeError(n)

if args.study:
    folder=args.study.resolve();folder.mkdir(parents=True,exist_ok=True)
    assembly=group('01 / Depot Nine · world composition')
    guides=group('02 / Collision hulls · wire view')
    decor=group('03 / Study surface and markings')
    for i,o in enumerate(layout['obstacles']):
        angle=math.pi/2 if (o['kit']=='cargo' and o['width']>o['depth']) or (o['kit']=='barrier' and o['width']<o['depth']) else 0
        # Rotate the normalized kit inside a sized parent; closed footprints match the JSON.
        yaw=bpy.data.objects.new(f"{i+1:02} {o['kit']}",None);assembly.objects.link(yaw)
        yaw.location=(o['x'],-o['z'],0)
        yaw.scale=(o['width'],o['depth'],o['height'])
        yaw.rotation_euler.z=math.radians(o.get("yaw", 0))
        for source in kits[o['kit']].objects:
            ob=source.copy();ob.data=source.data;assembly.objects.link(ob)
            local=source.matrix_basis.copy()
            from mathutils import Matrix
            ob.parent=yaw;ob.matrix_basis=Matrix.Rotation(angle,4,'Z') @ local
        hull=part(guides,f"BOX {i+1:02}",(o['x'],-o['z'],o['height']/2),
            (o['width'],o['depth'],o['height']),'amber',0)
        hull.rotation_euler.z=math.radians(o.get('yaw',0));hull.display_type='WIRE';hull.hide_render=True
    for c in kits.values():c.hide_render=True;c.hide_viewport=True
    guides.hide_viewport=True
    part(decor,'City asphalt',(0,0,-.17),(150,150,.30),'blacktop',0)
    for i in range(-13,15):
        part(decor,'Dashed traffic paint',(0,i*3,-.011),(.135,1.10,.009),'ivory',0)
    for side in [-1,1]:
        part(decor,'Work lane edge',(side*4,0,-.009),(.094,86,.010),'amber',0)
    for i in range(8):
        part(decor,'Crossing stripe',(-2.8+i*.8,-5.0,-.008),(.31,1.0,.010),'ivory',0)
    def target(o,t):o.rotation_euler=(Vector(t)-o.location).to_track_quat('-Z','Y').to_euler()
    rig=group('04 / Camera and lights')
    d=bpy.data.cameras.new('Arena oversight');d.type='ORTHO';d.ortho_scale=58
    o=bpy.data.objects.new('Arena oversight',d);rig.objects.link(o);o.location=(22,36,45);target(o,(0,-5,0));s.camera=o
    for name,loc,power,col,size in [('Evening key',(-22,12,30),50000,(1,.74,.50),20),
           ('Cool flood',(25,-14,22),19000,(.61,.78,1),19)]:
        d=bpy.data.lights.new(name,'AREA');d.energy=power;d.color=col;d.shape='DISK';d.size=size
        ob=bpy.data.objects.new(name,d);rig.objects.link(ob);ob.location=loc;target(ob,(0,0,0))
    s.world.use_nodes=True;s.world.node_tree.nodes.get('Background').inputs[0].default_value=(.16,.19,.23,1)
    s.render.engine='CYCLES';s.cycles.samples=24;s.cycles.use_denoising=False
    s.render.resolution_x=960;s.render.resolution_y=720;s.render.resolution_percentage=100
    s.render.image_settings.file_format='JPEG';s.render.image_settings.quality=93
    for screen in bpy.data.screens:
        for a in screen.areas:
            if a.type=='VIEW_3D': a.spaces.active.region_3d.view_perspective='CAMERA'
    bpy.ops.wm.save_as_mainfile(filepath=str(folder/'Depot_Nine.blend'),compress=True)
    s.render.filepath=str(folder/'Depot_Nine_Blender.jpg')
    bpy.ops.render.render(write_still=True)
