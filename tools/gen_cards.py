"""Tarjetas de los modos por objetivos: foto del mapa y un símbolo. Uso: gen_cards.py modo foto.png"""
import os, sys
from PIL import Image, ImageDraw
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'armas', 'textures', 'gui')
mode, photo = sys.argv[1:]
im = Image.open(photo).convert('RGBA').resize((1280, 720)); o = Image.new('RGBA', im.size); d = ImageDraw.Draw(o)
R, B, W, K = (229, 72, 77, 235), (76, 155, 232, 235), (244, 246, 248, 240), (16, 19, 24, 215)
def diamond(x, y, s, c):
    d.polygon([(x, y - s - 12), (x + s + 12, y), (x, y + s + 12), (x - s - 12, y)], fill=K); d.polygon([(x, y - s), (x + s, y), (x, y + s), (x - s, y)], fill=c)
if mode == 'flag':
    for x, c in ((420, R), (860, B)):
        d.rectangle((x - 8, 130, x + 8, 430), fill=W); s = 1 if x < 600 else -1; d.polygon([(x + 8 * s, 135), (x + 170 * s, 185), (x + 8 * s, 245)], fill=c)
elif mode == 'dom':
    for x, c, bars in ((330, R, 'A'), (640, W, 'B'), (950, B, 'C')):
        d.rectangle((x - 95, 175, x + 95, 365), fill=K); d.rectangle((x - 95, 175, x + 95, 365), outline=c, width=12); y0, y1 = 210, 330
        if bars == 'A': d.line([(x - 45, y1), (x, y0), (x + 45, y1)], fill=c, width=22, joint='curve'); d.line([(x - 26, 292), (x + 26, 292)], fill=c, width=18)
        if bars == 'B': d.line([(x - 34, y0), (x - 34, y1)], fill=c, width=22); [d.arc((x - 70, a, x + 42, b), -90, 90, fill=c, width=20) for a, b in ((y0 - 10, 278), (262, y1 + 10))]
        if bars == 'C': d.arc((x - 50, y0 - 8, x + 60, y1 + 8), 50, 310, fill=c, width=22)
elif mode == 'infect':
    G = (142, 210, 62, 245); d.ellipse((520, 150, 760, 390), fill=K)
    for a in (-90, 30, 150):
        import math; x, y = 640 + 52 * math.cos(math.radians(a)), 270 + 52 * math.sin(math.radians(a)); d.ellipse((x - 48, y - 48, x + 48, y + 48), outline=G, width=18)
    d.ellipse((618, 248, 662, 292), fill=G)
elif mode == 'shuffle':
    d.rounded_rectangle((520, 150, 760, 390), 34, fill=K); d.rounded_rectangle((540, 170, 740, 370), 26, fill=W)
    for x, y in ((585, 215), (695, 215), (640, 270), (585, 325), (695, 325)): d.ellipse((x - 20, y - 20, x + 20, y + 20), fill=(24, 28, 34, 255))
elif mode == 'heist':
    d.ellipse((510, 140, 770, 400), fill=K); d.ellipse((530, 160, 750, 380), fill=(150, 158, 168, 255)); d.ellipse((556, 186, 724, 354), fill=(92, 100, 110, 255))
    for a in range(0, 180, 45):
        import math; x, y = 74 * math.cos(math.radians(a)), 74 * math.sin(math.radians(a)); d.line([(640 - x, 270 - y), (640 + x, 270 + y)], fill=(242, 169, 59, 255), width=14)
    d.ellipse((612, 242, 668, 298), fill=(242, 169, 59, 255))
else:
    d.ellipse((530, 170, 750, 390), fill=K); d.ellipse((545, 185, 735, 375), fill=R); d.rectangle((615, 135, 665, 190), fill=K); d.line([(640, 140), (670, 95), (730, 85)], fill=W, width=14); d.ellipse((715, 65, 755, 105), fill=(242, 169, 59, 255))
    d.line([(640, 280), (640, 215)], fill=W, width=14); d.line([(640, 280), (690, 280)], fill=W, width=14)
Image.alpha_composite(im, o).convert('RGB').resize((320, 180), Image.LANCZOS).save(os.path.join(OUT, f'mini_{mode}.png'), optimize=True)
