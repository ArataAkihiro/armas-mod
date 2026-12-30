"""Aspecto de los botones, campos y fondos de Minecraft. Necesita: pip install pillow"""
import json, os
from PIL import Image, ImageDraw
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'minecraft', 'textures', 'gui')
GOLD = (242, 169, 59, 255)
def save(path, im, border=None):
    p = os.path.join(OUT, path + '.png'); os.makedirs(os.path.dirname(p), exist_ok=True); im.save(p, optimize=True)
    if border is not None: json.dump({'gui': {'scaling': {'type': 'nine_slice', 'width': im.width, 'height': im.height, 'border': border}}}, open(p + '.mcmeta', 'w'))
def box(w, h, fill, line=None, bar=None):
    im = Image.new('RGBA', (w, h), fill); d = ImageDraw.Draw(im)
    if line: d.rectangle((0, 0, w - 1, h - 1), outline=line)
    if bar: d.rectangle((0, 0, 1, h - 1), fill=bar)
    return im
W = 'sprites/widget/'
save(W + 'button', box(200, 20, (28, 33, 41, 225), (58, 66, 78, 255)), 3)
save(W + 'button_highlighted', box(200, 20, (48, 55, 67, 240), GOLD, GOLD), 3)
save(W + 'button_disabled', box(200, 20, (20, 23, 28, 180), (36, 40, 47, 255)), 3)
save(W + 'slider', box(200, 20, (20, 24, 30, 225), (58, 66, 78, 255)), 1)
save(W + 'slider_highlighted', box(200, 20, (28, 33, 41, 235), GOLD), 1)
B = {'left': 2, 'top': 2, 'right': 2, 'bottom': 3}
save(W + 'slider_handle', box(8, 20, (150, 158, 170, 255)), B); save(W + 'slider_handle_highlighted', box(8, 20, GOLD), B)
save(W + 'text_field', box(200, 20, (12, 14, 18, 235), (58, 66, 78, 255)), 1); save(W + 'text_field_highlighted', box(200, 20, (12, 14, 18, 245), GOLD), 1)
T = {'left': 2, 'top': 2, 'right': 2, 'bottom': 0}
def tab(sel, hi):
    im = box(130, 24, (28, 33, 41, 235) if sel else (18, 21, 26, 200)); ImageDraw.Draw(im).rectangle((0, 0, 129, 1), fill=GOLD if sel or hi else (58, 66, 78, 255)); return im
for n, s, h in (('tab', 0, 0), ('tab_highlighted', 0, 1), ('tab_selected', 1, 0), ('tab_selected_highlighted', 1, 1)): save(W + n, tab(s, h), T)
save(W + 'scroller', box(6, 32, (110, 118, 130, 255)), 1); save(W + 'scroller_background', box(6, 32, (14, 16, 20, 200)), 1)
for n, on, hi in (('checkbox', 0, 0), ('checkbox_highlighted', 0, 1), ('checkbox_selected', 1, 0), ('checkbox_selected_highlighted', 1, 1)):
    im = box(17, 17, (12, 14, 18, 235), GOLD if hi else (58, 66, 78, 255))
    if on: ImageDraw.Draw(im).rectangle((4, 4, 12, 12), fill=GOLD)
    save(W + n, im)
save('menu_background', Image.new('RGBA', (16, 16), (12, 14, 18, 150))); save('inworld_menu_background', Image.new('RGBA', (16, 16), (12, 14, 18, 170)))
save('menu_list_background', Image.new('RGBA', (16, 16), (0, 0, 0, 90))); save('inworld_menu_list_background', Image.new('RGBA', (16, 16), (0, 0, 0, 90)))
for n in ('header_separator', 'inworld_header_separator', 'footer_separator', 'inworld_footer_separator'): save(n, Image.new('RGBA', (32, 2), (58, 66, 78, 255)))
for i in range(6): # fondo liso con degradado en vez del paisaje de Minecraft
    im = Image.new('RGBA', (64, 64)); d = ImageDraw.Draw(im)
    for y in range(64):
        k = y / 63 if i < 4 else (0 if i == 4 else 1); d.line((0, y, 63, y), fill=(int(34 - 18 * k), int(40 - 21 * k), int(50 - 26 * k), 255))
    save(f'title/background/panorama_{i}', im)
print('interfaz generada')
