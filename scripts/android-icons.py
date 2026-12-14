"""Draws the Android launcher icons and splash screens from the game's pixel icons (public/icons).

Run after changing the icons:  python3 scripts/android-icons.py
Pixel art is scaled with nearest-neighbour so it stays crisp.
"""
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / 'android/app/src/main/res'
NAVY = (11, 16, 32, 255)  # #0B1020, the game's background
icon = Image.open(ROOT / 'public/icons/icon-512.png').convert('RGBA')
mask_icon = Image.open(ROOT / 'public/icons/maskable-512.png').convert('RGBA')

def scaled(img, size):
    return img.resize((size, size), Image.NEAREST)

for dpi, legacy in {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}.items():
    d = RES / f'mipmap-{dpi}'
    scaled(icon, legacy).save(d / 'ic_launcher.png')
    # round legacy icon: the maskable art in a circle
    r = scaled(mask_icon, legacy)
    m = Image.new('L', (legacy, legacy), 0)
    ImageDraw.Draw(m).ellipse((0, 0, legacy - 1, legacy - 1), fill=255)
    out = Image.new('RGBA', (legacy, legacy), (0, 0, 0, 0))
    out.paste(r, (0, 0), m)
    out.save(d / 'ic_launcher_round.png')
    # adaptive foreground (108dp canvas; the launcher crops the outer 18dp on each side)
    scaled(mask_icon, legacy * 108 // 48).save(d / 'ic_launcher_foreground.png')

for p in RES.glob('drawable*/splash.png'):
    w, h = Image.open(p).size
    s = min(w, h) * 2 // 5
    canvas = Image.new('RGBA', (w, h), NAVY)
    canvas.paste(scaled(icon, s), ((w - s) // 2, (h - s) // 2))
    canvas.convert('RGB').save(p)
print('icons and splash screens written to', RES)
