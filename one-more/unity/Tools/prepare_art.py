"""Transfer ONE MORE's own generated Blender files and packaged game art."""

import argparse
import shutil
from array import array
from pathlib import Path

import bpy


PORT = Path(__file__).resolve().parents[1]
SOURCE = PORT.parent
RESOURCE = PORT / "Assets/Resources/OneMore"
GROUND = [
    "art/forest-ground.jpg", "vendor/materials/road-asphalt.png",
    "vendor/materials/dune-sand.png", "vendor/materials/snow-drift.png",
    "vendor/materials/volcanic-stone.png",
]


def export_models(models, resource):
    models = sorted(models.glob("*.blend"))
    if len(models) != 32:
        raise RuntimeError(f"Expected 32 original ONE MORE Blender scenes, got {len(models)}")
    destination = resource / "Models"
    destination.mkdir(parents=True, exist_ok=True)
    for model in models:
        bpy.ops.wm.open_mainfile(filepath=str(model), load_ui=False, use_scripts=False)
        if not any(item.type == "MESH" for item in bpy.context.scene.objects):
            raise RuntimeError(f"No mesh in {model.name}")
        for item in bpy.context.scene.objects:
            if item.animation_data and item.animation_data.nla_tracks:
                item.animation_data.action = None
                for track in item.animation_data.nla_tracks:
                    track.mute = False
        fbx = destination / (model.stem + ".fbx")
        status = bpy.ops.export_scene.fbx(filepath=str(fbx), object_types={"ARMATURE", "MESH", "EMPTY"},
                                          path_mode="COPY", embed_textures=True, add_leaf_bones=False,
                                          bake_anim_use_nla_strips=True, bake_anim_use_all_actions=False,
                                          axis_forward="-Z", axis_up="Y")
        if status != {"FINISHED"} or fbx.stat().st_size == 0:
            raise RuntimeError(f"FBX export failed for {model.name}")
    print(f"Exported {len(models)} ONE MORE FBX models to {destination}")


def copy_art(resource):
    destination = resource / "Imported"
    destination.mkdir(parents=True, exist_ok=True)
    for index, name in enumerate(GROUND):
        source = SOURCE / "assets" / name
        shutil.copyfile(source, destination / f"ground-{index}{source.suffix}")
    for name in ("audio/vega-signal.ogg", "vendor/fonts/Exo2-Variable.ttf"):
        source = SOURCE / "assets" / name
        shutil.copyfile(source, destination / source.name.replace("-Variable", ""))
    for group in ("portraits", "hud"):
        folder = destination / group
        folder.mkdir(exist_ok=True)
        for source in (SOURCE / "assets" / group).iterdir():
            if source.suffix == ".png":
                shutil.copyfile(source, folder / source.name)
            elif source.suffix == ".webp":
                original = bpy.data.images.load(str(source))
                width, height = original.size
                pixels = array("f", [0.0]) * (width * height * 4)
                original.pixels.foreach_get(pixels)
                image = bpy.data.images.new(source.stem, width=width, height=height, alpha=True)
                image.colorspace_settings.name = original.colorspace_settings.name
                image.pixels.foreach_set(pixels)
                image.file_format = "PNG"
                output = folder / (source.stem + ".png")
                image.save(filepath=str(output))
                with output.open("rb") as converted:
                    if converted.read(8) != b"\x89PNG\r\n\x1a\n":
                        raise RuntimeError(f"PNG export failed for {source.name}")
                bpy.data.images.remove(original)
                bpy.data.images.remove(image)
    print(f"Copied terrain, audio, HUD art and portraits to {destination}")


if __name__ == "__main__":
    import sys

    parser = argparse.ArgumentParser()
    parser.add_argument("--models", type=Path, default=SOURCE / "assets/models")
    parser.add_argument("--resource", type=Path, default=RESOURCE)
    arguments = parser.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else [])
    export_models(arguments.models, arguments.resource)
    copy_art(arguments.resource)
