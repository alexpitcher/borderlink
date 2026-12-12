#!/usr/bin/env python3
"""Writes the GameTest structure templates (a flat stone floor, 11 x 7 x 11). Deterministic; no dependencies."""
import gzip
import struct

def s(v): b = v.encode(); return struct.pack(">H", len(b)) + b
def tag(t, name, payload): return bytes([t]) + s(name) + payload
def i32(v): return struct.pack(">i", v)

def compound(items): return b"".join(items) + b"\x00"

W, H, D = 11, 7, 11
blocks = b""
for x in range(W):
    for z in range(D):
        blocks += compound([
            tag(9, "pos", bytes([3]) + i32(3) + i32(x) + i32(0) + i32(z)),
            tag(3, "state", i32(0)),
        ])
root = compound([
    tag(9, "size", bytes([3]) + i32(3) + i32(W) + i32(H) + i32(D)),
    tag(9, "entities", bytes([10]) + i32(0)),
    tag(9, "blocks", bytes([10]) + i32(W * D) + blocks),
    tag(9, "palette", bytes([10]) + i32(1) + compound([tag(8, "Name", s("minecraft:stone"))])),
    tag(3, "DataVersion", i32(3465)),
])
data = bytes([10]) + s("") + root
# mtime=0 keeps the gzip header deterministic
with open("src/gametest/resources/data/borderlink/structures/empty.nbt", "wb") as f:
    f.write(gzip.compress(data, mtime=0))
print("ok")
