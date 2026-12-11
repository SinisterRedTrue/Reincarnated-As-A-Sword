"""Generates the Stage II sword, "Mana-Infused Blade": geo model, idle animation, albedo texture and glowmask.

Original design. Compared with Stage I:
  * the blade tapers in six finer steps with a slimmer edge and a bright silver-blue steel;
  * illuminated channels: a glowing central channel with vein-like branches angled toward the tip on both faces;
  * a pronounced core: a larger gem framed by a diamond ring that stands proud of the blade base;
  * a silver guard with longer, more swept feathers, a deep-blue enamel inner feather and small side gems;
  * a blue-wrapped grip with three silver rings, and a larger gem pommel.
Bone names and the tip position match Stage I (see swordgen.py).
Run from the project root:  python tools/gen_sword_stage2.py
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from swordgen import Cube, box, centred, feather, mix, rnd, shade, build as write_model

NAME = "sword_stage2"
TEX_W, TEX_H = 128, 128
CORE_Z = 3.7

# ----------------------------------------------------------------------------------------------- geometry

SEGMENTS = [(0.0, -6.0, 6.6), (-6.0, -12.0, 6.3), (-12.0, -18.0, 5.9), (-18.0, -24.0, 5.4), (-24.0, -29.0, 4.9),
            (-29.0, -32.0, 4.3)]
CORE_T, EDGE_T, EDGE_W = 1.4, 0.7, 1.0


def half_width_at(z):
    for z0, z1, w in SEGMENTS:
        if z1 <= z <= z0:
            return w / 2
    return SEGMENTS[-1][2] / 2


def blade_cubes():
    cubes = []
    for z0, z1, w in SEGMENTS:
        half = w / 2
        cubes.append(box(-half + EDGE_W, half - EDGE_W, -CORE_T / 2, CORE_T / 2, z1, z0, "steel"))
        cubes.append(box(half - EDGE_W, half, -EDGE_T / 2, EDGE_T / 2, z1, z0, "edge"))
        cubes.append(box(-half, -half + EDGE_W, -EDGE_T / 2, EDGE_T / 2, z1, z0, "edge"))
    # raised spine either side of the channel, giving the flat a ridge line
    cubes.append(box(-1.05, -0.45, -0.85, 0.85, -29.0, 0.0, "steel_hi"))
    cubes.append(box(0.45, 1.05, -0.85, 0.85, -29.0, 0.0, "steel_hi"))
    cubes.append(centred(0, 0, -32.1, 3.1, EDGE_T, 3.1, "edge", rotation=[0, 45, 0]))
    cubes.append(centred(0, 0, -31.7, 2.1, CORE_T, 2.1, "steel", rotation=[0, 45, 0]))
    cubes.append(box(-2.9, 2.9, -1.05, 1.05, 0.0, 2.0, "dark_steel"))  # ricasso
    return cubes


def channel_cubes():
    cubes = [box(-0.45, 0.45, -0.9, 0.9, -28.5, 0.5, "glow")]
    # vein branches: from the centre line outward, swept toward the tip, standing just proud of the steel
    angle = 40
    for z in (-4.5, -10.5, -16.5, -22.5):
        reach = (half_width_at(z) - EDGE_W - 0.15) / math.cos(math.radians(angle))
        for side in (+1, -1):
            lo = [0.0, -0.78, z - 0.25] if side > 0 else [-reach, -0.78, z - 0.25]
            hi = [reach, 0.78, z + 0.25] if side > 0 else [0.0, 0.78, z + 0.25]
            cubes.append(Cube(lo, hi, "glow", rotation=[0, -angle * side, 0], pivot=[0, 0, z]))
    return cubes


def guard_cubes():
    cubes = [box(-4.6, 4.6, -1.6, 1.6, 2.0, 5.4, "silver")]
    # side gems at the ends of the cross block
    for side in (+1, -1):
        cubes.append(centred(4.7 * side, 0, CORE_Z, 1.1, 2.0, 1.1, "gem", rotation=[0, 45, 0]))
    # diamond ring framing the core gem (a square ring turned 45 degrees about the gem)
    r_out, r_in, ty = 2.9, 2.3, 1.95
    pivot = [0, 0, CORE_Z]
    for lo, hi in (
            ([-r_out, -ty, CORE_Z - r_out], [r_out, ty, CORE_Z - r_in]),
            ([-r_out, -ty, CORE_Z + r_in], [r_out, ty, CORE_Z + r_out]),
            ([-r_out, -ty, CORE_Z - r_in], [-r_in, ty, CORE_Z + r_in]),
            ([r_in, -ty, CORE_Z - r_in], [r_out, ty, CORE_Z + r_in])):
        cubes.append(Cube(lo, hi, "silver_dark", rotation=[0, 45, 0], pivot=pivot))
    return cubes


def wing_cubes(side):
    return [
        feather(4.4, 2.6, 9.5, 2.4, -10, side, material="silver"),
        feather(4.4, 3.3, 8.0, 2.0, -28, side, material="silver"),
        feather(4.4, 4.0, 6.4, 1.7, -46, side, material="silver"),
        feather(4.2, 4.6, 4.8, 1.4, -64, side, material="enamel", thickness=1.2),
        feather(4.0, 2.2, 4.8, 1.4, 20, side, material="silver_dark", thickness=1.2),
    ]


def gem_cubes():
    return [
        centred(0, 0, CORE_Z, 4.0, 4.6, 4.0, "gem", rotation=[0, 45, 0]),
        centred(0, 0, CORE_Z, 2.2, 4.9, 2.2, "gem_core", rotation=[0, 45, 0]),
    ]


def grip_cubes():
    return [
        box(-1.4, 1.4, -1.4, 1.4, 5.4, 16.2, "leather"),
        box(-1.65, 1.65, -1.65, 1.65, 5.4, 6.4, "silver"),
        box(-1.6, 1.6, -1.6, 1.6, 10.5, 11.1, "silver_dark"),
        box(-1.65, 1.65, -1.65, 1.65, 15.2, 16.2, "silver"),
    ]


def pommel_cubes():
    return [
        centred(0, 0, 18.1, 3.8, 3.8, 3.2, "silver", rotation=[0, 0, 45]),
        centred(0, 0, 20.0, 1.9, 1.9, 1.4, "gem", rotation=[0, 0, 45]),
    ]


BONES = [
    ("root", None, [0, 0, 0], []),
    ("hover", "root", [0, 0, 0], []),
    ("sword", "hover", [0, 0, -7.6], []),
    ("blade", "sword", [0, 0, 0], blade_cubes()),
    ("fuller_glow", "blade", [0, 0, 0], channel_cubes()),
    ("guard", "sword", [0, 0, CORE_Z], guard_cubes()),
    ("guard_wing_l", "guard", [4.4, 0, 3.4], wing_cubes(+1)),
    ("guard_wing_r", "guard", [-4.4, 0, 3.4], wing_cubes(-1)),
    ("core_gem", "guard", [0, 0, CORE_Z], gem_cubes()),
    ("grip", "sword", [0, 0, 10.8], grip_cubes()),
    ("pommel", "sword", [0, 0, 18.1], pommel_cubes()),
    ("fx_tip", "blade", [0, 0, -34.3], []),
    ("fx_core", "guard", [0, 0, CORE_Z], []),
    ("fx_edge_mid_l", "blade", [3.0, 0, -13.0], []),
    ("fx_edge_mid_r", "blade", [-3.0, 0, -13.0], []),
]

# ----------------------------------------------------------------------------------------------- materials

CHANNEL = (96, 224, 255)


def paint(material, face, s, t, px, py, w, h, seed):
    n = rnd(px, py, seed) - 0.5
    flat = face in ("up", "down")
    top = face == "up"
    glow = None
    if material in ("steel", "steel_hi"):
        sheen = 0.5 + 0.5 * math.sin((s * 0.8 + t * 0.4) * math.pi * 2.0)
        lo, hi = ((140, 156, 178), (204, 216, 232)) if material == "steel" else ((176, 190, 210), (230, 238, 248))
        c = mix(lo, hi, 0.35 + 0.45 * sheen)
        c = shade(c, 1.0 + n * 0.05 + (0.05 if top else 0.0))
    elif material == "edge":
        c = mix((206, 216, 232), (246, 250, 255), 0.65 if flat else 0.92)
        if flat and (s > 0.72 or s < 0.28):
            c = mix(c, (255, 255, 255), 0.5)
        c = shade(c, 1.0 + n * 0.04)
    elif material == "dark_steel":
        c = shade((72, 82, 104), 1.0 + n * 0.08)
        if flat and (abs(s - 0.5) < 0.1 or (abs(t - 0.5) < 0.12 and 0.2 < s < 0.8)):
            c = (60, 170, 220)  # cross-shaped channel feeding the central one
            glow = CHANNEL + (210,)
    elif material in ("silver", "silver_dark"):
        base = (176, 186, 204) if material == "silver" else (120, 130, 152)
        hi = (236, 242, 252) if material == "silver" else (172, 182, 202)
        c = mix(base, hi, (1.0 - t) * 0.6 if not flat else 0.35 + 0.3 * (1.0 - abs(s - 0.5) * 2))
        if top:
            c = shade(c, 1.06)
        c = shade(c, 1.0 + n * 0.06)
        # thin gold inlay line along the length of larger faces
        if material == "silver" and w > 4 and h > 1 and abs(t - 0.5) < 0.5 / h:
            c = (214, 176, 84)
    elif material == "enamel":
        c = mix((30, 60, 150), (70, 120, 220), 1.0 - t)
        if s < 0.15 or s > 0.85:
            c = (214, 176, 84)  # gold rim
        c = shade(c, 1.0 + n * 0.06)
    elif material in ("gem", "gem_core"):
        d = math.hypot(s - 0.5, t - 0.5) * 2
        c = mix((130, 225, 255), (16, 66, 160), d)
        facet = abs(s - t) < 0.08 or abs(s + t - 1) < 0.08
        if facet:
            c = mix(c, (210, 245, 255), 0.6)
        if material == "gem_core":
            c = mix(c, (220, 250, 255), 0.45)
        if d < 0.65 or facet:
            g = mix((70, 180, 255), (200, 245, 255), 1 - d)
            glow = (int(g[0]), int(g[1]), int(g[2]), 255 if material == "gem_core" else 225)
    elif material == "glow":
        edge = abs(s - 0.5) * 2 if flat or face in ("north", "south") else 0.0
        c = mix((210, 250, 255), CHANNEL, edge)
        pulse = 0.82 + 0.18 * math.sin(t * math.pi * 8)
        glow = (int(c[0] * pulse), int(c[1] * pulse), int(c[2] * pulse), 255)
    elif material == "leather":
        band = int((s * w * 0.8 + t * h) / 1.5) % 2
        c = (36, 48, 86) if band else (24, 32, 62)
        c = shade(c, 1.0 + n * 0.1)
    else:
        raise SystemExit("unknown material " + material)
    return c, glow


def build():
    # Idle: slower, wider roll sway than Stage I; the core gem breathes and the channels swell with it.
    anim = {"format_version": "1.8.0", "animations": {"idle_stage2": {"loop": True, "animation_length": 4.0, "bones": {
        "sword": {"rotation": {
            "0.0": [0, 0, 0], "1.0": [0, 0, 3.0], "2.0": [0, 0, 0], "3.0": [0, 0, -3.0], "4.0": [0, 0, 0]}},
        "core_gem": {"scale": {
            "0.0": [1, 1, 1], "1.0": [1.09, 1.09, 1.09], "2.0": [1, 1, 1], "3.0": [1.09, 1.09, 1.09], "4.0": [1, 1, 1]}},
        "fuller_glow": {"scale": {
            "0.0": [1, 1, 1], "1.0": [1.06, 1.04, 1], "2.0": [1, 1, 1], "3.0": [1.06, 1.04, 1], "4.0": [1, 1, 1]}},
    }}}}
    write_model(NAME, BONES, anim, paint, TEX_W, TEX_H)


if __name__ == "__main__":
    build()
