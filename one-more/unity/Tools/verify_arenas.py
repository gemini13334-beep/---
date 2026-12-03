"""Run under Blender to verify the per-biome Unity FBX/JSON pairing."""
import json
from pathlib import Path
import bpy
from mathutils import Vector

paths = Path(__file__).resolve().parents[1] / 'Assets/Resources/OneMore/Arenas'
for index, biome in enumerate(('Forest', 'City', 'Desert', 'Glacier', 'Volcano')):
    folder = paths / biome
    layout = json.loads((folder / 'layout.json').read_text())
    assert layout['biome'] == index
    kits = {obj['kit'] for obj in layout['obstacles']}
    assert kits == {p.stem for p in folder.glob('*.fbx')}, biome
    assert 18 <= len(layout['obstacles']) <= 24, biome
    for kit in sorted(kits):
        bpy.ops.object.select_all(action='SELECT')
        bpy.ops.object.delete(use_global=False)
        bpy.ops.import_scene.fbx(filepath=str(folder / (kit + '.fbx')))
        meshes = [obj for obj in bpy.context.scene.objects if obj.type == 'MESH']
        assert len(meshes) == 1, (biome, kit, len(meshes))
        mesh = meshes[0]
        assert len(mesh.data.materials) >= 3, (biome, kit, 'missing material slots')
        mesh.data.calc_loop_triangles()
        tris = len(mesh.data.loop_triangles)
        assert 16 <= tris <= 4000, (biome, kit, tris)
        points = [mesh.matrix_world @ Vector(corner) for corner in mesh.bound_box]
        extents = [max(p[c] for p in points) - min(p[c] for p in points) for c in range(3)]
        assert all(.75 <= value <= 1.25 for value in extents), (biome, kit, extents)
        print(f'PASS {biome}/{kit}: {tris} triangles; {len(mesh.data.materials)} materials')
print('PASS: all five arenas reference complete Blender asset sets')
