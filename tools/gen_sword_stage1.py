"""Generates the Stage I sword: GeckoLib geo model, animations, albedo texture and emissive glowmask.

Original design (not taken from any existing work): a tapered longsword with bevelled edges and a glowing fuller,
a gold guard whose wings fan forward like feathers around a blue core gem, a wrapped grip with gold rings, and a
diamond pommel with a small gem.

Axes (model space, 1 unit = 1/16 block before the renderer's scale):
  X = blade width, Y = blade thickness (the flat faces are +Y/-Y), Z = length, tip toward -Z.
The texture atlas is packed automatically: every cube face gets its own texel rectangle, painted by material, so
shading follows the real geometry. Re-run after editing; the renderer only depends on bone names.
Run from the project root:  python tools/gen_sword_stage1.py
"""
import json
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from pngutil import write_png

ASSETS = "src/main/resources/assets/intelligent_evolution"
NAME = "sword_stage1"
TEX_W, TEX_H = 128, 128

# ----------------------------------------------------------------------------------------------- geometry

class Cube:
    def __init__(self, lo, hi, material, rotation=None, pivot=None, inflate=0.0):
        self.lo, self.hi, self.material = lo, hi, material
        self.rotation, self.pivot, self.inflate = rotation, pivot, inflate

    def size(self):
        return [self.hi[i] - self.lo[i] for i in range(3)]


def box(x0, x1, y0, y1, z0, z1, material, **kw):
    return Cube([x0, y0, z0], [x1, y1, z1], material, **kw)


def centred(cx, cy, cz, sx, sy, sz, material, rotation=None):
    return Cube([cx - sx / 2, cy - sy / 2, cz - sz / 2], [cx + sx / 2, cy + sy / 2, cz + sz / 2], material,
                rotation=rotation, pivot=[cx, cy, cz] if rotation else None)


def blade_cubes():
    cubes = []
    # (z_from, z_to, full width): stepped taper toward the tip
    segments = [(0.0, -9.0, 6.0), (-9.0, -18.0, 5.6), (-18.0, -26.0, 5.1), (-26.0, -32.0, 4.6)]
    core_t, edge_t = 1.4, 0.8
    for z0, z1, w in segments:
        half = w / 2
        cubes.append(box(-half + 1, half - 1, -core_t / 2, core_t / 2, z1, z0, "steel"))
        cubes.append(box(half - 1, half, -edge_t / 2, edge_t / 2, z1, z0, "edge"))
        cubes.append(box(-half, -half + 1, -edge_t / 2, edge_t / 2, z1, z0, "edge"))
    # diamond point: square rotated 45 degrees in the blade plane, plus a thicker central ridge
    cubes.append(centred(0, 0, -32.0, 3.25, edge_t, 3.25, "edge", rotation=[0, 45, 0]))
    cubes.append(centred(0, 0, -31.6, 2.2, core_t, 2.2, "steel", rotation=[0, 45, 0]))
    # ricasso: thicker unsharpened base just in front of the guard
    cubes.append(box(-2.6, 2.6, -1.0, 1.0, 0.0, 2.2, "dark_steel"))
    return cubes


def fuller_cubes():
    return [box(-0.6, 0.6, -0.8, 0.8, -25.0, 0.5, "glow")]


def feather(root_x, root_z, length, width, angle, side, material="gold", thickness=1.4):
    """A guard feather starting at (root_x, root_z), pointing outward and swept `angle` degrees toward the pommel
    (negative angles sweep toward the tip). Sign checked visually: rising feathers read as raised wings."""
    if side > 0:
        lo = [root_x, -thickness / 2, root_z - width / 2]
        hi = [root_x + length, thickness / 2, root_z + width / 2]
    else:
        lo = [-root_x - length, -thickness / 2, root_z - width / 2]
        hi = [-root_x, thickness / 2, root_z + width / 2]
    return Cube(lo, hi, material, rotation=[0, angle * side, 0], pivot=[root_x * side, 0, root_z])


def wing_cubes(side):
    # three feathers rising toward the hilt like raised wings, plus a short darker quillon toward the blade
    return [
        feather(3.6, 3.0, 8.5, 2.2, -14, side),
        feather(3.6, 3.6, 7.0, 1.8, -34, side),
        feather(3.6, 4.2, 5.2, 1.5, -54, side),
        feather(3.4, 2.4, 4.4, 1.4, 16, side, material="gold_dark", thickness=1.2),
    ]


def guard_cubes():
    return [
        box(-4.0, 4.0, -1.5, 1.5, 2.2, 5.2, "gold"),          # cross block
        box(-3.0, 3.0, -1.8, 1.8, 1.4, 6.0, "gold_dark"),     # gem bezel
    ]


def gem_cubes():
    # faceted diamond seen on both flat faces, standing proud of the bezel
    return [
        centred(0, 0, 3.7, 3.4, 4.2, 3.4, "gem", rotation=[0, 45, 0]),
        centred(0, 0, 3.7, 1.8, 4.5, 1.8, "gem_core", rotation=[0, 45, 0]),
    ]


def grip_cubes():
    return [
        box(-1.35, 1.35, -1.35, 1.35, 5.2, 16.0, "leather"),
        box(-1.6, 1.6, -1.6, 1.6, 5.2, 6.2, "gold"),
        box(-1.6, 1.6, -1.6, 1.6, 15.0, 16.0, "gold"),
    ]


def pommel_cubes():
    return [
        centred(0, 0, 17.8, 3.4, 3.4, 3.0, "gold", rotation=[0, 0, 45]),
        centred(0, 0, 19.6, 1.6, 1.6, 1.2, "gem", rotation=[0, 0, 45]),
    ]


# bone name -> (parent, pivot, cubes)
BONES = [
    ("root", None, [0, 0, 0], []),
    ("hover", "root", [0, 0, 0], []),
    ("sword", "hover", [0, 0, -7.6], []),
    ("blade", "sword", [0, 0, 0], blade_cubes()),
    ("fuller_glow", "blade", [0, 0, 0], fuller_cubes()),
    ("guard", "sword", [0, 0, 3.7], guard_cubes()),
    ("guard_wing_l", "guard", [3.6, 0, 3.4], wing_cubes(+1)),
    ("guard_wing_r", "guard", [-3.6, 0, 3.4], wing_cubes(-1)),
    ("core_gem", "guard", [0, 0, 3.7], gem_cubes()),
    ("grip", "sword", [0, 0, 10.6], grip_cubes()),
    ("pommel", "sword", [0, 0, 17.8], pommel_cubes()),
    # empty marker bones: VFX and hit-sweep anchors
    ("fx_tip", "blade", [0, 0, -34.3], []),
    ("fx_core", "guard", [0, 0, 3.7], []),
    ("fx_edge_mid_l", "blade", [2.8, 0, -13.0], []),
    ("fx_edge_mid_r", "blade", [-2.8, 0, -13.0], []),
]

# ----------------------------------------------------------------------------------------------- atlas

FACES = ("north", "south", "east", "west", "up", "down")


def face_dims(size, face):
    sx, sy, sz = size
    return {"north": (sx, sy), "south": (sx, sy), "east": (sz, sy), "west": (sz, sy),
            "up": (sx, sz), "down": (sx, sz)}[face]


class Packer:
    def __init__(self, w, h):
        self.w, self.h, self.x, self.y, self.row = w, h, 0, 0, 0

    def place(self, w, h):
        if self.x + w > self.w:
            self.x, self.y, self.row = 0, self.y + self.row, 0
        if self.y + h > self.h:
            raise SystemExit(f"texture atlas {self.w}x{self.h} is full; enlarge TEX_W/TEX_H")
        pos = (self.x, self.y)
        self.x += w
        self.row = max(self.row, h)
        return pos


def rnd(*k):
    """Deterministic hash noise in [0, 1)."""
    h = 2166136261
    for v in k:
        h = ((h ^ (int(v) & 0xFFFFFFFF)) * 16777619) & 0xFFFFFFFF
    h ^= h >> 13
    h = (h * 1274126177) & 0xFFFFFFFF
    return (h & 0xFFFF) / 65536.0


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def shade(c, f):
    return tuple(max(0, min(255, v * f)) for v in c)


def paint(material, face, s, t, px, py, w, h, seed):
    """Returns (albedo_rgb, glow_rgba or None) for one texel. s,t in [0,1] across the face."""
    n = rnd(px, py, seed) - 0.5
    flat = face in ("up", "down")
    top = face == "up"
    glow = None
    if material == "steel":
        sheen = 0.5 + 0.5 * math.sin((s * 0.9 + t * 0.35) * math.pi * 2.0)
        c = mix((128, 138, 154), (186, 196, 210), 0.35 + 0.4 * sheen)
        c = shade(c, 1.0 + n * 0.06 + (0.05 if top else 0.0))
    elif material == "edge":
        c = mix((196, 206, 220), (240, 245, 252), 0.6 if flat else 0.9)
        if flat and (s > 0.7 or s < 0.3):
            c = mix(c, (252, 254, 255), 0.5)
        c = shade(c, 1.0 + n * 0.04)
    elif material == "dark_steel":
        c = shade((78, 84, 98), 1.0 + n * 0.08)
        if flat and abs(s - 0.5) < 0.12 and 0.2 < t < 0.8:
            c = (52, 140, 200)  # small engraved channel feeding the fuller
            glow = (70, 170, 240, 200)
    elif material in ("gold", "gold_dark"):
        base = (196, 150, 58) if material == "gold" else (156, 112, 40)
        hi = (236, 196, 98) if material == "gold" else (196, 150, 58)
        c = mix(base, hi, (1.0 - t) * 0.6 if not flat else 0.35 + 0.3 * (1.0 - abs(s - 0.5) * 2))
        if top:
            c = shade(c, 1.08)
        c = shade(c, 1.0 + n * 0.07)
        if (px + py) % 7 == 0 and material == "gold" and w > 3 and h > 3:
            c = shade(c, 0.86)  # faint engraving stipple
    elif material in ("gem", "gem_core"):
        d = math.hypot(s - 0.5, t - 0.5) * 2
        c = mix((120, 210, 255), (20, 58, 150), d)
        facet = abs(s - t) < 0.09 or abs(s + t - 1) < 0.09
        if facet:
            c = mix(c, (200, 240, 255), 0.55)
        if material == "gem_core":
            c = mix(c, (210, 245, 255), 0.4)
        if d < 0.55 or facet:
            g = mix((60, 150, 255), (180, 235, 255), 1 - d)
            glow = (int(g[0]), int(g[1]), int(g[2]), 255 if material == "gem_core" else 210)
    elif material == "glow":
        edge = abs(s - 0.5) * 2 if flat or face in ("north", "south") else 0.0
        c = mix((190, 240, 255), (80, 160, 235), edge)
        pulse = 0.85 + 0.15 * math.sin(t * math.pi * 6)
        glow = (int(c[0] * pulse), int(c[1] * pulse), int(c[2] * pulse), 255)
    elif material == "leather":
        band = int((s * w * 0.8 + t * h) / 1.5) % 2
        c = (62, 44, 52) if band else (44, 31, 38)
        c = shade(c, 1.0 + n * 0.1)
    else:
        raise SystemExit("unknown material " + material)
    return c, glow


def build():
    packer = Packer(TEX_W, TEX_H)
    albedo = [[(0, 0, 0, 0)] * TEX_W for _ in range(TEX_H)]
    glowmask = [[(0, 0, 0, 0)] * TEX_W for _ in range(TEX_H)]
    geo_bones = []
    seed = 0

    for name, parent, pivot, cubes in BONES:
        bone = {"name": name, "pivot": pivot}
        if parent:
            bone["parent"] = parent
        out_cubes = []
        for cube in cubes:
            size = cube.size()
            uv = {}
            for face in FACES:
                fw, fh = face_dims(size, face)
                tw, th = max(1, math.ceil(fw - 1e-6)), max(1, math.ceil(fh - 1e-6))
                u, v = packer.place(tw, th)
                seed += 1
                for y in range(th):
                    for x in range(tw):
                        s = (x + 0.5) / tw
                        t = (y + 0.5) / th
                        c, g = paint(cube.material, face, s, t, u + x, v + y, tw, th, seed)
                        border = (x == 0 or y == 0 or x == tw - 1 or y == th - 1) and tw >= 3 and th >= 3
                        if border and cube.material not in ("glow", "gem", "gem_core"):
                            c = shade(c, 0.8)
                        albedo[v + y][u + x] = (int(c[0]), int(c[1]), int(c[2]), 255)
                        if g:
                            glowmask[v + y][u + x] = g
                uv[face] = {"uv": [u, v], "uv_size": [tw, th]}
            entry = {"origin": [round(c, 4) for c in cube.lo], "size": [round(c, 4) for c in size], "uv": uv}
            if cube.rotation:
                entry["rotation"] = cube.rotation
                entry["pivot"] = cube.pivot
            out_cubes.append(entry)
        if out_cubes:
            bone["cubes"] = out_cubes
        geo_bones.append(bone)

    geo = {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry." + NAME, "texture_width": TEX_W, "texture_height": TEX_H,
                        "visible_bounds_width": 4, "visible_bounds_height": 4, "visible_bounds_offset": [0, 0, 0]},
        "bones": geo_bones}]}

    # Idle: slow roll sway of the whole sword and a breathing pulse in the core gem.
    # World-space bob and banking are procedural (SwordFormRenderer) so they stay upright whatever the pose.
    anim = {"format_version": "1.8.0", "animations": {"idle": {"loop": True, "animation_length": 4.0, "bones": {
        "sword": {"rotation": {
            "0.0": [0, 0, 0], "1.0": [0, 0, 2.5], "2.0": [0, 0, 0], "3.0": [0, 0, -2.5], "4.0": [0, 0, 0]}},
        "core_gem": {"scale": {
            "0.0": [1, 1, 1], "1.0": [1.06, 1.06, 1.06], "2.0": [1, 1, 1], "3.0": [1.06, 1.06, 1.06], "4.0": [1, 1, 1]}},
    }}}}

    for d in ("geo/entity", "animations/entity", "textures/entity"):
        os.makedirs(f"{ASSETS}/{d}", exist_ok=True)
    with open(f"{ASSETS}/geo/entity/{NAME}.geo.json", "w") as f:
        json.dump(geo, f, indent=1)
    with open(f"{ASSETS}/animations/entity/{NAME}.animation.json", "w") as f:
        json.dump(anim, f, indent=1)
    write_png(f"{ASSETS}/textures/entity/{NAME}.png", TEX_W, TEX_H, albedo)
    write_png(f"{ASSETS}/textures/entity/{NAME}_glowmask.png", TEX_W, TEX_H, glowmask)
    used = packer.y + packer.row
    print(f"wrote {NAME}: {sum(len(b[3]) for b in BONES)} cubes, atlas rows used {used}/{TEX_H}")


if __name__ == "__main__":
    build()
