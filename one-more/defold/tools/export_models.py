"""Export existing ONE MORE models, Depot Nine and preview effects from Blender 4.3.2."""

from math import cos, radians, sin, tau
from pathlib import Path
import random
import sys
import tempfile

import bpy
from mathutils import Vector

PROJECT = Path(__file__).resolve().parents[2]
GAME = PROJECT / "defold"
OUT = GAME / "assets" / "models"
OUT.mkdir(parents=True, exist_ok=True)
sys.path.insert(0, str(PROJECT / "tools"))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import combat_models
import human_models
from preview_layout import preview_layout


def reset():
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)


def shade_mesh(mesh, environment):
    colors = mesh.color_attributes.new(name="Depot paint", type="BYTE_COLOR", domain="CORNER")
    for face in mesh.polygons:
        mat = mesh.materials[face.material_index] if mesh.materials else None
        color = mat.diffuse_color if mat else (.24,.26,.26,1)
        name = mat.name.lower() if mat else ""
        kind = 1.0
        if environment:
            if any(word in name for word in ("asphalt", "aggregate", "puddled", "rail bed")):
                kind = .23
            elif any(word in name for word in ("concrete", "ivory")):
                kind = .48
            elif any(word in name for word in ("steel", "sage", "rust", "dark", "copper")):
                kind = .70
            elif "glass" in name:
                kind = .83
        for index in face.loop_indices:
            colors.data[index].color = (*color[:3], kind)
    mesh.color_attributes.active_color = colors


def export(key, skin=False):
    objects = [obj for obj in bpy.context.scene.objects if obj.type in {"MESH", "ARMATURE"}]
    bpy.ops.object.select_all(action="DESELECT")
    for obj in objects:
        if obj.type == "MESH":
            shade_mesh(obj.data, key == "depot")
            # The preview renderer reads painted vertex colours. Keep a shared white
            # surface so the exporter does not pack unused image maps or split batches.
            if "Depot vertex surface" not in bpy.data.materials:
                paint = bpy.data.materials.new("Depot vertex surface")
                paint.diffuse_color = (1, 1, 1, 1)
            obj.data.materials.clear()
            obj.data.materials.append(bpy.data.materials["Depot vertex surface"])
            obj.data.polygons.foreach_set("material_index", [0] * len(obj.data.polygons))
        obj.select_set(True)
    if not skin:
        # Apply modelling modifiers and flatten animated Godot marker objects into
        # one mesh for these static silhouettes. Vega retains her skinned rig.
        bpy.ops.object.convert(target="MESH")
        for obj in bpy.context.selected_objects:
            matrix = obj.matrix_world.copy()
            obj.parent = None
            obj.matrix_world = matrix
        bpy.context.view_layer.objects.active = bpy.context.selected_objects[0]
        bpy.ops.object.join()
        merged = bpy.context.view_layer.objects.active.data
        merged.validate(verbose=False, clean_customdata=False)
        merged.update()
    result = bpy.ops.export_scene.gltf(filepath=str(OUT / (key + ".glb")), export_format="GLB",
        use_selection=True, export_animations=skin, export_animation_mode="NLA_TRACKS",
        export_vertex_color="ACTIVE", export_all_vertex_colors=True)
    if result != {"FINISHED"}:
        raise RuntimeError(f"Export failed for {key}")


def material(name, color):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*color, 1)
    return mat


def block(name, x, z, width, length, y, height, paint):
    # Blender Y is minus the arena's forward (Defold Z) axis.
    bpy.ops.mesh.primitive_cube_add(size=1, location=(x, -z, y + height / 2))
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = (width, length, height)
    obj.data.materials.append(paint)
    return obj


def put_kit(source, root):
    bpy.ops.import_scene.fbx(filepath=str(root / (source["kit"] + ".fbx")))
    obj = next(obj for obj in bpy.context.selected_objects if obj.type == "MESH")
    corners = [obj.matrix_world @ Vector(corner) for corner in obj.bound_box]
    low = Vector(tuple(min(c[i] for c in corners) for i in range(3)))
    high = Vector(tuple(max(c[i] for c in corners) for i in range(3)))
    size = high - low
    center = (low + high) / 2
    angle = radians(source["yaw"])
    transform = obj.matrix_world.copy()
    for v in obj.data.vertices:
        p = transform @ v.co
        x = (p.x - center.x) / size.x * source["width"]
        forward = (p.y - center.y) / size.y * source["depth"]
        v.co = (source["x"] + x*cos(angle) - forward*sin(angle),
                -source["z"] + x*sin(angle) + forward*cos(angle),
                (p.z - low.z) / size.z * source["height"])
    obj.matrix_world.identity()
    obj.name = source["kit"] + " from Depot Nine"


def yard():
    reset()
    root = PROJECT / "unity" / "Assets" / "Resources" / "OneMore" / "Arenas" / "City"
    layout = preview_layout(root / "layout.json")
    for prop in layout["obstacles"]:
        put_kit(prop, root)
    gravel = material("Weathered depot aggregate", (.115, .103, .077))
    road = material("Weathered asphalt", (.071, .087, .094))
    concrete = material("Concrete service lanes", (.182, .19, .177))
    stripe = material("Faded amber route paint", (.55, .28, .064))
    rubber = material("Rail bed", (.041, .043, .040))
    steel = material("Rust and burnished rail", (.21, .134, .091))
    cracks = material("Expansion joints", (.042, .042, .038))
    green = material("Dry verge grass", (.15, .16, .051))
    olive = material("Verge new shoots", (.225, .216, .071))
    puddle = material("Puddled shoulder", (.049, .084, .096))
    concrete_bright = material("Chipped concrete loading docks", (.29,.261,.209))
    copper = material("Amber rails", (.47,.170,.043))
    painted_steel = material("Weathered red steel", (.245,.078,.045))
    slate = material("Dark graphite conductor", (.035,.047,.06))
    glass = material("Blue glass lamp", (.085,.48,.56))
    shade = material("Dark industrial duct", (.084,.102,.107))
    for px,pz in ((-9.4,-10),(10.1,-8),(20,5.4),(-20,1.5)):
        side=1 if px>0 else -1
        # Exterior conduit and cooling units along the accessible warehouse sides.
        for dv in (-1.02,1.02):
            at=px-side*2.7
            block("Cooling plenum",at,pz+dv,.9,1.46,1.05,.43,steel)
            for i in range(5):
                block("Raised vent fin",at-side*.48,pz+dv-.50+i*.25,.08,.105,.99,.54,shade)
        for dz in (-2.43,2.4):
            block("Industrial lamp post",px-side*2.94,pz+dz,.13,.14,.02,3.8,slate)
            block("Lamp arm",px-side*3.1,pz+dz,.5,.18,3.69,.13,steel)
            block("Recessed lamp",px-side*3.35,pz+dz,.24,.14,3.64,.09,glass)
        combat_models.shaft("Electrical conduit",(px-side*2.79,-pz-1.6,2.48),
                            (px-side*2.79,-pz+1.6,2.48),.035,steel,None,8)
    # Gantry, weathered couplers and lamps in the far yard. Small hardware is
    # grouped into the same scenery mesh, which keeps the draw call count flat.
    for x in (-7.15,7.15):
        block("Gantry foot",x,-16,.56,.63,0,.26,concrete)
        block("Riveted gantry column",x,-16,.26,.32,.12,4.7,painted_steel)
        block("Outer stiffener",x,-15.82,.38,.07,.30,4.42,steel)
    block("Overhead truss",0,-16,14.55,.29,4.57,.23,painted_steel)
    block("Overhead upper chord",0,-16,14.55,.22,5.15,.135,steel)
    for i in range(15):
        x=-7.00+i*.98
        combat_models.shaft("Overhead bracing",(x,16,4.75),(x+.82,16,5.18),.038,steel,None,6)
        if i%3==1:
            block("Gantry light",x,-16.12,.28,.18,4.48,.10,glass)
    for z in (-12,3,12):
        block("Electrical cabinet foot",-6.64,z,.53,.44,.03,.13,concrete)
        block("Electrical cabinet",-6.64,z,.38,.34,.15,.63,shade)
        block("Cabinet access latch",-6.42,z+.085,.06,.055,.49,.11,steel)
        block("Cabinet status lamp",-6.42,z,.06,.075,.63,.055,glass)
    block("Loading apron left", -8, -4, 4.5, 14, -.008, .067, concrete_bright)
    block("Loading apron right", 8.3, -3.1, 4.8, 13, -.009, .067, concrete)
    for x,z,w,h,ang in [(-2,-4,2.1,1.15,.19),(3,-8,2.6,1.25,-.2),(2.2,1.7,1.55,1.02,.08)]:
        for i in range(3):
            bpy.ops.mesh.primitive_circle_add(vertices=15, radius=1, fill_type='NGON', location=(x+i*.24,-z+i*.19,.018+i*.0006))
            patch=bpy.context.object
            patch.name="Water across asphalt cracks"
            patch.scale=(w*.58*(1-i*.17),h*.55*(1-i*.2),1)
            patch.rotation_euler.z=ang+i*.3
            patch.data.materials.append(puddle)
    for start in [-11, -7, 2, 6]:
        block("Loading bay grating", -6.68,start,.36,1.25,.04,.025,rubber)
        for i in range(7):
            block("Weathered grating bar", -6.68,start-.52+i*.17,.32,.045,.065,.016,steel)
    for x in (-5.85,5.75):
        for z in (-10.9,-7.2,3.8,6.6):
            block("Dock bollard base",x,z,.39,.39,.02,.15,steel)
            block("Dock bollard",x,z,.14,.14,.16,.74,copper)
    block("Ground beyond arena", 0, 0, 180, 180, -.19, .18, gravel)
    block("Main asphalt", 0, 0, 13, 144, -.025, .04, road)
    block("Transfer lane", 0, 16, 95, 10, -.006, .025, road)
    for x in (-7.15, 7.15):
        block("Concrete drainage curb", x, 0, .35, 143, .01, .12, concrete)
    for z in range(-70, 71, 4):
        block("Road marking", 0, z, .13, 1.65, .021, .014, stripe)
        for x in (-10.0, 10.0):
            block("Concrete apron", x, z, 5.2, 3.92, -.014, .029, concrete)
    for x in (-18, 19):
        block("Rail ballast", x, 0, 3.6, 144, -.008, .041, rubber)
        for side in (-.68, .68):
            block("Steel rail", x + side, 0, .10, 144, .08, .11, steel)
        for z in range(-71, 72, 2):
            block("Rail sleeper", x, z, 2.6, .32, .03, .052, steel)
    for i in range(-6, 7):
        block("Loading bay marking", i * .29, -7, .12, 1.25, .026, .016, stripe)
    for z in range(-10, 12, 4):
        block("Surface cuts", 3.9, z, 2.1, .06, .021, .011, cracks).rotation_euler.z = .27
    rng = random.Random(397)
    vertices, faces, shades = [], [], []
    for i in range(320):
        x = rng.choice((-1, 1)) * rng.choice((7.62, 12.9, 15.9, 21.3)) + rng.uniform(-.3, .3)
        z = rng.uniform(-68, 68)
        if any(abs(x-p["x"]) < p["width"]/2 and abs(z-p["z"]) < p["depth"]/2 for p in layout["obstacles"]):
            continue
        for blade in range(4):
            direction = rng.uniform(0, tau)
            height = rng.uniform(.12, .4)
            offset = Vector((cos(direction), sin(direction), 0))
            foot = Vector((x + rng.uniform(-.22,.22), -z + rng.uniform(-.22,.22), .04))
            start = len(vertices)
            vertices += [foot - offset*.028, foot + offset*.028, foot + offset*(height*.49) + Vector((0,0,height))]
            faces += [(start,start+1,start+2), (start+2,start+1,start)]
            shades += [blade%2]*2
    mesh = bpy.data.meshes.new("Brittle grasses in depot seams")
    mesh.from_pydata(vertices, [], faces)
    for paint in (green, olive):
        mesh.materials.append(paint)
    for face, color in zip(mesh.polygons, shades):
        face.material_index = color
    bpy.context.collection.objects.link(bpy.data.objects.new("Dry grass verge",mesh))
    # Loose curbside rubble gives the warehouse edges depth without blocking routes.
    for _ in range(68):
        x = rng.choice((-1,1))*rng.uniform(6.6,11.7)
        z = rng.uniform(-17,11)
        bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=1, location=(x,-z,.05))
        debris=bpy.context.object
        debris.scale=(rng.uniform(.08,.22),rng.uniform(.08,.24),rng.uniform(.04,.12))
        debris.rotation_euler.z=rng.uniform(0,tau)
        debris.data.materials.append(rng.choice((concrete_bright, gravel, cracks)))
    export("depot")


def actors():
    reset()
    with tempfile.TemporaryDirectory(prefix="one-more-vega-") as temp:
        human_models.Operator("vega").export(Path(temp))
        export("vega", skin=True)
    graphite = combat_models.material("Graphite", (.07,.09,.11), .5)
    steel = combat_models.material("Steel", (.26,.31,.32), .6)
    for name, make in (("scout",combat_models.scout), ("armored",combat_models.armored),
                       ("boss",combat_models.overlord), ("crate",combat_models.supply_case)):
        reset()
        make(graphite,steel)
        export(name)
    for name, color, size in (("shot",(1,.48,.06),(.075,.6,.075)),
                              ("shard",(.07,.55,1),(.12,.12,.17)),
                              ("flash",(1,.64,.14),(.16,.16,.16))):
        reset()
        bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=1)
        obj = bpy.context.object
        obj.scale = size
        obj.data.materials.append(material(name,color))
        export(name)


actors()
yard()
