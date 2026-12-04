"""Depot Nine source layout with the preview's central loading yard populated."""

import json
from pathlib import Path


CENTRAL_YARD = (
    ("station", -9.4, -10.0, 5.2, 6.4, 3.75, -7),
    ("cargo", -7.7, -3.2, 2.7, 4.65, 2.2, -16),
    ("cargo", 7.6, 1.4, 2.8, 4.6, 2.35, 18),
    ("station", 10.1, -8.0, 6.1, 5.8, 3.9, 8),
    ("barrier", -5.8, -9.4, 3.0, .8, .91, 4),
    ("barrier", 5.1, -5.9, 2.6, .75, .85, -15),
)


def preview_layout(source: Path):
    layout = json.loads(source.read_text())
    artist_layout = Path(__file__).resolve().parents[1] / "source/arenas/City/layout.json"
    supplied = json.loads(artist_layout.read_text())
    if supplied["biome"] != layout["biome"]:
        raise ValueError("The supplied scene is not the city arena")
    layout["obstacles"] = supplied["obstacles"]
    for prop in CENTRAL_YARD:
        fields = ("kit", "x", "z", "width", "depth", "height", "yaw")
        layout["obstacles"].append(dict(zip(fields, prop)))
    return layout
