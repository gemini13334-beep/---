"""Export Filament-ready PBR GLB assets (arenas, organic grounds with baked AO, hub pedestal, HDR VFX) via Blender 4.3."""
import json
import math
import runpy
import sys
from pathlib import Path

import bpy
import numpy as np

ROOT = Path(__file__).resolve().parents[2]
UNITY_TOOLS = ROOT / "unity" / "Tools"
UNITY_ARENAS = ROOT / "unity" / "Assets" / "Resources" / "OneMore" / "Arenas"
ART_DIR = ROOT / "assets"
OUT_MODELS = ROOT / "filament" / "app" / "src" / "main" / "assets" / "models"
OUT_MODELS.mkdir(parents=True, exist_ok=True)
ARENA_BOUNDS = 72.0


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
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def linear_to_srgb(c):
    c = np.clip(c, 0.0, 1.0)
    return np.where(c <= 0.0031308, c * 12.92, 1.055 * (c ** (1.0 / 2.4)) - 0.055)


def fbm2d(u, v, seed=1, octaves=4):
    """Smooth tile-friendly multi-octave procedural noise using numpy."""
    rng = np.random.default_rng(seed)
    acc = np.zeros_like(u, dtype=np.float32)
    amp = 0.55
    freq = 1.0
    for _ in range(octaves):
        p1 = rng.uniform(0, math.tau)
        p2 = rng.uniform(0, math.tau)
        p3 = rng.uniform(0, math.tau)
        ang = rng.uniform(0, math.pi)
        ca, sa = math.cos(ang), math.sin(ang)
        ru = (u * ca - v * sa) * freq
        rv = (u * sa + v * ca) * freq
        wave = (
            np.sin(ru * 2.1 + p1) * np.cos(rv * 1.9 + p2)
            + 0.5 * np.sin((ru + rv) * 1.7 + p3)
        )
        acc += wave * amp
        freq *= 2.07
        amp *= 0.52
    return acc


def load_image_rgba(path: Path, size: int):
    """Load an image via Blender and return linear-ready RGB float32 array (size, size, 3)."""
    if not path.exists():
        return None
    img = bpy.data.images.load(str(path), check_existing=False)
    w, h = img.size[0], img.size[1]
    px = np.array(img.pixels[:], dtype=np.float32).reshape(h, w, 4)[..., :3]
    bpy.data.images.remove(img)
    # Resample with nearest/bilinear indexing to target size
    yi = np.linspace(0, h - 1, size).astype(np.int32)
    xi = np.linspace(0, w - 1, size).astype(np.int32)
    return px[yi[:, None], xi[None, :]]


def make_packed_image(name: str, rgb_data: np.ndarray, colorspace: str = "sRGB"):
    h, w, _ = rgb_data.shape
    rgba = np.ones((h, w, 4), dtype=np.float32)
    rgba[..., :3] = np.clip(rgb_data, 0.0, 1.0)
    img = bpy.data.images.new(name, width=w, height=h, alpha=False)
    img.pixels.foreach_set(rgba.ravel())
    if colorspace != "sRGB":
        img.colorspace_settings.name = colorspace
    img.pack()
    return img


def height_to_normal_map(height: np.ndarray, strength: float = 2.2) -> np.ndarray:
    """Convert a 2D height field into a crisp tangent-space RGB normal map in [0..1]."""
    dx = (np.roll(height, -1, axis=1) - np.roll(height, 1, axis=1)) * strength
    dy = (np.roll(height, -1, axis=0) - np.roll(height, 1, axis=0)) * strength
    nx = -dx
    ny = -dy
    nz = np.ones_like(height, dtype=np.float32)
    inv_len = 1.0 / np.sqrt(nx * nx + ny * ny + nz * nz + 1e-8)
    out = np.empty((*height.shape, 3), dtype=np.float32)
    out[..., 0] = nx * inv_len * 0.5 + 0.5
    out[..., 1] = ny * inv_len * 0.5 + 0.5
    out[..., 2] = nz * inv_len * 0.5 + 0.5
    return out


def make_detail_maps(name: str, base_linear, kind: str):
    """Synthesize 128x128 organic PBR albedo + tangent-space normal map for arena props."""
    sz = 128
    y, x = np.mgrid[0:sz, 0:sz].astype(np.float32) / sz
    seed = sum((i + 1) * ord(ch) for i, ch in enumerate(name))
    u = x * math.tau
    v = y * math.tau
    n_broad = fbm2d(u, v, seed=seed, octaves=3)
    n_fine = fbm2d(u * 3.0, v * 3.0, seed=seed + 17, octaves=3)
    if kind == "wood":
        grain = np.sin(x * 38.0 + n_broad * 2.8) * 0.10 + n_fine * 0.05
        var = 1.0 + grain
        h_field = grain * 1.4
    elif kind == "bark":
        ridges = np.sin(x * 52.0 + n_broad * 4.5) * 0.16 + n_fine * 0.09
        var = 0.96 + ridges
        h_field = ridges * 2.1
    elif kind == "moss":
        tufts = n_broad * 0.16 + n_fine * 0.11
        var = 1.0 + tufts
        h_field = tufts * 1.6
    elif kind == "stone":
        cracks = n_broad * 0.13 + np.abs(n_fine) * 0.09
        var = 0.94 + cracks
        h_field = cracks * 2.2
    elif kind == "metal":
        brush = np.sin(y * 80.0 + n_broad * 1.4) * 0.04 + n_fine * 0.04
        var = 1.0 + brush
        h_field = brush * 0.9
    else:
        var = 1.0 + n_broad * 0.09 + n_fine * 0.05
        h_field = (n_broad + n_fine) * 0.6

    base = np.asarray(base_linear[:3], dtype=np.float32)
    rgb_lin = np.clip(base[None, None, :] * var[..., None], 0.0, 1.0)
    if kind == "moss":
        shift = np.clip(n_broad * 0.5 + 0.5, 0.0, 1.0)
        rgb_lin[..., 0] *= 0.86 + 0.28 * shift
        rgb_lin[..., 1] *= 0.92 + 0.18 * (1.0 - shift)
    elif kind == "wood":
        rgb_lin[..., 0] *= 1.04
        rgb_lin[..., 2] *= 0.90
    albedo_img = make_packed_image(f"Tex_{name}", linear_to_srgb(rgb_lin))
    normal_img = make_packed_image(f"Norm_{name}", height_to_normal_map(h_field, strength=1.8), colorspace="Non-Color")
    return albedo_img, normal_img


def ensure_box_uvs(ob):
    """Generate clean box-projected UVs on merged arena props so procedural textures wrap naturally."""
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
                uv = (co.x * 2.2, co.y * 2.2)
            elif nx >= ny:
                uv = (co.y * 2.2, co.z * 2.2)
            else:
                uv = (co.x * 2.2, co.z * 2.2)
            uv_layer.data[li].uv = uv


def upgrade_arena_materials(biome_idx: int):
    """Enhance Blender arena materials with procedural PBR textures + natural roughness + HDR accents."""
    for m in bpy.data.materials:
        if not m.use_nodes or not m.node_tree:
            continue
        nt = m.node_tree
        p = nt.nodes.get("Principled BSDF")
        if not p:
            continue
        n = m.name.lower()
        base = tuple(p.inputs["Base Color"].default_value[:3])
        kind = "generic"
        if any(k in n for k in ("bark", "log")):
            kind = "bark"
            p.inputs["Metallic"].default_value = 0.0
            p.inputs["Roughness"].default_value = 0.93
        elif any(k in n for k in ("wood", "trim", "end", "plank")):
            kind = "wood"
            p.inputs["Metallic"].default_value = 0.0
            p.inputs["Roughness"].default_value = 0.84
        elif any(k in n for k in ("moss", "needle", "earth", "trail")):
            kind = "moss"
            p.inputs["Metallic"].default_value = 0.0
            p.inputs["Roughness"].default_value = 0.95
        elif any(k in n for k in ("stone", "shale", "rock", "basalt", "concrete", "sand")):
            kind = "stone"
            p.inputs["Metallic"].default_value = 0.04
            p.inputs["Roughness"].default_value = 0.78 if "shale" in n else 0.88
        elif any(k in n for k in ("iron", "steel", "metal", "frame", "pipe", "tank", "rig", "dish", "hull", "strut", "bar", "roof")):
            kind = "metal"
            p.inputs["Metallic"].default_value = 0.68 if "roof" not in n else 0.42
            p.inputs["Roughness"].default_value = 0.36 if "roof" not in n else 0.52
        elif any(k in n for k in ("glass", "solar", "panel", "ice", "frost", "glacier", "crystal")):
            kind = "stone"
            p.inputs["Metallic"].default_value = 0.22 if "solar" in n else 0.06
            p.inputs["Roughness"].default_value = 0.16
            if "glass" in n and biome_idx == 0:
                # Warm cozy cabin lantern light inside Forest ranger hut windows
                p.inputs["Emission Color"].default_value = (1.0, 0.72, 0.34, 1.0)
                p.inputs["Emission Strength"].default_value = 1.45
            elif "glass" in n or "solar" in n:
                p.inputs["Emission Color"].default_value = (base[0] * 0.9, base[1] * 0.95, min(1.0, base[2] * 1.15), 1.0)
                p.inputs["Emission Strength"].default_value = 0.55
        elif any(k in n for k in ("glow", "lava", "magma", "ember", "vent", "beacon", "light", "lamp", "window", "warm", "signal", "core")):
            p.inputs["Emission Color"].default_value = (*base, 1.0)
            p.inputs["Emission Strength"].default_value = 2.6
            p.inputs["Roughness"].default_value = 0.25
            continue

        # Attach rich micro-detail albedo + normal map so Filament SSR/IBL/SSCT catch surface relief
        if not p.inputs["Base Color"].is_linked:
            albedo_img, normal_img = make_detail_maps(f"b{biome_idx}_{m.name}", base, kind)
            tex = nt.nodes.new("ShaderNodeTexImage")
            tex.image = albedo_img
            nt.links.new(tex.outputs["Color"], p.inputs["Base Color"])
            ntex = nt.nodes.new("ShaderNodeTexImage")
            ntex.image = normal_img
            nmap = nt.nodes.new("ShaderNodeNormalMap")
            nmap.inputs["Strength"].default_value = 0.65 if kind in ("bark", "stone") else 0.42
            nt.links.new(ntex.outputs["Color"], nmap.inputs["Color"])
            nt.links.new(nmap.outputs["Normal"], p.inputs["Normal"])


def normalize_vertical_pivot(ob):
    """Shift mesh vertices so bottom rests cleanly at Z = 0.0 (glTF Y = 0.0) without sinking into ground."""
    mesh = ob.data
    if not mesh.vertices:
        return
    min_z = min(v.co.z for v in mesh.vertices)
    if abs(min_z) > 1e-4:
        for v in mesh.vertices:
            v.co.z -= min_z
        mesh.update()


def ensure_triangulated(ob):
    """Triangulate mesh cleanly so Blender glTF exporter always writes valid MikkTSpace TANGENT attributes."""
    import bmesh
    mesh = ob.data
    bm = bmesh.new()
    bm.from_mesh(mesh)
    bmesh.ops.triangulate(bm, faces=bm.faces[:])
    bm.to_mesh(mesh)
    bm.free()
    mesh.update()


def export_selected_glb(path: Path, export_tangents: bool = True):
    res = bpy.ops.export_scene.gltf(
        filepath=str(path),
        export_format="GLB",
        use_selection=True,
        export_apply=True,
        export_texcoords=True,
        export_normals=True,
        export_tangents=export_tangents,
        export_materials="EXPORT",
        export_image_format="JPEG",
        export_jpeg_quality=84,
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
        upgrade_arena_materials(biome_idx)
        models = ns.get("models", {})
        if not models:
            for ob in list(bpy.data.objects):
                if ob.type == "MESH":
                    kit = ob.name.split("_", 1)[-1].lower()
                    models[kit] = ob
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
            print(f"Exported arena kit: {out_path.name} ({out_path.stat().st_size // 1024} KB)")


def terrain_sample(biome: int, x: float, z: float, bounds: float = ARENA_BOUNDS) -> float:
    """EXACT match of TerrainHeight.sample() in GameCore.kt."""
    if biome == 0:
        h = math.sin(x * 0.065) * math.cos(z * 0.065) * 0.55 + math.sin((x + z) * 0.035) * 0.25
    elif biome == 1:
        h = math.sin(x * 0.05) * math.cos(z * 0.05) * 0.45 + math.sin(x * 0.11 - z * 0.08) * 0.18
    elif biome == 2:
        h = math.sin(x * 0.075 + math.cos(z * 0.04)) * 0.65 + math.cos(z * 0.06) * 0.28
    elif biome == 3:
        h = math.sin(x * 0.055) * math.sin(z * 0.055) * 0.50 - 0.30 * math.cos((x - z) * 0.04)
    else:
        h = math.sin(x * 0.08) * math.cos(z * 0.075) * 0.85 + math.sin((x - z) * 0.045) * 0.45
    dist = max(abs(x), abs(z))
    if dist > bounds:
        extra = dist - bounds
        h += extra * extra * 0.0042
    return h


def surface_height_with_layout(biome: int, x: float, z: float, obstacles, bounds: float = ARENA_BOUNDS) -> float:
    """EXACT match of ArenaLayout.surfaceHeight() in GameCore.kt so every obstacle and character sits flush."""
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


def build_organic_ground_texture(biome: int, half: float, obstacles, base_tex_path: Path):
    """Generate a high-res 1024x1024 organic non-repeating terrain texture with baked obstacle contact AO."""
    sz = 1024
    coords = np.linspace(-half, half, sz, dtype=np.float32)
    wx, wz = np.meshgrid(coords, coords)  # (sz, sz) matching u=[0..1]->wx, v=[0..1]->wz

    # Tile real photo/material detail seamlessly (but break up tiling with macro fBM & biome features!)
    detail = load_image_rgba(base_tex_path, 256)
    if detail is not None:
        # Tile 8x8 across 1024x1024 using modular index with slight organic warp
        u_idx = ((np.arange(sz) * 2) % 256).astype(np.int32)
        v_idx = ((np.arange(sz) * 2) % 256).astype(np.int32)
        tile_srgb = detail[v_idx[:, None], u_idx[None, :]]
        tile_lin = srgb_to_linear(tile_srgb)
    else:
        tile_lin = np.full((sz, sz, 3), 0.35, dtype=np.float32)

    n1 = fbm2d(wx * 0.14, wz * 0.14, seed=101 + biome * 19, octaves=4)
    n2 = fbm2d(wx * 0.36, wz * 0.36, seed=313 + biome * 23, octaves=3)
    n3 = fbm2d(wx * 0.85, wz * 0.85, seed=701 + biome * 29, octaves=2)
    macro = np.clip(0.5 + 0.35 * n1 + 0.18 * n2, 0.0, 1.0)
    micro = np.clip(0.5 + 0.45 * n3, 0.0, 1.0)

    if biome == 0:
        # FOREST CROSSING: Deep natural moss, rich woodland loam, autumn pine needles, winding dirt footpath
        moss_col = np.array([0.14, 0.24, 0.11], dtype=np.float32)
        needle_col = np.array([0.22, 0.19, 0.11], dtype=np.float32)
        loam_col = np.array([0.11, 0.10, 0.07], dtype=np.float32)
        dirt_col = np.array([0.34, 0.25, 0.16], dtype=np.float32)
        pebble_col = np.array([0.42, 0.35, 0.25], dtype=np.float32)

        # Modulate photo texture luminance to preserve natural micro-detail without green plastic tint
        lum = (0.299 * tile_lin[..., 0] + 0.587 * tile_lin[..., 1] + 0.114 * tile_lin[..., 2])
        lum = np.clip(0.68 + 0.65 * lum, 0.45, 1.35)[..., None]

        # Organic mix of moss + pine needle beds + damp shaded loam
        col = moss_col * (1.0 - macro[..., None]) + needle_col * macro[..., None]
        loam_mask = np.clip((n2 - 0.15) * 1.4, 0.0, 0.65)[..., None]
        col = col * (1.0 - loam_mask) + loam_col * loam_mask

        # Natural meandering forest trails (main N-S trail + cross trail)
        trail_x = np.sin(wz * 0.095) * 3.2 + np.sin(wz * 0.038 + 0.9) * 1.9
        trail_w = 2.4 + 0.55 * np.sin(wz * 0.21 + n2)
        d_main = np.abs(wx - trail_x) / trail_w
        trail_z = np.cos(wx * 0.085) * 2.8 - 1.5
        d_cross = np.abs(wz - trail_z) / (2.0 + 0.4 * np.cos(wx * 0.19))
        d_trail = np.minimum(d_main, d_cross * 1.15)
        trail_mask = np.clip(1.0 - (d_trail - 0.55) / 0.65, 0.0, 1.0) ** 1.6
        dirt_mix = dirt_col * (0.78 + 0.35 * micro[..., None]) + pebble_col * (np.clip(n3 - 0.35, 0.0, 1.0)[..., None] * 0.5)
        col = col * (1.0 - trail_mask[..., None]) + dirt_mix * trail_mask[..., None]

        # Darken outer forest canopy edge smoothly (natural tree shade around 72m perimeter!)
        edge_r = np.maximum(np.abs(wx), np.abs(wz))
        canopy_shade = np.clip((edge_r - 58.0) / 22.0, 0.0, 1.0)
        col *= (1.0 - 0.45 * canopy_shade[..., None])
        col *= lum
    elif biome == 1:
        # CITY DEPOT: Weathered asphalt + concrete yard + worn tactical gold road markings
        asphalt = tile_lin * np.array([0.78, 0.82, 0.88], dtype=np.float32)
        grime = np.array([0.11, 0.12, 0.14], dtype=np.float32)
        col = asphalt * (0.82 + 0.30 * macro[..., None])
        stain = np.clip((n2 - 0.22) * 1.2, 0.0, 0.42)[..., None]
        col = col * (1.0 - stain) + grime * stain
        # Painted amber road dashes along X=0 and Z=0 (naturally worn!)
        stripe_col = np.array([0.82, 0.62, 0.22], dtype=np.float32)
        in_x_dash = (np.abs(wx) < 0.26) & (np.abs(wz) < 68.0) & (((wz + 80.0) % 3.6) < 1.8)
        in_z_dash = (np.abs(wz) < 0.26) & (np.abs(wx) < 68.0) & (np.abs(wx) > 2.6) & (((wx + 80.0) % 3.6) < 1.8)
        wear = np.clip(0.55 + 0.45 * micro, 0.25, 1.0)
        stripe_m = (in_x_dash | in_z_dash).astype(np.float32) * wear
        col = col * (1.0 - stripe_m[..., None]) + stripe_col * stripe_m[..., None]
    elif biome == 2:
        # SOLAR DESERT: Warm wind-rippled ochre dunes + terracotta ridges
        sand_a = tile_lin * np.array([0.96, 0.84, 0.66], dtype=np.float32)
        sand_b = np.array([0.52, 0.32, 0.16], dtype=np.float32)
        ripples = 0.5 + 0.5 * np.sin(wx * 1.4 + wz * 0.5 + n1 * 3.0)
        col = sand_a * (0.84 + 0.22 * ripples[..., None])
        col = col * (1.0 - 0.30 * macro[..., None]) + sand_b * (0.30 * macro[..., None])
    elif biome == 3:
        # GLACIER: Crisp snowdrifts + exposed translucent glacial blue ice
        snow = tile_lin * np.array([0.86, 0.93, 1.0], dtype=np.float32)
        ice = np.array([0.22, 0.48, 0.68], dtype=np.float32)
        ice_patch = np.clip((n1 - 0.12) * 1.6, 0.0, 0.72)[..., None]
        col = snow * (1.0 - ice_patch) + ice * ice_patch
    else:
        # VOLCANO: Charred dark basalt + warm ember ash + glowing fissures
        basalt = tile_lin * np.array([0.46, 0.40, 0.40], dtype=np.float32)
        ash = np.array([0.08, 0.06, 0.06], dtype=np.float32)
        col = basalt * (1.0 - 0.45 * macro[..., None]) + ash * (0.45 * macro[..., None])
        crack = np.clip(1.0 - np.abs(n2) * 8.5, 0.0, 1.0) * (np.hypot(wx, wz) > 8.0)
        ember = np.array([1.0, 0.32, 0.05], dtype=np.float32)
        col = col * (1.0 - crack[..., None] * 0.75) + ember * (crack[..., None] * 0.95)

    # Bake soft ambient occlusion & dirt wear rings right underneath EVERY arena obstacle!
    ao = np.ones((sz, sz), dtype=np.float32)
    for o in obstacles:
        rad = math.radians(o.get("yaw", 0.0))
        c, s = math.cos(rad), math.sin(rad)
        rx = wx - o["x"]
        rz = wz - o["z"]
        lx = c * rx - s * rz
        lz = s * rx + c * rz
        dx = np.maximum(0.0, np.abs(lx) - o["width"] * 0.48)
        dz = np.maximum(0.0, np.abs(lz) - o["depth"] * 0.48)
        dist = np.hypot(dx, dz)
        shade = 1.0 - 0.52 * np.exp(-dist * 1.15)
        ao = np.minimum(ao, shade)
    col *= ao[..., None]

    # Subtle natural boundary darkening outside playable 72m arena bounds
    outer = np.clip((np.maximum(np.abs(wx), np.abs(wz)) - 71.0) / 12.0, 0.0, 1.0)
    col *= (1.0 - 0.42 * outer[..., None])

    # Build paired PBR Roughness map (wet reflective puddles / glacial ice / lava gloss so SSR reflections pop!)
    # and Tangent-Space Normal map (512x512) for crisp directional sunlight relief!
    albedo_img = make_packed_image(f"GroundAlbedo_{biome}", linear_to_srgb(col))

    # Downsample 1024 -> 512 for lean Normal + Roughness maps
    n1_s = n1[::2, ::2]
    n2_s = n2[::2, ::2]
    n3_s = n3[::2, ::2]
    ao_s = ao[::2, ::2]
    tile_lum = (0.299 * tile_lin[::2, ::2, 0] + 0.587 * tile_lin[::2, ::2, 1] + 0.114 * tile_lin[::2, ::2, 2])

    if biome == 0:
        # Forest: damp mossy hollows & dew puddles reflect warm golden sky via SSR!
        wet = np.clip((-n1_s - 0.28) * 2.4, 0.0, 1.0) * np.clip((ao_s - 0.55) * 2.0, 0.0, 1.0)
        rough_map = np.clip(0.92 - 0.68 * wet + 0.08 * n3_s, 0.14, 0.96)
        height_map = (tile_lum * 0.55 + n2_s * 0.25 + n3_s * 0.20) * (1.0 - 0.85 * wet)
    elif biome == 1:
        # City Depot: rain-slick asphalt puddles reflect buildings, hero & HDR lasers via SSR!
        puddle = np.clip((-n1_s - 0.18) * 2.8, 0.0, 1.0)
        rough_map = np.clip(0.80 - 0.68 * puddle + 0.06 * n3_s, 0.08, 0.92)
        height_map = (tile_lum * 0.45 + n3_s * 0.18) * (1.0 - 0.92 * puddle)
    elif biome == 2:
        # Desert: matte wind-rippled dunes with glinting silica grains
        rough_map = np.clip(0.86 + 0.08 * n2_s - 0.12 * np.clip(n3_s, 0.0, 1.0), 0.52, 0.96)
        height_map = tile_lum * 0.40 + 0.35 * np.sin(wx[::2, ::2] * 1.4 + wz[::2, ::2] * 0.5 + n1_s * 3.0)
    elif biome == 3:
        # Glacier: mirror-like exposed glacial ice patches vs soft snowdrifts (stunning SSR reflections!)
        ice_mask = np.clip((n1_s - 0.06) * 2.2, 0.0, 1.0)
        rough_map = np.clip(0.76 - 0.64 * ice_mask + 0.06 * n3_s, 0.08, 0.88)
        height_map = (tile_lum * 0.35 + n2_s * 0.30) * (1.0 - 0.70 * ice_mask)
    else:
        # Volcano: glassy cooled obsidian flows + glowing fissures reflect HDR fire!
        obsidian = np.clip((-n1_s - 0.10) * 2.2, 0.0, 1.0)
        rough_map = np.clip(0.84 - 0.62 * obsidian + 0.08 * n3_s, 0.14, 0.94)
        height_map = tile_lum * 0.50 + n2_s * 0.35

    # glTF packs Metallic(B) + Roughness(G) + AO(R) automatically when feeding Roughness & Metallic
    rough_rgb = np.stack([ao_s, rough_map, np.zeros_like(rough_map)], axis=-1)
    rough_img = make_packed_image(f"GroundORM_{biome}", rough_rgb, colorspace="Non-Color")
    normal_img = make_packed_image(f"GroundNorm_{biome}", height_to_normal_map(height_map, strength=2.6), colorspace="Non-Color")
    return albedo_img, rough_img, normal_img


def make_pbr_mat(name, color, metallic=0.0, roughness=0.75, emission=None, emission_strength=0.0, alpha=1.0, packed_image=None, rough_image=None, normal_image=None):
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
        nmap.inputs["Strength"].default_value = 0.72
        nt.links.new(ntex.outputs["Color"], nmap.inputs["Color"])
        nt.links.new(nmap.outputs["Normal"], p.inputs["Normal"])
    return m


def build_grounds():
    specs = [
        (0, "Forest", ART_DIR / "art" / "forest-ground.jpg", 0.94),
        (1, "City", ART_DIR / "vendor" / "materials" / "road-asphalt.png", 0.84),
        (2, "Desert", ART_DIR / "vendor" / "materials" / "dune-sand.png", 0.91),
        (3, "Glacier", ART_DIR / "vendor" / "materials" / "snow-drift.png", 0.50),
        (4, "Volcano", ART_DIR / "vendor" / "materials" / "volcanic-stone.png", 0.86),
    ]
    for biome, folder, tex_path, rough in specs:
        clear_scene()
        layout_path = UNITY_ARENAS / folder / "layout.json"
        obstacles = json.loads(layout_path.read_text()).get("obstacles", []) if layout_path.exists() else []

        grid = 96
        half = 86.0
        verts = []
        faces = []
        uvs = []
        for j in range(grid + 1):
            for i in range(grid + 1):
                u = i / grid
                v = j / grid
                wx = (u - 0.5) * half * 2.0
                wz = (v - 0.5) * half * 2.0
                wy = surface_height_with_layout(biome, wx, wz, obstacles, ARENA_BOUNDS)
                # Blender (x, y, z) -> glTF (x, z, -y), so glTF (wx, wy, wz) == Blender (wx, -wz, wy)
                verts.append((wx, -wz, wy))
                uvs.append((u, v))
        for j in range(grid):
            for i in range(grid):
                a = j * (grid + 1) + i
                b = a + 1
                c = a + (grid + 1) + 1
                d = a + (grid + 1)
                # Counter-clockwise winding in Blender XY (since y = -wz) so normals point UP (+Z -> glTF +Y)!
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

        ground_img, rough_img, normal_img = build_organic_ground_texture(biome, half, obstacles, tex_path)
        mat = make_pbr_mat(
            f"GroundMat_{biome}", (1.0, 1.0, 1.0), metallic=0.04, roughness=rough,
            packed_image=ground_img, rough_image=rough_img, normal_image=normal_img,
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
        print(f"Exported organic ground: {out_path.name} ({out_path.stat().st_size // 1024} KB)")


def build_hub_pedestal():
    """Lit brushed-titanium tactical hangar platform + rear command-bay pillars for live 3D Hub."""
    clear_scene()
    base_m = make_pbr_mat("PedestalBase", (0.16, 0.20, 0.27), metallic=0.68, roughness=0.32)
    step_m = make_pbr_mat("PedestalStep", (0.11, 0.14, 0.20), metallic=0.58, roughness=0.38)
    trim_m = make_pbr_mat("PedestalTrim", (0.94, 0.72, 0.28), metallic=0.88, roughness=0.22, emission=(0.96, 0.74, 0.30), emission_strength=0.95)
    cyan_m = make_pbr_mat("HangarCyanStrip", (0.24, 0.85, 1.0), metallic=0.2, roughness=0.20, emission=(0.24, 0.86, 1.0), emission_strength=1.15)
    floor_m = make_pbr_mat("HangarFloor", (0.14, 0.17, 0.22), metallic=0.42, roughness=0.40)
    pillar_m = make_pbr_mat("HangarPillar", (0.18, 0.22, 0.29), metallic=0.60, roughness=0.36)

    # Upper hero dais
    bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=1.22, depth=0.12, location=(0, 0, -0.06))
    ped = bpy.context.object
    ped.data.materials.append(base_m)

    # Outer stepped platform
    bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=1.95, depth=0.10, location=(0, 0, -0.14))
    step = bpy.context.object
    step.data.materials.append(step_m)

    # Subtle gold rim around hero dais
    bpy.ops.mesh.primitive_torus_add(major_radius=1.24, minor_radius=0.022, major_segments=48, minor_segments=10, location=(0, 0, 0.004))
    rim = bpy.context.object
    rim.data.materials.append(trim_m)

    # Outer subtle cyan bay ring
    bpy.ops.mesh.primitive_torus_add(major_radius=1.97, minor_radius=0.018, major_segments=48, minor_segments=8, location=(0, 0, -0.085))
    crim = bpy.context.object
    crim.data.materials.append(cyan_m)

    # Lit hangar deck floor
    bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=10.5, depth=0.06, location=(0, 0, -0.22))
    fl = bpy.context.object
    fl.data.materials.append(floor_m)

    # Twin angled tactical hangar bay columns framing the rear horizon (Blender +Y == glTF -Z behind hero!)
    for sx in (-2.75, 2.75):
        bpy.ops.mesh.primitive_cube_add(size=1.0, location=(sx, 4.4, 1.55))
        col = bpy.context.object
        col.scale = (0.55, 0.70, 3.55)
        col.rotation_euler.z = math.radians(16 if sx < 0 else -16)
        col.data.materials.append(pillar_m)

        bpy.ops.mesh.primitive_cube_add(size=1.0, location=(sx * 0.90, 4.02, 1.65))
        strip = bpy.context.object
        strip.scale = (0.07, 0.06, 2.45)
        strip.data.materials.append(cyan_m)

    # Rear overhead gantry beam
    bpy.ops.mesh.primitive_cube_add(size=1.0, location=(0.0, 4.5, 3.25))
    beam = bpy.context.object
    beam.scale = (6.6, 0.55, 0.32)
    beam.data.materials.append(pillar_m)

    bpy.ops.object.select_all(action="SELECT")
    export_selected_glb(OUT_MODELS / "hub_pedestal.glb", export_tangents=False)
    print("Exported hub_pedestal.glb")


def build_vfx_and_pickups():
    # 1. XP Crystal (crisp faceted golden shard without overblown neon bloom)
    clear_scene()
    m = make_pbr_mat("XpCrystal", (1.0, 0.82, 0.24), metallic=0.45, roughness=0.22, emission=(1.0, 0.74, 0.18), emission_strength=1.15)
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=0.17, location=(0, 0, 0.34))
    ob = bpy.context.object
    ob.scale = (0.68, 0.68, 1.38)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "xp_crystal.glb", export_tangents=False)

    # 2. Fusion Cell
    clear_scene()
    core_m = make_pbr_mat("FusionCore", (0.28, 0.92, 1.0), metallic=0.15, roughness=0.14, emission=(0.24, 0.90, 1.0), emission_strength=1.9)
    ring_m = make_pbr_mat("FusionRing", (0.96, 0.76, 0.28), metallic=0.88, roughness=0.22, emission=(0.95, 0.70, 0.20), emission_strength=0.65)
    bpy.ops.mesh.primitive_uv_sphere_add(segments=16, ring_count=10, radius=0.19, location=(0, 0, 0.48))
    core = bpy.context.object
    core.data.materials.append(core_m)
    bpy.ops.mesh.primitive_torus_add(major_radius=0.32, minor_radius=0.042, major_segments=24, minor_segments=10, location=(0, 0, 0.48))
    ring = bpy.context.object
    ring.rotation_euler = (math.radians(55), math.radians(25), 0)
    ring.data.materials.append(ring_m)
    bpy.ops.object.select_all(action="SELECT")
    export_selected_glb(OUT_MODELS / "fusion_cell.glb", export_tangents=False)

    # 3. Hero tactical cyan ground ring (sleek & non-blinding)
    clear_scene()
    m = make_pbr_mat("HeroRing", (0.26, 0.88, 1.0), roughness=0.2, emission=(0.26, 0.88, 1.0), emission_strength=1.25, alpha=0.72)
    bpy.ops.mesh.primitive_torus_add(major_radius=0.78, minor_radius=0.028, major_segments=40, minor_segments=8, location=(0, 0, 0.04))
    ob = bpy.context.object
    ob.scale = (1.0, 1.0, 0.22)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "hero_ring.glb", export_tangents=False)

    # 4. VFX Shockwave Ring (slim, sharp tactical pulse instead of huge neon halo)
    clear_scene()
    m = make_pbr_mat("VfxRing", (1.0, 0.80, 0.34), roughness=0.18, emission=(1.0, 0.76, 0.26), emission_strength=1.35, alpha=0.72)
    bpy.ops.mesh.primitive_torus_add(major_radius=1.0, minor_radius=0.026, major_segments=36, minor_segments=8, location=(0, 0, 0.06))
    ob = bpy.context.object
    ob.scale = (1.0, 1.0, 0.22)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "vfx_ring.glb", export_tangents=False)

    # 5. Boss Crimson Danger Zone
    clear_scene()
    disc_m = make_pbr_mat("BossDisc", (0.95, 0.16, 0.16), roughness=0.4, emission=(0.95, 0.14, 0.14), emission_strength=1.1, alpha=0.28)
    rim_m = make_pbr_mat("BossRim", (1.0, 0.30, 0.22), roughness=0.2, emission=(1.0, 0.26, 0.18), emission_strength=1.8, alpha=0.85)
    bpy.ops.mesh.primitive_cylinder_add(vertices=36, radius=1.0, depth=0.02, location=(0, 0, 0.04))
    disc = bpy.context.object
    disc.data.materials.append(disc_m)
    bpy.ops.mesh.primitive_torus_add(major_radius=1.0, minor_radius=0.035, major_segments=36, minor_segments=8, location=(0, 0, 0.06))
    rim = bpy.context.object
    rim.scale = (1.0, 1.0, 0.28)
    rim.data.materials.append(rim_m)
    bpy.ops.object.select_all(action="SELECT")
    export_selected_glb(OUT_MODELS / "boss_zone.glb", export_tangents=False)

    # 6. Laser Tracer Beam (sharp focused tactical beam)
    clear_scene()
    m = make_pbr_mat("LaserBeam", (1.0, 0.92, 0.62), roughness=0.1, emission=(1.0, 0.84, 0.40), emission_strength=2.8)
    bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=0.036, depth=1.0, location=(0, 0, 0))
    ob = bpy.context.object
    ob.rotation_euler.x = math.radians(90)
    ob.data.materials.append(m)
    ob.select_set(True)
    export_selected_glb(OUT_MODELS / "vfx_beam.glb", export_tangents=False)

    print("Exported all VFX & pickup GLBs successfully.")


if __name__ == "__main__":
    build_all_arenas()
    build_grounds()
    build_hub_pedestal()
    build_vfx_and_pickups()
    print("ALL ORGANIC FILAMENT ASSETS READY.")
