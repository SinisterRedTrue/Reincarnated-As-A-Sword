"""Original 128x128 VFX sprite sheet (4x4 frames of 32x32), white/grey with alpha; tinted in game by vertex colour.

Frames: 0 soft glow dot, 1 four-point star flash, 2 ember, 3 thin ring,
        4-7 smoke puffs, 8-11 wind wisps, 12 dust clump, 13 shard, 14 spark cross, 15 soft square (debug).
"""
import math
import os
import random

from pngutil import write_png

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "intelligent_evolution",
                   "textures", "vfx", "sprites.png")
CELL, GRID = 32, 4
W = H = CELL * GRID
img = [[(0, 0, 0, 0) for _ in range(W)] for _ in range(H)]


def value_noise(seed):
    rnd = random.Random(seed)
    grid = [[rnd.random() for _ in range(9)] for _ in range(9)]

    def sample(x, y):  # x, y in 0..1
        gx, gy = x * 8, y * 8
        ix, iy = int(gx), int(gy)
        fx, fy = gx - ix, gy - iy
        fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
        a, b = grid[iy][ix], grid[iy][ix + 1]
        c, d = grid[iy + 1][ix], grid[iy + 1][ix + 1]
        return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy
    return sample


def put(frame, fn):
    ox, oy = (frame % GRID) * CELL, (frame // GRID) * CELL
    for y in range(CELL):
        for x in range(CELL):
            u, v = (x + 0.5) / CELL, (y + 0.5) / CELL
            lum, a = fn(u * 2 - 1, v * 2 - 1, u, v)
            a = max(0.0, min(1.0, a))
            lum = max(0.0, min(1.0, lum))
            g = int(lum * 255)
            img[oy + y][ox + x] = (g, g, g, int(a * 255))


def glow(x, y, u, v):
    r = math.hypot(x, y)
    return 1.0, max(0.0, 1 - r) ** 2.2


def star(x, y, u, v):
    r = math.hypot(x, y)
    rays = max(0.0, 1 - abs(x) * 9) * max(0.0, 1 - abs(y)) + max(0.0, 1 - abs(y) * 9) * max(0.0, 1 - abs(x))
    core = max(0.0, 1 - r * 2.2) ** 2
    return 1.0, min(1.0, rays * 0.9 + core)


def ember(x, y, u, v):
    n = value_noise(7)(u, v)
    r = math.hypot(x, y)
    return 1.0, max(0.0, 1 - r * 1.6) ** 1.5 * (0.7 + 0.3 * n)


def ring(x, y, u, v):
    r = math.hypot(x, y)
    return 1.0, max(0.0, 1 - abs(r - 0.78) * 9)


def smoke(seed):
    n = value_noise(seed)

    def fn(x, y, u, v):
        r = math.hypot(x, y)
        d = n(u, v) * 0.6 + n((u * 2) % 1, (v * 2) % 1) * 0.4
        a = max(0.0, 1 - r * 1.05) * (0.35 + 0.9 * d)
        return 0.82 + 0.18 * d, a ** 1.3
    return fn


def wisp(seed):
    rnd = random.Random(seed)
    curl, phase, thick = rnd.uniform(1.4, 2.6), rnd.uniform(0, math.tau), rnd.uniform(0.06, 0.1)

    def fn(x, y, u, v):
        # a curved stroke: distance to a spiral-ish arc
        ang = math.atan2(y, x) + phase
        r = math.hypot(x, y)
        target = 0.55 + 0.18 * math.sin(ang * curl)
        d = abs(r - target)
        along = (math.sin(ang * 0.5 + phase) + 1) / 2
        a = max(0.0, 1 - d / thick) * along * max(0.0, 1 - r) * 1.6
        return 1.0, a
    return fn


def dust(x, y, u, v):
    n = value_noise(31)
    r = math.hypot(x, y)
    grain = 1.0 if random.Random(int(u * 32) * 97 + int(v * 32)).random() > 0.45 else 0.3
    return 0.75 + 0.25 * n(u, v), max(0.0, 1 - r * 1.15) * grain * (0.5 + 0.5 * n(u, v))


def shard(x, y, u, v):
    # irregular triangle
    inside = (y < 0.7) and (y > -0.8 + abs(x) * 1.8) and (abs(x) < 0.6 + y * 0.1)
    edge = 1.0 if inside else 0.0
    return 0.9 + 0.1 * (1 - abs(x)), edge


def cross(x, y, u, v):
    a = max(0.0, 1 - abs(x - y) * 6) + max(0.0, 1 - abs(x + y) * 6)
    return 1.0, min(1.0, a * max(0.0, 1 - math.hypot(x, y)))


def square(x, y, u, v):
    return 1.0, max(0.0, 1 - max(abs(x), abs(y))) * 2


frames = [glow, star, ember, ring, smoke(11), smoke(12), smoke(13), smoke(14),
          wisp(21), wisp(22), wisp(23), wisp(24), dust, shard, cross, square]
for i, f in enumerate(frames):
    put(i, f)
write_png(OUT, W, H, img)
print("wrote", os.path.normpath(OUT))
