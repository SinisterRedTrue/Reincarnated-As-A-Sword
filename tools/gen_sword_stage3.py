"""Generates the Stage III sword, "Runic Intelligence": geo model, idle animation, albedo texture and glowmask.

Original design. Compared with Stage II:
  * a broader, darker blade of violet-sheened runic steel tapering in six steps;
  * five rune plates down the centre of the blade, each with its own glyph, that rise and ignite in sequence;
  * segmented channels: the mana channel is broken into short glowing segments along both sides of the runes;
  * a refined two-tier crossguard: long swept obsidian-and-gold blades toward the tip, short ones toward the pommel,
    and two gold prongs that hug the base of the blade;
  * stronger circulation: a larger core gem in a gold frame, and three shards orbiting the grip below the guard.
Bone names and the tip position match Stage I (see swordgen.py); rune_1..rune_5 and orbit are extra bones.
Run from the project root:  python tools/gen_sword_stage3.py
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from swordgen import Cube, box, centred, feather, mix, rnd, shade, build as write_model

NAME = "sword_stage3"
TEX_W, TEX_H = 128, 128
CORE_Z = 3.7
ORBIT_Z = 8.8

# ----------------------------------------------------------------------------------------------- geometry

SEGMENTS = [(0.0, -6.5, 7.0), (-6.5, -13.0, 6.6), (-13.0, -19.5, 6.1), (-19.5, -25.5, 5.5), (-25.5, -30.0, 4.8),
            (-30.0, -32.0, 4.2)]
CORE_T, EDGE_T, EDGE_W = 1.5, 0.7, 1.1
RUNE_Z = (-4.0, -9.4, -14.8, -20.2, -25.4)
RUNE_HALF_W, RUNE_LEN, RUNE_T = 1.1, 3.6, 0.82


def blade_cubes():
    cubes = []
    for z0, z1, w in SEGMENTS:
        half = w / 2
        cubes.append(box(-half + EDGE_W, half - EDGE_W, -CORE_T / 2, CORE_T / 2, z1, z0, "steel"))
        cubes.append(box(half - EDGE_W, half, -EDGE_T / 2, EDGE_T / 2, z1, z0, "edge"))
        cubes.append(box(-half, -half + EDGE_W, -EDGE_T / 2, EDGE_T / 2, z1, z0, "edge"))
    cubes.append(centred(0, 0, -32.1, 3.1, EDGE_T, 3.1, "edge", rotation=[0, 45, 0]))
    cubes.append(centred(0, 0, -31.7, 2.1, CORE_T, 2.1, "steel", rotation=[0, 45, 0]))
    cubes.append(box(-3.1, 3.1, -1.1, 1.1, 0.0, 2.0, "dark_steel"))  # ricasso
    return cubes


def channel_cubes():
    """Two short glowing segments per blade step on each side of the rune column."""
    cubes = []
    for z0, z1, w in SEGMENTS[:4]:
        outer = min(1.85, w / 2 - EDGE_W - 0.1)
        mid = (z0 + z1) / 2
        for a, b in ((z0 - 0.5, mid + 0.4), (mid - 0.4, z1 + 0.5)):
            for side in (+1, -1):
                lo, hi = (1.35, outer) if side > 0 else (-outer, -1.35)
                cubes.append(box(lo, hi, -0.8, 0.8, b, a, "glow"))
    return cubes


def rune_bone(i):
    z = RUNE_Z[i]
    return [box(-RUNE_HALF_W, RUNE_HALF_W, -RUNE_T, RUNE_T, z - RUNE_LEN / 2, z + RUNE_LEN / 2, f"rune{i}")]


def guard_cubes():
    cubes = [box(-5.0, 5.0, -1.7, 1.7, 2.0, 5.6, "obsidian")]
    # prongs hugging the blade base, pointing toward the tip
    for side in (+1, -1):
        x0, x1 = (3.55, 4.25) if side > 0 else (-4.25, -3.55)
        cubes.append(box(x0, x1, -0.9, 0.9, -2.6, 2.0, "gold"))
        cubes.append(centred(3.9 * side, 0, -2.6, 0.7, 1.4, 0.7, "gold", rotation=[0, 45, 0]))
    # gold frame around the core gem (square ring turned 45 degrees)
    r_out, r_in, ty = 3.3, 2.7, 2.0
    for lo, hi in (
            ([-r_out, -ty, CORE_Z - r_out], [r_out, ty, CORE_Z - r_in]),
            ([-r_out, -ty, CORE_Z + r_in], [r_out, ty, CORE_Z + r_out]),
            ([-r_out, -ty, CORE_Z - r_in], [-r_in, ty, CORE_Z + r_in]),
            ([r_in, -ty, CORE_Z - r_in], [r_out, ty, CORE_Z + r_in])):
        cubes.append(Cube(lo, hi, "gold", rotation=[0, 45, 0], pivot=[0, 0, CORE_Z]))
    return cubes


def wing_cubes(side):
    return [
        # upper tier, swept toward the tip
        feather(5.0, 2.4, 10.5, 2.2, -6, side, material="obsidian"),
        feather(5.0, 3.1, 9.0, 1.9, -22, side, material="gold", thickness=1.2),
        feather(5.0, 3.8, 7.4, 1.6, -38, side, material="obsidian"),
        feather(5.0, 4.5, 5.6, 1.3, -54, side, material="gold", thickness=1.2),
        # lower tier, toward the pommel
        feather(4.6, 2.4, 5.6, 1.5, 24, side, material="obsidian", thickness=1.2),
        feather(4.6, 3.0, 4.0, 1.2, 44, side, material="gold", thickness=1.0),
    ]


def gem_cubes():
    return [
        centred(0, 0, CORE_Z, 4.4, 4.8, 4.4, "gem", rotation=[0, 45, 0]),
        centred(0, 0, CORE_Z, 2.4, 5.1, 2.4, "gem_core", rotation=[0, 45, 0]),
    ]


def orbit_cubes():
    cubes = []
    for a in (90, 210, 330):
        x, y = 3.4 * math.cos(math.radians(a)), 3.4 * math.sin(math.radians(a))
        cubes.append(centred(x, y, ORBIT_Z, 0.9, 0.9, 1.8, "gem", rotation=[0, 0, a + 45]))
    return cubes


def grip_cubes():
    return [
        box(-1.4, 1.4, -1.4, 1.4, 5.6, 16.4, "leather"),
        box(-1.7, 1.7, -1.7, 1.7, 5.6, 6.6, "gold"),
        box(-1.6, 1.6, -1.6, 1.6, 10.7, 11.3, "obsidian"),
        box(-1.7, 1.7, -1.7, 1.7, 15.4, 16.4, "gold"),
    ]


def pommel_cubes():
    return [
        centred(0, 0, 18.3, 4.0, 4.0, 3.2, "obsidian", rotation=[0, 0, 45]),
        box(-1.9, 1.9, -1.9, 1.9, 16.7, 17.3, "gold"),
        centred(0, 0, 20.2, 2.0, 2.0, 1.4, "gem", rotation=[0, 0, 45]),
    ]


BONES = [
    ("root", None, [0, 0, 0], []),
    ("hover", "root", [0, 0, 0], []),
    ("sword", "hover", [0, 0, -7.6], []),
    ("blade", "sword", [0, 0, 0], blade_cubes()),
    ("fuller_glow", "blade", [0, 0, 0], channel_cubes()),
] + [(f"rune_{i + 1}", "blade", [0, 0, RUNE_Z[i]], rune_bone(i)) for i in range(len(RUNE_Z))] + [
    ("guard", "sword", [0, 0, CORE_Z], guard_cubes()),
    ("guard_wing_l", "guard", [5.0, 0, 3.4], wing_cubes(+1)),
    ("guard_wing_r", "guard", [-5.0, 0, 3.4], wing_cubes(-1)),
    ("core_gem", "guard", [0, 0, CORE_Z], gem_cubes()),
    ("grip", "sword", [0, 0, 11.0], grip_cubes()),
    ("orbit", "sword", [0, 0, ORBIT_Z], orbit_cubes()),
    ("pommel", "sword", [0, 0, 18.3], pommel_cubes()),
    ("fx_tip", "blade", [0, 0, -34.3], []),
    ("fx_core", "guard", [0, 0, CORE_Z], []),
    ("fx_edge_mid_l", "blade", [3.2, 0, -13.0], []),
    ("fx_edge_mid_r", "blade", [-3.2, 0, -13.0], []),
]

# ----------------------------------------------------------------------------------------------- materials

# 3x4 glyphs (x across the blade, rows from the hilt end toward the tip); '#' glows
GLYPHS = [
    ["#.#", ".#.", "###", ".#."],
    [".##", "#..", "###", "..#"],
    ["#.#", "###", "#.#", ".#."],
    ["##.", ".##", "#.#", "#.."],
    [".#.", "#.#", ".#.", "###"],
]
RUNE_GLOW = (226, 206, 255)
CHANNEL = (170, 146, 255)


def paint(material, face, s, t, px, py, w, h, seed):
    n = rnd(px, py, seed) - 0.5
    flat = face in ("up", "down")
    top = face == "up"
    glow = None
    if material in ("steel", "dark_steel") or material.startswith("rune"):
        sheen = 0.5 + 0.5 * math.sin((s * 0.7 + t * 0.5) * math.pi * 2.0)
        lo, hi = ((76, 78, 104), (146, 146, 180)) if material == "steel" else ((52, 50, 74), (92, 88, 122))
        c = mix(lo, hi, 0.3 + 0.45 * sheen)
        c = shade(c, 1.0 + n * 0.05 + (0.05 if top else 0.0))
        if material.startswith("rune") and flat and w >= 3 and h >= 4:
            glyph = GLYPHS[int(material[4:]) % len(GLYPHS)]
            gx, gy = min(2, int(s * 3)), min(3, int(t * 4))
            if glyph[gy][gx] == "#":
                c = (200, 176, 255)
                glow = RUNE_GLOW + (255,)
        elif material == "dark_steel" and flat and abs(s - 0.5) < 0.1:
            c = (150, 120, 240)
            glow = CHANNEL + (220,)
    elif material == "edge":
        c = mix((210, 214, 236), (248, 248, 255), 0.65 if flat else 0.92)
        if flat and (s > 0.72 or s < 0.28):
            c = mix(c, (255, 255, 255), 0.5)
        c = shade(c, 1.0 + n * 0.04)
    elif material == "obsidian":
        c = mix((34, 26, 50), (86, 70, 116), (1.0 - t) * 0.6 if not flat else 0.3 + 0.35 * (1.0 - abs(s - 0.5) * 2))
        if top:
            c = shade(c, 1.1)
        c = shade(c, 1.0 + n * 0.08)
        if w > 4 and h > 1 and abs(t - 0.5) < 0.5 / h:
            c = (196, 150, 60)  # gold inlay line
    elif material == "gold":
        c = mix((190, 144, 56), (242, 206, 112), (1.0 - t) * 0.6 if not flat else 0.35 + 0.3 * (1.0 - abs(s - 0.5) * 2))
        if top:
            c = shade(c, 1.08)
        c = shade(c, 1.0 + n * 0.07)
    elif material in ("gem", "gem_core"):
        d = math.hypot(s - 0.5, t - 0.5) * 2
        c = mix((226, 196, 255), (64, 26, 140), d)
        facet = abs(s - t) < 0.08 or abs(s + t - 1) < 0.08
        if facet:
            c = mix(c, (246, 232, 255), 0.6)
        if material == "gem_core":
            c = mix(c, (250, 240, 255), 0.45)
        if d < 0.7 or facet:
            g = mix((150, 100, 255), (240, 225, 255), 1 - d)
            glow = (int(g[0]), int(g[1]), int(g[2]), 255 if material == "gem_core" else 230)
    elif material == "glow":
        edge = abs(s - 0.5) * 2 if flat or face in ("north", "south") else 0.0
        c = mix((236, 226, 255), CHANNEL, edge)
        glow = (int(c[0]), int(c[1]), int(c[2]), 255)
    elif material == "leather":
        band = int((s * w * 0.8 + t * h) / 1.5) % 2
        c = (52, 36, 74) if band else (36, 24, 54)
        c = shade(c, 1.0 + n * 0.1)
    else:
        raise SystemExit("unknown material " + material)
    return c, glow


def idle():
    length = 6.0
    bones = {
        "sword": {"rotation": {"0.0": [0, 0, 0], "1.5": [0, 0, 3.0], "3.0": [0, 0, 0], "4.5": [0, 0, -3.0], "6.0": [0, 0, 0]}},
        "core_gem": {"scale": {"0.0": [1, 1, 1], "1.5": [1.1, 1.1, 1.1], "3.0": [1, 1, 1], "4.5": [1.1, 1.1, 1.1],
                               "6.0": [1, 1, 1]}},
        # circulation: the shards make one full turn around the grip per loop
        "orbit": {"rotation": {"0.0": [0, 0, 0], "6.0": [0, 0, 360]}},
        "guard_wing_l": {"rotation": {"0.0": [0, 0, 0], "3.0": [0, 2.5, 0], "6.0": [0, 0, 0]}},
        "guard_wing_r": {"rotation": {"0.0": [0, 0, 0], "3.0": [0, -2.5, 0], "6.0": [0, 0, 0]}},
    }
    # the runes rise and ignite one after another, hilt to tip
    for i in range(len(RUNE_Z)):
        t0 = 0.6 + i * 0.45
        bones[f"rune_{i + 1}"] = {"scale": {
            "0.0": [1, 1, 1], f"{t0:.2f}": [1, 1, 1], f"{t0 + 0.3:.2f}": [1.14, 1.5, 1.05], f"{t0 + 0.8:.2f}": [1, 1, 1],
            f"{length:.1f}": [1, 1, 1]}}
    return {"format_version": "1.8.0", "animations": {"idle_stage3": {"loop": True, "animation_length": length, "bones": bones}}}


def build():
    write_model(NAME, BONES, idle(), paint, TEX_W, TEX_H, borderless=("glow", "gem", "gem_core") + tuple(
        f"rune{i}" for i in range(len(RUNE_Z))))


if __name__ == "__main__":
    build()
