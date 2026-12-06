"""Export Filament-ready Photorealistic PBR GLB assets via Blender 4.3:
- 5 high-relief 192x192 grounds (260x260m) with world-space 2048px CC0 photographic albedo (grass, dirt trails,
  cracked asphalt roads with lane markings & crosswalks, concrete sidewalks, desert dunes/wadis,
  glacial snow/ice, volcanic basalt & glowing magma rivers) + lossless 1024px PNG normal & ORM + contact AO
- All 5 arena building/prop kits textured with real CC0 photographic wall, roof, concrete & rock PBR maps
- 6 sculpted 3D foliage/ground-cover cluster GLBs (grass_forest, grass_fern, grass_urban, grass_desert,
  crystal_glacier, ember_volcano) with back-to-back +Y dome normals & baked vertex-color AO for 60 FPS!
"""
import json
import math
import runpy
import sys
from pathlib import Path

import bmesh
import bpy
import numpy as np
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[2]
UNITY_TOOLS = ROOT / "unity" / "Tools"
UNITY_ARENAS = ROOT / "unity" / "Assets" / "Resources" / "OneMore" / "Arenas"
FILAMENT_ARENAS = ROOT / "filament" / "app" / "src" / "main" / "assets" / "arenas"
PBR_DIR = ROOT / "filament" / "tools" / "pbr_textures"
OUT_MODELS = ROOT / "filament" / "app" / "src" / "main" / "assets" / "models"
OUT_MODELS.mkdir(parents=True, exist_ok=True)
ARENA_BOUNDS = 112.0

_PBR_MEM_CACHE = {}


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


def srgb_to_linear(c):
    c = np.clip(c, 0.0, 1.0)
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def linear_to_srgb(c):
    c = np.clip(c, 0.0, 1.0)
    return np.where(c <= 0.0031308, c * 12.92, 1.055 * (c ** (1.0 / 2.4)) - 0.055)


def clamp01_scalar(v: float) -> float:
    return 0.0 if v < 0.0 else (1.0 if v > 1.0 else v)


def smoothstep_scalar(a: float, b: float, x: float) -> float:
    t = clamp01_scalar((x - a) / (b - a))
    return t * t * (3.0 - 2.0 * t)


def smoothstep_np(a: float, b: float, x: np.ndarray) -> np.ndarray:
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def load_image_rgb(path: Path, size: int) -> np.ndarray | None:
    if not path.exists():
        return None
    img = bpy.data.images.load(str(path), check_existing=False)
    if img.size[0] != size or img.size[1] != size:
        img.scale(size, size)
    px = np.array(img.pixels[:], dtype=np.float32).reshape(size, size, 4)[..., :3]
    bpy.data.images.remove(img)
    return px


def load_pbr_set(folder: str, size: int = 256):
    """Load cached CC0 photorealistic (albedo_lin, normal_rgb, rough_gray) numpy arrays at target resolution."""
    key = (folder, size)
    if key in _PBR_MEM_CACHE:
        return _PBR_MEM_CACHE[key]
    d = PBR_DIR / folder
    alb_srgb = load_image_rgb(d / "albedo.jpg", size)
    norm_path = d / "normal.png" if (d / "normal.png").exists() else d / "normal.jpg"
    norm = load_image_rgb(norm_path, size)
    rough = load_image_rgb(d / "rough.jpg", size)
    alb_lin = srgb_to_linear(alb_srgb) if alb_srgb is not None else np.full((size, size, 3), 0.45, dtype=np.float32)
    if norm is None:
        norm = np.dstack([
            np.full((size, size), 0.5, dtype=np.float32),
            np.full((size, size), 0.5, dtype=np.float32),
            np.ones((size, size), dtype=np.float32),
        ])
    rough_g = rough[..., 0] if rough is not None else np.full((size, size), 0.72, dtype=np.float32)
    res = (alb_lin, norm, rough_g)
    _PBR_MEM_CACHE[key] = res
    return res


def tile_map(arr: np.ndarray, target_size: int, repeats: int) -> np.ndarray:
    """Fast vectorized periodic tiling of a square map to target_size with exact repeats."""
    src_h = arr.shape[0]
    idx = (np.floor(np.arange(target_size, dtype=np.float32) * (repeats * src_h / target_size)).astype(np.int32)) % src_h
    if arr.ndim == 3:
        return arr[idx[:, None], idx[None, :], :]
    return arr[idx[:, None], idx[None, :]]


def make_packed_image(name: str, rgb_data: np.ndarray, colorspace: str = "sRGB", file_format: str = "PNG"):
    h, w, _ = rgb_data.shape
    rgba = np.ones((h, w, 4), dtype=np.float32)
    rgba[..., :3] = np.clip(rgb_data, 0.0, 1.0)
    img = bpy.data.images.new(name, width=w, height=h, alpha=False)
    img.pixels.foreach_set(rgba.ravel())
    img.file_format = file_format
    if colorspace != "sRGB":
        img.colorspace_settings.name = colorspace
    img.pack()
    return img


def make_photo_kit_maps(name: str, base_linear, folder: str, tint_strength: float = 0.58, normal_strength: float = 0.75, rough_bias: float = 0.0):
    """Build 256px photorealistic PBR Albedo (JPEG) + lossless PNG Normal & ORM tinted cleanly to kit palette."""
    alb_lin, norm, rough_g = load_pbr_set(folder, size=256)
    lum = np.clip(0.299 * alb_lin[..., 0] + 0.587 * alb_lin[..., 1] + 0.114 * alb_lin[..., 2], 0.04, 1.0)
    mean_lum = max(0.08, float(lum.mean()))
    rel_detail = np.clip(lum / mean_lum, 0.42, 1.65)[..., None]

    base = np.asarray(base_linear[:3], dtype=np.float32)[None, None, :]
    tinted_detail = np.clip(base * rel_detail, 0.0, 1.0)
    # Blend real photographic hue/grain with kit's color palette so every structure keeps clear silhouette + photographic surface!
    mixed_lin = np.clip(alb_lin * (1.0 - tint_strength) + tinted_detail * tint_strength, 0.0, 1.0)
    # Boost slightly so dark shadows never crush in mobile ACES
    mixed_lin = np.clip(mixed_lin * 1.08, 0.0, 1.0)

    r_map = np.clip(rough_g + rough_bias, 0.10, 0.96)
    ao_map = np.clip(0.76 + 0.24 * np.clip(rel_detail[..., 0] - 0.5, 0.0, 1.0), 0.60, 1.0)
    orm_rgb = np.stack([ao_map, r_map, np.zeros_like(r_map)], axis=-1)

    albedo_img = make_packed_image(f"Tex_{name}", linear_to_srgb(mixed_lin), file_format="JPEG")
    normal_img = make_packed_image(f"Norm_{name}", norm, colorspace="Non-Color", file_format="PNG")
    orm_img = make_packed_image(f"ORM_{name}", orm_rgb, colorspace="Non-Color", file_format="PNG")
    return albedo_img, normal_img, orm_img, normal_strength


def ensure_box_uvs(ob):
    """Clean box-projected UVs scaled to natural real-world brick/corrugation/stone proportions."""
    mesh = ob.data
    if not mesh.uv_layers:
        mesh.uv_layers.new(name="UVMap")
    uv_layer = mesh.uv_layers.active
    verts = mesh.vertices
    for poly in mesh.polygons:
        nx, ny, nz = abs(poly.normal.x), abs(poly.normal.y), abs(poly.normal.z)
        for li in poly.loop_indices:
            co = verts[mesh.loops[li].vertex_index].co
            if nz >= nx and nz >= ny:
                uv = (co.x * 1.65, co.y * 1.65)
            elif nx >= ny:
                uv = (co.y * 1.65, co.z * 1.65)
            else:
                uv = (co.x * 1.65, co.z * 1.65)
            uv_layer.data[li].uv = uv


def upgrade_arena_materials(biome_idx: int):
    """Map ALL arena walls, roofs, concrete, rock, ice & metal kits to real CC0 photorealistic PBR textures!"""
    for m in bpy.data.materials:
        if not m.use_nodes or not m.node_tree:
            continue
        nt = m.node_tree
        p = nt.nodes.get("Principled BSDF")
        if not p:
            continue
        n = m.name.lower()
        base = tuple(p.inputs["Base Color"].default_value[:3])

        # 1. Emissives (including Volcano v_heat and City amber reflectors!)
        if any(k in n for k in ("glow", "lava", "magma", "ember", "vent", "beacon", "light", "lamp", "warm", "signal", "core", "v_heat")):
            p.inputs["Emission Color"].default_value = (*base, 1.0)
            p.inputs["Emission Strength"].default_value = 2.8 if "heat" in n else 2.4
            p.inputs["Roughness"].default_value = 0.22
            continue
        if n == "amber" or "amber" in n:
            p.inputs["Metallic"].default_value = 0.12
            p.inputs["Roughness"].default_value = 0.28
            p.inputs["Emission Color"].default_value = (1.0, 0.70, 0.18, 1.0)
            p.inputs["Emission Strength"].default_value = 0.95
            continue

        # 2. Glass, Solar Panels & Glacial Ice
        if any(k in n for k in ("glass", "solar", "panel", "g_ice", "g_blue", "g_frost", "ice", "frost", "glacier", "crystal")):
            is_frost = "frost" in n
            folder = "glacier_snow" if is_frost else "glacier_ice"
            p.inputs["Metallic"].default_value = 0.24 if "solar" in n else 0.0
            p.inputs["Roughness"].default_value = 0.56 if is_frost else 0.16
            if "glass" in n and biome_idx == 0:
                p.inputs["Emission Color"].default_value = (1.0, 0.74, 0.34, 1.0)
                p.inputs["Emission Strength"].default_value = 1.45
            elif "glass" in n or "solar" in n or "g_blue" in n:
                p.inputs["Emission Color"].default_value = (base[0] * 0.9, base[1] * 0.96, min(1.0, base[2] * 1.15), 1.0)
                p.inputs["Emission Strength"].default_value = 0.65 if "glass" in n else 0.40
            albedo_img, normal_img, orm_img, n_str = make_photo_kit_maps(
                f"b{biome_idx}_{m.name}", base, folder, tint_strength=0.62, normal_strength=0.55, rough_bias=-0.18 if not is_frost else 0.0
            )
            attach_pbr_nodes(nt, p, albedo_img, normal_img, orm_img, n_str)
            continue

        # 3. Classify every architectural wall, roof, concrete, timber, rock & metal surface!
        folder = "city_wall"
        tint = 0.60
        n_str = 0.72
        rough_bias = 0.0
        metallic = 0.0

        if any(k in n for k in ("bark", "log", "f_wood", "f_trim", "f_end", "wood", "plank")):
            folder = "forest_path"
            tint = 0.72
            n_str = 0.80
            rough_bias = 0.08
            metallic = 0.0
        elif any(k in n for k in ("f_moss", "moss", "needle", "earth")):
            folder = "forest_grass"
            tint = 0.55
            n_str = 0.65
            rough_bias = 0.14
            metallic = 0.0
        elif any(k in n for k in ("f_stone", "f_shale", "moss_rock")):
            folder = "moss_rock"
            tint = 0.42
            n_str = 0.85
            rough_bias = 0.04
            metallic = 0.0
        elif any(k in n for k in ("f_roof",)):
            # Note: f_roof is used for Forest hut roof; moss_rock pine crown gets remapped separately below!
            folder = "city_roof"
            tint = 0.55
            n_str = 0.78
            rough_bias = -0.05
            metallic = 0.35
        elif any(k in n for k in ("v_basalt", "v_shale", "v_ash", "basalt", "rock", "stone", "shale")):
            folder = "volcano_rock" if biome_idx == 4 else "moss_rock"
            tint = 0.46
            n_str = 0.88
            rough_bias = 0.04
            metallic = 0.0
        elif any(k in n for k in ("concrete", "d_aged")):
            folder = "city_concrete"
            tint = 0.42
            n_str = 0.76
            rough_bias = 0.02
            metallic = 0.0
        elif any(k in n for k in ("d_sand", "sand")):
            folder = "desert_path"
            tint = 0.54
            n_str = 0.70
            rough_bias = 0.06
            metallic = 0.0
        elif any(k in n for k in ("d_cloth",)):
            folder = "city_wall"
            tint = 0.76
            n_str = 0.48
            rough_bias = 0.20
            metallic = 0.0
        elif any(k in n for k in ("sage", "roof", "v_dark", "d_frame", "g_teal", "g_orange", "corrug")):
            # Corrugated industrial walls, shipping containers & roofs!
            folder = "city_roof"
            tint = 0.56
            n_str = 0.82
            rough_bias = -0.14
            metallic = 0.52
        elif any(k in n for k in ("dark", "g_dark")):
            # Architectural concrete/panel wall cladding
            folder = "city_wall"
            tint = 0.52
            n_str = 0.78
            rough_bias = -0.04
            metallic = 0.30
        elif any(k in n for k in ("v_copper", "rust", "d_rust", "iron", "steel", "metal", "frame", "pipe", "tank", "rig", "dish", "hull", "strut", "bar", "d_mark", "v_mark", "ivory")):
            folder = "city_roof"
            tint = 0.62
            n_str = 0.68
            rough_bias = -0.22 if "rust" not in n else 0.02
            metallic = 0.74 if "rust" not in n and "ivory" not in n else 0.36
        else:
            folder = "city_wall"
            tint = 0.58
            n_str = 0.65
            metallic = 0.10

        p.inputs["Metallic"].default_value = metallic
        if not p.inputs["Base Color"].is_linked:
            albedo_img, normal_img, orm_img, ns = make_photo_kit_maps(
                f"b{biome_idx}_{m.name}", base, folder, tint_strength=tint, normal_strength=n_str, rough_bias=rough_bias
            )
            attach_pbr_nodes(nt, p, albedo_img, normal_img, orm_img, ns)


def attach_pbr_nodes(nt, bsdf, albedo_img, normal_img, orm_img, normal_strength: float = 0.72):
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = albedo_img
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])

    if orm_img is not None:
        rtex = nt.nodes.new("ShaderNodeTexImage")
        rtex.image = orm_img
        sep = nt.nodes.new("ShaderNodeSeparateColor")
        nt.links.new(rtex.outputs["Color"], sep.inputs["Color"])
        nt.links.new(sep.outputs["Green"], bsdf.inputs["Roughness"])

    if normal_img is not None:
        ntex = nt.nodes.new("ShaderNodeTexImage")
        ntex.image = normal_img
        nmap = nt.nodes.new("ShaderNodeNormalMap")
        nmap.inputs["Strength"].default_value = normal_strength
        nt.links.new(ntex.outputs["Color"], nmap.inputs["Color"])
        nt.links.new(nmap.outputs["Normal"], bsdf.inputs["Normal"])


def normalize_vertical_pivot(ob):
    mesh = ob.data
    if not mesh.vertices:
        return
    min_z = min(v.co.z for v in mesh.vertices)
    if abs(min_z) > 1e-4:
        for v in mesh.vertices:
            v.co.z -= min_z
        mesh.update()


def ensure_triangulated(ob):
    mesh = ob.data
    bm = bmesh.new()
    bm.from_mesh(mesh)
    bmesh.ops.triangulate(bm, faces=bm.faces[:])
    bm.to_mesh(mesh)
    bm.free()
    mesh.update()


def export_selected_glb(path: Path, export_tangents: bool = True, image_format: str = "AUTO"):
    res = bpy.ops.export_scene.gltf(
        filepath=str(path),
        export_format="GLB",
        use_selection=True,
        export_apply=True,
        export_texcoords=True,
        export_normals=True,
        export_tangents=export_tangents,
        export_materials="EXPORT",
        export_image_format=image_format,
        export_jpeg_quality=86,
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
        layout_src = FILAMENT_ARENAS / f"layout_{biome_idx}.json"
        if not layout_src.exists():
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
        upgrade_arena_materials(biome_idx)
        models = ns.get("models", {})
        if not models:
            for ob in list(bpy.data.objects):
                if ob.type == "MESH":
                    kit = ob.name.split("_", 1)[-1].lower()
                    models[kit] = ob

        # Fix Forest moss_rock pine crown sharing f_roof material -> remap to f_moss so pines stay lush foliage!
        if biome_idx == 0 and "moss_rock" in models:
            f_moss = bpy.data.materials.get("f_moss")
            if f_moss is not None:
                mr_mesh = models["moss_rock"].data
                for i, mat in enumerate(mr_mesh.materials):
                    if mat and mat.name.lower() == "f_roof":
                        mr_mesh.materials[i] = f_moss

        for kit_name, ob in models.items():
            normalize_vertical_pivot(ob)
            ensure_box_uvs(ob)
            ensure_triangulated(ob)
            bpy.ops.object.select_all(action="DESELECT")
            ob.hide_viewport = False
            ob.hide_render = False
            ob.select_set(True)
            bpy.context.view_layer.objects.active = ob
            out_path = OUT_MODELS / f"arena_{biome_idx}_{kit_name}.glb"
            export_selected_glb(out_path)
            print(f"Exported photorealistic arena kit: {out_path.name} ({out_path.stat().st_size // 1024} KB)")


# ==============================================================================
# EXACT MATCH OF TerrainHeight.sample() & pathWeight() IN GameCore.kt!
# ==============================================================================
def path_grade_scalar(biome: int, x: float, z: float) -> float:
    if biome == 0:
        cx = 1.5 * math.sin(z * 0.048) + 0.8 * math.sin(z * 0.022)
        ex = x / 9.5
        cz = -8.4 * (1.0 - math.exp(-(ex * ex)))
        return max(1.0 - smoothstep_scalar(1.6, 4.2, abs(x - cx)), 1.0 - smoothstep_scalar(1.2, 3.8, abs(z - cz)))
    elif biome == 1:
        return max(
            1.0 - smoothstep_scalar(2.20, 3.00, abs(x)),
            1.0 - smoothstep_scalar(1.30, 2.10, abs(z - 18.8)),
            1.0 - smoothstep_scalar(2.15, 2.95, abs(z - 35.0)),
            1.0 - smoothstep_scalar(1.40, 2.20, abs(z + 42.8)),
            1.0 - smoothstep_scalar(2.25, 3.05, abs(abs(x) - 74.0)),
            1.0 - smoothstep_scalar(2.25, 3.05, abs(abs(z) - 82.0)),
        )
    elif biome == 2:
        cx = 0.25 + 1.15 * math.sin(z * 0.065 - 0.52)
        cz_s = -28.8 + 0.35 * math.cos(x * 0.04)
        cz_n = 32.5 + 0.35 * math.sin(x * 0.045)
        return max(
            1.0 - smoothstep_scalar(1.8, 5.0, abs(x - cx)),
            1.0 - smoothstep_scalar(1.5, 4.7, abs(z - cz_s)),
            1.0 - smoothstep_scalar(1.5, 4.7, abs(z - cz_n)),
        )
    elif biome == 3:
        cx = 1.7 * math.sin(z * 0.045)
        t4 = (x / 24.0) ** 4
        cz = 14.0 + 6.3 * math.exp(-t4)
        return max(1.0 - smoothstep_scalar(1.9, 4.5, abs(x - cx)), 1.0 - smoothstep_scalar(1.3, 3.8, abs(z - cz)))
    else:
        r = math.hypot(x, z)
        lava_gate = smoothstep_scalar(15.0, 20.0, r)
        dz = (z - 25.0) / 10.5
        cx = -8.5 * math.exp(-(dz * dz)) + 0.8 * math.sin(z * 0.055)
        cz = -2.0 - 7.5 * smoothstep_scalar(16.0, 29.0, x) + 1.2 * math.sin(x * 0.06) * (1.0 - smoothstep_scalar(0.0, 14.0, x))
        r_ring = 86.0 + 4.0 * math.sin(3.0 * math.atan2(z, x) + 0.7)
        return max(
            1.0 - smoothstep_scalar(1.4, 4.4, abs(x - cx)),
            1.0 - smoothstep_scalar(1.3, 4.3, abs(z - cz)),
            1.0 - smoothstep_scalar(1.4, 4.4, abs(r - r_ring)),
        ) * lava_gate


def terrain_sample(biome: int, x: float, z: float, bounds: float = ARENA_BOUNDS) -> float:
    r = math.hypot(x, z)
    center_mask = smoothstep_scalar(14.5, 24.0, r)
    if biome == 0:
        oct1 = 1.55 * math.sin(x * 0.042 + 0.4) * math.cos(z * 0.038 - 0.3)
        oct2 = 0.85 * math.sin(x * 0.065 + z * 0.052 + 1.1)
        oct3 = 0.42 * math.cos(x * 0.115 - z * 0.095)
        bowl = 1.10 * smoothstep_scalar(28.0, 108.0, r)
        h = (oct1 + oct2 + oct3 + bowl - 0.45 * path_grade_scalar(0, x, z)) * center_mask
        rim_k = 0.018
    elif biome == 1:
        block_x = smoothstep_scalar(16.0, 32.0, abs(x)) * 0.65 + smoothstep_scalar(58.0, 82.0, abs(x)) * 0.55
        block_z = smoothstep_scalar(34.0, 62.0, abs(z)) * 0.45
        grade = 0.22 * math.sin(x * 0.028) * math.cos(z * 0.028)
        h = (block_x + block_z + grade - 0.24 * path_grade_scalar(1, x, z)) * center_mask
        rim_k = 0.012
    elif biome == 2:
        u = x * 0.048 + z * 0.028
        v = -x * 0.026 + z * 0.050
        ph = u + 0.85 * math.sin(v * 0.9)
        dune1 = 1.65 * (math.sin(ph) + 0.26 * math.sin(2.0 * ph - 0.4))
        dune2 = 0.65 * math.cos(v * 1.45 + 0.5 * math.sin(u))
        dune3 = 0.25 * math.sin(x * 0.12 - z * 0.085)
        h = (dune1 + dune2 + dune3 - 0.48 * path_grade_scalar(2, x, z)) * center_mask
        rim_k = 0.022
    elif biome == 3:
        u = x * 0.046 - z * 0.036
        v = x * 0.034 + z * 0.048
        t = u + 0.65 * math.sin(v * 1.1)
        ridges = 1.55 * (math.sin(t) + 0.28 * math.sin(3.0 * t))
        bowls = -0.85 * (0.5 + 0.5 * math.cos(x * 0.062) * math.cos(z * 0.058))
        sastrugi = 0.26 * math.sin(x * 0.125 + z * 0.09)
        cirque = 1.25 * smoothstep_scalar(28.0, 108.0, r)
        h = (ridges + bowls + sastrugi + cirque - 0.38 * path_grade_scalar(3, x, z)) * center_mask
        rim_k = 0.026
    else:
        ang = math.atan2(z, x)
        rim = (2.60 + 0.65 * math.sin(3.0 * ang + 0.5) + 0.35 * math.cos(5.0 * ang - 1.1)) * smoothstep_scalar(28.0, 108.0, r)
        raw_mesa = math.sin(x * 0.055 + 0.3) * math.cos(z * 0.052 - 0.5) + 0.45 * math.sin((x - z) * 0.048)
        mesa = 1.15 * math.tanh(raw_mesa * 1.85)
        crag = 0.32 * math.sin(x * 0.115 + z * 0.085) * math.cos(x * 0.07 - z * 0.12)
        h = (rim + mesa + crag) * center_mask - 0.72 * path_grade_scalar(4, x, z)
        rim_k = 0.032

    dist = max(abs(x), abs(z))
    if dist > bounds:
        extra = dist - bounds
        h += extra * extra * rim_k
    return h


def surface_height_with_layout(biome: int, x: float, z: float, obstacles, bounds: float = ARENA_BOUNDS) -> float:
    height = terrain_sample(biome, x, z, bounds)
    influence = 1.0
    for o in obstacles:
        rad = math.radians(o.get("yaw", 0.0))
        c, s = math.cos(rad), math.sin(rad)
        rx, rz = x - o["x"], z - o["z"]
        lx = c * rx - s * rz
        lz = s * rx + c * rz
        dx = max(0.0, abs(lx) - o["width"] * 0.5)
        dz = max(0.0, abs(lz) - o["depth"] * 0.5)
        q = max(dx, dz) / 1.55
        if q >= 1.0:
            continue
        base_y = terrain_sample(biome, o["x"], o["z"], bounds)
        if q < 0.0001:
            return base_y
        ratio = (1.0 - q) / q
        weight = ratio * ratio
        height += base_y * weight
        influence += weight
    return height / influence


def path_weight_np(biome: int, wx: np.ndarray, wz: np.ndarray) -> np.ndarray:
    if biome == 0:
        cx = 1.5 * np.sin(wz * 0.048) + 0.8 * np.sin(wz * 0.022)
        ex = wx / 9.5
        cz = -8.4 * (1.0 - np.exp(-(ex * ex)))
        return np.maximum(1.0 - smoothstep_np(1.8, 3.0, np.abs(wx - cx)), 1.0 - smoothstep_np(1.3, 2.3, np.abs(wz - cz)))
    elif biome == 1:
        return np.maximum.reduce([
            1.0 - smoothstep_np(2.45, 2.75, np.abs(wx)),
            1.0 - smoothstep_np(1.70, 1.95, np.abs(wz - 18.8)),
            1.0 - smoothstep_np(2.40, 2.70, np.abs(wz - 35.0)),
            1.0 - smoothstep_np(1.80, 2.05, np.abs(wz + 42.8)),
            1.0 - smoothstep_np(2.50, 2.80, np.abs(np.abs(wx) - 74.0)),
            1.0 - smoothstep_np(2.50, 2.80, np.abs(np.abs(wz) - 82.0)),
        ])
    elif biome == 2:
        cx = 0.25 + 1.15 * np.sin(wz * 0.065 - 0.52)
        cz_s = -28.8 + 0.35 * np.cos(wx * 0.04)
        cz_n = 32.5 + 0.35 * np.sin(wx * 0.045)
        return np.maximum.reduce([
            1.0 - smoothstep_np(1.85, 2.75, np.abs(wx - cx)),
            1.0 - smoothstep_np(1.50, 2.30, np.abs(wz - cz_s)),
            1.0 - smoothstep_np(1.45, 2.25, np.abs(wz - cz_n)),
        ])
    elif biome == 3:
        cx = 1.7 * np.sin(wz * 0.045)
        cz = 14.0 + 6.3 * np.exp(-((wx / 24.0) ** 4))
        return np.maximum(1.0 - smoothstep_np(2.0, 3.0, np.abs(wx - cx)), 1.0 - smoothstep_np(1.4, 2.2, np.abs(wz - cz)))
    else:
        r = np.hypot(wx, wz)
        lava_gate = smoothstep_np(15.0, 20.0, r)
        dz = (wz - 25.0) / 10.5
        cx = -8.5 * np.exp(-(dz * dz)) + 0.8 * np.sin(wz * 0.055)
        cz = -2.0 - 7.5 * smoothstep_np(16.0, 29.0, wx) + 1.2 * np.sin(wx * 0.06) * (1.0 - smoothstep_np(0.0, 14.0, wx))
        r_ring = 86.0 + 4.0 * np.sin(3.0 * np.arctan2(wz, wx) + 0.7)
        return np.maximum.reduce([
            1.0 - smoothstep_np(1.4, 2.4, np.abs(wx - cx)),
            1.0 - smoothstep_np(1.3, 2.3, np.abs(wz - cz)),
            1.0 - smoothstep_np(1.4, 2.5, np.abs(r - r_ring)),
        ]) * lava_gate


def compute_obstacle_ao(wx: np.ndarray, wz: np.ndarray, obstacles) -> np.ndarray:
    """Compute world-space soft contact ambient occlusion around all arena buildings & rocks."""
    ao = np.ones_like(wx, dtype=np.float32)
    for o in obstacles:
        rad = math.radians(o.get("yaw", 0.0))
        c, s = math.cos(rad), math.sin(rad)
        rx = wx - o["x"]
        rz = wz - o["z"]
        lx = c * rx - s * rz
        lz = s * rx + c * rz
        dx = np.maximum(0.0, np.abs(lx) - o["width"] * 0.5)
        dz = np.maximum(0.0, np.abs(lz) - o["depth"] * 0.5)
        dist = np.hypot(dx, dz)
        shad = 0.52 + 0.48 * smoothstep_np(0.0, 1.9, dist)
        ao = np.minimum(ao, shad)
    return ao


def build_photoreal_ground_textures(biome: int, half: float, obstacles):
    """
    Composite world-space 2048px photorealistic Albedo (JPEG) + 1024px lossless PNG Normal + 1024px ORM
    (+ Volcano 1024px Emissive magma river map) using our verified 1024px CC0 photographic PBR sets!
    """
    sz_alb = 2048
    sz_data = 1024
    repeats = 22

    # World coordinate grids matching Blender's bottom-to-top image rows (row 0 -> v=0 -> wz=-half)
    lin_a = np.linspace(-half, half, sz_alb, dtype=np.float32)
    wx_a, wz_a = np.meshgrid(lin_a, lin_a)
    lin_d = np.linspace(-half, half, sz_data, dtype=np.float32)
    wx_d, wz_d = np.meshgrid(lin_d, lin_d)

    pw_a = path_weight_np(biome, wx_a, wz_a).astype(np.float32)
    pw_d = path_weight_np(biome, wx_d, wz_d).astype(np.float32)
    ao_d = compute_obstacle_ao(wx_d, wz_d, obstacles)
    ao_a = np.repeat(np.repeat(ao_d, 2, axis=0), 2, axis=1)

    # Broad organic macro modulation in world space so tiled photos NEVER look repetitive
    macro_a = 0.5 + 0.30 * np.sin(wx_a * 0.075 + 0.6) * np.cos(wz_a * 0.068 - 0.4) + 0.20 * np.sin((wx_a - wz_a) * 0.045)
    macro_d = macro_a[::2, ::2]

    emissive_img = None

    if biome == 0:
        # FOREST CROSSING: Real CC0 Grass001 + Rocky Trail 02 + Mossy Rock slopes!
        g_alb, g_nrm, g_rgh = load_pbr_set("forest_grass", 512)
        p_alb, p_nrm, p_rgh = load_pbr_set("forest_path", 512)
        r_alb, r_nrm, r_rgh = load_pbr_set("moss_rock", 512)

        # Brighten real grass slightly for vibrant daylight readability under ACES
        base_a = np.clip(tile_map(g_alb, sz_alb, repeats) * np.array([1.28, 1.38, 1.12], dtype=np.float32), 0.0, 1.0)
        path_a = np.clip(tile_map(p_alb, sz_alb, repeats) * np.array([1.25, 1.18, 1.05], dtype=np.float32), 0.0, 1.0)
        rock_a = np.clip(tile_map(r_alb, sz_alb, repeats) * 1.15, 0.0, 1.0)

        # Blend grassy sunlit meadow patches + outer mossy rock + winding forest dirt trail
        rock_w_a = np.clip(smoothstep_np(84.0, 120.0, np.hypot(wx_a, wz_a)) * 0.65 + (macro_a - 0.72) * 1.2, 0.0, 0.55)
        col_a = base_a * (1.0 - rock_w_a[..., None]) + rock_a * rock_w_a[..., None]
        # Subtle warm sunlit meadow tint
        col_a *= (0.88 + 0.24 * macro_a[..., None])
        col_a = col_a * (1.0 - pw_a[..., None]) + path_a * pw_a[..., None]
        col_a *= (0.58 + 0.42 * ao_a[..., None])

        # Normal + Roughness at 1024px
        g_n = tile_map(g_nrm, sz_data, repeats)
        p_n = tile_map(p_nrm, sz_data, repeats)
        norm_d = g_n * (1.0 - pw_d[..., None]) + p_n * pw_d[..., None]
        rough_d = np.clip(tile_map(g_rgh, sz_data, repeats) * (1.0 - pw_d) + tile_map(p_rgh, sz_data, repeats) * pw_d, 0.45, 0.96)

    elif biome == 1:
        # CITY DEPOT: Real CC0 Concrete Pavement plazas + Cracked Asphalt roadways + Lane Lines & Crosswalks!
        c_alb, c_nrm, c_rgh = load_pbr_set("city_concrete", 512)
        a_alb, a_nrm, a_rgh = load_pbr_set("city_asphalt", 512)

        conc_a = np.clip(tile_map(c_alb, sz_alb, repeats) * 1.24, 0.0, 1.0)
        asph_a = np.clip(tile_map(a_alb, sz_alb, repeats) * 0.92, 0.0, 1.0)

        # Raised sidewalk border framing every asphalt road
        sw_mask = np.maximum.reduce([
            1.0 - smoothstep_np(4.5, 4.9, np.abs(wx_a)),
            1.0 - smoothstep_np(3.5, 3.9, np.abs(wz_a - 18.8)),
            1.0 - smoothstep_np(4.4, 4.8, np.abs(wz_a - 35.0)),
            1.0 - smoothstep_np(3.6, 4.0, np.abs(wz_a + 42.8)),
            1.0 - smoothstep_np(4.6, 5.0, np.abs(np.abs(wx_a) - 74.0)),
            1.0 - smoothstep_np(4.6, 5.0, np.abs(np.abs(wz_a) - 82.0)),
        ])
        sidewalk_a = np.clip(sw_mask - pw_a, 0.0, 1.0)
        curb_edge = np.clip((1.0 - np.abs(pw_a - 0.5) * 2.0), 0.0, 1.0)

        col_a = conc_a * (0.90 + 0.16 * macro_a[..., None])
        col_a = col_a * (1.0 - sidewalk_a[..., None] * 0.18) + np.clip(conc_a * 1.18, 0.0, 1.0) * (sidewalk_a[..., None] * 0.18)
        col_a = col_a * (1.0 - pw_a[..., None]) + asph_a * pw_a[..., None]
        # Crisp concrete curb line along road edge
        col_a = col_a * (1.0 - curb_edge[..., None] * 0.32)

        # Painted Tactical Yellow/White Road Markings (dashed centerlines + zebra crosswalks!)
        in_inter = ((np.abs(wx_a) < 3.4) & (
            (np.abs(wz_a - 18.8) < 2.8) | (np.abs(wz_a - 35.0) < 3.4) | (np.abs(wz_a + 42.8) < 2.8) | (np.abs(np.abs(wz_a) - 82.0) < 3.4)
        )) | ((np.abs(np.abs(wx_a) - 74.0) < 3.4) & (np.abs(np.abs(wz_a) - 82.0) < 3.4))

        dash_ns = (np.abs(wx_a) < 0.12) & ((np.mod(wz_a, 4.2) < 2.1)) & (~in_inter) & (pw_a > 0.7)
        dash_ew2 = (np.abs(wz_a - 35.0) < 0.11) & ((np.mod(wx_a, 4.2) < 2.1)) & (~in_inter) & (pw_a > 0.7)
        dash_rx = (np.abs(np.abs(wx_a) - 74.0) < 0.12) & ((np.mod(wz_a, 4.2) < 2.1)) & (~in_inter) & (pw_a > 0.7)
        dash_rz = (np.abs(np.abs(wz_a) - 82.0) < 0.12) & ((np.mod(wx_a, 4.2) < 2.1)) & (~in_inter) & (pw_a > 0.7)
        yellow_lines = (dash_ns | dash_ew2 | dash_rx | dash_rz).astype(np.float32) * 0.85

        # White zebra crosswalk stripes near base perimeter gates & North depot intersection
        zebra_ns = ((np.abs(np.abs(wz_a) - 15.2) < 0.95) | (np.abs(wz_a - 31.6) < 0.85) | (np.abs(wz_a - 38.4) < 0.85)) & (np.abs(wx_a) < 2.1) & (np.mod(wx_a + 10.0, 0.72) < 0.36)
        zebra_ew = (np.abs(np.abs(wx_a) - 3.6) < 0.85) & (np.abs(wz_a - 35.0) < 2.0) & (np.mod(wz_a + 10.0, 0.72) < 0.36)
        white_lines = (zebra_ns | zebra_ew).astype(np.float32) * 0.78

        yellow_col = np.array([0.88, 0.62, 0.12], dtype=np.float32)
        white_col = np.array([0.82, 0.85, 0.88], dtype=np.float32)
        col_a = col_a * (1.0 - yellow_lines[..., None]) + yellow_col * yellow_lines[..., None]
        col_a = col_a * (1.0 - white_lines[..., None]) + white_col * white_lines[..., None]
        col_a *= (0.60 + 0.40 * ao_a[..., None])

        c_n = tile_map(c_nrm, sz_data, repeats)
        a_n = tile_map(a_nrm, sz_data, repeats)
        norm_d = c_n * (1.0 - pw_d[..., None]) + a_n * pw_d[..., None]
        rough_d = np.clip(tile_map(c_rgh, sz_data, repeats) * (1.0 - pw_d) + tile_map(a_rgh, sz_data, repeats) * pw_d * 0.88, 0.32, 0.95)

    elif biome == 2:
        # SOLAR DESERT: Real CC0 Aerial Beach Sand + Cracked Dry Earth Wadi Convoy Trail!
        s_alb, s_nrm, s_rgh = load_pbr_set("desert_sand", 512)
        p_alb, p_nrm, p_rgh = load_pbr_set("desert_path", 512)

        # Warm golden desert sunlight color balance
        sand_a = np.clip(tile_map(s_alb, sz_alb, repeats) * np.array([1.42, 1.18, 0.82], dtype=np.float32), 0.0, 1.0)
        path_a = np.clip(tile_map(p_alb, sz_alb, repeats) * np.array([1.02, 0.88, 0.74], dtype=np.float32), 0.0, 1.0)
        col_a = sand_a * (0.88 + 0.22 * macro_a[..., None])
        col_a = col_a * (1.0 - pw_a[..., None]) + path_a * pw_a[..., None]
        col_a *= (0.64 + 0.36 * ao_a[..., None])

        s_n = tile_map(s_nrm, sz_data, repeats)
        p_n = tile_map(p_nrm, sz_data, repeats)
        norm_d = s_n * (1.0 - pw_d[..., None]) + p_n * pw_d[..., None]
        rough_d = np.clip(tile_map(s_rgh, sz_data, repeats) * (1.0 - pw_d) + tile_map(p_rgh, sz_data, repeats) * pw_d, 0.55, 0.96)

    elif biome == 3:
        # GLACIER SHELF: Real CC0 Wind-Drifted Snow008A + Fractured Blue Ice003 ridges & frozen trail!
        s_alb, s_nrm, s_rgh = load_pbr_set("glacier_snow", 512)
        i_alb, i_nrm, i_rgh = load_pbr_set("glacier_ice", 512)

        snow_a = np.clip(tile_map(s_alb, sz_alb, repeats) * np.array([0.92, 0.96, 1.02], dtype=np.float32), 0.0, 1.0)
        ice_a = np.clip(tile_map(i_alb, sz_alb, repeats) * np.array([0.85, 1.65, 2.25], dtype=np.float32), 0.0, 1.0)
        ridge_ice_a = np.clip((macro_a - 0.58) * 2.2, 0.0, 0.52)
        ice_w_a = np.maximum(pw_a * 0.82, ridge_ice_a)
        col_a = snow_a * (1.0 - ice_w_a[..., None]) + ice_a * ice_w_a[..., None]
        col_a *= (0.66 + 0.34 * ao_a[..., None])

        ice_w_d = np.maximum(pw_d * 0.82, np.clip((macro_d - 0.58) * 2.2, 0.0, 0.52))
        s_n = tile_map(s_nrm, sz_data, repeats)
        i_n = tile_map(i_nrm, sz_data, repeats)
        norm_d = s_n * (1.0 - ice_w_d[..., None]) + i_n * ice_w_d[..., None]
        rough_d = np.clip(tile_map(s_rgh, sz_data, repeats) * (1.0 - ice_w_d) + tile_map(i_rgh, sz_data, repeats) * ice_w_d, 0.14, 0.90)

    else:
        # VOLCANO CORE: Real CC0 Dark Volcanic Basalt + Glowing Sunken Magma Rivers & Caldera Ring!
        v_alb, v_nrm, v_rgh = load_pbr_set("volcano_rock", 512)

        rock_a = np.clip(tile_map(v_alb, sz_alb, repeats) * np.array([2.25, 1.95, 1.85], dtype=np.float32), 0.0, 0.55)
        rock_a *= (0.82 + 0.34 * macro_a[..., None])
        # Molten magma color gradient inside sunken channels (dark crust -> fiery orange -> hot gold core)
        lava_core_a = np.clip((pw_a - 0.25) / 0.75, 0.0, 1.0)
        lava_col = np.stack([
            np.clip(0.95 * lava_core_a + 0.35 * pw_a, 0.0, 1.0),
            np.clip(0.42 * (lava_core_a ** 1.4), 0.0, 1.0),
            np.clip(0.08 * (lava_core_a ** 2.2), 0.0, 1.0),
        ], axis=-1)
        col_a = rock_a * (1.0 - pw_a[..., None] * 0.85) + lava_col * pw_a[..., None]
        col_a *= (0.62 + 0.38 * ao_a[..., None])

        norm_d = tile_map(v_nrm, sz_data, repeats)
        rough_d = np.clip(tile_map(v_rgh, sz_data, repeats) * (1.0 - pw_d * 0.65) + 0.20 * pw_d, 0.18, 0.95)

        # Dedicated 1024px Emissive map for glowing molten magma channels!
        lava_core_d = np.clip((pw_d - 0.18) / 0.82, 0.0, 1.0)
        em_rgb = np.stack([
            lava_core_d * 1.0,
            (lava_core_d ** 1.35) * 0.38,
            (lava_core_d ** 2.2) * 0.06,
        ], axis=-1)
        emissive_img = make_packed_image(f"GroundEmissive_{biome}", linear_to_srgb(em_rgb), file_format="JPEG")

    # ==========================================================================
    # SUBTLE TACTICAL COMMAND BASE APRON (r < 13.8m) ON EVERY BIOME!
    # Weathered concrete HQ foundation pad (r < 4.5m) + subtle graded outpost
    # apron + crisp segmented tactical perimeter markings (r ~= 13.2m).
    # ==========================================================================
    r_a = np.hypot(wx_a, wz_a)
    r_d = np.hypot(wx_d, wz_d)
    ang_a = np.arctan2(wz_a, wx_a)

    bc_alb, bc_nrm, bc_rgh = load_pbr_set("city_concrete", 512)
    conc_tint = [
        np.array([0.86, 0.90, 0.84], dtype=np.float32),  # 0 Forest: mossy weathered concrete
        np.array([1.08, 1.10, 1.14], dtype=np.float32),  # 1 City: clean depot concrete
        np.array([1.18, 1.04, 0.86], dtype=np.float32),  # 2 Desert: sun-bleached dusty concrete
        np.array([0.90, 0.98, 1.08], dtype=np.float32),  # 3 Glacier: frost-rimed bunker concrete
        np.array([0.62, 0.58, 0.60], dtype=np.float32),  # 4 Volcano: soot-darkened blast concrete
    ][biome]
    base_conc_a = np.clip(tile_map(bc_alb, sz_alb, repeats) * conc_tint, 0.0, 1.0)
    # Subtle poured-concrete slab expansion joints inside HQ pad
    slab_seam = ((np.abs(np.mod(wx_a + 1.1, 2.2) - 1.1) < 0.06) | (np.abs(np.mod(wz_a + 1.1, 2.2) - 1.1) < 0.06)).astype(np.float32)
    hq_pad_a = (1.0 - smoothstep_np(3.8, 4.7, r_a)).astype(np.float32)
    apron_a = (1.0 - smoothstep_np(12.6, 13.8, r_a)).astype(np.float32)

    apron_strength = 0.16 if biome == 1 else 0.28
    pad_w_a = np.clip(apron_a * apron_strength + hq_pad_a * 0.68, 0.0, 0.84)
    weathered_pad = base_conc_a * (1.0 - 0.16 * slab_seam[..., None] * hq_pad_a[..., None]) * (0.68 + 0.32 * ao_a[..., None])
    col_a = col_a * (1.0 - pad_w_a[..., None]) + weathered_pad * pad_w_a[..., None]

    # Crisp subtle tactical perimeter ring (r ~= 13.2m, 12 sectors matching the 12 base building pads)
    # + subtle inner guide hairline (r ~= 12.5m) + HQ foundation border (r ~= 4.35m)
    outer_ring = np.exp(-((r_a - 13.2) / 0.21) ** 2)
    sector_dash = smoothstep_np(-0.32, -0.08, np.sin(ang_a * 12.0))
    inner_hair = np.exp(-((r_a - 12.55) / 0.11) ** 2) * 0.38
    cardinal_tick = np.exp(-((r_a - 13.68) / 0.16) ** 2) * (1.0 - smoothstep_np(0.05, 0.11, np.abs(np.sin(ang_a * 2.0)))) * 0.75
    hq_ring = np.exp(-((r_a - 4.35) / 0.16) ** 2) * smoothstep_np(-0.25, 0.0, np.sin(ang_a * 8.0)) * 0.58

    # Subtle dark stencil backing behind the 13.2m perimeter ring so paint reads crisply on bright Desert/Glacier
    stencil_bg = np.exp(-((r_a - 13.2) / 0.38) ** 2) * sector_dash * (0.24 if biome in (2, 3) else 0.14)
    col_a = col_a * (1.0 - stencil_bg[..., None])

    mark_w = np.clip((outer_ring * sector_dash * 0.62 + inner_hair + cardinal_tick + hq_ring), 0.0, 0.72)
    # Slightly weathered military paint (breaks up uniformity via macro_a)
    mark_w *= (0.76 + 0.24 * np.clip(macro_a, 0.0, 1.0)) * (0.65 + 0.35 * ao_a)
    paint_col = (
        np.array([0.86, 0.78, 0.52], dtype=np.float32) if biome == 2
        else np.array([0.82, 0.58, 0.16], dtype=np.float32)
    )
    col_a = col_a * (1.0 - mark_w[..., None]) + paint_col * mark_w[..., None]

    # Blend concrete normal & roughness on the HQ pad + apron at 1024px
    hq_pad_d = (1.0 - smoothstep_np(3.8, 4.7, r_d)).astype(np.float32)
    apron_d = (1.0 - smoothstep_np(12.6, 13.8, r_d)).astype(np.float32)
    pad_w_d = np.clip(apron_d * apron_strength + hq_pad_d * 0.68, 0.0, 0.84)
    norm_d = norm_d * (1.0 - pad_w_d[..., None]) + tile_map(bc_nrm, sz_data, repeats) * pad_w_d[..., None]
    rough_d = np.clip(rough_d * (1.0 - pad_w_d) + tile_map(bc_rgh, sz_data, repeats) * pad_w_d, 0.14, 0.96)

    albedo_img = make_packed_image(f"GroundAlbedo_{biome}", linear_to_srgb(np.clip(col_a, 0.0, 1.0)), file_format="JPEG")
    orm_rgb = np.stack([ao_d, rough_d, np.zeros_like(rough_d)], axis=-1)
    orm_img = make_packed_image(f"GroundORM_{biome}", orm_rgb, colorspace="Non-Color", file_format="PNG")
    norm_img = make_packed_image(f"GroundNorm_{biome}", np.clip(norm_d, 0.0, 1.0), colorspace="Non-Color", file_format="PNG")
    return albedo_img, orm_img, norm_img, emissive_img


def make_pbr_mat(name, color, metallic=0.0, roughness=0.75, emission=None, emission_strength=0.0, alpha=1.0, packed_image=None, rough_image=None, normal_image=None, emissive_image=None):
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
    if packed_image is not None:
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = packed_image
        nt.links.new(tex.outputs["Color"], p.inputs["Base Color"])
    if rough_image is not None:
        rtex = nt.nodes.new("ShaderNodeTexImage")
        rtex.image = rough_image
        sep = nt.nodes.new("ShaderNodeSeparateColor")
        nt.links.new(rtex.outputs["Color"], sep.inputs["Color"])
        nt.links.new(sep.outputs["Green"], p.inputs["Roughness"])
    if normal_image is not None:
        ntex = nt.nodes.new("ShaderNodeTexImage")
        ntex.image = normal_image
        nmap = nt.nodes.new("ShaderNodeNormalMap")
        nmap.inputs["Strength"].default_value = 0.78
        nt.links.new(ntex.outputs["Color"], nmap.inputs["Color"])
        nt.links.new(nmap.outputs["Normal"], p.inputs["Normal"])
    if emissive_image is not None:
        etex = nt.nodes.new("ShaderNodeTexImage")
        etex.image = emissive_image
        nt.links.new(etex.outputs["Color"], p.inputs["Emission Color"])
        p.inputs["Emission Strength"].default_value = 3.1
    return m


def build_grounds():
    for biome in range(5):
        clear_scene()
        layout_path = FILAMENT_ARENAS / f"layout_{biome}.json"
        obstacles = json.loads(layout_path.read_text()).get("obstacles", []) if layout_path.exists() else []

        grid = 192
        half = 130.0
        verts = []
        faces = []
        uvs = []
        for j in range(grid + 1):
            v = j / grid
            wz = (v - 0.5) * half * 2.0
            for i in range(grid + 1):
                u = i / grid
                wx = (u - 0.5) * half * 2.0
                wy = surface_height_with_layout(biome, wx, wz, obstacles, ARENA_BOUNDS)
                # Blender (x, y, z) -> glTF (x, z, -y), so glTF (wx, wy, wz) == Blender (wx, -wz, wy)
                verts.append((wx, -wz, wy))
                # World-space 1:1 UVs so roads, dirt paths, curbs, crosswalks & magma rivers align pixel-perfect!
                uvs.append((u, v))
        for j in range(grid):
            for i in range(grid):
                a = j * (grid + 1) + i
                b = a + 1
                c = a + (grid + 1) + 1
                d = a + (grid + 1)
                faces.append((a, d, c, b))

        mesh = bpy.data.meshes.new(f"Ground_{biome}")
        mesh.from_pydata(verts, [], faces)
        uv_layer = mesh.uv_layers.new(name="UVMap")
        for poly in mesh.polygons:
            poly.use_smooth = True
            for li in poly.loop_indices:
                vi = mesh.loops[li].vertex_index
                uv_layer.data[li].uv = uvs[vi]
        mesh.update()

        ground_img, orm_img, normal_img, emissive_img = build_photoreal_ground_textures(biome, half, obstacles)
        mat = make_pbr_mat(
            f"GroundMat_{biome}", (1.0, 1.0, 1.0), metallic=0.0, roughness=0.85,
            packed_image=ground_img, rough_image=orm_img, normal_image=normal_img, emissive_image=emissive_img,
        )
        mesh.materials.append(mat)
        ob = bpy.data.objects.new(f"Ground_{biome}", mesh)
        bpy.context.collection.objects.link(ob)
        ensure_triangulated(ob)

        bpy.ops.object.select_all(action="DESELECT")
        ob.select_set(True)
        bpy.context.view_layer.objects.active = ob
        out_path = OUT_MODELS / f"ground_{biome}.glb"
        export_selected_glb(out_path)
        print(f"Exported photorealistic high-relief ground: {out_path.name} ({out_path.stat().st_size // 1024} KB)")


# ==============================================================================
# 60-FPS 3D FOLIAGE & GROUND COVER CLUSTERS (Back-to-back +Y Dome Normals + COLOR_0 AO!)
# ==============================================================================
def make_vcol_mat(name: str, roughness: float = 0.84, metallic: float = 0.0, emission=None, emission_strength: float = 0.0):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    m.use_backface_culling = True
    nt = m.node_tree
    p = nt.nodes.get("Principled BSDF")
    vcol = nt.nodes.new("ShaderNodeVertexColor")
    vcol.layer_name = "Col"
    nt.links.new(vcol.outputs["Color"], p.inputs["Base Color"])
    p.inputs["Metallic"].default_value = metallic
    p.inputs["Roughness"].default_value = roughness
    if emission is not None and emission_strength > 0.0:
        p.inputs["Emission Color"].default_value = (*emission, 1.0)
        p.inputs["Emission Strength"].default_value = emission_strength
    return m


def build_blade_cluster_glb(out_name: str, tufts, root_col, mid_col, tip_col, roughness: float, seed: int, broad_fronds: bool = False):
    """
    Build a dense multi-tuft opaque 3D grass/fern/weed cluster using back-to-back opposing triangles
    with custom dome +Z (glTF +Y) normals so Filament NEVER darkens backfaces, and -0.08m root skirt
    so outer tufts never float on slopes!
    """
    clear_scene()
    rng = np.random.default_rng(seed)
    verts = []
    faces = []
    vcols = []
    loop_normals = []

    def add_back_to_back_tri(i0, i1, i2, nrm):
        faces.append((i0, i1, i2))
        loop_normals.extend([nrm, nrm, nrm])
        faces.append((i0, i2, i1))
        loop_normals.extend([nrm, nrm, nrm])

    for cx, cy, blade_count, h_min, h_max, w_base, lean_min, lean_max in tufts:
        hue_j = rng.uniform(0.91, 1.09, size=3)
        rc = np.clip(np.array(root_col) * hue_j, 0.0, 1.0)
        mc = np.clip(np.array(mid_col) * hue_j, 0.0, 1.0)
        tc = np.clip(np.array(tip_col) * hue_j, 0.0, 1.0)
        for bi in range(blade_count):
            ang = (bi / blade_count) * math.tau + rng.uniform(-0.32, 0.32)
            rad_off = rng.uniform(0.02, 0.22)
            bx = cx + math.cos(ang) * rad_off
            by = cy + math.sin(ang) * rad_off
            h = float(rng.uniform(h_min, h_max))
            lean = float(rng.uniform(lean_min, lean_max))
            wb = float(w_base * rng.uniform(0.82, 1.22))
            # Forward radial dir & tangent
            fx, fy = math.cos(ang), math.sin(ang)
            tx, ty = -fy, fx

            z0 = -0.08  # slope-safe root skirt
            z1 = h * (0.48 if not broad_fronds else 0.56)
            z2 = h
            l1 = lean * (0.38 if not broad_fronds else 0.52)
            l2 = lean

            w_mid = wb * (0.68 if not broad_fronds else 1.45)

            # Front vertices (5) + distinct Back vertices (5) so opposing faces never share vertex indices (100% valid Blender mesh!)
            bf = len(verts)
            pts = [
                (bx - tx * wb * 0.5, by - ty * wb * 0.5, z0),
                (bx + tx * wb * 0.5, by + ty * wb * 0.5, z0),
                (bx + fx * l1 - tx * w_mid * 0.5, by + fy * l1 - ty * w_mid * 0.5, z1),
                (bx + fx * l1 + tx * w_mid * 0.5, by + fy * l1 + ty * w_mid * 0.5, z1),
                (bx + fx * l2, by + fy * l2, z2),
            ]
            cols = [(*rc, 1.0), (*rc, 1.0), (*mc, 1.0), (*mc, 1.0), (*tc, 1.0)]
            verts.extend(pts)
            vcols.extend(cols)
            bb = len(verts)
            verts.extend(pts)
            vcols.extend(cols)

            # Dome +Z normal (glTF +Y) tilted gently outward for velvety sunlit shading from EVERY angle!
            dn = Vector((fx * 0.24, fy * 0.24, 1.0)).normalized()
            n_tup = (dn.x, dn.y, dn.z)
            # Front triangles
            faces.append((bf + 0, bf + 1, bf + 3)); loop_normals.extend([n_tup, n_tup, n_tup])
            faces.append((bf + 0, bf + 3, bf + 2)); loop_normals.extend([n_tup, n_tup, n_tup])
            faces.append((bf + 2, bf + 3, bf + 4)); loop_normals.extend([n_tup, n_tup, n_tup])
            # Opposing Back triangles on separate vertices (reversed winding, SAME sunlit +Y dome normal!)
            faces.append((bb + 0, bb + 3, bb + 1)); loop_normals.extend([n_tup, n_tup, n_tup])
            faces.append((bb + 0, bb + 2, bb + 3)); loop_normals.extend([n_tup, n_tup, n_tup])
            faces.append((bb + 2, bb + 4, bb + 3)); loop_normals.extend([n_tup, n_tup, n_tup])

    mesh = bpy.data.meshes.new(out_name)
    mesh.from_pydata(verts, [], faces)
    col_attr = mesh.color_attributes.new(name="Col", type="BYTE_COLOR", domain="CORNER")
    for poly in mesh.polygons:
        poly.use_smooth = True
        for li in poly.loop_indices:
            vi = mesh.loops[li].vertex_index
            col_attr.data[li].color = vcols[vi]
    mesh.normals_split_custom_set(loop_normals)
    mesh.update()

    mat = make_vcol_mat(f"Mat_{out_name}", roughness=roughness)
    mesh.materials.append(mat)
    ob = bpy.data.objects.new(out_name, mesh)
    bpy.context.collection.objects.link(ob)

    bpy.ops.object.select_all(action="DESELECT")
    ob.select_set(True)
    bpy.context.view_layer.objects.active = ob
    out_path = OUT_MODELS / f"{out_name}.glb"
    export_selected_glb(out_path, export_tangents=False)
    print(f"Exported 3D foliage cluster: {out_path.name} ({len(faces)} tris, {out_path.stat().st_size // 1024} KB)")


def build_crystal_or_ember_cluster(out_name: str, is_glacier: bool):
    """Build low faceted frost-crystal shards (Glacier) or dark basalt + glowing ember cluster (Volcano)."""
    clear_scene()
    rng = np.random.default_rng(771 if is_glacier else 991)
    objs = []
    if is_glacier:
        mat = make_pbr_mat(
            "GlacierShardMat", (0.58, 0.86, 1.0), metallic=0.05, roughness=0.14,
            emission=(0.24, 0.62, 0.85), emission_strength=0.35,
        )
        for i in range(6):
            ang = (i / 6.0) * math.tau + rng.uniform(-0.3, 0.3)
            rad = rng.uniform(0.08, 0.58)
            h = rng.uniform(0.24, 0.52)
            r0 = rng.uniform(0.08, 0.14)
            bpy.ops.mesh.primitive_cone_add(
                vertices=5, radius1=r0, radius2=0.015, depth=h,
                location=(math.cos(ang) * rad, math.sin(ang) * rad, h * 0.42 - 0.06),
            )
            ob = bpy.context.object
            ob.rotation_euler = (rng.uniform(-0.35, 0.35), rng.uniform(-0.35, 0.35), ang)
            ob.data.materials.append(mat)
            objs.append(ob)
    else:
        basalt_m = make_pbr_mat("VolcanoShardMat", (0.14, 0.12, 0.13), metallic=0.0, roughness=0.88)
        ember_m = make_pbr_mat("VolcanoEmberMat", (1.0, 0.38, 0.08), metallic=0.0, roughness=0.32, emission=(1.0, 0.36, 0.06), emission_strength=1.9)
        for i in range(6):
            ang = (i / 6.0) * math.tau + rng.uniform(-0.35, 0.35)
            rad = rng.uniform(0.10, 0.56)
            h = rng.uniform(0.18, 0.42)
            r0 = rng.uniform(0.11, 0.19)
            bpy.ops.mesh.primitive_cone_add(
                vertices=5, radius1=r0, radius2=r0 * 0.35, depth=h,
                location=(math.cos(ang) * rad, math.sin(ang) * rad, h * 0.36 - 0.06),
            )
            ob = bpy.context.object
            ob.rotation_euler = (rng.uniform(-0.28, 0.28), rng.uniform(-0.28, 0.28), ang)
            ob.data.materials.append(basalt_m)
            objs.append(ob)
        # Glowing ember core stones nestled between dark shards
        for i in range(2):
            bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=0.14, location=((i - 0.5) * 0.24, 0.04, 0.03))
            ob = bpy.context.object
            ob.scale = (1.35, 0.95, 0.48)
            ob.data.materials.append(ember_m)
            objs.append(ob)

    bpy.ops.object.select_all(action="DESELECT")
    for ob in objs:
        ob.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    out_path = OUT_MODELS / f"{out_name}.glb"
    export_selected_glb(out_path, export_tangents=False)
    print(f"Exported ground micro-cluster: {out_path.name} ({out_path.stat().st_size // 1024} KB)")


def build_biome_foliage():
    # 1. Lush Forest Meadow Grass Cluster (2.4m footprint, 6 irregular sub-tufts, 36 curved sunlit blades)
    forest_tufts = [
        (0.0, 0.0, 7, 0.30, 0.48, 0.10, 0.12, 0.26),
        (0.62, 0.28, 6, 0.26, 0.44, 0.09, 0.12, 0.25),
        (-0.58, 0.36, 6, 0.25, 0.42, 0.09, 0.12, 0.24),
        (0.24, -0.68, 6, 0.27, 0.45, 0.09, 0.12, 0.24),
        (-0.64, -0.44, 6, 0.24, 0.40, 0.09, 0.11, 0.23),
        (0.88, -0.32, 5, 0.22, 0.38, 0.08, 0.11, 0.22),
    ]
    build_blade_cluster_glb(
        "grass_forest", forest_tufts,
        root_col=(0.12, 0.25, 0.09), mid_col=(0.27, 0.48, 0.17), tip_col=(0.46, 0.66, 0.22),
        roughness=0.84, seed=101,
    )

    # 2. Woodland Fern Rosette Cluster (1.8m footprint, broad arching emerald fronds)
    fern_tufts = [
        (0.0, 0.0, 8, 0.38, 0.56, 0.14, 0.36, 0.58),
        (0.54, 0.26, 5, 0.28, 0.42, 0.12, 0.28, 0.46),
        (-0.46, -0.34, 5, 0.26, 0.40, 0.12, 0.26, 0.44),
    ]
    build_blade_cluster_glb(
        "grass_fern", fern_tufts,
        root_col=(0.08, 0.20, 0.08), mid_col=(0.17, 0.40, 0.14), tip_col=(0.34, 0.56, 0.21),
        roughness=0.78, seed=202, broad_fronds=True,
    )

    # 3. City Urban Crack Weed Patch (elongated 1.5m x 0.8m for curbs, concrete joints & ruins)
    urban_tufts = [
        (-0.42, 0.04, 7, 0.18, 0.34, 0.075, 0.10, 0.22),
        (0.04, -0.06, 8, 0.20, 0.36, 0.080, 0.10, 0.24),
        (0.46, 0.05, 7, 0.16, 0.30, 0.072, 0.10, 0.20),
    ]
    build_blade_cluster_glb(
        "grass_urban", urban_tufts,
        root_col=(0.14, 0.18, 0.10), mid_col=(0.25, 0.33, 0.16), tip_col=(0.42, 0.44, 0.22),
        roughness=0.88, seed=303,
    )

    # 4. Dry Golden-Tan Desert Bunchgrass / Scrub (1.8m footprint, stiff splayed golden blades)
    desert_tufts = [
        (0.0, 0.0, 9, 0.24, 0.42, 0.075, 0.18, 0.36),
        (0.52, -0.24, 7, 0.20, 0.36, 0.070, 0.16, 0.32),
        (-0.48, 0.30, 7, 0.20, 0.35, 0.070, 0.16, 0.32),
    ]
    build_blade_cluster_glb(
        "grass_desert", desert_tufts,
        root_col=(0.30, 0.22, 0.12), mid_col=(0.54, 0.42, 0.21), tip_col=(0.74, 0.60, 0.33),
        roughness=0.90, seed=404,
    )

    # 5 & 6. Glacier Frost Crystals & Volcano Ember Rubble (Zero Grass!)
    build_crystal_or_ember_cluster("crystal_glacier", is_glacier=True)
    build_crystal_or_ember_cluster("ember_volcano", is_glacier=False)


if __name__ == "__main__":
    build_all_arenas()
    build_grounds()
    build_biome_foliage()
    print("ALL PHOTOREALISTIC HIGH-RELIEF GROUNDS, ARENAS & 3D FOLIAGE READY!")
