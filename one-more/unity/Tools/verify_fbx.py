"""Reimport each operator FBX and check its skinned mesh and animation take names."""

import sys
from pathlib import Path

import bpy


models = Path(sys.argv[sys.argv.index("--") + 1])
clips = {"Idle", "Walk", "Run", "Fire", "Hit", "Fall"}
for name in ("vega", "fox", "amber", "north"):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    if bpy.ops.import_scene.fbx(filepath=str(models / (name + ".fbx"))) != {"FINISHED"}:
        raise RuntimeError(f"FBX import failed for {name}")
    actions = {action.name.rsplit("|", 1)[-1] for action in bpy.data.actions}
    if not any(item.type == "ARMATURE" for item in bpy.context.scene.objects):
        raise RuntimeError(f"Missing skeleton for {name}")
    if not any(any(mod.type == "ARMATURE" for mod in item.modifiers) for item in bpy.context.scene.objects):
        raise RuntimeError(f"Missing skin weights for {name}")
    missing = clips - actions
    if missing:
        raise RuntimeError(f"Missing animation takes for {name}: {sorted(missing)}")
    print(f"PASS {name}: {', '.join(sorted(clips))}")
