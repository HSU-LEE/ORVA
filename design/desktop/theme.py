#!/usr/bin/env python3
"""ORVA's icon theme for files, places and actions, drawn from scratch. Usage: theme.py <guest assets folder>"""
import os, sys
import numpy as np
from PIL import Image, ImageDraw
G = sys.argv[1]; N, K = 128, 6
def canvas(): return Image.new('RGBA', (N * K, N * K), (0, 0, 0, 0))
def sc(p): return [v * K for v in p]
def grad(box, r, a, b, alpha=255):
    """A rounded shape filled from a (top left) to b (bottom right)."""
    n = N * K; yy, xx = np.mgrid[0:n, 0:n].astype(np.float32); x0, y0, x1, y1 = sc(box)
    t = np.clip(((xx - x0) / (x1 - x0) + (yy - y0) / (y1 - y0)) / 2, 0, 1)[..., None]
    im = Image.fromarray((np.array(a, np.float32) * (1 - t) + np.array(b, np.float32) * t).astype(np.uint8)).convert('RGBA')
    m = Image.new('L', (n, n), 0); ImageDraw.Draw(m).rounded_rectangle(sc(box), r * K, fill=alpha); im.putalpha(m); return im
def stroke(d, pts, w, c):
    w *= K; pts = sc(pts); d.line(pts, fill=c, width=int(w), joint='curve')
    for i in range(0, len(pts), 2): d.ellipse([pts[i] - w / 2, pts[i + 1] - w / 2, pts[i] + w / 2, pts[i + 1] + w / 2], fill=c)
WHITE = (255, 255, 255, 235)
A, B, C_ = (96, 205, 255), (46, 124, 246), (30, 96, 214)
def folder(glyph=None, a=A, b=B, back=C_):
    im = canvas(); im.alpha_composite(grad((14, 24, 62, 60), 10, back, back)); im.alpha_composite(grad((14, 32, 114, 80), 12, back, back)); im.alpha_composite(grad((12, 44, 116, 106), 13, a, b))
    if glyph: glyph(ImageDraw.Draw(im))
    return im
def g_down(d): stroke(d, (64, 58, 64, 88), 6, WHITE); stroke(d, (52, 77, 64, 89, 76, 77), 6, WHITE)
def g_doc(d): [stroke(d, (48, y, x, y), 6, WHITE) for y, x in ((64, 80), (76, 80), (88, 68))]
def g_pic(d): stroke(d, (44, 88, 58, 72, 68, 82, 76, 74, 86, 88), 6, WHITE); d.ellipse(sc((72, 58, 80, 66)), fill=WHITE)
def g_note(d): stroke(d, (58, 86, 58, 60, 78, 56, 78, 80), 6, WHITE); d.ellipse(sc((46, 79, 61, 92)), fill=WHITE); d.ellipse(sc((66, 73, 81, 86)), fill=WHITE)
def g_play(d): d.polygon(sc((55, 60, 55, 90, 80, 75)), fill=WHITE)
def g_share(d): stroke(d, (50, 75, 78, 62), 5, WHITE); stroke(d, (50, 75, 78, 88), 5, WHITE); [d.ellipse(sc((x - 7, y - 7, x + 7, y + 7)), fill=WHITE) for x, y in ((50, 75), (78, 62), (78, 88))]
def g_code(d): stroke(d, (54, 62, 42, 75, 54, 88), 6, WHITE); stroke(d, (74, 62, 86, 75, 74, 88), 6, WHITE)
def tile(a, b, glyph):
    im = canvas(); im.alpha_composite(grad((14, 14, 114, 114), 26, a, b)); glyph(ImageDraw.Draw(im)); return im
def t_home(d): stroke(d, (38, 64, 64, 40, 90, 64), 7, WHITE); d.rounded_rectangle(sc((46, 62, 82, 90)), 6 * K, fill=WHITE)
def t_desk(d): d.rounded_rectangle(sc((34, 40, 94, 80)), 9 * K, outline=WHITE, width=7 * K); stroke(d, (54, 92, 74, 92), 7, WHITE)
def t_trash(d): stroke(d, (40, 47, 88, 47), 6, WHITE); stroke(d, (56, 38, 72, 38), 6, WHITE); d.rounded_rectangle(sc((45, 54, 83, 94)), 8 * K, fill=WHITE)
def t_disk(d): d.rounded_rectangle(sc((34, 46, 94, 82)), 9 * K, outline=WHITE, width=7 * K); d.ellipse(sc((76, 59, 86, 69)), fill=WHITE); stroke(d, (46, 64, 60, 64), 6, WHITE)
def t_net(d): d.ellipse(sc((36, 36, 92, 92)), outline=WHITE, width=6 * K); d.ellipse(sc((52, 36, 76, 92)), outline=WHITE, width=6 * K); stroke(d, (38, 64, 90, 64), 5, WHITE)
def t_user(d): d.ellipse(sc((50, 34, 78, 62)), fill=WHITE); d.pieslice(sc((36, 68, 92, 124)), 180, 360, fill=WHITE)
def t_gear(d):
    for y, k in ((46, 78), (64, 50), (82, 70)): stroke(d, (38, y, 90, y), 5, WHITE); d.ellipse(sc((k - 8, y - 8, k + 8, y + 8)), fill=WHITE)
def t_box(d): d.rounded_rectangle(sc((36, 42, 92, 92)), 9 * K, outline=WHITE, width=7 * K); stroke(d, (36, 58, 92, 58), 6, WHITE); stroke(d, (56, 72, 72, 72), 6, WHITE)
def paper(glyph=None, tint=(118, 128, 146)):
    im = canvas(); im.alpha_composite(grad((26, 12, 102, 116), 14, (250, 251, 253), (222, 227, 235)))
    d = ImageDraw.Draw(im); d.rounded_rectangle(sc((26, 12, 102, 116)), 14 * K, outline=(150, 158, 172, 150), width=int(1.5 * K))
    if glyph: glyph(d, tint + (255,))
    return im
def p_text(d, c): [stroke(d, (42, y, x, y), 6, c) for y, x in ((40, 86), (56, 86), (72, 86), (88, 66))]
def p_code(d, c): stroke(d, (54, 48, 40, 64, 54, 80), 7, c); stroke(d, (74, 48, 88, 64, 74, 80), 7, c)
def p_pic(d, c): stroke(d, (40, 84, 56, 64, 68, 76, 76, 68, 88, 84), 7, c); d.ellipse(sc((72, 42, 84, 54)), fill=c)
def p_play(d, c): d.polygon(sc((52, 44, 52, 84, 84, 64)), fill=c)
def p_zip(d, c): [stroke(d, (64, y, 64, y + 5), 8, c) for y in (28, 44, 60)]; d.rounded_rectangle(sc((54, 74, 74, 96)), 5 * K, outline=c, width=6 * K)
def p_pdf(d, c): stroke(d, (44, 44, 84, 44), 7, c); stroke(d, (44, 60, 84, 60), 7, c); d.rounded_rectangle(sc((44, 74, 84, 96)), 5 * K, fill=c)
def p_run(d, c): stroke(d, (44, 46, 62, 62, 44, 78), 7, c); stroke(d, (68, 80, 86, 80), 7, c)
def action(draw, ink):
    im = canvas(); draw(ImageDraw.Draw(im), ink); return im
def a_left(d, c): stroke(d, (76, 32, 44, 64, 76, 96), 10, c)
def a_right(d, c): stroke(d, (52, 32, 84, 64, 52, 96), 10, c)
def a_up(d, c): stroke(d, (32, 76, 64, 44, 96, 76), 10, c)
def a_home(d, c): stroke(d, (24, 62, 64, 28, 104, 62), 10, c); stroke(d, (36, 58, 36, 100, 92, 100, 92, 58), 10, c)
def a_search(d, c): d.ellipse(sc((26, 26, 82, 82)), outline=c, width=10 * K); stroke(d, (78, 78, 102, 102), 10, c)
def a_out(d, c): d.arc(sc((28, 32, 100, 104)), -50, 230, fill=c, width=10 * K); stroke(d, (64, 22, 64, 62), 10, c)
def a_star(d, c):
    p = []
    for i in range(10): r = 44 if i % 2 == 0 else 19; t = -np.pi / 2 + i * np.pi / 5; p += [64 + r * np.cos(t), 66 + r * np.sin(t)]
    d.polygon(sc(p), fill=c)
def a_clock(d, c): d.ellipse(sc((24, 24, 104, 104)), outline=c, width=10 * K); stroke(d, (64, 44, 64, 66, 80, 76), 9, c)
def a_grid(d, c): [d.rounded_rectangle(sc((x, y, x + 30, y + 30)), 8 * K, fill=c) for x in (30, 68) for y in (30, 68)]
def a_reload(d, c): d.arc(sc((28, 28, 100, 100)), 20, 320, fill=c, width=10 * K); stroke(d, (76, 40, 98, 42, 98, 20), 9, c)
GREY = ((132, 142, 160), (78, 87, 105)); BLUE = ((64, 186, 250), (42, 112, 246)); MINT = ((74, 214, 190), (24, 160, 235)); VIO = ((124, 108, 250), (170, 80, 246))
places = {'folder': folder(), 'inode-directory': folder(), 'folder-open': folder(), 'folder-drag-accept': folder(), 'folder-download': folder(g_down), 'folder-documents': folder(g_doc), 'folder-pictures': folder(g_pic),
 'folder-music': folder(g_note), 'folder-videos': folder(g_play), 'folder-publicshare': folder(g_share), 'folder-templates': folder(g_doc), 'folder-development': folder(g_code), 'folder-remote': folder(g_share),
 'user-home': tile(*MINT, t_home), 'user-desktop': tile(*BLUE, t_desk), 'user-trash': tile(*GREY, t_trash), 'user-trash-full': tile(*GREY, t_trash), 'drive-harddisk': tile(*GREY, t_disk), 'drive-removable-media': tile(*GREY, t_disk),
 'computer': tile(*GREY, t_desk), 'network-workgroup': tile(*BLUE, t_net), 'network-server': tile(*BLUE, t_net), 'avatar-default': tile(*VIO, t_user), 'org.xfce.settings.manager': tile(*GREY, t_gear), 'preferences-system': tile(*GREY, t_gear),
 'org.xfce.mousepad': tile((255, 176, 88), (246, 116, 74), g_doc), 'org.xfce.thunar': folder(), 'system-software-install': tile(*VIO, t_box), 'org.xfce.settings.keyboard': tile(*GREY, t_box), 'org.xfce.settings.default-applications': tile(*VIO, a_star and (lambda d: a_star(d, WHITE))),
 'fcitx': tile(*BLUE, lambda d: (stroke(d, (44, 88, 64, 40, 84, 88), 8, WHITE), stroke(d, (52, 72, 76, 72), 7, WHITE)))}
places['preferences-desktop-keyboard'] = places['org.xfce.settings.keyboard']; places['preferences-desktop-default-applications'] = places['org.xfce.settings.default-applications']; places['org.fcitx.Fcitx5'] = places['fcitx-configtool'] = places['fcitx']
mimes = {'text-x-generic': paper(p_text), 'text-plain': paper(p_text), 'unknown': paper(), 'application-octet-stream': paper(), 'text-x-script': paper(p_code, (42, 120, 240)), 'text-html': paper(p_code, (240, 118, 70)), 'text-css': paper(p_code, (110, 90, 240)),
 'image-x-generic': paper(p_pic, (32, 168, 140)), 'video-x-generic': paper(p_play, (200, 80, 200)), 'audio-x-generic': paper(p_play, (240, 130, 60)), 'package-x-generic': paper(p_zip, (150, 116, 70)), 'x-office-document': paper(p_text, (42, 120, 240)),
 'application-pdf': paper(p_pdf, (224, 70, 70)), 'application-x-executable': paper(p_run, (60, 68, 84))}
for m in ('python', 'csrc', 'c++src', 'chdr', 'java', 'javascript', 'sql', 'makefile'): mimes['text-x-' + m] = mimes['text-x-script']
for m in ('application-json', 'application-javascript', 'application-xml', 'application-x-shellscript', 'application-x-python', 'text-markdown'): mimes[m] = mimes['text-x-script'] if m != 'text-markdown' else mimes['text-x-generic']
actions = {'go-previous': a_left, 'go-next': a_right, 'go-up': a_up, 'go-home': a_home, 'system-search': a_search, 'edit-find': a_search, 'system-log-out': a_out, 'system-shutdown': a_out, 'xfsm-logout': a_out, 'org.xfce.session': a_out, 'starred': a_star, 'emblem-favorite': a_star, 'user-bookmarks': a_star,
 'document-open-recent': a_clock, 'applications-other': a_grid, 'applications-all': a_grid, 'view-refresh': a_reload}
for theme, ink, parent in (('ORVA', (226, 230, 238, 255), 'elementary-xfce-dark'), ('ORVA-Light', (58, 65, 80, 255), 'elementary-xfce')):
    root = f'{G}/look/icon-themes/{theme}'; os.makedirs(root + '/128', exist_ok=True)
    everything = {k: (lambda f=f: action(f, ink))() for k, f in actions.items()}
    if theme == 'ORVA': everything.update(places); everything.update(mimes)
    for k, im in everything.items(): im.resize((N, N), Image.LANCZOS).quantize(256, method=Image.Quantize.FASTOCTREE).save(f'{root}/128/{k}.png', optimize=True)
    # The light theme shares pictures and only differs in the ink of the actions.
    open(root + '/index.theme', 'w').write(f'[Icon Theme]\nName={theme}\nComment=ORVA\nInherits={"" if theme == "ORVA" else "ORVA,"}{parent},hicolor\nDirectories=128\n\n[128]\nSize=128\nType=Scalable\nMinSize=8\nMaxSize=512\n')
