"""Texturas del barril explosivo. Necesita Pillow."""
import os
from PIL import Image, ImageDraw
O = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'armas', 'textures', 'block')
s = Image.new('RGB', (32, 32), (186, 38, 32)); d = ImageDraw.Draw(s)
for x in range(32): d.line((x, 0, x, 31), fill=(150 + x * 2, 30 + x // 3, 26 + x // 4))
for y in (0, 1, 10, 21, 30, 31): d.line((0, y, 31, y), fill=(98, 18, 16)); d.line((0, min(31, y + 1), 31, min(31, y + 1)), fill=(224, 84, 70))
d.rectangle((9, 12, 22, 20), fill=(245, 196, 40)); d.polygon([(16, 12), (11, 20), (21, 20)], fill=(24, 24, 24)); d.polygon([(16, 15), (14, 19), (18, 19)], fill=(245, 120, 30))
s.save(os.path.join(O, 'barril_lado.png'))
t = Image.new('RGB', (32, 32), (150, 30, 26)); d = ImageDraw.Draw(t); d.ellipse((1, 1, 30, 30), outline=(98, 18, 16), fill=(172, 40, 34), width=2); d.ellipse((9, 7, 14, 12), fill=(60, 60, 64)); d.ellipse((20, 19, 23, 22), fill=(60, 60, 64)); t.save(os.path.join(O, 'barril_tapa.png'))
