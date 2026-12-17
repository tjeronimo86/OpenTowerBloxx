#!/usr/bin/env python3
"""Baut die Bildatlanten unter app/src/main/res/drawable-nodpi aus figures.cpp.

    g++ -O3 -march=native -ffast-math figures.cpp -o /tmp/figures
    python3 build.py /tmp/figures

Raster: figures.webp 8 x 5 Zellen zu 384 Pixel, puffs.webp 2 x 2 zu 640, earth.webp 1024.
"""
import os, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor

import cv2
import numpy as np

TOOL = os.path.abspath(sys.argv[1])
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
    rows = -(-len(ids) // cols)
    sheet = np.zeros((rows * n, cols * n, 4), np.uint8)
    with ThreadPoolExecutor(2) as ex:
        for i, im in ex.map(render, [(i, n) for i in ids]):
            k = i - ids[0]
            sheet[k // cols * n:(k // cols + 1) * n, k % cols * n:(k % cols + 1) * n] = im
    os.makedirs(OUT, exist_ok=True)
    cv2.imwrite(os.path.join(OUT, name + '.webp'), sheet, [cv2.IMWRITE_WEBP_QUALITY, q])


atlas(range(40), 384, 8, 'figures', 92)
atlas(range(40, 44), 640, 2, 'puffs', 88)
atlas([44], 1024, 1, 'earth', 90)
