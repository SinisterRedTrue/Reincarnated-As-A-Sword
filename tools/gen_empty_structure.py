"""Writes data/intelligent_evolution/structure/empty.nbt: a 3x3x3 air structure used as the GameTest template."""
import gzip
import os
import struct

OUT = "src/main/resources/data/intelligent_evolution/structure/empty.nbt"
DATA_VERSION = 3955  # Minecraft 1.21.1


def s(v):
    b = v.encode("utf-8")
    return struct.pack(">H", len(b)) + b


def tag(type_id, name, payload):
    return bytes([type_id]) + s(name) + payload


def int_list(values):
    return bytes([3]) + struct.pack(">i", len(values)) + b"".join(struct.pack(">i", v) for v in values)


def compound_list(items):
    return bytes([10]) + struct.pack(">i", len(items)) + b"".join(items)


palette = [tag(8, "Name", s("minecraft:air")) + b"\x00"]
blocks = []
for x in range(3):
    for y in range(3):
        for z in range(3):
            blocks.append(tag(9, "pos", int_list([x, y, z])) + tag(3, "state", struct.pack(">i", 0)) + b"\x00")

root = (
    tag(3, "DataVersion", struct.pack(">i", DATA_VERSION))
    + tag(9, "size", int_list([3, 3, 3]))
    + tag(9, "palette", compound_list(palette))
    + tag(9, "blocks", compound_list(blocks))
    + tag(9, "entities", bytes([10]) + struct.pack(">i", 0))
    + b"\x00"
)
os.makedirs(os.path.dirname(OUT), exist_ok=True)
with gzip.open(OUT, "wb") as f:
    f.write(bytes([10]) + s("") + root)
print("wrote", OUT)
