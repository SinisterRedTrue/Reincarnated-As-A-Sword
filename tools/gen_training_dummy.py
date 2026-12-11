"""Original 64x64 humanoid texture for the training dummy: burlap sack head with stitched eyes, burlap torso with a
target ring, wooden pole limbs. Uses the standard humanoid UV layout (only the top 64x32 half is used)."""
import os, random
from pngutil import write_png

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "intelligent_evolution",
                   "textures", "entity", "training_dummy.png")
random.seed(42)
W, H = 64, 64
img = [[(0, 0, 0, 0) for _ in range(W)] for _ in range(H)]


def jitter(c, amount=10):
    d = random.randint(-amount, amount)
    return tuple(max(0, min(255, v + d)) for v in c[:3]) + (255,)


def fill(x0, y0, x1, y1, base, weave=False):
    for y in range(y0, y1):
        for x in range(x0, x1):
            c = base
            if weave and (x + y) % 2 == 0:
                c = tuple(int(v * 0.9) for v in base)
            img[y][x] = jitter(c)


BURLAP = (176, 145, 98)
WOOD = (122, 84, 50)
ROPE = (200, 180, 130)
STITCH = (60, 40, 28)

# head (0,0)-(32,16): burlap sack
fill(0, 0, 32, 16, BURLAP, weave=True)
for (x, y) in [(9, 10), (10, 11), (11, 10), (10, 9), (9, 12), (11, 12),     # left X eye (front face is x 8-16, y 8-16)
               (13, 10), (14, 11), (15, 10), (14, 9), (13, 12), (15, 12)]:
    if 8 <= x < 16:
        img[y][x] = STITCH + (255,)
for x in range(10, 15):  # stitched mouth
    if x % 2 == 0:
        img[14][x] = STITCH + (255,)
# body (16,16)-(40,32): burlap with a rope belt
fill(16, 16, 40, 32, BURLAP, weave=True)
for x in range(16, 40):
    img[29][x] = jitter(ROPE, 6)
# target ring on the front (20..28, 20..32)
cx, cy = 23.5, 24.5
for y in range(20, 29):
    for x in range(20, 28):
        r = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
        if r < 1.2:
            img[y][x] = (190, 40, 36, 255)
        elif r < 2.3:
            img[y][x] = (235, 228, 210, 255)
        elif r < 3.5:
            img[y][x] = (190, 40, 36, 255)
# arms (40,16)-(56,32) and legs (0,16)-(16,32): wooden poles with grain
for (x0, y0, x1, y1) in [(40, 16, 56, 32), (0, 16, 16, 32)]:
    for y in range(y0, y1):
        for x in range(x0, x1):
            grain = 0.85 if (x * 3 + y // 3) % 5 == 0 else 1.0
            img[y][x] = jitter(tuple(int(v * grain) for v in WOOD), 6)
    for x in range(x0, x1):  # rope bindings
        img[y0 + 5][x] = jitter(ROPE, 6)

os.makedirs(os.path.dirname(OUT), exist_ok=True)
write_png(OUT, W, H, img)
print("wrote", OUT)
