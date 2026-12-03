"""Regenerate the Dustline solar yard Blender kit and optional study scene."""
import argparse
import json
import math
import sys
from pathlib import Path

import bpy
from mathutils import Vector

cli = argparse.ArgumentParser()
cli.add_argument("--out", type=Path, required=True)
cli.add_argument("--study", type=Path)
args = cli.parse_args(sys.argv[sys.argv.index("--") + 1 :] if "--" in sys.argv else [])
out = args.out.resolve()
obstacles = json.loads((out / "layout.json").read_text())["obstacles"]
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
scene = bpy.context.scene
scene.unit_settings.system = "METRIC"

palette = {
    "d_sand": (0.53, 0.365, 0.195),
    "d_aged": (0.30, 0.18, 0.11),
    "d_solar": (0.026, 0.09, 0.125),
    "d_frame": (0.08, 0.09, 0.092),
    "d_cloth": (0.18, 0.20, 0.115),
    "d_rust": (0.40, 0.162, 0.065),
    "d_mark": (0.73, 0.58, 0.324),
    "d_glass": (0.073, 0.23, 0.253),
    "d_dune": (0.50, 0.297, 0.147),
    "d_track": (0.32, 0.195, 0.106),
}
materials = {}
for key, value in palette.items():
    material = bpy.data.materials.new(key)
    material.diffuse_color = (*value, 1)
    material.use_nodes = True
    nodes = material.node_tree.nodes
    surface = nodes.get("Principled BSDF")
    surface.inputs["Base Color"].default_value = (*value, 1)
    surface.inputs["Roughness"].default_value = 0.38 if key in {"d_solar", "d_glass"} else 0.87
    if key in {"d_dune", "d_track"}:
        noise = nodes.new("ShaderNodeTexNoise")
        noise.inputs["Scale"].default_value = 0.43
        noise.inputs["Detail"].default_value = 3
        noise.inputs["Roughness"].default_value = 0.77
        colors = nodes.new("ShaderNodeValToRGB")
        colors.color_ramp.elements[0].color = (*(n * .58 for n in value), 1)
        colors.color_ramp.elements[1].color = (*(n * 1.24 for n in value), 1)
        material.node_tree.links.new(nodes.new("ShaderNodeTexCoord").outputs["Object"], noise.inputs["Vector"])
        material.node_tree.links.new(noise.outputs["Fac"], colors.inputs["Fac"])
        material.node_tree.links.new(colors.outputs["Color"], surface.inputs["Base Color"])
    materials[key] = material


def group(name):
    col = bpy.data.collections.new(name)
    scene.collection.children.link(col)
    return col


def move_to(obj, col):
    for old in list(obj.users_collection):
        old.objects.unlink(obj)
    col.objects.link(obj)


def finish(col, name, size, material, bevel):
    obj = bpy.context.object
    obj.name = name
    move_to(obj, col)
    obj.dimensions = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    obj.data.materials.append(materials[material])
    if bevel:
        modifier = obj.modifiers.new("Rolled edge", "BEVEL")
        modifier.width = bevel
        modifier.segments = 1
        bpy.ops.object.modifier_apply(modifier=modifier.name)
    return obj


def box(col, name, xyz, size, material, bevel=0.007):
    bpy.ops.mesh.primitive_cube_add(size=1, location=xyz)
    return finish(col, name, size, material, bevel)


def cylinder(col, name, xyz, size, material, bevel=0.012):
    bpy.ops.mesh.primitive_cylinder_add(vertices=12, depth=1, radius=.5, location=xyz)
    obj = bpy.context.object
    obj.rotation_euler.y = math.pi / 2
    bpy.ops.object.transform_apply(location=False, rotation=True, scale=False)
    return finish(col, name, size, material, bevel)


# All kits are centered in X/Y with their feet on Z=0, matching a reusable normalized placement box.
solar = group("KIT / Storm-grade solar rack")
for x in [-.27, .27]:
    box(solar, "Buried footing", (x, 0, .055), (.28, .98, .11), "d_sand")
    for y, h in [(-.30, .34), (.30, .78)]:
        box(solar, "Galvanized upright", (x, y, h/2), (.045, .046, h), "d_frame")
    brace = box(solar, "Rack gusset", (x, 0, .43), (.057, .68, .033), "d_rust")
    brace.rotation_euler.x = .55
tilt = math.atan(.68)
dy, dz = math.cos(tilt), math.sin(tilt)
def deck(col, name, x, from_center, above, size, mat):
    ob = box(col, name, (x, from_center*dy - above*dz, .59+from_center*dz+above*dy), size, mat, .0025)
    ob.rotation_euler.x = tilt
    return ob
deck(solar, "Welded collector deck", 0, 0, 0, (1, 1.13, .053), "d_frame")
for blade in range(3):
    x = (blade-1)*.321
    deck(solar, "Aluminum panel rail", x, 0, .032, (.308, 1.08, .022), "d_mark")
    deck(solar, "Photovoltaic glass", x, 0, .047, (.288, 1.045, .020), "d_solar")
    for j in range(1, 7):
        deck(solar, "Sun-faded cell seam", x, -.52+j*.148, .06, (.276, .008, .0045), "d_glass")
box(solar, "Inverter housing", (.29,.33,.31),(.26,.26,.38),"d_cloth",.015)
box(solar, "Warning band", (.29,.192,.40),(.18,.023,.042),"d_rust",.002)

tanker = group("KIT / Isolated water cistern")
for x in [-.29,.29]:
    box(tanker, "Concrete rail plinth",(x,0,.074),(.25,.98,.15),"d_aged")
    box(tanker, "Steel saddle",(x,0,.235),(.095,.72,.24),"d_frame")
cylinder(tanker,"Rusted tank shell",(0,0,.57),(.89,.80,.62),"d_rust",.025)
for x in [-.444,.444]:
    cylinder(tanker,"Rolled tank head",(x,0,.57),(.108,.79,.60),"d_sand",.028)
for x in [-.35,-.18,.18,.35]:
    cylinder(tanker,"Ribbed tank collar",(x,0,.57),(.037,.832,.65),"d_frame")
box(tanker,"Access walkway",(0,-.415,.45),(.85,.135,.037),"d_frame")
box(tanker,"Hatch platform",(.20,0,.895),(.31,.37,.045),"d_mark")
box(tanker,"Service hatches",(.22,0,.945),(.18,.25,.102),"d_rust",.016)
for y in [-.16,.16]:
    box(tanker,"Cap locking rail",(.216,y,.93),(.27,.032,.036),"d_frame")
for x in [-.36,-.31]:
    box(tanker,"Service ladder upright",(x,-.423,.45),(.018,.02,.66),"d_mark",.003)
for z in [.21,.30,.39,.48,.57,.66,.75]:
    box(tanker,"Service ladder rung",(-.335,-.43,z),(.066,.029,.021),"d_frame",.002)

relay = group("KIT / Convoy service relay")
box(relay,"Packed foundation",(0,0,.055),(1,1,.11),"d_aged",.025)
box(relay,"Service pod shell",(0,.05,.402),(.86,.78,.73),"d_sand",.03)
box(relay,"Raised dark roof",(0,.02,.79),(.95,.90,.09),"d_frame",.017)
for x in [-.34,.34]:
    box(relay,"Roof vent", (x,.26,.885),(.17,.18,.145),"d_rust",.012)
    for i in range(3):
        box(relay,"Roof cooler", (x,.196+i*.062,.964),(.14,.022,.028),"d_frame",.002)
box(relay,"Weather shutter",(-.17,-.352,.48),(.34,.04,.30),"d_frame")
for z in [.399,.444,.489,.534,.579]:
    box(relay,"Shutter slat",(-.17,-.38,z),(.295,.03,.018),"d_cloth",.002)
box(relay,"Service door",(.245,-.349,.375),(.25,.042,.56),"d_rust")
box(relay,"Door square window",(.245,-.377,.516),(.147,.021,.139),"d_glass")
box(relay,"Lintel marker",(0,-.385,.689),(.69,.024,.044),"d_mark",.002)
for x in [-.39,.39]:
    box(relay,"Steel corner", (x,-.353,.36),(.056,.05,.49),"d_frame")
box(relay,"Filtered air enclosure",(.449,.22,.38),(.10,.31,.31),"d_cloth")
for z in [.291,.344,.396,.449]:
    box(relay,"Filter grille",(.494,.22,z),(.012,.247,.033),"d_frame",.002)

kits = {"solar": solar, "tanker": tanker, "relay": relay}
for name, col in kits.items():
    bpy.ops.object.select_all(action="DESELECT")
    for obj in col.objects:
        obj.select_set(True)
    bpy.context.view_layer.objects.active = col.objects[0]
    bpy.ops.object.join()
    obj = bpy.context.object
    obj.name = f"Dustline_{name}"
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    coords = [v.co.copy() for v in obj.data.vertices]
    lo = [min(v[i] for v in coords) for i in range(3)]
    hi = [max(v[i] for v in coords) for i in range(3)]
    for v in obj.data.vertices:
        for i in range(3):
            v.co[i] = (v.co[i] - lo[i]) / (hi[i] - lo[i]) - (0.5 if i != 2 else 0.0)
    obj.data.update()
    status = bpy.ops.export_scene.fbx(
        filepath=str(out / f"{name}.fbx"), use_selection=True,
        object_types={"MESH"}, bake_anim=False, axis_forward="-Z", axis_up="Y",
    )
    if status != {"FINISHED"}:
        raise RuntimeError(f"FBX export failed: {name}")


def height(x, z):
    soft = math.sin(x*.14+z*.066)*math.sin(z*.15-x*.047)
    ridge = math.sin(z*.081+x*.13)*math.cos(x*.057-z*.08)
    return soft*.56 + ridge*.59 + math.sin(z*.094+math.sin(x*.061)*1.33)*1.25


if args.study:
    study = args.study.resolve()
    study.mkdir(parents=True, exist_ok=True)
    world = group("01 / Dustline Solar Yard")
    hulls = group("02 / Rotated hull guides – enable to inspect")
    surfaces = group("03 / Terrain and convoy trail")
    for n, o in enumerate(obstacles):
        source = kits[o["kit"]].objects[0]
        instance = source.copy()
        world.objects.link(instance)
        instance.name = f"{n+1:02} · {o['kit']}"
        x,z,w,d,h = (o[key] for key in ["x","z","width","depth","height"])
        y = height(x,z) - .16
        instance.location = (x,-z,y)
        instance.scale = (w,d,h)
        instance.rotation_euler.z = math.radians(o.get("yaw",0))
        guide = box(hulls, f"BOX {n+1:02}", (x,-z,y+(h-.65)/2), (w,d,h+.65), "d_mark", 0)
        guide.rotation_euler.z = math.radians(o.get("yaw",0))
        guide.display_type = "WIRE"
        guide.hide_render = True
    for collection in kits.values():
        collection.hide_render = True
        collection.hide_viewport = True
    hulls.hide_viewport = True

    def surface(name, material, nx, nz, locate):
        verts = []
        faces = []
        for j in range(nz+1):
            for i in range(nx+1):
                x,z,bias = locate(i/nx,j/nz)
                verts.append((x,-z,height(x,z)+bias))
                if i < nx and j < nz:
                    a = j*(nx+1)+i
                    faces.append((a,a+nx+1,a+nx+2,a+1))
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata(verts,[],faces)
        mesh.update()
        for face in mesh.polygons:
            face.use_smooth = True
        ob = bpy.data.objects.new(name,mesh)
        surfaces.objects.link(ob)
        mesh.materials.append(materials[material])

    surface("Wind-swept terrain","d_dune",150,150,lambda u,v: ((u-.5)*156,(v-.5)*156,-.02))
    for side in (-1,1):
        surface("Convoy wheel path","d_track",3,120,
                lambda u,v,side=side: (side*1.50+(u-.5)*(.62+.16*math.cos(v*20))+.6*math.sin(v*8),
                                     (v-.5)*87,.035))
    def point(obj, target):
        obj.rotation_euler = (Vector(target)-obj.location).to_track_quat("-Z","Y").to_euler()
    rig = group("04 / Study lighting")
    cam_data = bpy.data.cameras.new("Dustline flyover")
    cam_data.type = "ORTHO"
    cam_data.ortho_scale = 60
    camera = bpy.data.objects.new("Dustline flyover",cam_data)
    rig.objects.link(camera)
    camera.location = (27,39,45)
    point(camera,(0,0,0))
    scene.camera = camera
    sunlight = bpy.data.lights.new("Late desert sun",type="SUN")
    sunlight.energy = 2.45
    sunlight.angle = .085
    sunlight.color = (1,.79,.55)
    sun = bpy.data.objects.new("Late desert sun",sunlight)
    rig.objects.link(sun)
    sun.location = (-29,23,21)
    point(sun,(0,0,0))
    scene.world.use_nodes=True
    sky = scene.world.node_tree.nodes.get("Background")
    sky.inputs["Color"].default_value=(.24,.32,.49,1)
    sky.inputs["Strength"].default_value=.45
    scene.render.engine="CYCLES"
    scene.cycles.samples=24
    scene.cycles.use_denoising=False
    scene.render.resolution_x=1152
    scene.render.resolution_y=864
    scene.render.resolution_percentage=100
    scene.render.image_settings.file_format="JPEG"
    scene.render.image_settings.quality=93
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                area.spaces.active.region_3d.view_perspective="CAMERA"
    bpy.ops.wm.save_as_mainfile(filepath=str(study/"Dustline_Solar_Yard.blend"),compress=True)
    scene.render.filepath=str(study/"Dustline_Solar_Yard_Blender.jpg")
    bpy.ops.render.render(write_still=True)
