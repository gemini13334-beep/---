"""Model the Ember Reach kits in Blender 4.3+ and create an editable layout study."""
import argparse
import json
import math
import random
import sys
from pathlib import Path
import bpy
from mathutils import Matrix, Vector

p=argparse.ArgumentParser()
p.add_argument('--out',type=Path,required=True)
p.add_argument('--study',type=Path)
args=p.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
out=args.out.resolve()
data=json.loads((out/'layout.json').read_text())
bpy.ops.object.select_all(action='SELECT')
bpy.ops.object.delete(use_global=False)
scene=bpy.context.scene
scene.unit_settings.system='METRIC'
def srgb(a):
    return a/12.92 if a<.04045 else ((a+.055)/1.055)**2.4
colors={'v_basalt':'393C45','v_shale':'535361','v_ash':'72666A','v_steel':'43515B',
        'v_dark':'242B33','v_copper':'875243','v_heat':'E27A36','v_mark':'D3AD74',
        'v_glass':'695E6A','ground':'302C31','patch':'3C3539','stripe':'786046'}
materials={}
for n,h in colors.items():
    c=tuple(srgb(int(h[i:i+2],16)/255) for i in [0,2,4])
    m=bpy.data.materials.new(n);m.diffuse_color=(*c,1);m.use_nodes=True
    shader=m.node_tree.nodes.get('Principled BSDF')
    shader.inputs['Base Color'].default_value=(*c,1)
    shader.inputs['Roughness'].default_value=.31 if n=='v_glass' else .79
    if n=='v_heat':
        shader.inputs['Emission Color'].default_value=(*c,1)
        shader.inputs['Emission Strength'].default_value=.48
    if n in ('v_basalt','v_shale','v_ash','ground','patch'):
        nodes=m.node_tree.nodes
        noise=nodes.new('ShaderNodeTexNoise');noise.inputs['Scale'].default_value=30 if n in ('ground','patch') else 16
        bump=nodes.new('ShaderNodeBump');bump.inputs['Strength'].default_value=.29
        bump.inputs['Distance'].default_value=.13 if n in ('ground','patch') else .035
        m.node_tree.links.new(noise.outputs['Fac'],bump.inputs['Height'])
        m.node_tree.links.new(bump.outputs['Normal'],shader.inputs['Normal'])
    materials[n]=m

def group(n):
    c=bpy.data.collections.new(n);scene.collection.children.link(c);return c

def move(o,c):
    for old in list(o.users_collection):old.objects.unlink(o)
    c.objects.link(o)

def finish(c,n,m):
    o=bpy.context.object;o.name=n;move(o,c);o.data.materials.append(materials[m]);return o

def box(c,n,loc,dims,m,edge=.008):
    bpy.ops.mesh.primitive_cube_add(size=1,location=loc)
    o=finish(c,n,m);o.dimensions=dims
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    if edge:
        b=o.modifiers.new('Chamfer','BEVEL');b.width=edge;b.segments=1
        bpy.ops.object.modifier_apply(modifier=b.name)
    return o

def cyl(c,n,loc,rad,depth,m,vert=10,rot=(0,0,0)):
    bpy.ops.mesh.primitive_cylinder_add(vertices=vert,radius=rad,depth=depth,location=loc,rotation=rot)
    return finish(c,n,m)

def tube(c,n,a,b,rad,m,vert=10):
    a=Vector(a);b=Vector(b);d=b-a
    return cyl(c,n,(a+b)/2,rad,d.length,m,vert,d.to_track_quat('Z','Y').to_euler())

def like_rock(c,n,loc,r,h,seed):
    rng=random.Random(seed)
    ang=rng.random()*math.tau
    slices=[(.0,1.04),(.13,1.04),(.73,.92),(.96,.72),(1,.54)]
    verts=[]
    for z,scale in slices:
        for i in range(6):
            t=ang+math.tau*i/6
            distort=1+rng.uniform(-.135,.125)
            verts.append((loc[0]+math.cos(t)*r*scale*distort+.07*z,
                          loc[1]+math.sin(t)*r*scale*distort-.05*z,
                          loc[2]+h*(z + (rng.uniform(-.055,.052) if z else 0))))
    faces=[tuple(range(5,-1,-1))]
    for j in range(len(slices)-1):
        for i in range(6):
            k=(i+1)%6;u=j*6+i;v=j*6+k;w=(j+1)*6+k;t=(j+1)*6+i
            faces += [(u,v,w),(u,w,t)] if (i+j)%3==0 else [(u,v,w,t)]
    faces.append(tuple(range(24,30)))
    mesh=bpy.data.meshes.new(n);mesh.from_pydata(verts,[],faces);mesh.update()
    o=bpy.data.objects.new(n,mesh);c.objects.link(o)
    for name in ('v_basalt','v_shale','v_ash'):mesh.materials.append(materials[name])
    for f in mesh.polygons:
        f.material_index=rng.choices([0,1,2],weights=[8,6,2])[0]
    return o

basalt=group('KIT / Columnar basalt')
for i,(x,y,r,h) in enumerate([(-.18,-.16,.22,.68),(.18,-.17,.23,.47),(-.19,.15,.23,.87),
                           (.15,.19,.23,.98),(.015,.006,.22,.81),(-.32,.22,.14,.45),(.32,.23,.15,.61),
                           (-.29,-.29,.15,.39),(.26,-.32,.14,.33),(.02,.33,.13,.56)]):
    like_rock(basalt,f'Obsidian fracture {i:02}',(x,y,0),r,h,i+324)
for i,(x,y) in enumerate([(-.23,-.40),(-.38,.03),(.39,.06),(.08,-.42),(.18,.37)]):
    like_rock(basalt,f'Fallen skree {i}',(x,y,0),.09,.18,58+i)

extract=group('KIT / Closed-loop extraction module')
box(extract,'Skid',(0,0,.065),(1,1,.13),'v_basalt',.024)
for side in [-1,1]:
    box(extract,'Steel pavement rail',(0,side*.432,.114),(.91,.080,.10),'v_steel',.01)
    for x in [-.383,.383]:
        box(extract,'Pipe mount',(x,side*.37,.38),(.064,.070,.54),'v_steel')
        tube(extract,'Diagonal gusset',(x,side*.37,.39),(x*.72,side*.28,.14),.023,'v_dark',6)
    box(extract,'Pale identification bar',(0,side*.48,.18),(.74,.017,.041),'v_mark',.004)
    for x in [-.18,.18]:
        box(extract,'Thermal band',(x,side*.49,.18),(.082,.010,.038),'v_heat',.002)
for x in [-.20,.20]:
    cyl(extract,'Insulated drum',(x,0,.44),.157,.525,'v_copper',12,(math.pi/2,0,0))
    for y in [-.265,-.19,.19,.265]:
        cyl(extract,'Clamp band',(x,y,.44),.164,.030,'v_steel',12,(math.pi/2,0,0))
    cyl(extract,'Pressure lid',(x,0,.62),.095,.055,'v_dark')
    tube(extract,'Rise duct',(x,0,.63),(x,0,.87),.043,'v_steel')
    cyl(extract,'Collar',(x,0,.766),.052,.049,'v_heat')
    cyl(extract,'Closed top',(x,0,.899),.064,.04,'v_copper')
tube(extract,'Sealed crosspiece',(-.2,0,.89),(.2,0,.89),.044,'v_dark')
box(extract,'Service keycap',(0,0,.955),(.22,.15,.090),'v_mark',.014)
for side in [-1,1]:
    box(extract,'Status panel',(0,side*.393,.35),(.22,.072,.155),'v_dark',.016)
    for j in range(3):box(extract,'Status led',(-.061+j*.061,side*.433,.373),(.026,.015,.025),'v_heat')
station=group('KIT / Thermal relay station')
box(station,'Raised slab',(0,0,.066),(1,1,.132),'v_basalt',.028)
box(station,'Copper-clad assembly',(0,.016,.435),(.85,.85,.67),'v_copper',.027)
box(station,'Steel cap',(0,0,.815),(.975,.953,.132),'v_dark',.035)
box(station,'Thermally coated cap inset',(0,0,.894),(.79,.74,.065),'v_steel',.018)
for x in [-.235,.235]:
    box(station,'Fan island',(x,.13,.942),(.22,.34,.084),'v_steel',.015)
    cyl(station,'Fan grille',(x,.127,.985),.07,.03,'v_dark',12)
    for k in range(5):box(station,'Fan grill fin',(x+(k-2)*.024,.127,.999),(.011,.107,.005),'v_copper',.001)
for side in [-1,1]:
    for x in [-.41,.41]:
        box(station,'Quake brace',(x,side*.397,.447),(.10,.125,.675),'v_steel',.018)
    box(station,'Glazing band',(0,side*.42,.61),(.69,.055,.145),'v_dark',.01)
    for j in range(3):
        box(station,'Smoked upper glass',(-.22+j*.22,side*.450,.613),(.176,.017,.10),'v_glass',.004)
    box(station,'Ground edge coating',(0,side*.451,.176),(.69,.035,.057),'v_mark',.007)
    for x in [-.24,.24]:
        box(station,'Edge beacon',(x,side*.455,.718),(.086,.023,.042),'v_heat',.006)
    for j in range(4):
        box(station,'Vent fin',(0,side*.45,.286+j*.040),(.42,.075,.016),'v_steel',.003)
for side in [-1,1]:
    box(station,'Side gasket',(side*.444,0,.50),(.041,.66,.51),'v_dark',.016)
    for j in range(4):
        box(station,'Cooling strut',(side*.47,-.235+j*.156,.52),(.039,.070,.371),'v_steel',.007)
kits={'basalt':basalt,'extractor':extract,'thermal_station':station}

for n,c in kits.items():
    bpy.ops.object.select_all(action='DESELECT')
    for o in c.objects:o.select_set(True)
    bpy.context.view_layer.objects.active=c.objects[0]
    bpy.ops.object.join()
    o=bpy.context.object;o.name='Volcano_'+n
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
    # Normalize exact footprint, height and ground pivot before both the study and the FBX.
    points=[v.co.copy() for v in o.data.vertices]
    lo=Vector(tuple(min(v[i] for v in points) for i in range(3)))
    hi=Vector(tuple(max(v[i] for v in points) for i in range(3)))
    mat=Matrix.Diagonal((*[1/(hi[i]-lo[i]) for i in range(3)],1))
    mat=Matrix.Translation(Vector((-.5,-.5,0))) @ mat @ Matrix.Translation(-lo)
    o.data.transform(mat)
    if bpy.ops.export_scene.fbx(filepath=str(out/(n+'.fbx')),use_selection=True,object_types={'MESH'},
                               bake_anim=False,axis_forward='-Z',axis_up='Y')!={'FINISHED'}:
        raise RuntimeError(n)

if args.study:
    folder=args.study.resolve();folder.mkdir(parents=True,exist_ok=True)
    assembly=group('01 / Ember Reach · world composition')
    guides=group('02 / Collision hulls · wire view')
    decor=group('03 / Study floor and non-colliding markings')
    for i,r in enumerate(data['obstacles']):
        source=kits[r['kit']].objects[0]
        ob=source.copy();ob.data=source.data;assembly.objects.link(ob)
        ob.name=f"{i+1:02} {r['kit']}"
        ob.location=(r['x'],-r['z'],0)
        ob.scale=(r['width'],r['depth'],r['height'])
        ob.rotation_euler.z=math.radians(r.get("yaw",0))
        h=box(guides,f"BOX {i+1:02}",(r['x'],-r['z'],r['height']/2),
            (r['width'],r['depth'],r['height']),'v_mark',0)
        h.rotation_euler.z=math.radians(r.get('yaw',0));h.display_type='WIRE';h.hide_render=True
    for c in kits.values():c.hide_render=True;c.hide_viewport=True
    guides.hide_viewport=True
    box(decor,'Basalt plain',(0,0,-.17),(150,150,.30),'ground',0)
    rng=random.Random(44)
    for i in range(120):
        x,y=rng.uniform(-57,57),rng.uniform(-56,56)
        patch=box(decor,'Weathered ash scrape',(x,y,-.017),
            (rng.uniform(.24,2.50),rng.uniform(.15,1.60),.010),'patch',.005)
        patch.rotation_euler.z=rng.uniform(-3,3)
    for y in range(-39,46,3):
        box(decor,'Track center repair mark',(0,y,-.009),(.12,1.1,.014),'stripe',.005)
    for side in [-1,1]:
        for y in range(-37,39,5):
            box(decor,'Inset border stud',(side*3.9,y,-.004),(.17,.43,.009),'v_mark',.003)
    def point(o,t):o.rotation_euler=(Vector(t)-o.location).to_track_quat('-Z','Y').to_euler()
    rig=group('04 / Camera and lights')
    d=bpy.data.cameras.new('Ember Reach · overview');d.type='ORTHO';d.ortho_scale=61
    o=bpy.data.objects.new(d.name,d);rig.objects.link(o);o.location=(21,32,39);point(o,(0,-2,0));scene.camera=o
    for name,loc,power,col,size in [('Thermal sunset',(-25,13,28),48000,(1,.63,.36),17),
           ('Violet sky bounce',(23,-21,23),23000,(.57,.62,1),20)]:
        d=bpy.data.lights.new(name,'AREA');d.energy=power;d.color=col;d.shape='DISK';d.size=size
        ob=bpy.data.objects.new(name,d);rig.objects.link(ob);ob.location=loc;point(ob,(0,0,0))
    scene.world.use_nodes=True
    scene.world.node_tree.nodes.get('Background').inputs[0].default_value=(.105,.115,.16,1)
    scene.render.engine='CYCLES';scene.cycles.samples=24;scene.cycles.use_denoising=False
    scene.render.resolution_x=960;scene.render.resolution_y=720;scene.render.resolution_percentage=100
    scene.render.image_settings.file_format='JPEG';scene.render.image_settings.quality=93
    for screen in bpy.data.screens:
        for a in screen.areas:
            if a.type=='VIEW_3D':a.spaces.active.region_3d.view_perspective='CAMERA'
    bpy.ops.wm.save_as_mainfile(filepath=str(folder/'Ember_Reach.blend'),compress=True)
    scene.render.filepath=str(folder/'Ember_Reach_Blender.jpg')
    bpy.ops.render.render(write_still=True)
