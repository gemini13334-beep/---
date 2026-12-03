"""Render the original ONE MORE soundtrack loop, «Сигнал Веги»."""

import subprocess
from pathlib import Path

import numpy as np


RATE = 44_100
BEAT = 60 / 116
BAR = BEAT * 4
TAU = np.pi * 2
CHORDS = [(42, (54, 57, 61, 64)), (38, (50, 54, 57, 61)),
          (45, (52, 57, 61, 66)), (40, (52, 56, 59, 64))]


def hz(note):
    return 440 * 2 ** ((note - 69) / 12)


def render():
    rng = np.random.default_rng(116)
    mix = np.zeros((round(16 * BAR * RATE), 2), dtype=np.float64)

    def time(seconds):
        return np.arange(round(seconds * RATE)) / RATE

    def add(start, sound, pan=0.0, delay=0):
        indices = (round(start * RATE) + np.arange(len(sound))) % len(mix)
        mix[indices, 0] += sound * np.sqrt((1 - pan) / 2)
        mix[indices, 1] += sound * np.sqrt((1 + pan) / 2)
        if delay:
            echo = (indices + round(delay * RATE)) % len(mix)
            mix[echo, 0] += sound * (1 + pan) * 0.13
            mix[echo, 1] += sound * (1 - pan) * 0.13

    kick_time = time(0.35)
    kick_pitch = 50 * kick_time + 2.8 * (1 - np.exp(-33 * kick_time))
    kick = np.sin(TAU * kick_pitch) * np.exp(-kick_time * 15) * 0.46
    snare_time = time(0.2)
    snare_noise = np.diff(rng.normal(0, 0.18, len(snare_time) + 1))
    snare = (snare_noise + 0.27 * np.sin(TAU * 174 * snare_time)) * np.exp(-snare_time * 28) * 0.32
    hat_time = time(0.095)
    hat = np.diff(rng.normal(0, 0.14, len(hat_time) + 1)) * np.exp(-hat_time * 63)

    for bar in range(16):
        root, chord = CHORDS[bar % len(CHORDS)]
        start = bar * BAR
        pad_time = time(BAR + 0.21)
        pad_envelope = np.minimum(pad_time * 7, 1) * np.minimum((pad_time[-1] - pad_time) * 5, 1)
        duck = 1 - 0.26 * np.exp(-8 * (pad_time % BEAT))
        for voice, note in enumerate(chord):
            phase = TAU * hz(note) * pad_time
            pad = np.sin(phase + .36 * np.sin(TAU * .8 * pad_time)) + .22 * np.sin(phase * 2.003)
            add(start, pad * pad_envelope * duck * .072, (voice - 1.5) * .44)

        for beat in range(4):
            add(start + beat * BEAT, kick * (.84 if bar < 4 else 1))
            if beat % 2:
                add(start + beat * BEAT, snare, -0.12, BEAT / 2)
            bass_time = time(BEAT * .82)
            bass_phase = TAU * hz(root - 12) * bass_time
            bass = np.sin(bass_phase) + .27 * np.sin(bass_phase * 2 + .4)
            bass *= np.sin(np.pi * bass_time / bass_time[-1]) ** 1.4
            add(start + (beat + .12) * BEAT, bass * .27)

        for step in range(8):
            onset = start + step * BEAT / 2
            add(onset, hat * (.30 if step % 2 else .13), .38 if step % 2 else -.38)
            pluck_time = time(BEAT * .8)
            note = chord[(0, 2, 1, 3, 2, 0, 3, 1)[step]] + 12
            phase = TAU * hz(note) * pluck_time
            envelope = np.minimum(pluck_time * 120, 1) * np.exp(-pluck_time * 12)
            pluck = (np.sin(phase + .55 * np.sin(phase * 2)) + .20 * np.sin(phase * 3)) * envelope
            add(onset + .025, pluck * (.145 if bar >= 4 else .085), (-1) ** step * .50, BEAT * .75)

    limited = np.tanh(mix * 1.4)
    limited *= .84 / np.max(np.abs(limited))
    return np.asarray(limited * 32767, dtype="<i2")


if __name__ == "__main__":
    destination = Path(__file__).resolve().parents[1] / "assets/audio/vega-signal.ogg"
    destination.parent.mkdir(exist_ok=True, parents=True)
    subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-f", "s16le", "-ar",
                    str(RATE), "-ac", "2", "-i", "-", "-c:a", "libvorbis", "-q:a", "5",
                    str(destination)], input=render().tobytes(), check=True)
