"""Grano gris de los cuerpos de los jefes; el color lo pone el dibujante. Necesita Pillow y numpy."""
import os, numpy as np
from PIL import Image
r = np.random.default_rng(3); n = r.normal(226, 11, (64, 64)); n -= 16 * (r.random((64, 64)) < .07); n = np.clip(n, 170, 255).astype('uint8')
Image.fromarray(np.dstack([n, n, n, np.full_like(n, 255)])).save(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'armas', 'textures', 'entity', 'jefe.png'), optimize=True)
