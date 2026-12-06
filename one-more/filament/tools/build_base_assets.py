"""
ONE MORE — Blender 4.3 Sculpted PBR Animated Base Buildings & Harvester Generator
Generates 11 Red Alert 2-inspired Base Building & Harvester GLBs for Filament 1.70.0:
  1. bld_conyard.glb   — Construction Yard / HQ (Idle)
  2. bld_power.glb     — Fusion Power Plant (Idle)
  3. bld_refinery.glb  — Ore Refinery (Idle)
  4. bld_pillbox.glb   — Pillbox Autocannon Bunker (Idle, Fire)
  5. bld_tesla.glb     — Tesla Coil (Idle, Fire)
  6. bld_prism.glb     — Prism Tower (Idle, Fire)
  7. bld_repair.glb    — Repair & Shield Depot (Idle)
  8. bld_wall.glb      — Energy Bastion Wall (Idle)
  9. bld_radar.glb     — Orbital Radar / Superweapon Uplink (Idle)
 10. bld_harvester.glb — Automated Ore Harvester (Idle)
 11. ore_node.glb      — Golden Ore / Tiberium Crystal Field (Idle)

CRITICAL FILAMENT 1.70.0 RULES:
  - Unanimated root Empty `BldRoot` at (0,0,0) with ZERO animation tracks.
  - All Idle/Fire keyframes on child empties (`BldAnim`, `BldTurret`, `BldSpin`, etc.).
  - export_yup=True: Blender Z=0.0 -> glTF Y=0.0 (ground flush); Blender -Y -> glTF +Z (forward).
  - export_tangents=False, no normal maps, 0 extensionsRequired, clean multi-part PBR + HDR emissives.
"""

import math
import os
import random
import bpy
import bmesh
from mathutils import Vector, Euler

OUT_DIR = "/root/one-more-repo/one-more/filament/app/src/main/assets/models"
os.makedirs(OUT_DIR, exist_ok=True)


# ---------------------------------------------------------------------------
# Scene & Material Helpers
# ---------------------------------------------------------------------------

def reset_scene(frame_end=96):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.fps = 30
    scene.frame_start = 0
    scene.frame_end = frame_end


def hex_rgba(hex_str, alpha=1.0):
    s = hex_str.strip().lstrip("#")
    r = int(s[0:2], 16) / 255.0
    g = int(s[2:4], 16) / 255.0
    b = int(s[4:6], 16) / 255.0
    return (pow(r, 2.2), pow(g, 2.2), pow(b, 2.2), alpha)


def make_mat(name, base_rgba, metallic=0.75, roughness=0.32,
             emissive_rgba=None, emissive_strength=0.0, alpha=1.0):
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
    if alpha < 0.999:
        bsdf.inputs["Alpha"].default_value = alpha
        if hasattr(mat, "blend_method"):
            mat.blend_method = 'BLEND'
        mat.use_backface_culling = False
    nt.links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
    return mat


def make_root():
    """Unanimated BldRoot at (0,0,0) — NEVER receives keyframes!"""
    root = bpy.data.objects.new("BldRoot", None)
    bpy.context.collection.objects.link(root)
    root.location = Vector((0.0, 0.0, 0.0))
    return root


def make_empty(name, loc=(0.0, 0.0, 0.0), rot=(0.0, 0.0, 0.0), parent=None):
    emp = bpy.data.objects.new(name, None)
    bpy.context.collection.objects.link(emp)
    emp.location = Vector(loc)
    emp.rotation_euler = Euler(rot, 'XYZ')
    if parent:
        emp.parent = parent
    return emp


# ---------------------------------------------------------------------------
# Geometry Primitives (Crisp, Low-Poly, Sculpted PBR)
# ---------------------------------------------------------------------------

def _finalize_mesh(name, bm, loc, rot, mat, parent, smooth=False, smooth_cyl=False):
    bm.normal_update()
    mesh = bpy.data.meshes.new(name)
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
    if smooth_cyl:
        for p in obj.data.polygons:
            p.use_smooth = abs(p.normal.z) < 0.85
    elif smooth:
        for p in obj.data.polygons:
            p.use_smooth = True
    return obj


def add_box(name, size, loc, rot=(0, 0, 0), bevel=0.025, segs=1, mat=None, parent=None, smooth=False):
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    bmesh.ops.scale(bm, vec=Vector(size), verts=bm.verts)
    # Keep crisp chamfered bevels on structural pieces; skip micro-bevels on thin light strips
    if bevel > 0.0 and min(size) >= 0.09:
        bmesh.ops.bevel(
            bm,
            geom=list(bm.edges),
            offset=min(bevel, min(size) * 0.28),
            segments=segs,
            affect='EDGES',
            clamp_overlap=True,
        )
    return _finalize_mesh(name, bm, loc, rot, mat, parent, smooth=smooth)


def add_trapezoid(name, bot_xy, top_xy, height, loc, rot=(0, 0, 0), bevel=0.02, mat=None, parent=None):
    """Centered tapered box: bottom at -height/2, top at +height/2."""
    bm = bmesh.new()
    bx, by = bot_xy[0] * 0.5, bot_xy[1] * 0.5
    tx, ty = top_xy[0] * 0.5, top_xy[1] * 0.5
    hz = height * 0.5
    v = [
        bm.verts.new((-bx, -by, -hz)),
        bm.verts.new(( bx, -by, -hz)),
        bm.verts.new(( bx,  by, -hz)),
        bm.verts.new((-bx,  by, -hz)),
        bm.verts.new((-tx, -ty,  hz)),
        bm.verts.new(( tx, -ty,  hz)),
        bm.verts.new(( tx,  ty,  hz)),
        bm.verts.new((-tx,  ty,  hz)),
    ]
    bm.faces.new((v[0], v[3], v[2], v[1]))
    bm.faces.new((v[4], v[5], v[6], v[7]))
    bm.faces.new((v[0], v[1], v[5], v[4]))
    bm.faces.new((v[1], v[2], v[6], v[5]))
    bm.faces.new((v[2], v[3], v[7], v[6]))
    bm.faces.new((v[3], v[0], v[4], v[7]))
    if bevel > 0.0:
        bmesh.ops.bevel(
            bm,
            geom=list(bm.edges),
            offset=min(bevel, min(bx, by, tx, ty, hz) * 0.45),
            segments=1,
            affect='EDGES',
            clamp_overlap=True,
        )
    return _finalize_mesh(name, bm, loc, rot, mat, parent, smooth=False)


def add_cyl(name, radius, depth, loc, rot=(0, 0, 0), segs=16, mat=None,
            parent=None, radius2=None, smooth_sides=True):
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
    return _finalize_mesh(name, bm, loc, rot, mat, parent,
                          smooth=False, smooth_cyl=smooth_sides)


def add_sphere(name, radius, loc, segs=16, rings=10, mat=None, parent=None, scale=(1, 1, 1)):
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=segs, v_segments=rings, radius=radius)
    if scale != (1, 1, 1):
        bmesh.ops.scale(bm, vec=Vector(scale), verts=bm.verts)
    return _finalize_mesh(name, bm, loc, (0, 0, 0), mat, parent, smooth=True)


def add_torus(name, major_r, minor_r, loc, rot=(0, 0, 0), maj_segs=18, min_segs=6, mat=None, parent=None):
    maj_segs = min(maj_segs, 18)
    min_segs = min(min_segs, 6)
    bm = bmesh.new()
    ring_verts = []
    for i in range(maj_segs):
        theta = (2.0 * math.pi * i) / maj_segs
        ct, st = math.cos(theta), math.sin(theta)
        ring = []
        for j in range(min_segs):
            phi = (2.0 * math.pi * j) / min_segs
            r = major_r + minor_r * math.cos(phi)
            z = minor_r * math.sin(phi)
            ring.append(bm.verts.new((r * ct, r * st, z)))
        ring_verts.append(ring)
    for i in range(maj_segs):
        ni = (i + 1) % maj_segs
        for j in range(min_segs):
            nj = (j + 1) % min_segs
            bm.faces.new((ring_verts[i][j], ring_verts[ni][j],
                          ring_verts[ni][nj], ring_verts[i][nj]))
    return _finalize_mesh(name, bm, loc, rot, mat, parent, smooth=True)


def add_diamond(name, radius, height, loc, rot=(0, 0, 0), segs=6, mat=None, parent=None):
    """Faceted bipyramid crystal centered at loc."""
    bm = bmesh.new()
    hz = height * 0.5
    top = bm.verts.new((0.0, 0.0, hz))
    bot = bm.verts.new((0.0, 0.0, -hz))
    mid = []
    for i in range(segs):
        a = (2.0 * math.pi * i) / segs
        mid.append(bm.verts.new((radius * math.cos(a), radius * math.sin(a), 0.0)))
    for i in range(segs):
        ni = (i + 1) % segs
        bm.faces.new((mid[i], mid[ni], top))
        bm.faces.new((mid[ni], mid[i], bot))
    return _finalize_mesh(name, bm, loc, rot, mat, parent, smooth=False)


def add_crystal(name, radius, height, loc, rot=(0, 0, 0), segs=6, tip_ratio=0.34, mat=None, parent=None):
    """Faceted pointed crystal spire with base at local Z=0 and tip at local Z=height."""
    bm = bmesh.new()
    shoulder_z = height * (1.0 - tip_ratio)
    bot_ring = []
    top_ring = []
    for i in range(segs):
        a = (2.0 * math.pi * i) / segs
        r_b = radius * (1.0 + 0.08 * math.sin(i * 2.1))
        r_t = radius * 0.78 * (1.0 + 0.08 * math.cos(i * 1.7))
        bot_ring.append(bm.verts.new((r_b * math.cos(a), r_b * math.sin(a), 0.0)))
        top_ring.append(bm.verts.new((r_t * math.cos(a), r_t * math.sin(a), shoulder_z)))
    tip = bm.verts.new((0.0, 0.0, height))
    bm.faces.new(list(reversed(bot_ring)))
    for i in range(segs):
        ni = (i + 1) % segs
        bm.faces.new((bot_ring[i], bot_ring[ni], top_ring[ni], top_ring[i]))
        bm.faces.new((top_ring[i], top_ring[ni], tip))
    return _finalize_mesh(name, bm, loc, rot, mat, parent, smooth=False)


def add_parabolic_dish(name, radius, depth, thickness, loc, rot=(0, 0, 0),
                       segs=20, rings=4, mat=None, parent=None):
    """Sculpted solid parabolic dish opening toward local +Z, apex at local Z=0."""
    bm = bmesh.new()
    front_rings = []
    back_rings = []
    f_center = bm.verts.new((0.0, 0.0, 0.0))
    b_center = bm.verts.new((0.0, 0.0, -thickness))

    for r_idx in range(1, rings + 1):
        t = r_idx / rings
        rad = radius * t
        z_f = depth * (t * t)
        z_b = z_f - thickness * (1.0 - 0.35 * t)
        fr, br = [], []
        for s in range(segs):
            a = (2.0 * math.pi * s) / segs
            ca, sa = math.cos(a), math.sin(a)
            fr.append(bm.verts.new((rad * ca, rad * sa, z_f)))
            br.append(bm.verts.new((rad * ca, rad * sa, z_b)))
        front_rings.append(fr)
        back_rings.append(br)

    # Inner cap
    for s in range(segs):
        ns = (s + 1) % segs
        bm.faces.new((f_center, front_rings[0][s], front_rings[0][ns]))
        bm.faces.new((b_center, back_rings[0][ns], back_rings[0][s]))
    # Concentric quads
    for r_idx in range(rings - 1):
        for s in range(segs):
            ns = (s + 1) % segs
            bm.faces.new((front_rings[r_idx][s], front_rings[r_idx + 1][s],
                          front_rings[r_idx + 1][ns], front_rings[r_idx][ns]))
            bm.faces.new((back_rings[r_idx][ns], back_rings[r_idx + 1][ns],
                          back_rings[r_idx + 1][s], back_rings[r_idx][s]))
    # Outer rim
    for s in range(segs):
        ns = (s + 1) % segs
        bm.faces.new((front_rings[-1][s], back_rings[-1][s],
                      back_rings[-1][ns], front_rings[-1][ns]))
    return _finalize_mesh(name, bm, loc, rot, mat, parent, smooth=True)


def add_rock_slab(name, rx, ry, height, loc, seed=0, segs=8, mat=None, parent=None):
    """Jagged faceted basalt rock slab with flat base strictly at local Z=0."""
    rng = random.Random(seed)
    bm = bmesh.new()
    bot_ring, mid_ring, top_ring = [], [], []
    for i in range(segs):
        a = (2.0 * math.pi * i) / segs
        ca, sa = math.cos(a), math.sin(a)
        jb = rng.uniform(0.84, 1.14)
        jm = rng.uniform(0.76, 1.06)
        jt = rng.uniform(0.45, 0.72)
        bot_ring.append(bm.verts.new((rx * jb * ca, ry * jb * sa, 0.0)))
        mid_ring.append(bm.verts.new((rx * jm * ca, ry * jm * sa, height * rng.uniform(0.42, 0.62))))
        top_ring.append(bm.verts.new((rx * jt * ca, ry * jt * sa, height * rng.uniform(0.78, 1.02))))
    top_center = bm.verts.new((rng.uniform(-0.08, 0.08), rng.uniform(-0.08, 0.08), height * 1.06))
    bm.faces.new(list(reversed(bot_ring)))
    for i in range(segs):
        ni = (i + 1) % segs
        bm.faces.new((bot_ring[i], bot_ring[ni], mid_ring[ni], mid_ring[i]))
        bm.faces.new((mid_ring[i], mid_ring[ni], top_ring[ni], top_ring[i]))
        bm.faces.new((top_ring[i], top_ring[ni], top_center))
    return _finalize_mesh(name, bm, loc, (0, 0, 0), mat, parent, smooth=False)


# ---------------------------------------------------------------------------
# Animation Helpers (Safe NLA Baking, Linear Spins, Unanimated BldRoot)
# ---------------------------------------------------------------------------

def set_kf(obj, frame, loc=None, rot=None, scale=None, interp=None):
    if loc is not None:
        obj.location = Vector(loc)
        obj.keyframe_insert(data_path="location", frame=frame)
    if rot is not None:
        obj.rotation_euler = Euler(rot, 'XYZ')
        obj.keyframe_insert(data_path="rotation_euler", frame=frame)
    if scale is not None:
        obj.scale = Vector(scale)
        obj.keyframe_insert(data_path="scale", frame=frame)
    if interp is not None and obj.animation_data and obj.animation_data.action:
        for fc in obj.animation_data.action.fcurves:
            for kp in fc.keyframe_points:
                if abs(kp.co.x - frame) < 0.01:
                    kp.interpolation = interp


def push_action(obj, action, track_name):
    if obj.animation_data is None:
        obj.animation_data_create()
    track = obj.animation_data.nla_tracks.new()
    track.name = track_name
    strip = track.strips.new(track_name, int(action.frame_range[0]), action)
    strip.name = track_name
    obj.animation_data.action = None


def add_spin_track(obj, action_name, track_name, total_frames, axis='Z', turns=1.0,
                   base_loc=None, bob_z=0.0, scale_pulse=None):
    """Smooth 4-quadrant spin with LINEAR rotation interpolation so glTF SLERP never flips."""
    if obj.animation_data is None:
        obj.animation_data_create()
    act = bpy.data.actions.new(action_name)
    obj.animation_data.action = act
    loc0 = Vector(base_loc) if base_loc is not None else obj.location.copy()
    steps = 4
    for i in range(steps + 1):
        t = i / steps
        f = int(round(total_frames * t))
        ang = 2.0 * math.pi * turns * t
        rot = (ang if axis == 'X' else 0.0,
               ang if axis == 'Y' else 0.0,
               ang if axis == 'Z' else 0.0)
        loc = (loc0.x, loc0.y, loc0.z + bob_z * math.sin(2.0 * math.pi * t)) if bob_z != 0.0 else None
        sc = None
        if scale_pulse is not None:
            s = 1.0 + scale_pulse * math.sin(2.0 * math.pi * t)
            sc = (s, s, s)
        set_kf(obj, f, loc=loc, rot=rot, scale=sc, interp='LINEAR')
    push_action(obj, act, track_name)


def merge_meshes_per_parent():
    """
    Merge all static MESH children of each parent Empty into a single multi-material
    mesh per parent. Dramatically cuts Filament draw calls & glTF JSON/buffer size
    while keeping BldRoot and all animated child empties 100% intact!
    """
    from mathutils import Matrix
    groups = {}
    for obj in list(bpy.context.collection.objects):
        if obj.type == 'MESH' and obj.parent is not None and obj.animation_data is None:
            groups.setdefault(obj.parent, []).append(obj)

    for parent, objs in groups.items():
        if len(objs) <= 1:
            continue
        merged_bm = bmesh.new()
        mat_list = []
        mat_idx_map = {}

        for obj in objs:
            mesh = obj.data
            # Local transform relative to parent
            lmat = Matrix.Translation(obj.location) @ obj.rotation_euler.to_matrix().to_4x4() @ Matrix.Diagonal(obj.scale).to_4x4()
            # Map this object's materials into combined mat_list
            local_to_global = {}
            for li, m in enumerate(mesh.materials):
                if m not in mat_idx_map:
                    mat_idx_map[m] = len(mat_list)
                    mat_list.append(m)
                local_to_global[li] = mat_idx_map[m]

            tmp_bm = bmesh.new()
            tmp_bm.from_mesh(mesh)
            bmesh.ops.transform(tmp_bm, matrix=lmat, verts=tmp_bm.verts)

            vert_map = {}
            for v in tmp_bm.verts:
                vert_map[v] = merged_bm.verts.new(v.co)
            for f in tmp_bm.faces:
                try:
                    nf = merged_bm.faces.new([vert_map[v] for v in f.verts])
                    nf.smooth = f.smooth
                    nf.material_index = local_to_global.get(f.material_index, 0)
                except ValueError:
                    pass
            tmp_bm.free()

            bpy.data.objects.remove(obj, do_unlink=True)
            bpy.data.meshes.remove(mesh, do_unlink=True)

        merged_bm.normal_update()
        new_mesh = bpy.data.meshes.new(f"{parent.name}_Mesh")
        merged_bm.to_mesh(new_mesh)
        merged_bm.free()
        for m in mat_list:
            new_mesh.materials.append(m)

        new_obj = bpy.data.objects.new(f"{parent.name}_Mesh", new_mesh)
        bpy.context.collection.objects.link(new_obj)
        new_obj.parent = parent


def export_glb(filename):
    merge_meshes_per_parent()
    out_path = os.path.join(OUT_DIR, filename)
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
    sz = os.path.getsize(out_path)
    print(f"Exported {filename:20s} -> {sz:7d} bytes ({sz/1024:.1f} KB)")


# ===========================================================================
# 1. bld_conyard.glb — Construction Yard / HQ (~3.2m x 3.2m, 2.4m tall)
# ===========================================================================
def build_conyard():
    reset_scene(96)
    root = make_root()

    m_deck  = make_mat("CY_Deck",   hex_rgba("#232D3B"), metallic=0.78, roughness=0.38)
    m_armor = make_mat("CY_Armor",  hex_rgba("#38475C"), metallic=0.80, roughness=0.30)
    m_dark  = make_mat("CY_Dark",   hex_rgba("#161D27"), metallic=0.68, roughness=0.46)
    m_gold  = make_mat("CY_Gold",   hex_rgba("#F59E0B"), metallic=0.90, roughness=0.22)
    m_cyan  = make_mat("CY_Cyan",   hex_rgba("#22D3EE"), metallic=0.15, roughness=0.15,
                       emissive_rgba=hex_rgba("#22D3EE"), emissive_strength=5.8)
    m_amber = make_mat("CY_Amber",  hex_rgba("#FBBF24"), metallic=0.20, roughness=0.18,
                       emissive_rgba=hex_rgba("#F59E0B"), emissive_strength=4.8)

    # Armored hexagonal foundation pad (Z: 0.0 -> 0.28, span ~3.2m)
    add_cyl("BasePad", 1.62, 0.26, (0, 0, 0.13), segs=6, mat=m_deck, parent=root, smooth_sides=False)
    add_cyl("BaseRim", 1.48, 0.12, (0, 0, 0.30), segs=6, mat=m_dark, parent=root, smooth_sides=False)

    # 6 corner armored buttresses & tactical gold bumper blocks
    for i in range(6):
        a = i * math.pi / 3.0 + math.pi / 6.0
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"Buttress_{i}", (0.46, 0.32, 0.42), (ca * 1.26, sa * 1.26, 0.21),
                rot=(0, 0, a), bevel=0.03, mat=m_armor, parent=root)
        add_box(f"GoldStripe_{i}", (0.14, 0.36, 0.07), (ca * 1.38, sa * 1.38, 0.32),
                rot=(0, 0, a), bevel=0.01, mat=m_gold, parent=root)

    # Main stepped hexagonal command bunker (Z: 0.34 -> 1.24)
    add_cyl("BunkerLower", 1.26, 0.56, (0, 0, 0.62), segs=6, radius2=1.14, mat=m_armor, parent=root, smooth_sides=False)
    add_cyl("BunkerUpper", 1.08, 0.36, (0, 0, 1.06), segs=6, radius2=0.92, mat=m_deck, parent=root, smooth_sides=False)

    # Front (-Y) armored command blast bay & glowing threshold
    add_box("FrontBay", (1.02, 0.54, 0.64), (0, -1.04, 0.56), bevel=0.04, mat=m_dark, parent=root)
    add_box("FrontDoor", (0.64, 0.08, 0.42), (0, -1.29, 0.46), bevel=0.01, mat=m_armor, parent=root)
    add_box("FrontGlow", (0.72, 0.05, 0.08), (0, -1.31, 0.74), bevel=0.01, mat=m_cyan, parent=root)
    add_box("FrontGoldBar", (0.86, 0.06, 0.06), (0, -1.30, 0.84), bevel=0.01, mat=m_gold, parent=root)

    # Rear (+Y) heavy reactor/power exhaust wing
    add_box("RearReactor", (1.16, 0.52, 0.72), (0, 1.02, 0.62), bevel=0.04, mat=m_dark, parent=root)
    for sx in (-0.34, 0.34):
        add_cyl(f"Exhaust_{sx}", 0.14, 0.46, (sx, 1.12, 1.14), segs=12, mat=m_armor, parent=root)
        add_box(f"RearVent_{sx}", (0.28, 0.08, 0.16), (sx, 1.28, 0.68), bevel=0.01, mat=m_amber, parent=root)

    # Side armored wing pods & cyan tactical light strips
    for sx in (-1.0, 1.0):
        add_box(f"SidePod_{sx}", (0.42, 0.94, 0.48), (sx * 1.12, 0.0, 0.62), bevel=0.03, mat=m_dark, parent=root)
        add_box(f"SideGlow_{sx}", (0.06, 0.68, 0.08), (sx * 1.33, 0.0, 0.68), bevel=0.01, mat=m_cyan, parent=root)
        add_box(f"SideGold_{sx}", (0.06, 0.74, 0.05), (sx * 1.32, 0.0, 0.54), bevel=0.01, mat=m_gold, parent=root)

    # Glowing cyan holographic command core well on roof (Z: 1.24 -> 1.80)
    add_torus("CoreCollar", 0.56, 0.06, (0, 0, 1.26), maj_segs=18, min_segs=8, mat=m_gold, parent=root)
    core = make_empty("BldCore", loc=(0, 0, 1.48), parent=root)
    add_diamond("HoloCore", 0.26, 0.44, (0, 0, 0.0), segs=6, mat=m_cyan, parent=core)
    add_torus("HoloRing", 0.38, 0.028, (0, 0, 0.0), rot=(0.35, 0.0, 0.0), maj_segs=20, min_segs=6, mat=m_cyan, parent=core)

    # Rotating top command crane / tactical radar assembly (Z: 1.28 -> 2.40)
    spin = make_empty("BldSpin", loc=(0, 0, 1.28), parent=root)
    # Turret ring + twin offset crane stanchions straddling the holo core
    add_cyl("TurretRing", 0.64, 0.10, (0, 0, 0.04), segs=16, mat=m_dark, parent=spin)
    add_box("CraneBaseL", (0.16, 0.52, 0.52), (-0.48, 0.12, 0.34), bevel=0.02, mat=m_armor, parent=spin)
    add_box("CraneBaseR", (0.16, 0.52, 0.52), ( 0.48, 0.12, 0.34), bevel=0.02, mat=m_armor, parent=spin)
    add_box("CraneBridge", (1.12, 0.34, 0.18), (0.0, 0.14, 0.62), bevel=0.02, mat=m_gold, parent=spin)
    # Forward angled construction gantry boom (-Y)
    add_box("CraneBoom", (0.28, 1.38, 0.18), (0.0, -0.44, 0.86), rot=(-0.22, 0, 0), bevel=0.02, mat=m_armor, parent=spin)
    add_box("CraneStripe", (0.30, 0.72, 0.05), (0.0, -0.48, 0.96), rot=(-0.22, 0, 0), bevel=0.008, mat=m_gold, parent=spin)
    add_box("CraneBeacon", (0.16, 0.16, 0.12), (0.0, -1.04, 1.06), bevel=0.02, mat=m_amber, parent=spin)
    # Rear counterbalance radar fin (+Y)
    add_box("RadarMast", (0.12, 0.14, 0.48), (0.0, 0.42, 0.84), bevel=0.015, mat=m_dark, parent=spin)
    add_box("RadarBar", (0.88, 0.08, 0.14), (0.0, 0.46, 1.06), bevel=0.015, mat=m_cyan, parent=spin)

    # Idle animation: 360 deg crane/radar rotation + counter-spinning pulsing holo core
    add_spin_track(spin, "Idle_Spin", "Idle", 96, axis='Z', turns=1.0)
    add_spin_track(core, "Idle_Core", "Idle", 96, axis='Z', turns=-2.0,
                   base_loc=(0, 0, 1.48), bob_z=0.06, scale_pulse=0.08)

    export_glb("bld_conyard.glb")


# ===========================================================================
# 2. bld_power.glb — Fusion Power Plant (~2.2m x 2.2m, 2.3m tall)
# ===========================================================================
def build_power():
    reset_scene(64)
    root = make_root()

    m_base   = make_mat("PW_Base",   hex_rgba("#222C3A"), metallic=0.76, roughness=0.40)
    m_armor  = make_mat("PW_Armor",  hex_rgba("#384B63"), metallic=0.82, roughness=0.28)
    m_silver = make_mat("PW_Silver", hex_rgba("#94A3B8"), metallic=0.90, roughness=0.22)
    m_dark   = make_mat("PW_Dark",   hex_rgba("#141B24"), metallic=0.65, roughness=0.48)
    m_plasma = make_mat("PW_Plasma", hex_rgba("#38BDF8"), metallic=0.12, roughness=0.14,
                        emissive_rgba=hex_rgba("#0EA5E9"), emissive_strength=6.2)
    m_core   = make_mat("PW_Core",   hex_rgba("#BAE6FD"), metallic=0.10, roughness=0.12,
                        emissive_rgba=hex_rgba("#38BDF8"), emissive_strength=7.2)

    # Chamfered armored square foundation (2.18m x 2.18m, Z: 0..0.30)
    add_box("BaseDeck", (2.16, 2.16, 0.24), (0, 0, 0.12), bevel=0.06, mat=m_base, parent=root)
    add_box("UpperPad", (1.92, 1.84, 0.12), (0, 0, 0.28), bevel=0.03, mat=m_dark, parent=root)
    for sx in (-0.94, 0.94):
        for sy in (-0.94, 0.94):
            add_box(f"Anchor_{sx}_{sy}", (0.28, 0.28, 0.36), (sx, sy, 0.18), bevel=0.03, mat=m_armor, parent=root)

    # Central cross-manifold power bridge between the twin reactors
    add_box("CenterManifold", (0.76, 0.92, 0.74), (0, 0, 0.68), bevel=0.04, mat=m_armor, parent=root)
    add_box("FrontConduit", (0.48, 0.38, 0.34), (0, -0.78, 0.44), bevel=0.03, mat=m_dark, parent=root)
    add_box("FrontLight", (0.36, 0.06, 0.10), (0, -0.97, 0.48), bevel=0.01, mat=m_plasma, parent=root)

    # Twin Fusion Cooling Reactors at X = -0.56 and X = +0.56 (Z: 0.30 -> 2.30)
    spinners = []
    for idx, sx in enumerate((-0.56, 0.56)):
        tag = "L" if idx == 0 else "R"
        # Lower armored pedestal & upper flared cooling shroud
        add_cyl(f"TowerPed_{tag}", 0.46, 0.42, (sx, 0, 0.52), segs=12, radius2=0.40, mat=m_armor, parent=root)
        # Glowing central plasma column
        add_cyl(f"PlasmaCol_{tag}", 0.20, 1.38, (sx, 0, 1.38), segs=14, mat=m_core, parent=root)
        # Upper flared cooling collar & cap
        add_cyl(f"TopCollar_{tag}", 0.36, 0.34, (sx, 0, 2.02), segs=14, radius2=0.44, mat=m_armor, parent=root)
        add_torus(f"TopGlowRing_{tag}", 0.36, 0.045, (sx, 0, 2.22), maj_segs=18, min_segs=8, mat=m_plasma, parent=root)
        # 4 vertical buttress fins framing the glowing plasma core
        for k in range(4):
            a = k * math.pi * 0.5 + math.pi * 0.25
            add_box(f"Fin_{tag}_{k}", (0.09, 0.22, 1.48),
                    (sx + math.cos(a) * 0.34, math.sin(a) * 0.34, 1.28),
                    rot=(0, 0, a + math.pi * 0.5), bevel=0.015, mat=m_dark, parent=root)

        # Spinning induction coil assembly
        sp = make_empty(f"BldSpin{tag}", loc=(sx, 0, 1.26), parent=root)
        for rz in (-0.30, 0.0, 0.30):
            add_torus(f"Coil_{tag}_{rz:.1f}", 0.42, 0.036, (0, 0, rz), maj_segs=20, min_segs=7, mat=m_plasma, parent=sp)
        # 3 metallic rotating induction paddles around the coils
        for k in range(3):
            a = k * (2.0 * math.pi / 3.0)
            add_box(f"IndPaddle_{tag}_{k}", (0.10, 0.14, 0.72),
                    (math.cos(a) * 0.44, math.sin(a) * 0.44, 0.0),
                    rot=(0, 0, a), bevel=0.015, mat=m_silver, parent=sp)
        spinners.append(sp)

    # Central pulsing plasma core orb above the manifold
    core = make_empty("BldCore", loc=(0, 0, 1.26), parent=root)
    add_cyl("BridgeBar", 0.09, 0.86, (0, 0, 0.0), rot=(0, math.pi * 0.5, 0), segs=10, mat=m_plasma, parent=core)
    add_sphere("CenterOrb", 0.18, (0, 0, 0.0), segs=12, rings=8, mat=m_core, parent=core)

    # Idle animation: counter-rotating induction rings + gentle core pulse
    add_spin_track(spinners[0], "Idle_SpinL", "Idle", 64, axis='Z', turns=1.0, base_loc=(-0.56, 0, 1.26), bob_z=0.05)
    add_spin_track(spinners[1], "Idle_SpinR", "Idle", 64, axis='Z', turns=-1.0, base_loc=( 0.56, 0, 1.26), bob_z=-0.05)
    add_spin_track(core, "Idle_Core", "Idle", 64, axis='Z', turns=0.0, base_loc=(0, 0, 1.26), scale_pulse=0.10)

    export_glb("bld_power.glb")


# ===========================================================================
# 3. bld_refinery.glb — Ore Refinery (~2.5m x 2.2m, 2.1m tall)
# ===========================================================================
def build_refinery():
    reset_scene(80)
    root = make_root()

    m_deck    = make_mat("RF_Deck",    hex_rgba("#293038"), metallic=0.72, roughness=0.44)
    m_armor   = make_mat("RF_Armor",   hex_rgba("#434E5B"), metallic=0.78, roughness=0.34)
    m_dark    = make_mat("RF_Dark",    hex_rgba("#181D24"), metallic=0.65, roughness=0.50)
    m_gold    = make_mat("RF_Gold",    hex_rgba("#EAB308"), metallic=0.88, roughness=0.26)
    m_furnace = make_mat("RF_Furnace", hex_rgba("#FF8C1A"), metallic=0.15, roughness=0.16,
                         emissive_rgba=hex_rgba("#F59E0B"), emissive_strength=6.4)
    m_ore     = make_mat("RF_Ore",     hex_rgba("#FACC15"), metallic=0.30, roughness=0.18,
                         emissive_rgba=hex_rgba("#F59E0B"), emissive_strength=5.0)

    # Armored processing deck (2.46m x 2.14m, Z: 0..0.24)
    add_box("BaseDeck", (2.44, 2.12, 0.22), (0, 0, 0.11), bevel=0.04, mat=m_deck, parent=root)
    # Front (-Y) harvester unloading dock recess & caution bumpers
    add_trapezoid("UnloadRamp", (1.28, 0.54), (1.22, 0.36), 0.14, (0, -0.82, 0.24), bevel=0.015, mat=m_dark, parent=root)
    add_box("DockStripeL", (0.14, 0.72, 0.08), (-0.72, -0.68, 0.25), bevel=0.01, mat=m_gold, parent=root)
    add_box("DockStripeR", (0.14, 0.72, 0.08), ( 0.72, -0.68, 0.25), bevel=0.01, mat=m_gold, parent=root)
    add_box("OreDropGlow", (0.94, 0.36, 0.05), (0, -0.64, 0.24), bevel=0.01, mat=m_ore, parent=root)

    # Main armored smelting plant (rear-left, Z: 0.22 -> 1.48)
    add_box("SmelterHall", (1.26, 1.18, 1.16), (-0.48, 0.36, 0.80), bevel=0.04, mat=m_armor, parent=root)
    add_box("SmelterRoof", (1.14, 1.04, 0.16), (-0.48, 0.36, 1.44), bevel=0.03, mat=m_dark, parent=root)
    # Glowing molten amber smelting furnace core visible on front & left side
    furnace = make_empty("BldFurnace", loc=(-0.48, -0.22, 0.74), parent=root)
    add_box("FurnaceCore", (0.78, 0.16, 0.56), (0, 0, 0), bevel=0.02, mat=m_furnace, parent=furnace)
    # Protective heavy steel grate bars over furnace
    for gx in (-0.28, 0.0, 0.28):
        add_box(f"Grate_{gx}", (0.07, 0.12, 0.66), (-0.48 + gx, -0.26, 0.74), bevel=0.01, mat=m_dark, parent=root)

    # Twin industrial smokestacks (reaching Z = 2.08m)
    for sx in (-0.84, -0.34):
        add_cyl(f"Stack_{sx}", 0.15, 0.66, (sx, 0.66, 1.74), segs=12, radius2=0.12, mat=m_dark, parent=root)
        add_torus(f"StackRim_{sx}", 0.14, 0.025, (sx, 0.66, 2.04), maj_segs=14, min_segs=6, mat=m_gold, parent=root)

    # Right side: Golden Crystal Ore Silo (X = +0.66, Y = +0.28, Z: 0.22 -> 1.88)
    add_cyl("SiloBase", 0.52, 0.26, (0.66, 0.28, 0.35), segs=12, mat=m_dark, parent=root)
    add_cyl("SiloCore", 0.40, 1.14, (0.66, 0.28, 1.02), segs=12, mat=m_ore, parent=root)
    # Armored silo structural bands & vertical ribs
    for sz in (0.62, 1.02, 1.42):
        add_torus(f"SiloBand_{sz:.1f}", 0.45, 0.045, (0.66, 0.28, sz), maj_segs=16, min_segs=6, mat=m_armor, parent=root)
    for k in range(4):
        a = k * math.pi * 0.5 + math.pi * 0.25
        add_box(f"SiloRib_{k}", (0.10, 0.14, 1.24),
                (0.66 + math.cos(a) * 0.44, 0.28 + math.sin(a) * 0.44, 1.04),
                rot=(0, 0, a), bevel=0.015, mat=m_dark, parent=root)
    add_cyl("SiloCap", 0.48, 0.28, (0.66, 0.28, 1.72), segs=12, radius2=0.22, mat=m_armor, parent=root)
    # Cross-conveyor pipe from smelter to silo
    add_cyl("OrePipe", 0.13, 0.64, (0.14, 0.32, 1.08), rot=(0, math.pi * 0.5, 0), segs=10, mat=m_gold, parent=root)

    # Overhead gantry crane frame spanning front unloading bay
    add_box("GantryPostL", (0.16, 0.18, 1.38), (-1.04, -0.58, 0.90), bevel=0.02, mat=m_dark, parent=root)
    add_box("GantryPostR", (0.16, 0.18, 1.38), ( 1.04, -0.58, 0.90), bevel=0.02, mat=m_dark, parent=root)
    add_box("GantryBeam",  (2.26, 0.22, 0.16), (0.0,   -0.58, 1.62), bevel=0.02, mat=m_gold, parent=root)

    # Animated overhead ore loader carriage
    loader = make_empty("BldLoader", loc=(0.0, -0.58, 1.46), parent=root)
    add_box("LoaderCarriage", (0.44, 0.32, 0.20), (0, 0, 0.04), bevel=0.02, mat=m_armor, parent=loader)
    add_box("LoaderClawL", (0.08, 0.24, 0.32), (-0.18, 0, -0.18), rot=(0, 0.22, 0), bevel=0.01, mat=m_dark, parent=loader)
    add_box("LoaderClawR", (0.08, 0.24, 0.32), ( 0.18, 0, -0.18), rot=(0, -0.22, 0), bevel=0.01, mat=m_dark, parent=loader)
    add_diamond("LoaderCrystal", 0.12, 0.22, (0, 0, -0.22), segs=6, mat=m_ore, parent=loader)

    # Animated rotating rooftop warning beacon
    beacon = make_empty("BldBeacon", loc=(-0.10, 0.12, 1.54), parent=root)
    add_cyl("BeaconBase", 0.12, 0.14, (0, 0, 0.07), segs=10, mat=m_dark, parent=beacon)
    add_box("BeaconRotor", (0.28, 0.10, 0.14), (0, 0, 0.20), bevel=0.02, mat=m_furnace, parent=beacon)

    # Idle animation: rotating beacon, sliding loader carriage, pulsing furnace
    add_spin_track(beacon, "Idle_Beacon", "Idle", 80, axis='Z', turns=2.0, base_loc=(-0.10, 0.12, 1.54))

    loader.animation_data_create()
    act_ld = bpy.data.actions.new("Idle_Loader")
    loader.animation_data.action = act_ld
    set_kf(loader, 0,  loc=(-0.56, -0.58, 1.46))
    set_kf(loader, 20, loc=( 0.00, -0.58, 1.38))
    set_kf(loader, 40, loc=( 0.56, -0.58, 1.46))
    set_kf(loader, 60, loc=( 0.00, -0.58, 1.42))
    set_kf(loader, 80, loc=(-0.56, -0.58, 1.46))
    push_action(loader, act_ld, "Idle")

    furnace.animation_data_create()
    act_fn = bpy.data.actions.new("Idle_Furnace")
    furnace.animation_data.action = act_fn
    set_kf(furnace, 0,  scale=(1.00, 1.00, 1.00))
    set_kf(furnace, 20, scale=(1.04, 1.18, 1.04))
    set_kf(furnace, 40, scale=(0.98, 0.95, 0.98))
    set_kf(furnace, 60, scale=(1.05, 1.22, 1.05))
    set_kf(furnace, 80, scale=(1.00, 1.00, 1.00))
    push_action(furnace, act_fn, "Idle")

    export_glb("bld_refinery.glb")


# ===========================================================================
# 4. bld_pillbox.glb — Pillbox Autocannon Bunker (~1.8m x 1.8m, 1.5m tall)
# ===========================================================================
def build_pillbox():
    reset_scene(96)
    root = make_root()

    m_conc   = make_mat("PB_Concrete", hex_rgba("#606C7A"), metallic=0.14, roughness=0.78)
    m_steel  = make_mat("PB_Steel",    hex_rgba("#2B3544"), metallic=0.82, roughness=0.30)
    m_dark   = make_mat("PB_Dark",     hex_rgba("#171D26"), metallic=0.70, roughness=0.44)
    m_gold   = make_mat("PB_Gold",     hex_rgba("#F59E0B"), metallic=0.88, roughness=0.24)
    m_cyan   = make_mat("PB_Cyan",     hex_rgba("#22D3EE"), metallic=0.15, roughness=0.14,
                        emissive_rgba=hex_rgba("#22D3EE"), emissive_strength=5.6)
    m_muzzle = make_mat("PB_Muzzle",   hex_rgba("#FB923C"), metallic=0.25, roughness=0.20,
                        emissive_rgba=hex_rgba("#F97316"), emissive_strength=4.8)

    # Reinforced octagonal concrete & steel pillbox base (Z: 0.0 -> 0.80)
    add_cyl("BunkerApron", 0.92, 0.22, (0, 0, 0.11), segs=8, radius2=0.88, mat=m_dark, parent=root, smooth_sides=False)
    add_cyl("BunkerBody",  0.86, 0.56, (0, 0, 0.50), segs=8, radius2=0.74, mat=m_conc, parent=root, smooth_sides=False)
    add_cyl("BunkerCap",   0.74, 0.12, (0, 0, 0.80), segs=8, radius2=0.66, mat=m_steel, parent=root, smooth_sides=False)

    # 8 bolted steel armor ribs + dark firing slit recesses
    for i in range(8):
        a = i * math.pi * 0.25 + math.pi * 0.125
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"Rib_{i}", (0.14, 0.18, 0.62), (ca * 0.78, sa * 0.78, 0.42),
                rot=(0, 0, a), bevel=0.015, mat=m_steel, parent=root)
    for i in range(4):
        a = i * math.pi * 0.5
        add_box(f"Slit_{i}", (0.44, 0.08, 0.10), (math.sin(a) * 0.78, -math.cos(a) * 0.78, 0.56),
                rot=(0, 0, a), bevel=0.01, mat=m_dark, parent=root)
        add_box(f"Trim_{i}", (0.42, 0.06, 0.05), (math.sin(a) * 0.82, -math.cos(a) * 0.82, 0.28),
                rot=(0, 0, a), bevel=0.008, mat=m_gold, parent=root)

    # Top circular steel turret ring collar (Z: 0.84 -> 0.96)
    add_cyl("TurretCollar", 0.54, 0.12, (0, 0, 0.90), segs=16, mat=m_dark, parent=root)

    # Animated Turret (pivoted at Z=0.96, forward along -Y in Blender -> +Z in glTF)
    turret = make_empty("BldTurret", loc=(0, 0, 0.96), parent=root)
    add_trapezoid("TurretHull", (0.86, 0.92), (0.64, 0.72), 0.36, (0, 0.04, 0.20), bevel=0.03, mat=m_steel, parent=turret)
    add_box("AmmoBustle", (0.68, 0.34, 0.26), (0, 0.44, 0.22), bevel=0.025, mat=m_dark, parent=turret)
    add_box("TurretStripe", (0.68, 0.10, 0.06), (0, 0.04, 0.39), bevel=0.01, mat=m_gold, parent=turret)
    # Side targeting optics pod + glowing cyan sensor lens
    add_box("OpticsPod", (0.20, 0.32, 0.20), (0.46, -0.06, 0.24), bevel=0.02, mat=m_dark, parent=turret)
    add_box("OpticsLens", (0.14, 0.05, 0.12), (0.46, -0.22, 0.24), bevel=0.01, mat=m_cyan, parent=turret)
    # Commander hatch & short stub antenna reaching Z ~ 1.50
    add_cyl("Hatch", 0.20, 0.08, (-0.12, 0.12, 0.42), segs=12, mat=m_dark, parent=turret)
    add_cyl("Antenna", 0.022, 0.24, (-0.28, 0.38, 0.42), segs=8, mat=m_steel, parent=turret)

    # Twin Autocannon Barrels (child of BldTurret, recoiling along +Y in Fire!)
    barrels = make_empty("BldBarrels", loc=(0, -0.34, 0.20), parent=turret)
    add_box("Mantlet", (0.56, 0.20, 0.22), (0, 0.02, 0.0), bevel=0.02, mat=m_dark, parent=barrels)
    for sx in (-0.16, 0.16):
        add_cyl(f"Shroud_{sx}", 0.072, 0.34, (sx, -0.22, 0.0), rot=(math.pi * 0.5, 0, 0), segs=10, mat=m_steel, parent=barrels)
        add_cyl(f"Barrel_{sx}", 0.042, 0.68, (sx, -0.52, 0.0), rot=(math.pi * 0.5, 0, 0), segs=10, mat=m_dark, parent=barrels)
        add_cyl(f"Muzzle_{sx}", 0.058, 0.11, (sx, -0.84, 0.0), rot=(math.pi * 0.5, 0, 0), segs=10, mat=m_muzzle, parent=barrels)

    # ---- Idle (0..96 frames): smooth sentry perimeter sweep ----
    turret.animation_data_create()
    act_t_idle = bpy.data.actions.new("Idle_Turret")
    turret.animation_data.action = act_t_idle
    set_kf(turret, 0,  rot=(0, 0, 0.0))
    set_kf(turret, 24, rot=(0, 0, 0.42))
    set_kf(turret, 48, rot=(0, 0, 0.0))
    set_kf(turret, 72, rot=(0, 0, -0.42))
    set_kf(turret, 96, rot=(0, 0, 0.0))
    push_action(turret, act_t_idle, "Idle")

    barrels.animation_data_create()
    act_b_idle = bpy.data.actions.new("Idle_Barrels")
    barrels.animation_data.action = act_b_idle
    set_kf(barrels, 0,  loc=(0, -0.34, 0.20))
    set_kf(barrels, 96, loc=(0, -0.34, 0.20))
    push_action(barrels, act_b_idle, "Idle")

    # ---- Fire (0..12 frames): snappy autocannon kickback + turret pitch ----
    act_t_fire = bpy.data.actions.new("Fire_Turret")
    turret.animation_data.action = act_t_fire
    set_kf(turret, 0,  rot=(0.0, 0, 0))
    set_kf(turret, 2,  rot=(0.09, 0, 0))
    set_kf(turret, 6,  rot=(0.02, 0, 0))
    set_kf(turret, 12, rot=(0.0, 0, 0))
    push_action(turret, act_t_fire, "Fire")

    act_b_fire = bpy.data.actions.new("Fire_Barrels")
    barrels.animation_data.action = act_b_fire
    set_kf(barrels, 0,  loc=(0, -0.34, 0.20))
    set_kf(barrels, 2,  loc=(0, -0.14, 0.20))   # Sharp recoil backward (+Y)
    set_kf(barrels, 6,  loc=(0, -0.28, 0.20))
    set_kf(barrels, 12, loc=(0, -0.34, 0.20))
    push_action(barrels, act_b_fire, "Fire")

    export_glb("bld_pillbox.glb")


# ===========================================================================
# 5. bld_tesla.glb — Tesla Coil (Iconic RA2! ~1.9m x 1.9m, 3.1m tall)
# ===========================================================================
def build_tesla():
    reset_scene(64)
    root = make_root()

    m_dark   = make_mat("TC_Dark",   hex_rgba("#1E2530"), metallic=0.80, roughness=0.38)
    m_steel  = make_mat("TC_Steel",  hex_rgba("#3D4A5C"), metallic=0.84, roughness=0.28)
    m_copper = make_mat("TC_Copper", hex_rgba("#C26E35"), metallic=0.90, roughness=0.22)
    m_red    = make_mat("TC_Red",    hex_rgba("#DC2626"), metallic=0.65, roughness=0.32)
    m_cyan   = make_mat("TC_Cyan",   hex_rgba("#22D3EE"), metallic=0.12, roughness=0.12,
                        emissive_rgba=hex_rgba("#22D3EE"), emissive_strength=7.0)
    m_plasma = make_mat("TC_Plasma", hex_rgba("#CFFAFE"), metallic=0.10, roughness=0.10,
                        emissive_rgba=hex_rgba("#38BDF8"), emissive_strength=8.0)

    # Armored stepped dark-steel octagonal base (Z: 0.0 -> 0.72)
    add_cyl("Step1", 0.94, 0.24, (0, 0, 0.12), segs=8, radius2=0.88, mat=m_dark, parent=root, smooth_sides=False)
    add_cyl("Step2", 0.78, 0.24, (0, 0, 0.36), segs=8, radius2=0.68, mat=m_steel, parent=root, smooth_sides=False)
    add_cyl("Step3", 0.58, 0.24, (0, 0, 0.60), segs=8, radius2=0.46, mat=m_dark, parent=root, smooth_sides=False)

    # 4 diagonal capacitor buttress pylons + red tactical stripes
    for i in range(4):
        a = i * math.pi * 0.5 + math.pi * 0.25
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"CapPylon_{i}", (0.24, 0.34, 0.62), (ca * 0.68, sa * 0.68, 0.32),
                rot=(0, 0, a), bevel=0.025, mat=m_steel, parent=root)
        add_box(f"CapGlow_{i}", (0.12, 0.10, 0.32), (ca * 0.80, sa * 0.80, 0.38),
                rot=(0, 0, a), bevel=0.01, mat=m_cyan, parent=root)
        add_box(f"RedStripe_{i}", (0.26, 0.08, 0.07), (ca * 0.72, sa * 0.72, 0.64),
                rot=(0, 0, a), bevel=0.01, mat=m_red, parent=root)

    # Tall tapered copper-steel spire (Z: 0.72 -> 2.64)
    add_cyl("SpireCore", 0.26, 1.92, (0, 0, 1.68), segs=14, radius2=0.13, mat=m_copper, parent=root)
    # 3 vertical dark-steel stabilizer ribs running up the spire
    for k in range(3):
        a = k * (2.0 * math.pi / 3.0)
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"SpireRib_{k}", (0.08, 0.14, 1.84), (ca * 0.22, sa * 0.22, 1.64),
                rot=(0, 0, a + math.pi * 0.5), bevel=0.012, mat=m_dark, parent=root)

    # 3 ascending glowing cyan + copper induction rings on animated BldRings
    rings = make_empty("BldRings", loc=(0, 0, 1.68), parent=root)
    ring_specs = [(-0.46, 0.56, 0.055), (0.02, 0.45, 0.050), (0.48, 0.34, 0.044)]
    for idx, (rz, mr, mnr) in enumerate(ring_specs):
        add_torus(f"IndRingGlow_{idx}", mr, mnr, (0, 0, rz), maj_segs=24, min_segs=8, mat=m_cyan, parent=rings)
        add_torus(f"IndRingCu_{idx}",   mr - 0.06, mnr * 0.65, (0, 0, rz - 0.03), maj_segs=20, min_segs=6, mat=m_copper, parent=rings)
        # 3 metallic strut nodes per ring
        for k in range(3):
            a = k * (2.0 * math.pi / 3.0) + idx * 0.5
            add_box(f"RingNode_{idx}_{k}", (0.09, 0.12, 0.10),
                    (math.cos(a) * mr, math.sin(a) * mr, rz),
                    rot=(0, 0, a), bevel=0.012, mat=m_steel, parent=rings)

    # Apex discharge crown + 3 curved electrodes cupping the floating plasma orb
    add_cyl("ApexNeck", 0.20, 0.14, (0, 0, 2.64), segs=12, radius2=0.14, mat=m_steel, parent=root)
    for k in range(3):
        a = k * (2.0 * math.pi / 3.0)
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"Prong_{k}", (0.06, 0.09, 0.38), (ca * 0.24, sa * 0.24, 2.82),
                rot=(sa * 0.35, -ca * 0.35, a), bevel=0.01, mat=m_copper, parent=root)

    # Floating glowing plasma orb at apex (Z = 2.88, reaching 3.12m!)
    orb = make_empty("BldOrb", loc=(0, 0, 2.88), parent=root)
    add_sphere("PlasmaOrb", 0.22, (0, 0, 0), segs=16, rings=10, mat=m_plasma, parent=orb)
    add_torus("PlasmaArc", 0.30, 0.022, (0, 0, 0), rot=(0.65, 0.3, 0), maj_segs=20, min_segs=6, mat=m_cyan, parent=orb)

    # ---- Idle (0..64 frames): humming induction spin + floating plasma orb ----
    add_spin_track(rings, "Idle_Rings", "Idle", 64, axis='Z', turns=1.0,
                   base_loc=(0, 0, 1.68), bob_z=0.04)
    add_spin_track(orb, "Idle_Orb", "Idle", 64, axis='Z', turns=-2.0,
                   base_loc=(0, 0, 2.88), bob_z=0.06, scale_pulse=0.09)

    # ---- Fire (0..18 frames): electric surge & discharge ----
    act_r_fire = bpy.data.actions.new("Fire_Rings")
    rings.animation_data.action = act_r_fire
    set_kf(rings, 0,  loc=(0, 0, 1.68), scale=(1.00, 1.00, 1.00))
    set_kf(rings, 4,  loc=(0, 0, 1.80), scale=(1.14, 1.14, 1.06))
    set_kf(rings, 9,  loc=(0, 0, 1.74), scale=(1.08, 1.08, 1.02))
    set_kf(rings, 18, loc=(0, 0, 1.68), scale=(1.00, 1.00, 1.00))
    push_action(rings, act_r_fire, "Fire")

    act_o_fire = bpy.data.actions.new("Fire_Orb")
    orb.animation_data.action = act_o_fire
    set_kf(orb, 0,  loc=(0, 0, 2.88), rot=(0, 0, 0.0),           scale=(1.00, 1.00, 1.00), interp='LINEAR')
    set_kf(orb, 4,  loc=(0, 0, 3.00), rot=(0, 0, math.pi),       scale=(1.44, 1.44, 1.44), interp='LINEAR')
    set_kf(orb, 9,  loc=(0, 0, 2.94), rot=(0, 0, math.pi * 2.0), scale=(1.22, 1.22, 1.22), interp='LINEAR')
    set_kf(orb, 18, loc=(0, 0, 2.88), rot=(0, 0, math.pi * 3.0), scale=(1.00, 1.00, 1.00), interp='LINEAR')
    push_action(orb, act_o_fire, "Fire")

    export_glb("bld_tesla.glb")


# ===========================================================================
# 6. bld_prism.glb — Prism Tower (Iconic RA2! ~1.9m x 1.9m, 3.2m tall)
# ===========================================================================
def build_prism():
    reset_scene(72)
    root = make_root()

    m_white  = make_mat("PR_White",  hex_rgba("#DCE4EE"), metallic=0.42, roughness=0.25)
    m_navy   = make_mat("PR_Navy",   hex_rgba("#1E2C42"), metallic=0.78, roughness=0.30)
    m_gold   = make_mat("PR_Gold",   hex_rgba("#F59E0B"), metallic=0.92, roughness=0.18)
    m_cyan   = make_mat("PR_Cyan",   hex_rgba("#38BDF8"), metallic=0.15, roughness=0.15,
                        emissive_rgba=hex_rgba("#38BDF8"), emissive_strength=5.2)
    m_prism  = make_mat("PR_Prism",  hex_rgba("#FEF9C3"), metallic=0.22, roughness=0.10,
                        emissive_rgba=hex_rgba("#FDE047"), emissive_strength=7.8)

    # Sleek stepped white-titanium & navy base (Z: 0.0 -> 0.64)
    add_cyl("BaseTier1", 0.94, 0.22, (0, 0, 0.11), segs=6, radius2=0.84, mat=m_navy, parent=root, smooth_sides=False)
    add_cyl("BaseTier2", 0.76, 0.24, (0, 0, 0.34), segs=6, radius2=0.62, mat=m_white, parent=root, smooth_sides=False)
    add_cyl("BaseCollar", 0.56, 0.18, (0, 0, 0.55), segs=6, radius2=0.44, mat=m_gold, parent=root, smooth_sides=False)

    # 3 sweeping stabilizer fins at 120 deg intervals
    for k in range(3):
        a = k * (2.0 * math.pi / 3.0) + math.pi / 6.0
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"BaseFin_{k}", (0.18, 0.48, 0.56), (ca * 0.68, sa * 0.68, 0.30),
                rot=(0, 0, a + math.pi * 0.5), bevel=0.025, mat=m_white, parent=root)
        add_box(f"BaseFinTrim_{k}", (0.06, 0.42, 0.10), (ca * 0.74, sa * 0.74, 0.58),
                rot=(0, 0, a + math.pi * 0.5), bevel=0.01, mat=m_gold, parent=root)

    # Sleek tall white-titanium & gold tapered column (Z: 0.64 -> 2.34)
    add_cyl("TowerShaft", 0.32, 1.66, (0, 0, 1.47), segs=6, radius2=0.20, mat=m_white, parent=root, smooth_sides=False)
    for k in range(3):
        a = k * (2.0 * math.pi / 3.0) + math.pi / 6.0
        ca, sa = math.cos(a), math.sin(a)
        # Inlaid vertical optical power strips
        add_box(f"ShaftGlow_{k}", (0.06, 0.06, 1.42), (ca * 0.26, sa * 0.26, 1.46),
                rot=(0, 0, a), bevel=0.008, mat=m_cyan, parent=root)
        # Gold structural spline opposite
        a2 = a + math.pi / 3.0
        add_box(f"ShaftGold_{k}", (0.07, 0.10, 1.54), (math.cos(a2) * 0.27, math.sin(a2) * 0.27, 1.46),
                rot=(0, 0, a2), bevel=0.01, mat=m_navy, parent=root)

    # Upper focusing collar + tri-petal mirror fins (animated on BldPetals)
    add_cyl("FocusNeck", 0.34, 0.20, (0, 0, 2.34), segs=12, radius2=0.40, mat=m_navy, parent=root)
    petals = make_empty("BldPetals", loc=(0, 0, 2.44), parent=root)
    add_torus("FocusRing", 0.38, 0.04, (0, 0, 0.02), maj_segs=18, min_segs=6, mat=m_gold, parent=petals)
    for k in range(3):
        a = k * (2.0 * math.pi / 3.0) + math.pi / 6.0
        ca, sa = math.cos(a), math.sin(a)
        # Angled white-titanium & gold focus petal flaring outward around the emitter crystal
        add_trapezoid(f"PetalBody_{k}", (0.26, 0.10), (0.14, 0.07), 0.68,
                      (ca * 0.44, sa * 0.44, 0.28),
                      rot=(sa * 0.34, -ca * 0.34, a + math.pi * 0.5),
                      bevel=0.015, mat=m_white, parent=petals)
        add_box(f"PetalMirror_{k}", (0.16, 0.04, 0.50),
                (ca * 0.39, sa * 0.39, 0.28),
                rot=(sa * 0.34, -ca * 0.34, a + math.pi * 0.5),
                bevel=0.008, mat=m_gold, parent=petals)

    # Rotating golden-white diamond prism emitter crystal (Z = 2.82, tip at 3.20m!)
    crystal = make_empty("BldCrystal", loc=(0, 0, 2.82), parent=root)
    add_diamond("PrismDiamond", 0.25, 0.72, (0, 0, 0.0), segs=6, mat=m_prism, parent=crystal)
    add_torus("PrismGyro", 0.34, 0.022, (0, 0, 0.0), rot=(0.55, 0.25, 0), maj_segs=20, min_segs=6, mat=m_gold, parent=crystal)

    # ---- Idle (0..72 frames): smooth rotating diamond crystal + gentle focus hum ----
    add_spin_track(crystal, "Idle_Crystal", "Idle", 72, axis='Z', turns=1.0,
                   base_loc=(0, 0, 2.82), bob_z=0.05, scale_pulse=0.06)
    add_spin_track(petals, "Idle_Petals", "Idle", 72, axis='Z', turns=0.0,
                   base_loc=(0, 0, 2.44), scale_pulse=0.03)

    # ---- Fire (0..18 frames): high-speed prism flare & petal expansion ----
    act_c_fire = bpy.data.actions.new("Fire_Crystal")
    crystal.animation_data.action = act_c_fire
    set_kf(crystal, 0,  loc=(0, 0, 2.82), rot=(0, 0, 0.0),           scale=(1.00, 1.00, 1.00), interp='LINEAR')
    set_kf(crystal, 4,  loc=(0, 0, 2.94), rot=(0, 0, math.pi),       scale=(1.42, 1.42, 1.32), interp='LINEAR')
    set_kf(crystal, 9,  loc=(0, 0, 2.88), rot=(0, 0, math.pi * 2.0), scale=(1.20, 1.20, 1.15), interp='LINEAR')
    set_kf(crystal, 18, loc=(0, 0, 2.82), rot=(0, 0, math.pi * 3.0), scale=(1.00, 1.00, 1.00), interp='LINEAR')
    push_action(crystal, act_c_fire, "Fire")

    act_p_fire = bpy.data.actions.new("Fire_Petals")
    petals.animation_data.action = act_p_fire
    set_kf(petals, 0,  scale=(1.00, 1.00, 1.00))
    set_kf(petals, 4,  scale=(1.16, 1.16, 1.04))
    set_kf(petals, 10, scale=(1.08, 1.08, 1.02))
    set_kf(petals, 18, scale=(1.00, 1.00, 1.00))
    push_action(petals, act_p_fire, "Fire")

    export_glb("bld_prism.glb")


# ===========================================================================
# 7. bld_repair.glb — Repair & Shield Depot (~2.2m x 2.2m, 1.8m tall)
# ===========================================================================
def build_repair():
    reset_scene(72)
    root = make_root()

    m_pad     = make_mat("RP_Pad",     hex_rgba("#303C4B"), metallic=0.72, roughness=0.40)
    m_white   = make_mat("RP_White",   hex_rgba("#CBD5E1"), metallic=0.55, roughness=0.30)
    m_dark    = make_mat("RP_Dark",    hex_rgba("#18202B"), metallic=0.68, roughness=0.45)
    m_gold    = make_mat("RP_Gold",    hex_rgba("#F59E0B"), metallic=0.88, roughness=0.25)
    m_emerald = make_mat("RP_Emerald", hex_rgba("#10B981"), metallic=0.14, roughness=0.14,
                         emissive_rgba=hex_rgba("#10B981"), emissive_strength=6.2)
    m_holo    = make_mat("RP_Holo",    hex_rgba("#34D399"), metallic=0.10, roughness=0.12,
                         emissive_rgba=hex_rgba("#34D399"), emissive_strength=4.5, alpha=0.38)

    # Open tactical service pad (2.18m x 2.18m, Z: 0..0.22)
    add_box("ServiceDeck", (2.14, 2.14, 0.18), (0, 0, 0.09), bevel=0.05, mat=m_pad, parent=root)
    add_cyl("CenterGrid", 0.72, 0.06, (0, 0, 0.19), segs=8, mat=m_dark, parent=root, smooth_sides=False)
    add_torus("PadEmitter", 0.62, 0.032, (0, 0, 0.22), maj_segs=24, min_segs=6, mat=m_emerald, parent=root)
    # Front & back hazard ramps
    for sy in (-0.98, 0.98):
        add_box(f"RampTrim_{sy}", (1.10, 0.16, 0.06), (0, sy, 0.18), bevel=0.015, mat=m_gold, parent=root)
    # Rear diagnostic console pylon
    add_box("DiagPylon", (0.64, 0.28, 0.84), (0, 0.86, 0.56), bevel=0.03, mat=m_dark, parent=root)
    add_box("DiagScreen", (0.44, 0.05, 0.34), (0, 0.71, 0.68), bevel=0.01, mat=m_emerald, parent=root)

    # Twin Repair Gantry Pedestals (Left & Right)
    for sx in (-0.90, 0.90):
        add_box(f"GantryBase_{sx}", (0.34, 0.72, 0.56), (sx, 0.0, 0.42), bevel=0.03, mat=m_white, parent=root)
        add_box(f"GantryBand_{sx}", (0.36, 0.14, 0.14), (sx, 0.0, 0.64), bevel=0.015, mat=m_gold, parent=root)

    # Articulated Twin Repair Gantry Arms on BldArms
    arms = make_empty("BldArms", loc=(0, 0, 0.68), parent=root)
    for sx in (-1.0, 1.0):
        # Angled lower arm rising outward then arching inward over the service bay
        add_box(f"ArmLower_{sx}", (0.16, 0.22, 0.82), (sx * 0.88, 0.0, 0.40),
                rot=(0, -sx * 0.16, 0), bevel=0.02, mat=m_dark, parent=arms)
        add_box(f"ArmUpper_{sx}", (0.58, 0.18, 0.16), (sx * 0.62, 0.0, 0.84),
                rot=(0, sx * 0.24, 0), bevel=0.02, mat=m_white, parent=arms)
        add_cyl(f"WeldHead_{sx}", 0.09, 0.20, (sx * 0.36, 0.0, 0.76),
                rot=(0, -sx * 0.55, 0), segs=10, mat=m_emerald, parent=arms)

    # Floating rotating glowing emerald nano-shield ring (Z = 1.12 -> peak ~1.78m)
    spin = make_empty("BldSpin", loc=(0, 0, 1.12), parent=root)
    add_torus("NanoRingMain", 0.54, 0.044, (0, 0, 0.0), maj_segs=24, min_segs=8, mat=m_emerald, parent=spin)
    add_torus("NanoRingTop",  0.34, 0.026, (0, 0, 0.44), maj_segs=20, min_segs=6, mat=m_emerald, parent=spin)
    add_cyl("NanoDisc", 0.50, 0.02, (0, 0, 0.0), segs=18, mat=m_holo, parent=spin)
    # 4 orbiting emerald drone emitter nodes around the shield ring
    for k in range(4):
        a = k * math.pi * 0.5
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"DroneNode_{k}", (0.14, 0.09, 0.18), (ca * 0.56, sa * 0.56, 0.0),
                rot=(0, 0, a), bevel=0.015, mat=m_white, parent=spin)
        add_box(f"DroneGlow_{k}", (0.06, 0.06, 0.24), (ca * 0.56, sa * 0.56, 0.0),
                rot=(0, 0, a), bevel=0.008, mat=m_emerald, parent=spin)

    # Idle animation: smooth 360 deg nano-shield ring hover & gentle arm articulation
    add_spin_track(spin, "Idle_Spin", "Idle", 72, axis='Z', turns=1.0,
                   base_loc=(0, 0, 1.12), bob_z=0.10, scale_pulse=0.05)

    arms.animation_data_create()
    act_a = bpy.data.actions.new("Idle_Arms")
    arms.animation_data.action = act_a
    set_kf(arms, 0,  loc=(0, 0, 0.68), scale=(1.00, 1.00, 1.00))
    set_kf(arms, 36, loc=(0, 0, 0.74), scale=(0.96, 1.00, 1.03))
    set_kf(arms, 72, loc=(0, 0, 0.68), scale=(1.00, 1.00, 1.00))
    push_action(arms, act_a, "Idle")

    export_glb("bld_repair.glb")


# ===========================================================================
# 8. bld_wall.glb — Energy Bastion Wall (~2.4m wide x 0.8m deep, 1.45m tall)
# ===========================================================================
def build_wall():
    reset_scene(60)
    root = make_root()

    m_conc   = make_mat("WL_Conc",   hex_rgba("#5A6674"), metallic=0.16, roughness=0.76)
    m_steel  = make_mat("WL_Steel",  hex_rgba("#293444"), metallic=0.82, roughness=0.30)
    m_dark   = make_mat("WL_Dark",   hex_rgba("#161D27"), metallic=0.72, roughness=0.44)
    m_gold   = make_mat("WL_Gold",   hex_rgba("#F59E0B"), metallic=0.88, roughness=0.25)
    m_emit   = make_mat("WL_Emit",   hex_rgba("#38BDF8"), metallic=0.12, roughness=0.14,
                        emissive_rgba=hex_rgba("#22D3EE"), emissive_strength=6.2)
    m_shield = make_mat("WL_Shield", hex_rgba("#22D3EE"), metallic=0.08, roughness=0.12,
                        emissive_rgba=hex_rgba("#22D3EE"), emissive_strength=4.6, alpha=0.45)

    # Continuous armored base curb (2.40m wide X, 0.78m deep Y, Z: 0..0.22)
    add_box("BaseCurb", (2.40, 0.78, 0.20), (0, 0, 0.10), bevel=0.03, mat=m_dark, parent=root)
    # Low central knee-wall barrier with caution stripes
    add_trapezoid("KneeWall", (1.60, 0.54), (1.56, 0.36), 0.28, (0, 0, 0.32), bevel=0.02, mat=m_conc, parent=root)
    add_box("KneeStripeF", (1.36, 0.05, 0.07), (0, -0.24, 0.30), bevel=0.008, mat=m_gold, parent=root)
    add_box("KneeStripeB", (1.36, 0.05, 0.07), (0,  0.24, 0.30), bevel=0.008, mat=m_gold, parent=root)

    # Twin armored concrete-steel bastion pylons (X = -0.96, +0.96, Z: 0.18 -> 1.45)
    for sx in (-0.96, 0.96):
        add_trapezoid(f"PylonBase_{sx}", (0.50, 0.76), (0.42, 0.60), 0.64, (sx, 0, 0.50), bevel=0.03, mat=m_conc, parent=root)
        add_trapezoid(f"PylonTop_{sx}",  (0.42, 0.58), (0.32, 0.42), 0.54, (sx, 0, 1.06), bevel=0.025, mat=m_steel, parent=root)
        add_box(f"PylonCap_{sx}", (0.36, 0.46, 0.12), (sx, 0, 1.38), bevel=0.02, mat=m_dark, parent=root)
        # Front & back ballistic bumper plates
        for sy in (-0.34, 0.34):
            add_box(f"Bumper_{sx}_{sy}", (0.28, 0.10, 0.56), (sx, sy, 0.52), bevel=0.015, mat=m_steel, parent=root)
        # Inward-facing glowing cyan shield projector strip
        inward = -0.21 if sx > 0 else 0.21
        add_box(f"EmitterSlot_{sx}", (0.06, 0.14, 0.88), (sx + inward, 0, 0.88), bevel=0.01, mat=m_emit, parent=root)
        add_box(f"PylonBeacon_{sx}", (0.14, 0.14, 0.06), (sx, 0, 1.45), bevel=0.01, mat=m_emit, parent=root)

    # Glowing translucent cyan energy shield panel on animated BldShield
    shield = make_empty("BldShield", loc=(0, 0, 0.88), parent=root)
    add_box("ShieldPanel", (1.52, 0.08, 0.84), (0, 0, 0.0), bevel=0.01, mat=m_shield, parent=shield)
    for sz in (-0.28, 0.0, 0.28):
        add_box(f"ShieldBar_{sz:.2f}", (1.50, 0.10, 0.035), (0, 0, sz), bevel=0.005, mat=m_emit, parent=shield)

    # Idle animation: smooth pulsing energy barrier
    shield.animation_data_create()
    act_sh = bpy.data.actions.new("Idle_Shield")
    shield.animation_data.action = act_sh
    set_kf(shield, 0,  loc=(0, 0, 0.88), scale=(1.00, 1.00, 1.00))
    set_kf(shield, 15, loc=(0, 0, 0.90), scale=(1.00, 1.35, 1.02))
    set_kf(shield, 30, loc=(0, 0, 0.88), scale=(1.00, 0.88, 0.99))
    set_kf(shield, 45, loc=(0, 0, 0.90), scale=(1.00, 1.30, 1.02))
    set_kf(shield, 60, loc=(0, 0, 0.88), scale=(1.00, 1.00, 1.00))
    push_action(shield, act_sh, "Idle")

    export_glb("bld_wall.glb")


# ===========================================================================
# 9. bld_radar.glb — Orbital Radar / Superweapon Uplink (~2.2m x 2.2m, 2.8m tall)
# ===========================================================================
def build_radar():
    reset_scene(96)
    root = make_root()

    m_navy    = make_mat("RD_Navy",    hex_rgba("#222D3F"), metallic=0.80, roughness=0.34)
    m_armor   = make_mat("RD_Armor",   hex_rgba("#526277"), metallic=0.84, roughness=0.26)
    m_dark    = make_mat("RD_Dark",    hex_rgba("#141B25"), metallic=0.70, roughness=0.45)
    m_gold    = make_mat("RD_Gold",    hex_rgba("#F59E0B"), metallic=0.90, roughness=0.22)
    m_crimson = make_mat("RD_Crimson", hex_rgba("#F43F5E"), metallic=0.15, roughness=0.14,
                         emissive_rgba=hex_rgba("#F43F5E"), emissive_strength=6.4)
    m_cyan    = make_mat("RD_Cyan",    hex_rgba("#22D3EE"), metallic=0.15, roughness=0.14,
                         emissive_rgba=hex_rgba("#22D3EE"), emissive_strength=5.8)

    # Armored chamfered command base (2.16m x 2.16m, Z: 0..0.52)
    add_box("BaseDeck", (2.14, 2.14, 0.26), (0, 0, 0.13), bevel=0.06, mat=m_navy, parent=root)
    add_trapezoid("BaseUpper", (1.84, 1.84), (1.46, 1.46), 0.30, (0, 0, 0.40), bevel=0.04, mat=m_armor, parent=root)
    for sx in (-0.88, 0.88):
        for sy in (-0.88, 0.88):
            add_box(f"CornerPod_{sx}_{sy}", (0.34, 0.34, 0.46), (sx, sy, 0.23), bevel=0.03, mat=m_dark, parent=root)
            add_box(f"CornerGlow_{sx}_{sy}", (0.14, 0.14, 0.06), (sx, sy, 0.48), bevel=0.01, mat=m_cyan, parent=root)

    # Armored uplink tower housing the glowing crimson-cyan core (Z: 0.54 -> 1.56)
    add_cyl("TowerNeck", 0.64, 0.16, (0, 0, 0.62), segs=8, mat=m_dark, parent=root, smooth_sides=False)
    add_cyl("TowerCrown", 0.62, 0.18, (0, 0, 1.48), segs=8, radius2=0.52, mat=m_armor, parent=root, smooth_sides=False)
    # 4 heavy vertical dark-steel ribs framing the glowing core
    for k in range(4):
        a = k * math.pi * 0.5 + math.pi * 0.25
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"TowerRib_{k}", (0.16, 0.24, 0.84), (ca * 0.52, sa * 0.52, 1.06),
                rot=(0, 0, a), bevel=0.02, mat=m_navy, parent=root)

    # Animated glowing crimson-cyan uplink core
    core = make_empty("BldCore", loc=(0, 0, 1.06), parent=root)
    add_cyl("UplinkCoreCyl", 0.30, 0.72, (0, 0, 0.0), segs=12, mat=m_crimson, parent=core)
    add_torus("UplinkRing1", 0.38, 0.032, (0, 0,  0.16), maj_segs=18, min_segs=6, mat=m_cyan, parent=core)
    add_torus("UplinkRing2", 0.38, 0.032, (0, 0, -0.16), maj_segs=18, min_segs=6, mat=m_cyan, parent=core)

    # Rotating parabolic satellite dish turret on BldDish (pivoted at Z = 1.58, peak ~2.80m!)
    dish_root = make_empty("BldDish", loc=(0, 0, 1.58), parent=root)
    add_cyl("GimbalBase", 0.44, 0.14, (0, 0, 0.07), segs=14, mat=m_dark, parent=dish_root)
    # Gimbal yoke arms & rear telemetry counterweight
    add_box("YokeArmL", (0.12, 0.26, 0.54), (-0.32, 0.02, 0.34), bevel=0.02, mat=m_armor, parent=dish_root)
    add_box("YokeArmR", (0.12, 0.26, 0.54), ( 0.32, 0.02, 0.34), bevel=0.02, mat=m_armor, parent=dish_root)
    add_box("CounterWt", (0.48, 0.36, 0.30), (0.0, 0.36, 0.34), bevel=0.03, mat=m_navy, parent=dish_root)
    add_box("WtBeacon",  (0.32, 0.06, 0.10), (0.0, 0.55, 0.38), bevel=0.01, mat=m_cyan, parent=dish_root)

    # Angled Parabolic Dish tilted 52 deg forward-upward (opening toward -Y & +Z)
    dish_tilt = make_empty("DishMount", loc=(0, -0.05, 0.56), rot=(0.90, 0, 0), parent=dish_root)
    add_parabolic_dish("RadarDish", radius=0.68, depth=0.26, thickness=0.055,
                       loc=(0, 0, 0.0), segs=18, rings=4, mat=m_armor, parent=dish_tilt)
    add_torus("DishRim", 0.68, 0.030, (0, 0, 0.26), maj_segs=18, min_segs=6, mat=m_gold, parent=dish_tilt)
    add_cyl("DishBackHub", 0.26, 0.14, (0, 0, -0.09), segs=12, mat=m_dark, parent=dish_tilt)
    # Central feed horn & 3 tripod support struts
    add_cyl("FeedMast", 0.048, 0.42, (0, 0, 0.26), segs=10, mat=m_dark, parent=dish_tilt)
    add_sphere("FeedEmitter", 0.10, (0, 0, 0.52), segs=12, rings=8, mat=m_crimson, parent=dish_tilt)
    for k in range(3):
        a = k * (2.0 * math.pi / 3.0)
        ca, sa = math.cos(a), math.sin(a)
        add_box(f"Strut_{k}", (0.035, 0.035, 0.56), (ca * 0.29, sa * 0.29, 0.34),
                rot=(sa * 0.82, -ca * 0.82, 0), bevel=0.0, mat=m_gold, parent=dish_tilt)

    # Idle animation: smooth 360 deg radar dish rotation + pulsing uplink core
    add_spin_track(dish_root, "Idle_Dish", "Idle", 96, axis='Z', turns=1.0, base_loc=(0, 0, 1.58))
    add_spin_track(core, "Idle_Core", "Idle", 96, axis='Z', turns=-2.0,
                   base_loc=(0, 0, 1.06), scale_pulse=0.08)

    export_glb("bld_radar.glb")


# ===========================================================================
# 10. bld_harvester.glb — Automated Ore Harvester (~1.0m x 1.5m, 0.95m tall)
# ===========================================================================
def build_harvester():
    reset_scene(48)
    root = make_root()

    m_ochre  = make_mat("HV_Ochre",  hex_rgba("#D97706"), metallic=0.62, roughness=0.34)
    m_gold   = make_mat("HV_Gold",   hex_rgba("#F59E0B"), metallic=0.88, roughness=0.22)
    m_chassis = make_mat("HV_Hull",  hex_rgba("#2A3441"), metallic=0.78, roughness=0.38)
    m_tire   = make_mat("HV_Tire",   hex_rgba("#161A20"), metallic=0.22, roughness=0.80)
    m_steel  = make_mat("HV_Steel",  hex_rgba("#94A3B8"), metallic=0.90, roughness=0.24)
    m_ore    = make_mat("HV_Ore",    hex_rgba("#FACC15"), metallic=0.28, roughness=0.16,
                        emissive_rgba=hex_rgba("#F59E0B"), emissive_strength=5.6)
    m_cyan   = make_mat("HV_Cyan",   hex_rgba("#22D3EE"), metallic=0.15, roughness=0.14,
                        emissive_rgba=hex_rgba("#22D3EE"), emissive_strength=5.8)

    # 6 rugged mining wheels planted solidly on BldRoot so bottoms sit strictly at Z = 0.0!
    # Forward = -Y in Blender -> +Z in glTF (12-seg cylinder rotated 90 deg around Y touches Z = 0.000!)
    for sx in (-0.43, 0.43):
        for wy in (-0.30, 0.10, 0.48):
            add_cyl(f"Wheel_{sx}_{wy}", 0.18, 0.14, (sx, wy, 0.18),
                    rot=(0, math.pi * 0.5, 0), segs=12, mat=m_tire, parent=root)
            add_cyl(f"Hub_{sx}_{wy}", 0.09, 0.16, (sx, wy, 0.18),
                    rot=(0, math.pi * 0.5, 0), segs=8, mat=m_gold, parent=root)

    # Suspended chassis body on BldAnim (subtle engine thrum in Idle)
    body = make_empty("BldAnim", loc=(0, 0, 0.0), parent=root)
    # Main armored under-chassis & fenders
    add_box("UnderFrame", (0.72, 1.12, 0.22), (0, 0.08, 0.30), bevel=0.03, mat=m_chassis, parent=body)
    for sx in (-0.42, 0.42):
        add_box(f"Fender_{sx}", (0.18, 1.04, 0.10), (sx, 0.09, 0.40), bevel=0.02, mat=m_ochre, parent=body)

    # Forward AI Autonomous Cab (-Y) with glowing cyan optic visor
    add_trapezoid("CabBody", (0.74, 0.48), (0.58, 0.34), 0.36, (0, -0.24, 0.58), bevel=0.03, mat=m_ochre, parent=body)
    add_box("CabVisor", (0.52, 0.06, 0.12), (0, -0.45, 0.62), bevel=0.01, mat=m_cyan, parent=body)
    add_box("CabRoof",  (0.48, 0.28, 0.08), (0, -0.22, 0.80), bevel=0.015, mat=m_chassis, parent=body)

    # Rear armored open-top cargo hopper (+Y) brimming with glowing golden amber ore
    add_box("HopperWallL", (0.09, 0.66, 0.38), (-0.34, 0.34, 0.58), bevel=0.015, mat=m_ochre, parent=body)
    add_box("HopperWallR", (0.09, 0.66, 0.38), ( 0.34, 0.34, 0.58), bevel=0.015, mat=m_ochre, parent=body)
    add_box("HopperWallB", (0.76, 0.10, 0.38), ( 0.00, 0.64, 0.58), bevel=0.015, mat=m_chassis, parent=body)
    add_box("HopperGlow",  (0.56, 0.52, 0.24), ( 0.00, 0.32, 0.56), bevel=0.03, mat=m_ore, parent=body)
    # Faceted harvested ore chunks protruding from hopper
    for cx, cy, ch in [(-0.14, 0.22, 0.28), (0.14, 0.28, 0.32), (0.0, 0.42, 0.26), (-0.08, 0.36, 0.24)]:
        add_crystal(f"CargoOre_{cx}_{cy}", 0.11, ch, (cx, cy, 0.62),
                    rot=(0.15 * cx, -0.2 * cy, cx * 4.0), segs=5, mat=m_ore, parent=body)

    # Twin rear exhaust stacks (reaching Z = 0.94m)
    for sx in (-0.30, 0.30):
        add_cyl(f"Exhaust_{sx}", 0.05, 0.36, (sx, 0.68, 0.76), segs=10, mat=m_steel, parent=body)

    # Forward mounting arms holding the spinning golden ore-grinder drum
    for sx in (-0.42, 0.42):
        add_box(f"DrumArm_{sx}", (0.08, 0.34, 0.14), (sx, -0.52, 0.28), rot=(0.24, 0, 0), bevel=0.012, mat=m_chassis, parent=body)

    # Front spinning golden ore-grinder drum on BldDrum (centered at Y = -0.64, Z = 0.22 -> radius 0.16 stays >= 0.06 above ground)
    drum = make_empty("BldDrum", loc=(0, -0.64, 0.22), parent=body)
    add_cyl("GrinderCore", 0.13, 0.78, (0, 0, 0), rot=(0, math.pi * 0.5, 0), segs=12, mat=m_gold, parent=drum)
    # 6 protruding angled crusher blades around the grinder drum
    for k in range(6):
        a = k * (2.0 * math.pi / 6.0)
        add_box(f"Blade_{k}", (0.74, 0.04, 0.08),
                (0, math.sin(a) * 0.14, math.cos(a) * 0.14),
                rot=(-a, 0, 0), bevel=0.008, mat=m_steel, parent=drum)

    # Idle animation: continuous forward ore-grinder rotation (around X) + subtle engine idle bounce
    add_spin_track(drum, "Idle_Drum", "Idle", 48, axis='X', turns=2.0, base_loc=(0, -0.64, 0.22))

    body.animation_data_create()
    act_bd = bpy.data.actions.new("Idle_Body")
    body.animation_data.action = act_bd
    set_kf(body, 0,  loc=(0, 0, 0.00))
    set_kf(body, 12, loc=(0, 0, 0.022))
    set_kf(body, 24, loc=(0, 0, 0.004))
    set_kf(body, 36, loc=(0, 0, 0.024))
    set_kf(body, 48, loc=(0, 0, 0.00))
    push_action(body, act_bd, "Idle")

    export_glb("bld_harvester.glb")


# ===========================================================================
# 11. ore_node.glb — Golden Ore / Tiberium Crystal Field (~2.0m x 2.0m, 0.9m tall)
# ===========================================================================
def build_ore_node():
    reset_scene(72)
    root = make_root()

    m_rock1   = make_mat("OR_Basalt",  hex_rgba("#232934"), metallic=0.14, roughness=0.86)
    m_rock2   = make_mat("OR_Slate",   hex_rgba("#384252"), metallic=0.18, roughness=0.74)
    m_gold    = make_mat("OR_Gold",    hex_rgba("#FACC15"), metallic=0.35, roughness=0.16,
                         emissive_rgba=hex_rgba("#F59E0B"), emissive_strength=5.4)
    m_amber   = make_mat("OR_Amber",   hex_rgba("#F59E0B"), metallic=0.38, roughness=0.18,
                         emissive_rgba=hex_rgba("#EA580C"), emissive_strength=4.8)
    m_emerald = make_mat("OR_Emerald", hex_rgba("#34D399"), metallic=0.30, roughness=0.14,
                         emissive_rgba=hex_rgba("#10B981"), emissive_strength=6.0)

    # Jagged dark basalt rock base cluster (strictly flat bottom at Z = 0.0, ~2.0m x 2.0m)
    add_rock_slab("RockCenter", 0.88, 0.84, 0.28, (0.00,  0.00, 0.0), seed=11, segs=9, mat=m_rock1, parent=root)
    add_rock_slab("RockNW",     0.54, 0.48, 0.24, (-0.52, -0.44, 0.0), seed=22, segs=7, mat=m_rock2, parent=root)
    add_rock_slab("RockNE",     0.50, 0.52, 0.22, ( 0.54, -0.36, 0.0), seed=33, segs=7, mat=m_rock1, parent=root)
    add_rock_slab("RockSW",     0.52, 0.46, 0.20, (-0.48,  0.50, 0.0), seed=44, segs=7, mat=m_rock1, parent=root)
    add_rock_slab("RockSE",     0.56, 0.50, 0.25, ( 0.46,  0.48, 0.0), seed=55, segs=7, mat=m_rock2, parent=root)

    # 7 faceted glowing gold-amber & emerald energy crystal spires on BldCrystals
    crystals = make_empty("BldCrystals", loc=(0, 0, 0.14), parent=root)
    spire_specs = [
        # (name, radius, height, loc, rot, mat)
        ("Spire_Hero",    0.19, 0.78, ( 0.00,  0.00, 0.00), ( 0.06, -0.05, 0.2), m_gold),
        ("Spire_Gold1",   0.15, 0.64, (-0.34, -0.22, 0.00), (-0.24, -0.28, 1.1), m_gold),
        ("Spire_Gold2",   0.14, 0.58, ( 0.36,  0.18, 0.00), ( 0.20,  0.30, 2.3), m_amber),
        ("Spire_Gold3",   0.13, 0.52, ( 0.14, -0.42, 0.00), (-0.34,  0.14, 0.7), m_gold),
        ("Spire_Gold4",   0.13, 0.54, (-0.24,  0.38, 0.00), ( 0.32, -0.18, 1.9), m_amber),
        ("Spire_Emer1",   0.14, 0.62, ( 0.42, -0.24, 0.00), (-0.22,  0.34, 2.8), m_emerald),
        ("Spire_Emer2",   0.12, 0.50, (-0.44,  0.10, 0.00), ( 0.14, -0.36, 0.4), m_emerald),
    ]
    for name, rad, h, loc, rot, mat in spire_specs:
        add_crystal(name, rad, h, loc, rot=rot, segs=6, tip_ratio=0.34, mat=mat, parent=crystals)

    # Small base glowing crystal nuggets
    for idx, (nx, ny, nm) in enumerate([
        (-0.62, -0.18, m_gold), (0.60, 0.30, m_emerald),
        (0.05, 0.56, m_amber), (-0.12, -0.60, m_gold)
    ]):
        add_crystal(f"Shard_{idx}", 0.08, 0.24, (nx, ny, 0.0),
                    rot=(ny * 0.4, -nx * 0.4, idx * 1.2), segs=5, mat=nm, parent=crystals)

    # Idle animation: subtle crystal energy resonance pulse
    crystals.animation_data_create()
    act_cr = bpy.data.actions.new("Idle_Crystals")
    crystals.animation_data.action = act_cr
    set_kf(crystals, 0,  loc=(0, 0, 0.14), scale=(1.00, 1.00, 1.00))
    set_kf(crystals, 36, loc=(0, 0, 0.16), scale=(1.045, 1.045, 1.065))
    set_kf(crystals, 72, loc=(0, 0, 0.14), scale=(1.00, 1.00, 1.00))
    push_action(crystals, act_cr, "Idle")

    export_glb("ore_node.glb")


# ===========================================================================
# Main Entry
# ===========================================================================
if __name__ == "__main__":
    build_conyard()
    build_power()
    build_refinery()
    build_pillbox()
    build_tesla()
    build_prism()
    build_repair()
    build_wall()
    build_radar()
    build_harvester()
    build_ore_node()
    print("ALL 11 BASE BUILDING & HARVESTER GLBS BUILT SUCCESSFULLY!")
