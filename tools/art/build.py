#!/usr/bin/env python3
"""Baut die Bildatlanten unter app/src/main/res/drawable-nodpi aus figures.cpp.

    g++ -O3 -march=native -ffast-math figures.cpp -o /tmp/figures
    python3 build.py /tmp/figures [figures moves puffs earth]

Raster: figures.webp 8 x 5 Zellen zu 384 Pixel, moves.webp (Bewegungsphasen) 8 x 8 zu 256, puffs.webp 2 x 2 zu 640, earth.webp 1024,
planets.webp 3 x 2 zu 512, galaxy.webp 1024.
"""
import os, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor

import cv2
import numpy as np

TOOL = os.path.abspath(sys.argv[1])
ONLY = sys.argv[2:]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../app/src/main/res/drawable-nodpi')
TMP = tempfile.mkdtemp()


def render(job):
    i, n = job
    path = os.path.join(TMP, f'{i}.rgba')
    subprocess.run([TOOL, str(i), str(n), path], check=True)
    im = cv2.cvtColor(np.fromfile(path, np.uint8).reshape(n, n, 4), cv2.COLOR_RGBA2BGRA)
    if 40 <= i < 44:
        # Wolkenrand weich auslaufen lassen
        a = im[..., 3].astype(np.float32) / 255
        k = (n // 40) | 1
        col = im[..., :3].astype(np.float32) * a[..., None]
        b = cv2.GaussianBlur(a, (0, 0), k / 2)
        t = np.clip((b - .35) / .6, 0, 1)
        soft = t * t * (3 - 2 * t)
        fill = cv2.GaussianBlur(col, (0, 0), 2) / np.maximum(cv2.GaussianBlur(a, (0, 0), 2), 1e-3)[..., None]
        im[..., :3] = np.clip(np.where(a[..., None] > .99, im[..., :3], fill), 0, 255)
        im[..., 3] = (np.minimum(soft, a) * 255).astype(np.uint8)
    return i, im


def atlas(ids, n, cols, name, q):
    if ONLY and name not in ONLY:
        return
    rows = -(-len(ids) // cols)
    sheet = np.zeros((rows * n, cols * n, 4), np.uint8)
    with ThreadPoolExecutor(2) as ex:
        for i, im in ex.map(render, [(i, n) for i in ids]):
            k = i - ids[0]
            sheet[k // cols * n:(k // cols + 1) * n, k % cols * n:(k % cols + 1) * n] = im
    os.makedirs(OUT, exist_ok=True)
    cv2.imwrite(os.path.join(OUT, name + '.webp'), sheet, [cv2.IMWRITE_WEBP_QUALITY, q])


atlas(range(40), 384, 8, 'figures', 92)
atlas(range(100, 158), 256, 8, 'moves', 92)
atlas(range(40, 44), 640, 2, 'puffs', 88)
atlas([44], 1024, 1, 'earth', 90)
atlas(range(45, 51), 512, 3, 'planets', 92)


def galaxy(n=1024):
    """Milchstrasse von oben; Schwarz bleibt beim Addieren unsichtbar."""
    rng = np.random.default_rng(8)
    y, x = np.mgrid[0:n, 0:n].astype(np.float32) / n * 2 - 1
    r = np.hypot(x, y) + 1e-4
    a = np.arctan2(y, x)

    def fog(scale, seed):
        g = np.random.default_rng(seed)
        out = np.zeros((n, n), np.float32)
        amp = 1.
        for k in range(6):
            m = int(scale * 2 ** k) + 2
            out += amp * cv2.resize(g.random((m, m), np.float32), (n, n), interpolation=cv2.INTER_CUBIC)
            amp *= .55
        return (out - out.min()) / (out.max() - out.min())

    f1, f2, f3 = fog(5, 1), fog(9, 2), fog(6, 3)
    swirl = a + 3.1 * np.log(r + .05) + (f1 - .5) * .9
    arms = .5 + .5 * np.cos(2 * swirl)
    minor = .5 + .5 * np.cos(4 * swirl + .9)
    arm = arms ** 2.6 + .35 * minor ** 4
    fade = np.exp(-(r / .62) ** 2) * np.clip((.97 - r) / .25, 0, 1)
    disk = fade * (.2 + 2.3 * arm * (.35 + .9 * f2))
    dust = np.clip(.5 + .5 * np.cos(2 * swirl - .75), 0, 1) ** 7 * np.clip(r * 5 - .35, 0, 1) * (.4 + .8 * f3)
    disk *= 1 - .75 * np.clip(dust, 0, 1)
    core = np.exp(-(r / .115) ** 1.5) * 1.25
    bar = np.exp(-((x * .9 + y * .45) / .24) ** 2 - ((y * .9 - x * .45) / .075) ** 2) * .7
    t = np.clip(r / .6, 0, 1)[..., None]
    col = (1 - t) * np.array([.62, .84, 1.]) + t * np.array([1., .5, .52])  # BGR: innen warm, aussen blau
    img = disk[..., None] * col * 1.15 + (core + bar)[..., None] * np.array([.66, .9, 1.])
    # Rosa Sternentstehungsgebiete und junge blaue Sterne in den Armen
    glow = np.zeros((n, n, 3), np.float32)
    w = (arm * fade) ** 2
    idx = rng.choice(n * n, 2600, p=(w / w.sum()).ravel())
    for k, i in enumerate(idx):
        py, px = divmod(int(i), n)
        c = (.75, .42, 1.) if k < 90 else (1., .9, .78) if k % 3 else (.75, .92, 1.)
        cv2.circle(glow, (px, py), 4 if k < 90 else 1, c, -1, cv2.LINE_AA)
    img += cv2.GaussianBlur(glow, (0, 0), 1.1) * .85 + cv2.GaussianBlur(glow, (0, 0), 6) * .9
    img = 1 - np.exp(-img * 1.35)
    img *= np.clip((.99 - r) / .12, 0, 1)[..., None]
    cv2.imwrite(os.path.join(OUT, 'galaxy.webp'), (np.clip(img, 0, 1) * 255).astype(np.uint8), [cv2.IMWRITE_WEBP_QUALITY, 88])


if not ONLY or 'galaxy' in ONLY:
    galaxy()
