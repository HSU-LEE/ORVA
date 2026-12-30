#!/usr/bin/env python3
"""Draws ORVA's own wallpaper, menu mark and window frame. Usage: make.py <guest assets folder>"""
import os, sys
import numpy as np
from PIL import Image, ImageDraw
G = sys.argv[1]
# Wallpapers: broad folds of light, dithered so that they never band. One composition per name.
W, H = 2560, 1600
y, x = np.mgrid[0:H, 0:W].astype(np.float32); u, v = x / W, y / H
os.makedirs(G + '/look', exist_ok=True)
def across(*stops):
    """A colour that changes from left to right through the given stops."""
    xs = np.linspace(0, 1, len(stops)); return np.stack([np.interp(u, xs, [c[i] for c in stops]) for i in range(3)], -1)
BRAND = ((.36, .92, .74), (.10, .80, .96), (.16, .52, .98), (.44, .34, .96), (.68, .30, .96))
def paper(name, base, folds, light=False):
    C = lambda c: c if isinstance(c, np.ndarray) else np.array(c, np.float32)
    img = np.stack([np.full_like(u, c) for c in base], -1) + (0.03 * (1 - v))[..., None]
    for a, amp, freq, phase, width, color, power in folds:
        d = np.abs(v - (a + amp * np.sin(u * freq + phase) + 0.03 * np.sin(u * 8 + phase))) / width
        m = (np.exp(-d ** 1.7) * power)[..., None]
        img = img * (1 - m) + C(color) * m if light else img + m * C(color)
    img += np.random.default_rng(1).normal(0, 0.004, img.shape)
    Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).save(f'{G}/look/{name}.jpg', quality=88)
paper('tide', (.045, .052, .072), [(.64, .16, 3.0, .4, .25, across(*BRAND) * .82, .62), (.84, .12, 2.6, 1.5, .15, across(*BRAND[1:]) * .8, .42), (.46, .19, 2.2, 2.6, .08, across(*BRAND[2:]) * .7, .20)])
paper('ember', (.075, .058, .060), [(.70, .14, 2.4, 2.2, .24, (.78, .30, .20), .62), (.50, .18, 3.1, .2, .13, (.72, .48, .24), .34), (.86, .08, 2.0, 1.0, .14, (.46, .16, .40), .5)])
paper('moss', (.050, .070, .062), [(.66, .17, 2.7, 3.4, .24, (.16, .46, .32), .72), (.84, .10, 3.3, .8, .15, (.52, .60, .24), .36), (.44, .15, 2.1, 5.0, .10, (.22, .44, .56), .28)])
paper('mist', (.925, .935, .95), [(.64, .16, 3.0, .4, .26, across(*BRAND) * .35 + .64, .85), (.84, .12, 2.6, 1.5, .16, across(*BRAND[1:]) * .3 + .69, .7), (.46, .18, 2.2, 2.6, .10, across(*BRAND[2:]) * .25 + .74, .55)], light=True)
def draw(w, h, f, k=8):
    i = Image.new('RGBA', (w * k, h * k), (0, 0, 0, 0)); f(ImageDraw.Draw(i), k); return i.resize((w, h), Image.LANCZOS)
# Window frame: one flat bar, softly rounded on top; controls are plain rings that fill on touch.
for name, bar, line, ink, off in (('ORVA', (38, 42, 50), (24, 27, 33), (236, 238, 242), (120, 127, 138)),
                                  ('ORVA-Light', (240, 242, 245), (205, 209, 216), (34, 38, 46), (150, 156, 166))):
    T = f'{G}/look/themes/{name}/xfwm4'; os.makedirs(T, exist_ok=True); TH, R = 34, 11
    for st in ('active', 'inactive'):
        c = bar if st == 'active' else tuple(int(v * (0.86 if bar[0] < 128 else 0.97)) for v in bar)
        corner = draw(R, TH, lambda d, k: d.rounded_rectangle([0, 0, 60 * k, 80 * k], R * k, fill=c + (255,)))
        corner.save(f'{T}/top-left-{st}.png'); corner.transpose(Image.FLIP_LEFT_RIGHT).save(f'{T}/top-right-{st}.png')
        for n in range(1, 6): Image.new('RGBA', (4, TH), c + (255,)).save(f'{T}/title-{n}-{st}.png')
        for n, sz in (('left', (1, 4)), ('right', (1, 4)), ('bottom', (4, 1)), ('bottom-left', (1, 1)), ('bottom-right', (1, 1))): Image.new('RGBA', sz, line + (255,)).save(f'{T}/{n}-{st}.png')
    def ctl(kind, fill, stroke, glyph, bar_=None):
        """Small rounded screens, the shape of the ORVA mark; what they do is told by the glyph, not by colour."""
        def f(d, k):
            X, Y, g = 13 * k, 17.5 * k, 3.2 * k; w = int(2.2 * k)
            d.rounded_rectangle([X - 9 * k, Y - 7 * k, X + 9 * k, Y + 7 * k], 5 * k, fill=fill, outline=stroke, width=int(1.3 * k))
            if kind == 'close': d.line([X - g, Y - g, X + g, Y + g], fill=glyph, width=w); d.line([X - g, Y + g, X + g, Y - g], fill=glyph, width=w)
            if kind == 'hide': d.line([X - g - k, Y, X + g + k, Y], fill=glyph, width=w)
            if kind == 'maximize': d.rounded_rectangle([X - g - k, Y - g, X + g + k, Y + g], 1.2 * k, outline=glyph, width=w)
        back = Image.new('RGBA', (27, TH), (bar_ or bar) + (255,)); back.alpha_composite(draw(27, TH, f)); return back
    for kind in ('close', 'hide', 'maximize'):
        hot = (240, 128, 120) if kind == 'close' else (90, 200, 250)
        ctl(kind, ink + (52,), ink + (0,), ink + (255,)).save(f'{T}/{kind}-active.png')
        ctl(kind, ink + (22,), ink + (0,), off + (255,), tuple(int(v * (0.86 if bar[0] < 128 else 0.97)) for v in bar)).save(f'{T}/{kind}-inactive.png')
        for st in ('prelight', 'pressed'): ctl(kind, hot + (255,), hot + (255,), (20, 22, 27, 255)).save(f'{T}/{kind}-{st}.png')
        if kind == 'maximize':
            for b in ('active', 'inactive', 'prelight', 'pressed'): Image.open(f'{T}/{kind}-{b}.png').save(f'{T}/{kind}-toggled-{b}.png')
    open(T + '/themerc', 'w').write('active_text_color=#%02x%02x%02x\ninactive_text_color=#%02x%02x%02x\nbutton_offset=6\nbutton_spacing=0\ntitle_alignment=center\nfull_width_title=true\ntitle_shadow_active=false\ntitle_shadow_inactive=false\ntitle_vertical_offset_active=0\ntitle_vertical_offset_inactive=0\nshow_app_icon=false\nmaximized_offset=0\n' % (ink + off))

# ORVA's own icons: one tile shape, one light, white glyphs of equal weight. Other companies' programs keep their own icons.
os.makedirs(G + '/look/icons', exist_ok=True); N, K = 256, 4
W_ = (255, 255, 255, 255)
def tile(name, a, b, glyph):
    n = N * K; yy, xx = np.mgrid[0:n, 0:n].astype(np.float32) / n
    t = np.clip((xx + yy) / 2, 0, 1)[..., None]
    col = np.array(a, np.float32) * (1 - t) + np.array(b, np.float32) * t + (np.exp(-((xx - .25) ** 2 + (yy - .05) ** 2) / .12) * 34)[..., None]
    im = Image.fromarray(np.clip(col, 0, 255).astype(np.uint8)).convert('RGBA'); m = Image.new('L', (n, n), 0)
    ImageDraw.Draw(m).rounded_rectangle([14 * K, 14 * K, 242 * K, 242 * K], 56 * K, fill=255); im.putalpha(m)
    d = ImageDraw.Draw(im); glyph(d, lambda *p: [v * K for v in p]); im.resize((N, N), Image.LANCZOS).save(f'{G}/look/icons/{name}.png')
def line(d, pts, w=15):
    w *= K; d.line(pts, fill=W_, width=w, joint='curve')
    for i in (0, len(pts) - 2): d.ellipse([pts[i] - w / 2, pts[i + 1] - w / 2, pts[i] + w / 2, pts[i + 1] + w / 2], fill=W_)
def files(d, s): d.rounded_rectangle(s(62, 78, 140, 130), 14 * K, fill=(255, 255, 255, 190)); d.rounded_rectangle(s(62, 98, 194, 184), 16 * K, fill=W_)
def term(d, s): line(d, s(80, 92, 118, 128, 80, 164)); line(d, s(134, 166, 178, 166))
def device(d, s): d.rounded_rectangle(s(82, 60, 174, 196), 20 * K, outline=W_, width=14 * K); line(d, s(116, 174, 140, 174), 8)
def sliders(d, s):
    for y, k in ((88, 156), (128, 104), (168, 144)): line(d, s(70, y, 186, y), 11); d.ellipse(s(k - 16, y - 16, k + 16, y + 16), fill=W_)
def agent(d, s): line(d, s(74, 96, 106, 128, 74, 160), 14); [d.ellipse(s(x - 9, 119, x + 9, 137), fill=W_) for x in (136, 162, 188)]
tile('files', (70, 214, 190), (24, 160, 235), files); tile('terminal', (58, 66, 80), (22, 26, 34), term); tile('device', (40, 176, 245), (48, 104, 245), device)
tile('settings', (134, 144, 162), (72, 80, 98), sliders); tile('claude-code', (120, 96, 248), (178, 78, 246), agent)
