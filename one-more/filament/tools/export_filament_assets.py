"""Export Filament-ready PBR GLB assets (arenas, textured grounds, HDR VFX) via Blender 4.3."""
import math
import os
import runpy
import sys
from pathlib import Path

import bpy

ROOT = Path(__file__).resolve().parents[2]
UNITY_TOOLS = ROOT / "unity" / "Tools"
UNITY_ARENAS = ROOT / "unity" / "Assets" / "Resources" / "OneMore" / "Arenas"
ART_DIR = ROOT / "assets"
OUT_MODELS = ROOT / "filament" / "app" / "src" / "main" / "assets" / "models"
OUT_MODELS.mkdir(parents=True, exist_ok=True)


def clear_scene():
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    for block in list(bpy.data.meshes):
        if block.users == 0:
            bpy.data.meshes.remove(block)
    for block in list(bpy.data.materials):
        if block.users == 0:
            bpy.data.materials.remove(block)
    for block in list(bpy.data.images):
        if block.users == 0:
            bpy.data.images.remove(block)


def upgrade_arena_materials():
    """Enhance Blender arena materials for Google Filament PBR + HDR Bloom."""
    for m in bpy.data.materials:
        if not m.use_nodes or not m.node_tree:
            continue
        p = m.node_tree.nodes.get("Principled BSDF")
        if not p:
            continue
        n = m.name.lower()
        base = tuple(p.inputs["Base Color"].default_value[:3])
        if any(k in n for k in ("iron", "steel", "metal", "frame", "pipe", "tank", "rig", "dish", "hull", "strut", "bar")):
            p.inputs["Metallic"].default_value = 0.72
            p.inputs["Roughness"].default_value = 0.34
        elif any(k in n for k in ("glass", "solar", "panel", "ice", "frost", "glacier", "crystal")):
            p.inputs["Metallic"].default_value = 0.25 if "solar" in n else 0.08
            p.inputs["Roughness"].default_value = 0.16
            if "glass" in n or "solar" in n:
                p.inputs["Emission Color"].default_value = (base[0] * 0.9, base[1] * 0.95, min(1.0, base[2] * 1.15), 1.0)
                p.inputs["Emission Strength"].default_value = 0.55
        elif any(k in n for k in ("glow", "lava", "magma", "ember", "vent", "beacon", "light", "lamp", "window", "warm", "signal", "core")):
            p.inputs["Emission Color"].default_value = (*base, 1.0)
            p.inputs["Emission Strength"].default_value = 2.6
            p.inputs["Roughness"].default_value = 0.25


def export_selected_glb(path: Path):
    res = bpy.ops.export_scene.gltf(
        filepath=str(path),
        export_format="GLB",
        use_selection=True,
        export_apply=True,
        export_texcoords=True,
        export_normals=True,
        export_materials="EXPORT",
        export_image_format="JPEG",
        export_jpeg_quality=82,
    )
    if "FINISHED" not in res:
        raise RuntimeError(f"GLB export failed for {path}")


def build_all_arenas():
    arenas = [
        (0, "Forest", "build_forest_arena.py"),
        (1, "City", "build_city_arena.py"),
        (2, "Desert", "build_desert_arena.py"),
        (3, "Glacier", "build_glacier_arena.py"),
        (4, "Volcano", "build_volcano_arena.py"),
    ]
    tmp_fbx = Path("/tmp/one_more_arena_fbx")
    tmp_fbx.mkdir(parents=True, exist_ok=True)
    for biome_idx, folder, script_name in arenas:
        script_path = UNITY_TOOLS / script_name
        layout_src = UNITY_ARENAS / folder / "layout.json"
        work_dir = tmp_fbx / folder
        work_dir.mkdir(parents=True, exist_ok=True)
        (work_dir / "layout.json").write_text(layout_src.read_text())
        clear_scene()
        saved_argv = sys.argv[:]
        try:
            sys.argv = [str(script_path), "--", "--out", str(work_dir)]
            ns = runpy.run_path(str(script_path), run_name="__main__")
        finally:
            sys.argv = saved_argv
        upgrade_arena_materials()
        models = ns.get("models", {})
        if not models:
            # Fallback: grab every mesh object in scene
            for ob in list(bpy.data.objects):
                if ob.type == "MESH":
                    kit = ob.name.split("_", 1)[-1].lower()
                    models[kit] = ob
        for kit_name, ob in models.items():
            bpy.ops.object.select_all(action="DESELECT")
            ob.hide_viewport = False
            ob.hide_render = False
            ob.select_set(True)
            bpy.context.view_layer.objects.active = ob
            out_path = OUT_MODELS / f"arena_{biome_idx}_{kit_name}.glb"
            export_selected_glb(out_path)
            print(f"Exported arena kit: {out_path.name} ({out_path.stat().st_size // 1024} KB)")


def terrain_height(biome: int, x: float, z: float) -> float:
    edge = max(0.0, min(1.0, (math.hypot(x, z) - 2.6) / 6.0))
    if biome == 0:
        return edge * (0.28 * math.sin(x * 0.14 + 0.5) * math.cos(z * 0.12 - 0.3) + 0.14 * math.sin((x + z) * 0.24))
    if biome == 1:
        return edge * 0.045 * math.sin(x * 0.18) * math.cos(z * 0.18)
    if biome == 2:
        return edge * (0.36 * math.sin(x * 0.11 + z * 0.06) + 0.14 * math.cos(z * 0.19 - x * 0.05))
    if biome == 3:
        return edge * (0.24 * math.sin(x * 0.13 - z * 0.09) + 0.10 * math.cos((x + z) * 0.22))
    return edge * (0.34 * math.sin(x * 0.15) * math.cos(z * 0.15) + 0.16 * math.sin(x * 0.27 - z * 0.21))


def make_pbr_mat(name, color, metallic=0.0, roughness=0.75, emission=None, emission_strength=0.0, alpha=1.0, texture_path=None, uv_repeat=1.0):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    p = nt.nodes.get("Principled BSDF")
    p.inputs["Base Color"].default_value = (*color, 1.0)
    p.inputs["Metallic"].default_value = metallic
    p.inputs["Roughness"].default_value = roughness
    if emission is not None and emission_strength > 0:
        p.inputs["Emission Color"].default_value = (*emission, 1.0)
        p.inputs["Emission Strength"].default_value = emission_strength
    if alpha < 0.999:
        p.inputs["Alpha"].default_value = alpha
        m.blend_method = "BLEND"
    if texture_path and Path(texture_path).exists():
        img = bpy.data.images.load(str(texture_path))
        img.pack()
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = img
        if uv_repeat != 1.0:
            coord = nt.nodes.new("ShaderNodeTexCoord")
            mapping = nt.nodes.new("ShaderNodeMapping")
            mapping.inputs["Scale"].default_value = (uv_repeat, uv_repeat, 1.0)
            nt.links.new(coord.outputs["UV"], mapping.inputs["Vector"])
            nt.links.new(mapping.outputs["Vector"], tex.inputs["Vector"])
        # Multiply texture by tint color so biome grading matches Depot/Forest look
        mix = nt.nodes.new("ShaderNodeMix")
        mix.data_type = "RGBA"
        mix.blend_type = "MULTIPLY"
        mix.inputs["Factor"].default_value = 1.0
        mix.inputs["B"].default_value = (*color, 1.0)
        nt.links.new(tex.outputs["Color"], mix.inputs["A"])
        nt.links.new(mix.outputs["Result"], p.inputs["Base Color"])
    return m


def build_grounds():
    # Each biome gets a 78x78m displaced mesh matching TerrainHeight.at() + embedded tiled texture
    specs = [
        (0, ART_DIR / "art" / "forest-ground.jpg", (0.76, 0.84, 0.72), 0.92, 16.0),
        (1, ART_DIR / "vendor" / "materials" / "road-asphalt.png", (0.86, 0.88, 0.94), 0.84, 18.0),
        (2, ART_DIR / "vendor" / "materials" / "dune-sand.png", (0.98, 0.88, 0.74), 0.90, 16.0),
        (3, ART_DIR / "vendor" / "materials" / "snow-drift.png", (0.88, 0.95, 1.0), 0.52, 16.0),
        (4, ART_DIR / "vendor" / "materials" / "volcanic-stone.png", (0.72, 0.62, 0.60), 0.86, 16.0),
    ]
    for biome, tex_path, tint, rough, uv_rep in specs:
        clear_scene()
        grid = 36
        half = 40.0
        verts = []
        faces = []
        uvs = []
        for j in range(grid + 1):
            for i in range(grid + 1):
                u = i / grid
                v = j / grid
                wx = (u - 0.5) * half * 2.0
                wz = (v - 0.5) * half * 2.0
                # Blender Z-up -> glTF Y-up: Blender (x, y, z) maps to glTF (x, z, -y)
                # So glTF (wx, wy, wz) corresponds to Blender (wx, -wz, wy)
                wy = terrain_height(biome, wx, wz)
                verts.append((wx, -wz, wy))
                uvs.append((u * uv_rep, v * uv_rep))
        for j in range(grid):
            for i in range(grid):
                a = j * (grid + 1) + i
                b = a + 1
                c = a + (grid + 1) + 1
                d = a + (grid + 1)
                faces.append((a, b, c, d))
        mesh = bpy.data.meshes.new(f"Ground_{biome}")
        mesh.from_pydata(verts, [], faces)
        uv_layer = mesh.uv_layers.new(name="UVMap")
        for poly in mesh.polygons:
            poly.use_smooth = True
            for loop_idx in poly.loop_indices:
                v_idx = mesh.loops[loop_idx].vertex_index
                uv_layer.data[loop_idx].uv = uvs[v_idx]
        mesh.update()
        mat = make_pbr_mat(f"GroundMat_{biome}", tint, metallic=0.04, roughness=rough, texture_path=tex_path, uv_repeat=1.0)
        mesh.materials.append(mat)
        ob = bpy.data.objects.new(f"Ground_{biome}", mesh)
        bpy.context.collection.objects.link(ob)

        # Add tactical arena perimeter boundary markings + City road dashes / Volcano lava cracks
        extra_objs = [ob]
        if biome == 1:
            stripe_mat = make_pbr_mat("RoadStripe", (0.94, 0.78, 0.34), roughness=0.65, emission=(0.94, 0.74, 0.28), emission_strength=0.35)
            for k in range(-9, 10):
                bpy.ops.mesh.primitive_plane_add(size=1.0, location=(0.0, -k * 3.0, 0.055))
                s = bpy.context.object
                s.scale = (0.28, 1.55, 1.0)
                s.data.materials.append(stripe_mat)
                extra_objs.append(s)
            for k in range(-9, 10):
                if abs(k) <= 1:
                    continue
                bpy.ops.mesh.primitive_plane_add(size=1.0, location=(k * 3.0, 0.0, 0.055))
                s = bpy.context.object
                s.scale = (1.55, 0.28, 1.0)
                s.data.materials.append(stripe_mat)
                extra_objs.append(s)
        elif biome == 4:
            lava_mat = make_pbr_mat("LavaCrack", (1.0, 0.36, 0.08), roughness=0.3, emission=(1.0, 0.38, 0.06), emission_strength=2.8)
            for angle_deg in (22, 118, 212, 305):
                ang = math.radians(angle_deg)
                cx = math.cos(ang) * 14.0
                cz = math.sin(ang) * 14.0
                bpy.ops.mesh.primitive_plane_add(size=1.0, location=(cx, -cz, terrain_height(4, cx, cz) + 0.07))
                s = bpy.context.object
                s.scale = (7.5, 0.42, 1.0)
                s.rotation_euler.z = -ang
                s.data.materials.append(lava_mat)
                extra_objs.append(s)

        # Tactical glowing arena ring at radius 31m
        ring_colors = [
            (0.35, 0.85, 0.48),
            (0.95, 0.74, 0.30),
            (0.98, 0.68, 0.26),
            (0.45, 0.86, 1.0),
            (1.0, 0.38, 0.14),
        ]
        rc = ring_colors[biome]
        ring_mat = make_pbr_mat(f"BorderRing_{biome}", rc, roughness=0.3, emission=rc, emission_strength=1.9)
        bpy.ops.mesh.primitive_torus_add(major_radius=31.2, minor_radius=0.14, major_segments=64, minor_segments=8, location=(0, 0, 0.22))
        ring = bpy.context.object
        ring.data.materials.append(ring_mat)
        extra_objs.append(ring)

        bpy.ops.object.select_all(action="DESELECT")
        for o in extra_objs:
            o.select_set(True)
        bpy.context.view_layer.objects.active = ob
        out_path = OUT_MODELS / f"ground_{biome}.glb"
        export_selected_glb(out_path)
        print(f"Exported ground: {out_path.name} ({out_path.stat().st_size // 1024} KB)")


def build_vfx_and_pickups():
    # 1. XP Crystal (golden octahedral crystal with strong HDR emission for Filament Bloom)
    clear_scene()
    m = make_pbr_mat("XpCrystal", (1.0, 0.82, 0.24), metallic=0.35, roughness=0.18, emission=(1.0, 0.76, 0.16), emission_strength=2.6)
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=0.28, location=(0, 0, 0.42))
    ob = bpy.context.object
    ob.scale = (0.72, 0.72, 1.45)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "xp_crystal.glb")

    # 2. Fusion Cell (cyan HDR plasma core + gold outer gyro ring)
    clear_scene()
    core_m = make_pbr_mat("FusionCore", (0.28, 0.92, 1.0), metallic=0.1, roughness=0.12, emission=(0.24, 0.90, 1.0), emission_strength=3.6)
    ring_m = make_pbr_mat("FusionRing", (0.96, 0.76, 0.28), metallic=0.88, roughness=0.22, emission=(0.95, 0.70, 0.20), emission_strength=0.9)
    bpy.ops.mesh.primitive_uv_sphere_add(segments=16, ring_count=10, radius=0.22, location=(0, 0, 0.52))
    core = bpy.context.object
    core.data.materials.append(core_m)
    bpy.ops.mesh.primitive_torus_add(major_radius=0.36, minor_radius=0.055, major_segments=24, minor_segments=10, location=(0, 0, 0.52))
    ring = bpy.context.object
    ring.rotation_euler = (math.radians(55), math.radians(25), 0)
    ring.data.materials.append(ring_m)
    bpy.ops.object.select_all(action="SELECT")
    export_selected_glb(OUT_MODELS / "fusion_cell.glb")

    # 3. Hero tactical cyan ground ring
    clear_scene()
    m = make_pbr_mat("HeroRing", (0.26, 0.88, 1.0), roughness=0.2, emission=(0.26, 0.88, 1.0), emission_strength=2.4, alpha=0.82)
    bpy.ops.mesh.primitive_torus_add(major_radius=0.86, minor_radius=0.045, major_segments=40, minor_segments=8, location=(0, 0, 0.05))
    ob = bpy.context.object
    ob.scale = (1.0, 1.0, 0.22)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "hero_ring.glb")

    # 4. VFX Shockwave / Pulse Ring (unit radius=1.0, bright gold/cyan)
    clear_scene()
    m = make_pbr_mat("VfxRing", (1.0, 0.82, 0.36), roughness=0.15, emission=(1.0, 0.78, 0.28), emission_strength=3.4, alpha=0.86)
    bpy.ops.mesh.primitive_torus_add(major_radius=1.0, minor_radius=0.065, major_segments=36, minor_segments=8, location=(0, 0, 0.08))
    ob = bpy.context.object
    ob.scale = (1.0, 1.0, 0.25)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "vfx_ring.glb")

    # 5. Boss Crimson Danger Zone (unit radius=1.0 translucent disc + bright outer rim)
    clear_scene()
    disc_m = make_pbr_mat("BossDisc", (0.95, 0.16, 0.16), roughness=0.4, emission=(0.95, 0.14, 0.14), emission_strength=1.5, alpha=0.34)
    rim_m = make_pbr_mat("BossRim", (1.0, 0.30, 0.22), roughness=0.2, emission=(1.0, 0.26, 0.18), emission_strength=3.4, alpha=0.92)
    bpy.ops.mesh.primitive_cylinder_add(vertices=36, radius=1.0, depth=0.02, location=(0, 0, 0.04))
    disc = bpy.context.object
    disc.data.materials.append(disc_m)
    bpy.ops.mesh.primitive_torus_add(major_radius=1.0, minor_radius=0.045, major_segments=36, minor_segments=8, location=(0, 0, 0.06))
    rim = bpy.context.object
    rim.scale = (1.0, 1.0, 0.3)
    rim.data.materials.append(rim_m)
    bpy.ops.object.select_all(action="SELECT")
    export_selected_glb(OUT_MODELS / "boss_zone.glb")

    # 6. Laser Tracer Beam (unit length=1 along +Y in Blender -> -Z in glTF, centered at origin)
    clear_scene()
    m = make_pbr_mat("LaserBeam", (1.0, 0.90, 0.55), roughness=0.1, emission=(1.0, 0.84, 0.38), emission_strength=4.8)
    bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=0.055, depth=1.0, location=(0, 0, 0))
    ob = bpy.context.object
    ob.rotation_euler.x = math.radians(90)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "vfx_beam.glb")

    # 7. Player Projectile (elongated HDR gold/amber bolt)
    clear_scene()
    m = make_pbr_mat("ProjPlayer", (1.0, 0.86, 0.34), roughness=0.12, emission=(1.0, 0.78, 0.22), emission_strength=4.5)
    bpy.ops.mesh.primitive_uv_sphere_add(segments=12, ring_count=8, radius=0.16, location=(0, 0, 0))
    ob = bpy.context.object
    ob.scale = (0.72, 2.4, 0.72)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "proj_player.glb")

    # 8. Enemy Projectile (bright magenta/crimson plasma orb)
    clear_scene()
    m = make_pbr_mat("ProjEnemy", (1.0, 0.24, 0.32), roughness=0.12, emission=(1.0, 0.18, 0.28), emission_strength=4.2)
    bpy.ops.mesh.primitive_uv_sphere_add(segments=12, ring_count=8, radius=0.22, location=(0, 0, 0))
    ob = bpy.context.object
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "proj_enemy.glb")

    print("Exported all VFX & pickup GLBs successfully.")


if __name__ == "__main__":
    build_all_arenas()
    build_grounds()
    build_vfx_and_pickups()
    print("ALL FILAMENT ASSETS READY.")
