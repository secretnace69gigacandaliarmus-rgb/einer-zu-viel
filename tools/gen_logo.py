#!/usr/bin/env python3
"""Zeichnet das Logo der Mod als Pixelbild: eine Bretterwand, eine Strichliste und ein Schatten zu viel."""
import os

import numpy as np
from PIL import Image

W, H, ZOOM = 176, 88, 4
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "logo.png")
rng = np.random.default_rng(4)

FONT = {
    "E": ["#####", "#....", "#....", "####.", "#....", "#....", "#####"],
    "I": ["###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"],
    "N": ["#...#", "##..#", "#.#.#", "#.#.#", "#..##", "#...#", "#...#"],
    "R": ["####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"],
    "Z": ["#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"],
    "U": ["#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."],
    "V": ["#...#", "#...#", "#...#", "#...#", ".#.#.", ".#.#.", "..#.."],
    "L": ["#....", "#....", "#....", "#....", "#....", "#....", "#####"],
    " ": ["..."] * 7,
}


def planks():
    img = np.zeros((H, W, 3))
    base = np.array([92, 66, 40.0])
    for y0 in range(0, H, 11):
        tone = base * rng.uniform(0.86, 1.12)
        seam = rng.integers(20, W - 20)
        for y in range(y0, min(H, y0 + 11)):
            line = tone * rng.uniform(0.90, 1.08)
            img[y] = line
            x = 0
            while x < W:  # Maserung: kurze Striche wie in den Originaltexturen
                n = int(rng.integers(4, 22))
                img[y, x:x + n] *= rng.choice([0.86, 0.94, 1.0, 1.0, 1.07])
                x += n
        img[y0] *= 1.13
        img[min(H - 1, y0 + 10)] *= 0.55
        img[y0:y0 + 10, seam] *= 0.55
        for nx in (seam - 3, seam + 3):
            img[y0 + 3, nx] *= 0.45
            img[y0 + 7, nx] *= 0.45
    return img


def figure(cx, head_top, size, lean):
    """Klotziger Umriss: Kopf, Schultern, Arme."""
    mask = np.zeros((H, W))
    head, body = int(8 * size), int(8 * size)
    arm = int(4 * size)
    for y in range(H):
        rel = y - head_top
        shift = int(round(lean * (H - y) / H * 6))
        if 0 <= rel < head:
            mask[y, cx - head // 2 + shift:cx + head // 2 + shift] = 1
        elif rel >= head:
            half = body // 2 + arm
            mask[y, max(0, cx - half + shift // 2):cx + half + shift // 2] = 1
    return mask


def soft(mask, radius):
    k = np.ones(2 * radius + 1) / (2 * radius + 1)
    for axis in (0, 1):
        mask = np.apply_along_axis(lambda v: np.convolve(np.pad(v, radius, mode="edge"), k, "valid"), axis, mask)
    return mask


def scratch(img, x0, y0, x1, y1, strength=1.0):
    n = int(max(abs(x1 - x0), abs(y1 - y0))) + 1
    for i in range(n):
        x = int(round(x0 + (x1 - x0) * i / (n - 1) + rng.uniform(-0.3, 0.3)))
        y = int(round(y0 + (y1 - y0) * i / (n - 1)))
        img[y, x] = img[y, x] * (1 - strength) + np.array([196, 170, 130.0]) * strength
        img[y, x + 1] *= 0.55


def text(img, s, x, y, color):
    for c in s:
        g = FONT[c]
        for j, row in enumerate(g):
            for i, p in enumerate(row):
                if p == "#":
                    img[y + 2 * j + 1:y + 2 * j + 3, x + 2 * i + 1:x + 2 * i + 3] = (8, 7, 8)
        for j, row in enumerate(g):
            for i, p in enumerate(row):
                if p == "#":
                    img[y + 2 * j:y + 2 * j + 2, x + 2 * i:x + 2 * i + 2] = color
        x += 2 * len(g[0]) + 2


img = planks()
# Strichliste: ein voller Fuenferblock, daneben ein Strich, der nicht dazugehoert
for i in range(4):
    scratch(img, 126 + i * 5, 12, 125 + i * 5, 29)
scratch(img, 122, 26, 146, 15)
scratch(img, 153, 12, 152, 29, 0.55)
# warmes Licht von vorn, Raender dunkel
yy, xx = np.mgrid[0:H, 0:W]
light = np.clip(1.28 - np.hypot((xx - 92) / 104, (yy - 34) / 66) ** 1.7, 0.10, 1.25)
img *= light[..., None] * np.array([1.06, 0.97, 0.84])
# zwei Schatten: deiner scharf, der zweite etwas groesser, blasser und schief dahinter
other = soft(figure(98, 19, 3.0, 0.9), 2)
yours = soft(figure(62, 30, 2.6, 0.0), 1)
img *= (1 - 0.62 * other)[..., None]
img *= (1 - 0.80 * yours)[..., None]
text(img, "EINER ZU VIEL", 21, 68, (214, 205, 188))
out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), "RGB").resize((W * ZOOM, H * ZOOM), Image.NEAREST)
out.save(OUT)
print(OUT, out.size)
