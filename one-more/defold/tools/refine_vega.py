"""Refine the supplied Blender blockout, keeping the approved source and game rig separate."""

import argparse
from math import cos, exp, pi, sin, tau
import random
from pathlib import Path
import sys

import bpy
from mathutils import Vector

sys.path.insert(0,str(Path(__file__).resolve().parents[2] / "tools"))
import human_models
from combat_models import lens

p = argparse.ArgumentParser()
p.add_argument("--output", type=Path, required=True)
p.add_argument("--render-dir", type=Path)
args = p.parse_args(sys.argv[sys.argv.index("--") + 1:])
objects, materials = bpy.data.objects, bpy.data.materials
scene = bpy.context.scene


def texture(name, base, variation, roughness, scale, bump, metal=0, cloth=False):
    mat = materials[name]
    mat.diffuse_color = (*base, 1)
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    links = mat.node_tree.links
    shader = nodes.get("Principled BSDF")
    shader.inputs["Roughness"].default_value = roughness
    shader.inputs["Metallic"].default_value = metal
    shader.inputs["Specular IOR Level"].default_value = .29 if not metal else .35
    coord = nodes.new("ShaderNodeTexCoord")
    detail = nodes.new("ShaderNodeTexNoise")
    detail.inputs["Scale"].default_value = scale
    detail.inputs["Detail"].default_value = 3
    detail.inputs["Roughness"].default_value = .66
    links.new(coord.outputs["Object"], detail.inputs["Vector"])
    colors = nodes.new("ShaderNodeValToRGB")
    low, high = colors.color_ramp.elements
    low.position, high.position = .18, .83
    low.color = tuple(max(0, v*(1-variation)) for v in base)+(1,)
    high.color = tuple(min(1,v*(1+variation)) for v in base)+(1,)
    links.new(detail.outputs["Fac"], colors.inputs["Fac"])
    links.new(colors.outputs["Color"], shader.inputs["Base Color"])
    bump_node = nodes.new("ShaderNodeBump")
    bump_node.inputs["Strength"].default_value = .17
    bump_node.inputs["Distance"].default_value = bump
    links.new(detail.outputs["Fac"], bump_node.inputs["Height"])
    if cloth:
        yarn = nodes.new("ShaderNodeTexWave")
        yarn.wave_type, yarn.bands_direction = 'BANDS', 'DIAGONAL'
        yarn.inputs["Scale"].default_value = 395
        yarn.inputs["Distortion"].default_value = 3
        links.new(coord.outputs["Object"], yarn.inputs["Vector"])
        fabric = nodes.new("ShaderNodeBump")
        fabric.inputs["Strength"].default_value = .14
        fabric.inputs["Distance"].default_value = .00055
        links.new(yarn.outputs["Color"], fabric.inputs["Height"])
        links.new(fabric.outputs["Normal"], bump_node.inputs["Normal"])
        shader.inputs["Sheen Weight"].default_value = .14
    links.new(bump_node.outputs["Normal"], shader.inputs["Normal"])
    return shader


texture("Faded charcoal canvas", (.111,.083,.061), .44, .75, 38, .0022, cloth=True)
texture("Canvas ridge and seams", (.072,.053,.041), .37, .82, 59, .0014, cloth=True)
texture("Warm gray undershirt", (.319,.266,.202), .22, .88, 52, .001, cloth=True)
texture("Weathered dark cargo fabric", (.065,.055,.043), .37, .81, 43, .0017, cloth=True)
texture("Brown work leather", (.092,.053,.031), .40, .53, 105, .0013)
texture("Dark boot rubber", (.034,.031,.029), .29, .72, 131, .001)
texture("Chalk paint on armor", (.59,.52,.408), .33, .57, 64, .0015, .15)
texture("Armor edge and metal", (.162,.132,.095), .44, .44, 102, .001, .72)
texture("Hair · dark umber", (.053,.033,.021), .59, .48, 124, .0009)
texture("Hair · warm ridge", (.084,.055,.035), .46, .51, 125, .00085)
skin=texture("Skin · work in progress", (.515,.292,.195), .17, .58, 135, .00105)
skin.inputs["Subsurface Weight"].default_value=.06
skin.inputs["Subsurface Scale"].default_value=.022
for name, color, rough in (
    ("Eye sclera placeholder", (.56,.49,.40), .46),
    ("Iris placeholder", (.070,.045,.025), .38),
    ("Cheek scar placeholder", (.285,.123,.082), .65),
):
    paint=materials[name]
    paint.diffuse_color=(*color,1)
    bsdf=paint.node_tree.nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value=(*color,1)
    bsdf.inputs["Roughness"].default_value=rough


# Fit the game's existing CC0 anatomical head topology to the supplied guide.
# The torso, clothing and asymmetrical armour are the supplied starting meshes.
anatomy=next(collection for collection in bpy.data.collections if collection.name.startswith("01 ·"))
guide_names=("Head and jaw", "Nose bridge", "Nose tip", "Lip line", "Eye.", "Iris.", "Brow.", "Ear.", "Hair cap", "Tousled hair lock")
for obj in list(anatomy.objects):
    if obj.name.startswith(guide_names):
        obj.hide_render=True
        obj.hide_set(True)

face=human_models.Operator('vega')
face.ponytail=False
face.paint['skin']=materials['Skin · work in progress']
face.paint['hair']=materials['Hair · dark umber']
face.paint['strands']=materials['Hair · warm ridge']
face.paint['eyes']=materials['Iris placeholder']
face.paint['white']=materials['Eye sclera placeholder']
face.face()
shift=Vector((0,.012,-.007))
for _,obj in face.pieces:
    if obj.name.startswith(('Shaped roots','Swept lock')):
        bpy.data.objects.remove(obj,do_unlink=True)
        continue
    for collection in list(obj.users_collection): collection.objects.unlink(obj)
    anatomy.objects.link(obj)
    obj.location+=shift
    if obj.name.startswith('Anatomical head'):
        head=obj
        for v in obj.data.vertices:
            x,y,z=v.co
            inner=min(1.,max(0.,(-y-.011)/.049))
            cheek=exp(-((abs(x)-.038)/.023)**2-((z-1.566)/.028)**2)
            jaw=exp(-((z-1.522)/.028)**2)
            v.co.y-=inner*.0052*cheek
            v.co.x*=1+.06*cheek-.045*jaw
        obj.name='Vega · anatomical head, cheek and jaw study'

root=lens('Short layered hair base',(0,.030,1.674),(.077,.090,.061),face.paint['hair'],segments=26,rings=16)
for collection in list(root.users_collection): collection.objects.unlink(root)
anatomy.objects.link(root)
rng=random.Random(822)
for i in range(32):
    a=tau*i/32
    x=.067*cos(a)
    front=sin(a)<0
    peak=1.733+rng.uniform(-.009,.013)
    end_y=(.014 if front else .029)+.073*sin(a)
    end_z=(1.649 if front else 1.624)+rng.uniform(-.008,.023)
    sweep=-.033 if x<.017 else .024
    lock=human_models.strand('Tapered short layered lock',[
       ((x*.35,.044+x*.12,1.713),.014),
       ((x*.69+sweep*.40,.019+end_y*.29,peak),.015),
       ((x*.91+sweep*.58,.011+end_y*.73,peak-.019),.011),
       ((x+sweep*.72,end_y,end_z),.0008),
    ],face.paint['strands'] if i%7==0 else face.paint['hair'])
    for collection in list(lock.users_collection): collection.objects.unlink(lock)
    anatomy.objects.link(lock)

bpy.context.view_layer.update()
scar=objects['Right cheek scar – placement from approved image']
scar.data.bevel_depth=.00075
scar_to_head=head.matrix_world.inverted() @ scar.matrix_world
head_to_scar=scar_to_head.inverted()
for spline in scar.data.splines:
    for i,knot in enumerate(spline.bezier_points):
        point=scar_to_head @ knot.co
        hit, vertex, _, _=head.ray_cast(Vector((point.x,-.4,point.z)),Vector((0,1,0)))
        if hit:
            vertex.y-=.001
            knot.co=head_to_scar @ vertex
            knot.handle_left_type=knot.handle_right_type='AUTO'
        knot.radius=.45 if i in (0,len(spline.bezier_points)-1) else .85
for obj in objects:
    if obj.type=='MESH' and obj.name.startswith(('Chest pocket','Chest flap','Waist belt buckle','Strap square buckle','Utility pouch','Greave buckle')):
        bevel=obj.modifiers.new('Worn manufactured edges','BEVEL')
        bevel.width=.0018
        bevel.segments=2

args.output.parent.mkdir(parents=True, exist_ok=True)
scene.camera=objects['CAM · 3/4 STUDY']
scene.render.engine='CYCLES'
scene.cycles.samples=48
scene.cycles.use_denoising=False
scene.view_settings.view_transform='AgX'
scene.render.resolution_x,scene.render.resolution_y=480,640
scene.render.resolution_percentage=100
scene['ONE MORE'] = 'Vega likeness study from supplied A-pose. Outfit and armour asymmetry retained. Current game rig is separate.'
bpy.context.preferences.filepaths.save_version = 0
bpy.ops.wm.save_as_mainfile(filepath=str(args.output.resolve()),compress=True)
if args.render_dir:
    args.render_dir.mkdir(parents=True,exist_ok=True)
    scene.render.image_settings.file_format='PNG'
    scene.render.filepath=str((args.render_dir/'vega-study.png').resolve())
    bpy.ops.render.render(write_still=True)
    cam=scene.camera
    cam.location=(-.39,-1.23,1.70)
    target=Vector((-.006,.005,1.58))
    cam.rotation_euler=(target-cam.location).to_track_quat('-Z','Y').to_euler()
    cam.data.type='ORTHO'
    cam.data.ortho_scale=.370
    scene.render.resolution_x,scene.render.resolution_y=540,540
    scene.render.filepath=str((args.render_dir/'vega-face-study.png').resolve())
    bpy.ops.render.render(write_still=True)
