"""
ONE MORE 0.5.0 — Blender 4.3 3D Arsenal & Animated Loot Cases Generator
Builds:
  - 16 distinct sculpted PBR 3D weapons (wpn_00.glb .. wpn_15.glb)
    each with Idle, Fire (recoil/blowback/spin), and Inspect animations baked in Blender!
  - 3 sculpted PBR animated 3D loot cases (case_standard.glb, case_tactical.glb, case_elite.glb)
    each with hinged lid & rising glowing core + Idle and Open animations!

Coordinate convention (glTF export_yup=True):
  - Blender +X -> glTF +X (Right)
  - Blender +Z -> glTF +Y (Up)
  - Blender -Y -> glTF +Z (Forward barrel direction!)
  - Local origin (0, 0, 0) = grip center inside hero's right hand!
"""

import math
import os
import bpy
import bmesh
from mathutils import Vector, Euler

OUT_DIR = "/root/one-more-repo/one-more/filament/app/src/main/assets/models"
os.makedirs(OUT_DIR, exist_ok=True)


def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.fps = 30
    scene.frame_start = 0
    scene.frame_end = 48


def make_mat(name, base_rgba, metallic=0.75, roughness=0.32, emissive_rgba=None, emissive_strength=0.0):
    mat = bpy.data.materials.new(name=name)
    mat.use_nodes = True
    nt = mat.node_tree
    nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    bsdf = nt.nodes.new("ShaderNodeBsdfPrincipled")
    bsdf.inputs["Base Color"].default_value = base_rgba
    bsdf.inputs["Metallic"].default_value = metallic
    bsdf.inputs["Roughness"].default_value = roughness
    if emissive_rgba is not None and emissive_strength > 0.0:
        bsdf.inputs["Emission Color"].default_value = emissive_rgba
        bsdf.inputs["Emission Strength"].default_value = emissive_strength
    nt.links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
    return mat


def hex_rgba(hex_str, alpha=1.0):
    s = hex_str.strip().lstrip("#")
    r = int(s[0:2], 16) / 255.0
    g = int(s[2:4], 16) / 255.0
    b = int(s[4:6], 16) / 255.0
    # sRGB to linear for Blender Principled BSDF
    return (pow(r, 2.2), pow(g, 2.2), pow(b, 2.2), alpha)


def add_box(name, size, loc, rot=(0, 0, 0), bevel=0.008, mat=None, parent=None):
    mesh = bpy.data.meshes.new(name)
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    bmesh.ops.scale(bm, vec=Vector(size), verts=bm.verts)
    if bevel > 0.0:
        bmesh.ops.bevel(
            bm,
            geom=list(bm.edges),
            offset=min(bevel, min(size) * 0.32),
            segments=2,
            affect='EDGES',
            clamp_overlap=True,
        )
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    obj.location = Vector(loc)
    obj.rotation_euler = Euler(rot, 'XYZ')
    if mat:
        obj.data.materials.append(mat)
    if parent:
        obj.parent = parent
    for p in obj.data.polygons:
        p.use_smooth = True
    return obj


def add_cyl(name, radius, depth, loc, rot=(0, 0, 0), segs=16, mat=None, parent=None, radius2=None):
    mesh = bpy.data.meshes.new(name)
    bm = bmesh.new()
    r2 = radius if radius2 is None else radius2
    bmesh.ops.create_cone(
        bm,
        cap_ends=True,
        cap_tris=False,
        segments=segs,
        radius1=radius,
        radius2=r2,
        depth=depth,
    )
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    obj.location = Vector(loc)
    obj.rotation_euler = Euler(rot, 'XYZ')
    if mat:
        obj.data.materials.append(mat)
    if parent:
        obj.parent = parent
    for p in obj.data.polygons:
        p.use_smooth = True
    return obj


def add_torus_ring(name, major_r, minor_r, loc, rot=(0, 0, 0), mat=None, parent=None):
    bpy.ops.mesh.primitive_torus_add(
        major_segments=24,
        minor_segments=10,
        major_radius=major_r,
        minor_radius=minor_r,
        location=loc,
        rotation=rot,
    )
    obj = bpy.context.active_object
    obj.name = name
    if mat:
        obj.data.materials.append(mat)
    if parent:
        obj.parent = parent
    for p in obj.data.polygons:
        p.use_smooth = True
    return obj


def push_action_to_nla(obj, action, track_name):
    if obj.animation_data is None:
        obj.animation_data_create()
    track = obj.animation_data.nla_tracks.new()
    track.name = track_name
    strip = track.strips.new(track_name, int(action.frame_range[0]), action)
    strip.name = track_name
    obj.animation_data.action = None


def set_kf(obj, frame, loc=None, rot=None, scale=None):
    if loc is not None:
        obj.location = Vector(loc)
        obj.keyframe_insert(data_path="location", frame=frame)
    if rot is not None:
        obj.rotation_euler = Euler(rot, 'XYZ')
        obj.keyframe_insert(data_path="rotation_euler", frame=frame)
    if scale is not None:
        obj.scale = Vector(scale)
        obj.keyframe_insert(data_path="scale", frame=frame)


def build_weapon(spec):
    """
    Build one multi-part sci-fi/tactical 3D weapon with:
      - Root node 'WpnRoot' (recoil & inspect)
      - Slide/Shroud node 'WpnSlide' (blowback on Fire)
      - Barrel/Spinner node 'WpnSpin' (rotary spin or coil pulse on Fire/Idle)
      - 3 baked NLA actions: Idle, Fire, Inspect
    """
    reset_scene()

    wid = spec["id"]
    style = spec["style"]  # pistol, smg, rifle, shotgun, dmr, twin_smg, auto_shotgun, plasma, minigun, arc, magma, railgun, solar, phantom, eclipse, phoenix
    body_col = hex_rgba(spec["body"])
    trim_col = hex_rgba(spec["trim"])
    glow_col = hex_rgba(spec["glow"])
    glow_str = spec.get("glow_str", 4.5)

    m_body = make_mat("WpnBody", body_col, metallic=0.82, roughness=0.28)
    m_dark = make_mat("WpnDark", (0.04, 0.05, 0.07, 1.0), metallic=0.65, roughness=0.45)
    m_trim = make_mat("WpnTrim", trim_col, metallic=0.90, roughness=0.22)
    m_glow = make_mat("WpnGlow", glow_col, metallic=0.15, roughness=0.18, emissive_rgba=glow_col, emissive_strength=glow_str)

    # Keep WpnRoot 100% UNANIMATED so Filament world placement (hand bone attach!) is NEVER overwritten by Animator!
    outer_root = bpy.data.objects.new("WpnRoot", None)
    bpy.context.collection.objects.link(outer_root)

    root = bpy.data.objects.new("WpnAnim", None)
    bpy.context.collection.objects.link(root)
    root.parent = outer_root

    slide = bpy.data.objects.new("WpnSlide", None)
    bpy.context.collection.objects.link(slide)
    slide.parent = root

    spin = bpy.data.objects.new("WpnSpin", None)
    bpy.context.collection.objects.link(spin)
    spin.parent = root

    # Ergonomic grip ALWAYS at (0, 0, 0) angled slightly backward (+Y in Blender = -Z in glTF)
    add_box("Grip", (0.042, 0.068, 0.135), (0.0, 0.015, -0.045), rot=(0.24, 0, 0), bevel=0.008, mat=m_dark, parent=root)
    add_box("TriggerGuard", (0.028, 0.075, 0.036), (0.0, -0.055, -0.015), bevel=0.004, mat=m_dark, parent=root)

    # Geometry per weapon archetype (all forward along -Y in Blender -> +Z in glTF!)
    if style == "pistol":
        # Compact tactical pulse pistol
        add_box("Receiver", (0.056, 0.25, 0.068), (0.0, -0.08, 0.058), bevel=0.01, mat=m_body, parent=root)
        add_box("TopSlide", (0.052, 0.24, 0.042), (0.0, -0.085, 0.095), bevel=0.008, mat=m_trim, parent=slide)
        add_cyl("Barrel", 0.018, 0.14, (0.0, -0.22, 0.078), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=root)
        add_box("CoreStrip", (0.058, 0.13, 0.016), (0.0, -0.10, 0.088), bevel=0.003, mat=m_glow, parent=spin)
        add_box("Sight", (0.032, 0.055, 0.032), (0.0, -0.05, 0.132), bevel=0.005, mat=m_glow, parent=root)

    elif style == "smg":
        # Compact Vector-style rapid SMG with extended angled mag + suppressor
        add_box("Receiver", (0.068, 0.34, 0.092), (0.0, -0.12, 0.065), bevel=0.012, mat=m_body, parent=root)
        add_box("FrontBlock", (0.062, 0.12, 0.13), (0.0, -0.22, 0.015), bevel=0.01, mat=m_trim, parent=root)
        add_box("Mag", (0.038, 0.055, 0.19), (0.0, -0.20, -0.095), rot=(-0.18, 0, 0), bevel=0.006, mat=m_dark, parent=root)
        add_cyl("Suppressor", 0.024, 0.18, (0.0, -0.35, 0.068), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=slide)
        add_box("Rail", (0.036, 0.26, 0.024), (0.0, -0.12, 0.122), bevel=0.004, mat=m_dark, parent=root)
        add_box("GlowCore", (0.072, 0.16, 0.018), (0.0, -0.14, 0.075), bevel=0.004, mat=m_glow, parent=spin)

    elif style == "rifle":
        # Classic tactical assault rifle with stock, curved mag, holo sight, barrel shroud
        add_box("Stock", (0.052, 0.22, 0.082), (0.0, 0.14, 0.045), bevel=0.01, mat=m_dark, parent=root)
        add_box("Receiver", (0.070, 0.42, 0.095), (0.0, -0.14, 0.065), bevel=0.012, mat=m_body, parent=root)
        add_box("Shroud", (0.064, 0.28, 0.076), (0.0, -0.38, 0.068), bevel=0.01, mat=m_trim, parent=slide)
        add_cyl("Barrel", 0.020, 0.24, (0.0, -0.56, 0.070), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=root)
        add_box("Mag", (0.040, 0.072, 0.17), (0.0, -0.16, -0.055), rot=(-0.22, 0, 0), bevel=0.006, mat=m_dark, parent=root)
        add_box("HoloFrame", (0.046, 0.095, 0.050), (0.0, -0.09, 0.138), bevel=0.006, mat=m_dark, parent=root)
        add_box("GlowStrip", (0.074, 0.22, 0.018), (0.0, -0.34, 0.072), bevel=0.004, mat=m_glow, parent=spin)

    elif style == "shotgun":
        # Heavy tactical pump shotgun with thick twin tubes & pump forend
        add_box("Stock", (0.058, 0.22, 0.092), (0.0, 0.14, 0.032), rot=(0.12, 0, 0), bevel=0.012, mat=m_dark, parent=root)
        add_box("Receiver", (0.082, 0.34, 0.105), (0.0, -0.11, 0.065), bevel=0.014, mat=m_body, parent=root)
        add_cyl("TopBarrel", 0.028, 0.48, (0.0, -0.42, 0.092), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=root)
        add_cyl("MagTube", 0.024, 0.44, (0.0, -0.40, 0.042), rot=(math.pi * 0.5, 0, 0), mat=m_trim, parent=root)
        add_box("Pump", (0.078, 0.18, 0.062), (0.0, -0.36, 0.038), bevel=0.012, mat=m_trim, parent=slide)
        add_box("GlowChoke", (0.064, 0.075, 0.064), (0.0, -0.64, 0.078), bevel=0.008, mat=m_glow, parent=spin)

    elif style == "cryo":
        # Cryo Carbine — sleek frost coils & glowing cyan cooling fins
        add_box("Stock", (0.054, 0.20, 0.078), (0.0, 0.13, 0.052), bevel=0.01, mat=m_body, parent=root)
        add_box("Receiver", (0.074, 0.44, 0.096), (0.0, -0.15, 0.068), bevel=0.014, mat=m_body, parent=root)
        add_cyl("CryoCore", 0.036, 0.28, (0.0, -0.36, 0.072), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)
        for i in range(4):
            add_box(f"Fin{i}", (0.092, 0.024, 0.092), (0.0, -0.25 - i * 0.068, 0.072), bevel=0.005, mat=m_trim, parent=slide)
        add_cyl("Nozzle", 0.024, 0.18, (0.0, -0.56, 0.072), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=root)
        add_box("Optic", (0.042, 0.12, 0.044), (0.0, -0.12, 0.138), bevel=0.007, mat=m_dark, parent=root)

    elif style == "dmr":
        # Long-barrel Marksman Rail DMR with tall sniper scope & muzzle brake
        add_box("Stock", (0.054, 0.26, 0.092), (0.0, 0.16, 0.045), bevel=0.01, mat=m_dark, parent=root)
        add_box("Receiver", (0.072, 0.44, 0.098), (0.0, -0.14, 0.068), bevel=0.012, mat=m_body, parent=root)
        add_box("Handguard", (0.062, 0.36, 0.074), (0.0, -0.44, 0.072), bevel=0.01, mat=m_trim, parent=slide)
        add_cyl("LongBarrel", 0.019, 0.36, (0.0, -0.72, 0.074), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=root)
        add_box("MuzzleBrake", (0.052, 0.095, 0.044), (0.0, -0.90, 0.074), bevel=0.006, mat=m_trim, parent=slide)
        add_cyl("ScopeTube", 0.026, 0.28, (0.0, -0.15, 0.152), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=root)
        add_cyl("ScopeLens", 0.032, 0.04, (0.0, -0.29, 0.152), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)
        add_box("GlowLine", (0.076, 0.34, 0.014), (0.0, -0.42, 0.074), bevel=0.003, mat=m_glow, parent=spin)

    elif style == "twin_smg":
        # Twin-Barrel Pulse SMG — wide twin reciprocating barrels + side power cell
        add_box("Receiver", (0.105, 0.36, 0.094), (0.0, -0.13, 0.066), bevel=0.014, mat=m_body, parent=root)
        add_cyl("BarrelL", 0.022, 0.28, (-0.032, -0.40, 0.074), rot=(math.pi * 0.5, 0, 0), mat=m_trim, parent=slide)
        add_cyl("BarrelR", 0.022, 0.28, (0.032, -0.40, 0.074), rot=(math.pi * 0.5, 0, 0), mat=m_trim, parent=slide)
        add_cyl("SideCell", 0.032, 0.15, (0.065, -0.14, 0.048), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)
        add_box("GlowBridge", (0.092, 0.12, 0.024), (0.0, -0.34, 0.074), bevel=0.005, mat=m_glow, parent=spin)

    elif style == "auto_shotgun":
        # Drum-mag automatic heavy shotgun
        add_box("Stock", (0.064, 0.22, 0.096), (0.0, 0.14, 0.045), bevel=0.012, mat=m_dark, parent=root)
        add_box("Receiver", (0.092, 0.44, 0.115), (0.0, -0.15, 0.072), bevel=0.014, mat=m_body, parent=root)
        add_cyl("DrumMag", 0.095, 0.092, (0.0, -0.18, -0.045), rot=(math.pi * 0.5, 0, 0), mat=m_trim, parent=root)
        add_cyl("HeavyBarrel", 0.036, 0.34, (0.0, -0.48, 0.082), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=slide)
        add_box("ShroudTop", (0.086, 0.28, 0.048), (0.0, -0.44, 0.112), bevel=0.008, mat=m_trim, parent=slide)
        add_box("GlowVent", (0.096, 0.20, 0.022), (0.0, -0.42, 0.082), bevel=0.004, mat=m_glow, parent=spin)

    elif style == "plasma":
        # Plasma Rifle "Orion" — exposed glowing violet energy chamber & twin magnetic prongs
        add_box("Stock", (0.058, 0.22, 0.088), (0.0, 0.14, 0.052), bevel=0.012, mat=m_body, parent=root)
        add_box("Chassis", (0.088, 0.42, 0.112), (0.0, -0.14, 0.072), bevel=0.014, mat=m_body, parent=root)
        add_cyl("PlasmaChamber", 0.046, 0.22, (0.0, -0.34, 0.076), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)
        add_box("ProngTop", (0.048, 0.34, 0.032), (0.0, -0.46, 0.132), bevel=0.008, mat=m_trim, parent=slide)
        add_box("ProngBot", (0.048, 0.34, 0.032), (0.0, -0.46, 0.020), bevel=0.008, mat=m_trim, parent=slide)
        add_torus_ring("MuzzleRing", 0.048, 0.012, (0.0, -0.60, 0.076), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)

    elif style == "minigun":
        # 6-Barrel Rotary Vulcan Minigun (WpnSpin rotates 360 deg on Fire!)
        add_box("MotorHousing", (0.145, 0.34, 0.145), (0.0, -0.06, 0.068), bevel=0.02, mat=m_body, parent=root)
        add_box("TopHandle", (0.036, 0.22, 0.032), (0.0, -0.06, 0.185), bevel=0.006, mat=m_trim, parent=root)
        add_box("AmmoBox", (0.11, 0.16, 0.14), (0.095, -0.10, -0.035), bevel=0.012, mat=m_dark, parent=root)
        # Pivot spinner at barrel centerline
        spin.location = Vector((0.0, -0.24, 0.068))
        for i in range(6):
            ang = i * (math.pi * 2.0 / 6.0)
            bx = math.cos(ang) * 0.046
            bz = math.sin(ang) * 0.046
            add_cyl(f"RotBarrel{i}", 0.015, 0.56, (bx, -0.28, bz), rot=(math.pi * 0.5, 0, 0), segs=10, mat=m_dark, parent=spin)
        add_cyl("ClampMid", 0.068, 0.045, (0.0, -0.26, 0.0), rot=(math.pi * 0.5, 0, 0), mat=m_trim, parent=spin)
        add_cyl("ClampFront", 0.068, 0.045, (0.0, -0.48, 0.0), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)

    elif style == "arc":
        # Arc Tesla Cannon — triple glowing induction rings around central copper-cyan spire
        add_box("Generator", (0.115, 0.36, 0.125), (0.0, -0.10, 0.068), bevel=0.016, mat=m_body, parent=root)
        add_cyl("CoreRod", 0.022, 0.52, (0.0, -0.44, 0.074), rot=(math.pi * 0.5, 0, 0), mat=m_trim, parent=root)
        for i, y_off in enumerate([-0.30, -0.44, -0.58]):
            r = 0.072 - i * 0.012
            add_torus_ring(f"TeslaCoil{i}", r, 0.013, (0.0, y_off, 0.074), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)
        add_cyl("EmitterTip", 0.032, 0.06, (0.0, -0.71, 0.074), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=slide, radius2=0.010)

    elif style == "magma":
        # Magma Grenade Launcher — revolving 6-chamber fiery cylinder + heavy wide bore
        add_box("Stock", (0.068, 0.22, 0.105), (0.0, 0.14, 0.042), bevel=0.014, mat=m_dark, parent=root)
        add_box("Frame", (0.115, 0.42, 0.132), (0.0, -0.14, 0.075), bevel=0.016, mat=m_body, parent=root)
        spin.location = Vector((0.0, -0.18, 0.055))
        add_cyl("RevolverDrum", 0.076, 0.16, (0.0, 0.0, 0.0), rot=(math.pi * 0.5, 0, 0), segs=12, mat=m_trim, parent=spin)
        for i in range(6):
            ang = i * (math.pi * 2.0 / 6.0)
            add_cyl(f"Shell{i}", 0.020, 0.17, (math.cos(ang) * 0.046, 0.0, math.sin(ang) * 0.046), rot=(math.pi * 0.5, 0, 0), segs=8, mat=m_glow, parent=spin)
        add_cyl("WideBore", 0.052, 0.34, (0.0, -0.46, 0.088), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=slide)
        add_torus_ring("MuzzleHeat", 0.056, 0.013, (0.0, -0.62, 0.088), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=slide)

    elif style == "railgun":
        # Legendary Gauss Railgun "Titan" — long twin parallel magnetic acceleration rails + glowing channel
        add_box("Stock", (0.066, 0.26, 0.105), (0.0, 0.16, 0.052), bevel=0.012, mat=m_body, parent=root)
        add_box("Capacitor", (0.102, 0.42, 0.125), (0.0, -0.14, 0.072), bevel=0.014, mat=m_body, parent=root)
        add_box("RailL", (0.028, 0.62, 0.078), (-0.046, -0.56, 0.078), bevel=0.008, mat=m_trim, parent=slide)
        add_box("RailR", (0.028, 0.62, 0.078), (0.046, -0.56, 0.078), bevel=0.008, mat=m_trim, parent=slide)
        add_box("CoreBeam", (0.028, 0.60, 0.028), (0.0, -0.54, 0.078), bevel=0.005, mat=m_glow, parent=spin)
        for i in range(4):
            add_box(f"Bridge{i}", (0.118, 0.030, 0.096), (0.0, -0.34 - i * 0.15, 0.078), bevel=0.006, mat=m_dark, parent=root)

    elif style == "solar":
        # Legendary Solar Lance "Solaris X" — golden angelic wing-shrouds & radiant solar crystal
        add_box("Stock", (0.060, 0.24, 0.090), (0.0, 0.15, 0.052), bevel=0.012, mat=m_body, parent=root)
        add_box("Body", (0.088, 0.46, 0.112), (0.0, -0.15, 0.072), bevel=0.014, mat=m_body, parent=root)
        add_box("WingL", (0.022, 0.44, 0.085), (-0.066, -0.44, 0.092), rot=(0, -0.35, 0), bevel=0.006, mat=m_trim, parent=slide)
        add_box("WingR", (0.022, 0.44, 0.085), (0.066, -0.44, 0.092), rot=(0, 0.35, 0), bevel=0.006, mat=m_trim, parent=slide)
        add_cyl("SolarCore", 0.038, 0.48, (0.0, -0.46, 0.074), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)
        add_cyl("SolarTip", 0.044, 0.12, (0.0, -0.74, 0.074), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin, radius2=0.008)

    elif style == "eclipse":
        # Mythic Void Rail-Cannon "Eclipse Omega" — floating spinning void rings around dark twin-blade rails
        add_box("Stock", (0.068, 0.26, 0.102), (0.0, 0.16, 0.048), bevel=0.014, mat=m_dark, parent=root)
        add_box("Chassis", (0.098, 0.46, 0.122), (0.0, -0.15, 0.072), bevel=0.016, mat=m_body, parent=root)
        add_box("BladeTop", (0.032, 0.56, 0.046), (0.0, -0.54, 0.132), bevel=0.008, mat=m_trim, parent=slide)
        add_box("BladeBot", (0.032, 0.56, 0.046), (0.0, -0.54, 0.016), bevel=0.008, mat=m_trim, parent=slide)
        spin.location = Vector((0.0, -0.48, 0.074))
        add_cyl("VoidCore", 0.026, 0.52, (0.0, 0.0, 0.0), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)
        add_torus_ring("HaloA", 0.082, 0.013, (0.0, 0.10, 0.0), rot=(math.pi * 0.5, 0.25, 0), mat=m_glow, parent=spin)
        add_torus_ring("HaloB", 0.068, 0.012, (0.0, -0.10, 0.0), rot=(math.pi * 0.5, -0.25, 0), mat=m_trim, parent=spin)

    else:  # phoenix
        # Mythic Battle Pass Grand Prize "Vanguard Phoenix" — gold/crimson hyper-rifle with triple plasma rails & winged shroud
        add_box("Stock", (0.064, 0.26, 0.102), (0.0, 0.16, 0.052), bevel=0.014, mat=m_body, parent=root)
        add_box("Chassis", (0.104, 0.48, 0.128), (0.0, -0.15, 0.076), bevel=0.016, mat=m_body, parent=root)
        add_box("CrestL", (0.024, 0.52, 0.095), (-0.076, -0.44, 0.105), rot=(0, -0.42, 0), bevel=0.007, mat=m_trim, parent=slide)
        add_box("CrestR", (0.024, 0.52, 0.095), (0.076, -0.44, 0.105), rot=(0, 0.42, 0), bevel=0.007, mat=m_trim, parent=slide)
        add_cyl("CenterBarrel", 0.030, 0.58, (0.0, -0.52, 0.082), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)
        add_cyl("SideBarrelL", 0.018, 0.48, (-0.044, -0.48, 0.058), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=slide)
        add_cyl("SideBarrelR", 0.018, 0.48, (0.044, -0.48, 0.058), rot=(math.pi * 0.5, 0, 0), mat=m_dark, parent=slide)
        spin.location = Vector((0.0, -0.52, 0.082))
        add_torus_ring("PhoenixHalo", 0.074, 0.014, (0.0, -0.06, 0.0), rot=(math.pi * 0.5, 0, 0), mat=m_glow, parent=spin)

    spin_loc0 = tuple(spin.location)
    is_rotary = style in ("minigun", "magma", "eclipse", "phoenix")

    # ---- Animation 1: Idle (0..48 frames = 1.6s) ----
    act_idle_r = bpy.data.actions.new("Idle")
    root.animation_data_create()
    root.animation_data.action = act_idle_r
    set_kf(root, 0, loc=(0, 0, 0), rot=(0, 0, 0))
    set_kf(root, 24, loc=(0, 0, 0.008), rot=(0.02, 0, 0))
    set_kf(root, 48, loc=(0, 0, 0), rot=(0, 0, 0))
    push_action_to_nla(root, act_idle_r, "Idle")

    act_idle_s = bpy.data.actions.new("Idle_Spin")
    spin.animation_data_create()
    spin.animation_data.action = act_idle_s
    set_kf(spin, 0, loc=spin_loc0, rot=(0, 0, 0), scale=(1, 1, 1))
    if is_rotary:
        set_kf(spin, 24, loc=spin_loc0, rot=(0, math.pi, 0), scale=(1.03, 1.0, 1.03))
        set_kf(spin, 48, loc=spin_loc0, rot=(0, math.pi * 2.0, 0), scale=(1, 1, 1))
    else:
        set_kf(spin, 24, loc=spin_loc0, rot=(0, 0, 0), scale=(1.05, 1.0, 1.05))
        set_kf(spin, 48, loc=spin_loc0, rot=(0, 0, 0), scale=(1, 1, 1))
    push_action_to_nla(spin, act_idle_s, "Idle")

    # ---- Animation 2: Fire (0..9 frames = 0.30s snappy recoil + blowback + spin) ----
    recoil = spec.get("recoil", 0.075)
    act_fire_r = bpy.data.actions.new("Fire")
    root.animation_data.action = act_fire_r
    set_kf(root, 0, loc=(0, 0, 0), rot=(0, 0, 0))
    set_kf(root, 2, loc=(0, recoil, 0.018), rot=(0.14, 0, 0))
    set_kf(root, 5, loc=(0, recoil * 0.35, 0.005), rot=(0.04, 0, 0))
    set_kf(root, 9, loc=(0, 0, 0), rot=(0, 0, 0))
    push_action_to_nla(root, act_fire_r, "Fire")

    act_fire_sl = bpy.data.actions.new("Fire_Slide")
    slide.animation_data_create()
    slide.animation_data.action = act_fire_sl
    set_kf(slide, 0, loc=(0, 0, 0))
    set_kf(slide, 2, loc=(0, 0.055, 0))
    set_kf(slide, 9, loc=(0, 0, 0))
    push_action_to_nla(slide, act_fire_sl, "Fire")

    act_fire_sp = bpy.data.actions.new("Fire_Spin")
    spin.animation_data.action = act_fire_sp
    set_kf(spin, 0, loc=spin_loc0, rot=(0, 0, 0), scale=(1, 1, 1))
    if is_rotary:
        set_kf(spin, 4, loc=spin_loc0, rot=(0, math.pi * 2.0, 0), scale=(1.12, 1.04, 1.12))
        set_kf(spin, 9, loc=spin_loc0, rot=(0, math.pi * 4.0, 0), scale=(1, 1, 1))
    else:
        set_kf(spin, 2, loc=spin_loc0, rot=(0, 0, 0), scale=(1.18, 1.05, 1.18))
        set_kf(spin, 9, loc=spin_loc0, rot=(0, 0, 0), scale=(1, 1, 1))
    push_action_to_nla(spin, act_fire_sp, "Fire")

    # ---- Animation 3: Inspect (0..90 frames = 3.0s smooth armory showcase) ----
    act_insp_r = bpy.data.actions.new("Inspect")
    root.animation_data.action = act_insp_r
    set_kf(root, 0, loc=(0, 0, 0), rot=(0.0, 0.0, 0.0))
    set_kf(root, 30, loc=(0, 0, 0.03), rot=(0.10, 0.14, 0.08))
    set_kf(root, 60, loc=(0, 0, -0.015), rot=(-0.08, -0.14, -0.06))
    set_kf(root, 90, loc=(0, 0, 0), rot=(0.0, 0.0, 0.0))
    push_action_to_nla(root, act_insp_r, "Inspect")

    out_path = os.path.join(OUT_DIR, f"wpn_{wid:02d}.glb")
    bpy.ops.export_scene.gltf(
        filepath=out_path,
        export_format='GLB',
        export_yup=True,
        export_apply=False,
        export_normals=True,
        export_tangents=False,
        export_materials='EXPORT',
        export_animations=True,
        export_nla_strips=True,
        export_nla_strips_merged_animation_name="Anim",
    )
    print(f"Exported {out_path} ({os.path.getsize(out_path)} bytes)")


def build_loot_case(name, body_hex, trim_hex, glow_hex):
    """
    Build a sculpted futuristic military weapon supply crate with:
      - CaseRoot (floating bob & anticipation shake)
      - CaseLid (hinged along back edge, swings open 108 deg in Open clip!)
      - CaseCore (glowing energy prism that rises & expands when opened!)
      - 2 baked animations: Idle & Open
    """
    reset_scene()

    m_body = make_mat("CaseBody", hex_rgba(body_hex), metallic=0.82, roughness=0.30)
    m_trim = make_mat("CaseTrim", hex_rgba(trim_hex), metallic=0.92, roughness=0.22)
    m_dark = make_mat("CaseDark", (0.04, 0.05, 0.07, 1.0), metallic=0.60, roughness=0.45)
    m_glow = make_mat("CaseGlow", hex_rgba(glow_hex), metallic=0.1, roughness=0.15, emissive_rgba=hex_rgba(glow_hex), emissive_strength=5.5)

    # Keep CaseRoot 100% UNANIMATED so Filament pedestal placement & rotation are NEVER overwritten by Animator!
    outer_root = bpy.data.objects.new("CaseRoot", None)
    bpy.context.collection.objects.link(outer_root)

    root = bpy.data.objects.new("CaseAnim", None)
    bpy.context.collection.objects.link(root)
    root.parent = outer_root

    # Lower crate body (width 1.15m X, depth 0.72m Y, height 0.42m Z)
    add_box("BaseHull", (1.14, 0.70, 0.36), (0.0, 0.0, 0.18), bevel=0.035, mat=m_body, parent=root)
    add_box("BaseRim", (1.18, 0.74, 0.06), (0.0, 0.0, 0.36), bevel=0.015, mat=m_trim, parent=root)
    # Four heavy armored corner bumpers
    for sx in (-0.54, 0.54):
        for sy in (-0.32, 0.32):
            add_box(f"Corner_{sx}_{sy}", (0.14, 0.14, 0.38), (sx, sy, 0.19), bevel=0.02, mat=m_dark, parent=root)
    # Front glowing status strip & central magnetic latch
    add_box("FrontGlow", (0.76, 0.035, 0.055), (0.0, -0.355, 0.22), bevel=0.008, mat=m_glow, parent=root)
    add_box("LatchL", (0.10, 0.06, 0.14), (-0.28, -0.365, 0.34), bevel=0.01, mat=m_trim, parent=root)
    add_box("LatchR", (0.10, 0.06, 0.14), (0.28, -0.365, 0.34), bevel=0.01, mat=m_trim, parent=root)
    # Side carry handles
    add_box("HandleL", (0.05, 0.28, 0.05), (-0.60, 0.0, 0.22), bevel=0.01, mat=m_trim, parent=root)
    add_box("HandleR", (0.05, 0.28, 0.05), (0.60, 0.0, 0.22), bevel=0.01, mat=m_trim, parent=root)

    # Hinged Upper Lid pivoted cleanly at back edge (y = +0.35, z = 0.38)
    # In Blender: rotating around X by -108 deg lifts the front (-Y) edge UP and BACK!
    lid = bpy.data.objects.new("CaseLid", None)
    bpy.context.collection.objects.link(lid)
    lid.location = Vector((0.0, 0.35, 0.38))
    lid.parent = root

    add_box("LidShell", (1.16, 0.72, 0.16), (0.0, -0.35, 0.08), bevel=0.03, mat=m_body, parent=lid)
    add_box("LidTopCap", (0.94, 0.52, 0.05), (0.0, -0.35, 0.18), bevel=0.015, mat=m_trim, parent=lid)
    add_box("LidGlowBar", (0.68, 0.08, 0.025), (0.0, -0.35, 0.21), bevel=0.006, mat=m_glow, parent=lid)
    add_box("LidStripeL", (0.09, 0.54, 0.03), (-0.42, -0.35, 0.175), bevel=0.008, mat=m_dark, parent=lid)
    add_box("LidStripeR", (0.09, 0.54, 0.03), (0.42, -0.35, 0.175), bevel=0.008, mat=m_dark, parent=lid)

    # Inner glowing energy core (hidden inside while closed, bursts upward on Open!)
    core = bpy.data.objects.new("CaseCore", None)
    bpy.context.collection.objects.link(core)
    core.location = Vector((0.0, 0.0, 0.26))
    core.parent = root
    add_box("CorePrism", (0.82, 0.42, 0.14), (0.0, 0.0, 0.0), bevel=0.03, mat=m_glow, parent=core)
    add_torus_ring("CoreHalo", 0.34, 0.024, (0.0, 0.0, 0.12), rot=(0, 0, 0), mat=m_glow, parent=core)

    # ---- Animation 1: Idle (0..60 frames = 2.0s gentle float & pulse) ----
    act_r_idle = bpy.data.actions.new("Idle")
    root.animation_data_create()
    root.animation_data.action = act_r_idle
    set_kf(root, 0, loc=(0, 0, 0.04), rot=(0, 0, 0))
    set_kf(root, 30, loc=(0, 0, 0.14), rot=(0.03, 0.02, 0.04))
    set_kf(root, 60, loc=(0, 0, 0.04), rot=(0, 0, 0))
    push_action_to_nla(root, act_r_idle, "Idle")

    act_l_idle = bpy.data.actions.new("Idle_Lid")
    lid.animation_data_create()
    lid.animation_data.action = act_l_idle
    set_kf(lid, 0, rot=(0, 0, 0))
    set_kf(lid, 60, rot=(0, 0, 0))
    push_action_to_nla(lid, act_l_idle, "Idle")

    act_c_idle = bpy.data.actions.new("Idle_Core")
    core.animation_data_create()
    core.animation_data.action = act_c_idle
    set_kf(core, 0, loc=(0, 0, 0.24), scale=(0.6, 0.6, 0.5))
    set_kf(core, 60, loc=(0, 0, 0.24), scale=(0.6, 0.6, 0.5))
    push_action_to_nla(core, act_c_idle, "Idle")

    # ---- Animation 2: Open (0..36 frames = 1.2s shake -> burst open -> radiant core rise) ----
    act_r_open = bpy.data.actions.new("Open")
    root.animation_data.action = act_r_open
    set_kf(root, 0, loc=(0, 0, 0.04), rot=(0, 0, 0))
    set_kf(root, 4, loc=(0.03, 0, 0.06), rot=(0.04, 0.06, 0.05))
    set_kf(root, 8, loc=(-0.03, 0, 0.07), rot=(-0.04, -0.06, -0.05))
    set_kf(root, 12, loc=(0.025, 0, 0.05), rot=(0.03, 0.05, 0.04))
    set_kf(root, 16, loc=(0, 0, 0.01), rot=(-0.06, 0, 0))
    set_kf(root, 24, loc=(0, 0, 0.08), rot=(0.02, 0, 0))
    set_kf(root, 36, loc=(0, 0, 0.04), rot=(0, 0, 0))
    push_action_to_nla(root, act_r_open, "Open")

    act_l_open = bpy.data.actions.new("Open_Lid")
    lid.animation_data.action = act_l_open
    set_kf(lid, 0, rot=(0, 0, 0))
    set_kf(lid, 14, rot=(0, 0, 0))
    set_kf(lid, 24, rot=(-1.98, 0, 0))  # Open ~113 deg overshoot
    set_kf(lid, 30, rot=(-1.78, 0, 0))  # Settle ~102 deg
    set_kf(lid, 36, rot=(-1.84, 0, 0))
    push_action_to_nla(lid, act_l_open, "Open")

    act_c_open = bpy.data.actions.new("Open_Core")
    core.animation_data.action = act_c_open
    set_kf(core, 0, loc=(0, 0, 0.24), rot=(0, 0, 0), scale=(0.6, 0.6, 0.5))
    set_kf(core, 14, loc=(0, 0, 0.26), rot=(0, 0, 0), scale=(0.8, 0.8, 0.7))
    set_kf(core, 26, loc=(0, 0, 0.62), rot=(0, 0, math.pi), scale=(1.15, 1.15, 1.15))
    set_kf(core, 36, loc=(0, 0, 0.54), rot=(0, 0, math.pi * 1.6), scale=(1.0, 1.0, 1.0))
    push_action_to_nla(core, act_c_open, "Open")

    out_path = os.path.join(OUT_DIR, f"{name}.glb")
    bpy.ops.export_scene.gltf(
        filepath=out_path,
        export_format='GLB',
        export_yup=True,
        export_apply=False,
        export_normals=True,
        export_tangents=False,
        export_materials='EXPORT',
        export_animations=True,
        export_nla_strips=True,
        export_nla_strips_merged_animation_name="Anim",
    )
    print(f"Exported {out_path} ({os.path.getsize(out_path)} bytes)")


WEAPONS = [
    # Common (0..3)
    {"id": 0,  "style": "pistol",       "body": "#3B4A5E", "trim": "#94A3B8", "glow": "#38BDF8", "recoil": 0.055},
    {"id": 1,  "style": "smg",          "body": "#2F3B4C", "trim": "#8B9BB2", "glow": "#60A5FA", "recoil": 0.045},
    {"id": 2,  "style": "rifle",        "body": "#364552", "trim": "#A3B1C2", "glow": "#FACC15", "recoil": 0.065},
    {"id": 3,  "style": "shotgun",      "body": "#443B34", "trim": "#9E8C7A", "glow": "#FB923C", "recoil": 0.105},
    # Rare (4..6)
    {"id": 4,  "style": "cryo",         "body": "#1E3A5F", "trim": "#7DD3FC", "glow": "#22D3EE", "recoil": 0.060},
    {"id": 5,  "style": "dmr",          "body": "#1F3647", "trim": "#64748B", "glow": "#38BDF8", "recoil": 0.095},
    {"id": 6,  "style": "twin_smg",     "body": "#1E2F46", "trim": "#38BDF8", "glow": "#34D399", "recoil": 0.050},
    # Epic (7..10)
    {"id": 7,  "style": "auto_shotgun", "body": "#35214C", "trim": "#A855F7", "glow": "#E879F9", "recoil": 0.095},
    {"id": 8,  "style": "plasma",       "body": "#2E1C47", "trim": "#C084FC", "glow": "#A855F7", "recoil": 0.070, "glow_str": 5.5},
    {"id": 9,  "style": "minigun",      "body": "#2D233D", "trim": "#9333EA", "glow": "#F59E0B", "recoil": 0.045},
    {"id": 10, "style": "arc",          "body": "#1F2847", "trim": "#C084FC", "glow": "#22D3EE", "recoil": 0.065, "glow_str": 5.8},
    # Legendary (11..13)
    {"id": 11, "style": "magma",        "body": "#421D14", "trim": "#F59E0B", "glow": "#FF5722", "recoil": 0.110, "glow_str": 6.0},
    {"id": 12, "style": "railgun",      "body": "#2A241A", "trim": "#FBBF24", "glow": "#38BDF8", "recoil": 0.120, "glow_str": 6.2},
    {"id": 13, "style": "solar",        "body": "#3D2B12", "trim": "#FDE047", "glow": "#F59E0B", "recoil": 0.075, "glow_str": 6.5},
    # Mythic (14..15)
    {"id": 14, "style": "eclipse",      "body": "#1A0D1E", "trim": "#F43F5E", "glow": "#E11D48", "recoil": 0.090, "glow_str": 7.5},
    {"id": 15, "style": "phoenix",      "body": "#36121A", "trim": "#FBBF24", "glow": "#FB7185", "recoil": 0.080, "glow_str": 7.5},
]

for w in WEAPONS:
    build_weapon(w)

build_loot_case("case_standard", "#2A3647", "#94A3B8", "#38BDF8")
build_loot_case("case_tactical", "#1C2E4A", "#38BDF8", "#A855F7")
build_loot_case("case_elite",    "#1A1424", "#F59E0B", "#F43F5E")

print("ALL 16 WEAPONS AND 3 ANIMATED CASES BUILT SUCCESSFULLY!")
