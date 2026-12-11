"""Generates textures/entity/test_cube.png (P0 smoke test). Run from the project root."""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from pngutil import write_png

W = H = 32
OUT = "src/main/resources/assets/intelligent_evolution/textures/entity/test_cube.png"

px = [[(0, 0, 0, 0) for _ in range(W)] for _ in range(H)]
for y in range(H):
    for x in range(W):
        if y < 16:  # body box UV area
            checker = ((x // 4) + (y // 4)) % 2
            base = (40, 90, 170) if checker else (60, 130, 220)
            edge = x % 8 == 0 or y % 8 == 0
            px[y][x] = (*((200, 230, 255) if edge else base), 255)
        elif x < 8 and y < 22:  # fin box UV area
            px[y][x] = (240, 190, 60, 255)
write_png(OUT, W, H, px)
print("wrote", OUT)
