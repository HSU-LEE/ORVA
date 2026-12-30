#!/usr/bin/env python3
"""Cuts every size the app needs from the brand artwork in design/logo/brand. Run from the project root."""
import os
import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage
R, G = 'app/src/main/res/', 'app/src/main/assets/guest/look/'
def clean(path, cut, big=3):
    """The artwork without the thin dark line around its edges: colours come from just inside, the edge is redrawn smooth."""
    a = np.asarray(Image.open(path).convert('RGBA')).astype(np.float32); al = a[..., 3]
    inside = ndimage.binary_erosion(al > 250, iterations=cut + 2)
    near = ndimage.distance_transform_edt(~inside, return_distances=False, return_indices=True)
    rgb = Image.fromarray(a[near[0], near[1], :3].astype(np.uint8)).resize((a.shape[1] * big, a.shape[0] * big), Image.LANCZOS)
    m = Image.fromarray(al.astype(np.uint8)).resize(rgb.size, Image.LANCZOS).filter(ImageFilter.GaussianBlur(big * 1.2))
    d = ndimage.distance_transform_edt(np.asarray(m) > 127) - cut * big
    rgb.putalpha(Image.fromarray((np.clip(d / big + 0.5, 0, 1) * 255).astype(np.uint8))); return rgb
mark = clean('design/logo/brand/orva-mark.png', 2); mark = mark.crop(mark.getchannel('A').point(lambda v: 255 if v > 20 else 0).getbbox())
full = clean('design/logo/brand/orva-full.png', 1)
def fit(im, box, size):
    s = min(size / im.width, size / im.height); t = im.resize((round(im.width * s), round(im.height * s)), Image.LANCZOS)
    c = Image.new('RGBA', (box, box), (0, 0, 0, 0)); c.alpha_composite(t, ((box - t.width) // 2, (box - t.height) // 2)); return c
def white(im): w = Image.new('RGBA', im.size, (255, 255, 255, 0)); w.putalpha(im.getchannel('A')); return w
for name, dens in (('mdpi', 1), ('hdpi', 1.5), ('xhdpi', 2), ('xxhdpi', 3), ('xxxhdpi', 4)):
    d = f'{R}drawable-{name}/'; os.makedirs(d, exist_ok=True); icon = fit(mark, round(108 * dens), 56 * dens)
    icon.save(d + 'ic_launcher_foreground.png'); white(icon).save(d + 'ic_launcher_monochrome.png'); white(fit(mark, round(24 * dens), 20 * dens)).save(d + 'ic_stat.png')
os.makedirs(R + 'drawable-nodpi', exist_ok=True)
fit(mark, 640, 640).save(R + 'drawable-nodpi/orva_mark.png')
word = white(full).crop((0, 466 * 3, full.width, 606 * 3)); word.crop(word.getchannel('A').point(lambda v: 255 if v > 60 else 0).getbbox()).resize((1100, 232), Image.LANCZOS).save(R + 'drawable-nodpi/orva_word.png')
for t in ('dark', 'light'): fit(mark, 48, 44).save(G + f'menu-{t}.png')
