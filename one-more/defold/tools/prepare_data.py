"""Copy the pinned ONE MORE input data and write Defold resource descriptors."""

import json
from math import exp, sin, tau
import random
import struct
import wave
from pathlib import Path
import shutil
from preview_layout import preview_layout

GAME = Path(__file__).resolve().parents[1]
PROJECT = GAME.parent
ASSETS = GAME / "assets"
MODELS = ASSETS / "models"
UPSTREAM = PROJECT / "unity" / "Assets" / "Resources" / "OneMore"
ASSETS.mkdir(exist_ok=True)
MODELS.mkdir(exist_ok=True)
for source, destination in (
    (UPSTREAM / "catalog.json", "catalog.json"),
    (GAME / "source/vega/02_FACE_FROM_APPROVED.jpg", "vega-face.jpg"),
    (GAME / "source/vega/01_APPROVED_HANGAR.jpg", "vega-hangar.jpg"),
    (PROJECT / "assets/vendor/fonts/Exo2-Variable.ttf", "Exo2.ttf"),
    (PROJECT / "assets/art/asphalt.jpg", "depot-asphalt.jpg"),
    (PROJECT / "assets/vendor/materials/concrete-color.jpg", "depot-concrete.jpg"),
    (PROJECT / "assets/audio/vega-signal.ogg", "vega-signal.ogg"),
):
    shutil.copyfile(source, ASSETS / destination)
(ASSETS / "depot-layout.json").write_text(json.dumps(preview_layout(UPSTREAM / "Arenas/City/layout.json")))


def descriptor(name, contents):
    (MODELS / name).write_text(contents + "\n")


def component(name, path):
    return 'components { id: ' + json.dumps(name) + ' component: ' + json.dumps(path) + ' }\n'


def embedded(name, kind, contents):
    return f'embedded_components {{ id: "{name}" type: "{kind}" data: {json.dumps(contents)} }}\n'


def camera(zoom, far):
    return f'aspect_ratio: 1.0\nfov: 0.7854\nnear_z: 0.3\nfar_z: {far}\nauto_aspect_ratio: 1\northographic_projection: 1\northographic_zoom: {zoom}\n'


def light(color, intensity):
    rgb = "".join(f"values {{ number: {channel} }}\n" for channel in color)
    return 'data { struct { fields { key: "color" value { list { '+ rgb + ' } } } ' + \
        f'fields {{ key: "intensity" value {{ number: {intensity} }} }} }} }}'


for name in ("vega", "depot", "scout", "armored", "boss", "shard", "shot", "flash", "crate"):
    path = f'/assets/models/{name}'
    body = f'mesh: "{path}.glb"\nmaterial: "/example/materials/directional_shadow_receiver.material"\n'
    body += 'textures: "/assets/depot-asphalt.jpg"\ntextures: "/assets/depot-concrete.jpg"\n'
    if name == "vega":
        body += f'skeleton: "{path}.glb"\nanimations: "{path}.glb"\ndefault_animation: "Idle"\n'
    descriptor(name + ".model", body)
    descriptor(name + ".go", component("model", path + ".model"))
    if name not in {"vega", "depot"}:
        descriptor(name + ".factory", f'prototype: "{path}.go"')

# Short native PCM sounds with a damped transient plus filtered noise. The
# separate music stream remains the existing Vega Signal recording.
for name, tone, duration, seed in (("rifle",118,.117,7),("impact",67,.152,13),("pickup",660,.17,31)):
    rng = random.Random(seed)
    frames = []
    smoothed = 0
    rate = 22050
    for n in range(round(duration*rate)):
        t = n/rate
        smoothed = smoothed*.66 + rng.uniform(-1,1)*.34
        envelope = min(1.,t/.0016) * exp(-t/(duration*.21))
        fundamental = sin(tau*t*tone*(1-.38*t/duration))
        body = fundamental*.51 + sin(tau*t*tone*2.08)*.17
        transient = smoothed*(.59 if name=="rifle" else .18)
        frames.append(struct.pack("<h", round((body+transient)*envelope*17800)))
    with wave.open(str(ASSETS / (name+".wav")), "wb") as sound:
        sound.setnchannels(1)
        sound.setsampwidth(2)
        sound.setframerate(rate)
        sound.writeframes(b"".join(frames))
    descriptor(name+".sound", f'sound: "/assets/{name}.wav"\nlooping: 0\ngain: 0.6')


main = component("arena", "/depot/depot.script") + component("music", "/depot/music.sound")
for sound in ("rifle", "impact", "pickup"):
    main += component(sound,f"/assets/models/{sound}.sound")
for name in ("scout", "armored", "boss", "shard", "shot", "flash", "crate"):
    main += component(name, f"/assets/models/{name}.factory")
for name, data in (
    ("arena", main),
    ("view", embedded("lens", "camera", camera(39, 160))),
    ("sun", embedded("light", "directional_light", light((1., .855, .62), .88)) +
            embedded("fill", "ambient_light", light((.62,.76,1.), .46)) +
            embedded("shadow", "camera", camera(15, 120))),
    ("ui", component("hud", "/ui/hud.gui")),
):
    descriptor(name + ("_control" if name in {"arena", "ui"} else "") + ".go", data)
