#!/usr/bin/env python3
"""Verificación independiente de geometría y recursos; no ejecuta Kotlin ni Android."""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
from PIL import Image, ImageChops
import math
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
SKINS = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'app/src/main/assets/skins_bundled'
SRC = ROOT / 'app/src/main/java/mx/isma/winampbolsillo'
ATLAS = ROOT / 'app/src/main/assets/franjas_exp63'
TRAMOS = {
    'musicforever': ('music-forever.wsz', 112, 263),
    'newidea3alienmetalloid': ('New_Idea_3_-_Alien_Metalloid_.wsz', 19, 263),
    'sfcommandskin': ('SFCommandSkin.wsz', 20, 240)
}
EXTERNAL = {
    'bionicav2classicgreen': 'Bionica_v2_classic_green.wsz',
    'snessimcitybyhankola': 'snes_sim_city_by_hankola.wsz'
}
def posbar(n):
    with ZipFile(SKINS/n) as z:
        return Image.open(BytesIO(z.read('kosmofonic-hd/posbar.webp'))).convert('RGBA')
def same(a,b):
    return a.size == b.size and all(c.getbbox() is None for c in ImageChops.difference(a,b).split())
def rnd(x): return math.floor(x+.5)

geo=(SRC/'GeometriaBarra.kt').read_text()
bar=(SRC/'BarraProgreso.kt').read_text()
for name,(file,l,r) in TRAMOS.items():
    assert re.search(r'"'+name+r'" to Tramo\('+str(l-16)+r', '+str(r-16)+r'\)',geo)
    assert posbar(file).width >= 1228 and posbar(file).height >= 40
    assert 16 <= l < r <= 264
    travel=r-l-29
    for step in range(101):
        f=step/100
        x=l+rnd(travel*f)
        draw_center=x+14.5
        assert l<=x and x+29<=r
        assert abs((draw_center-l-14.5)/travel-f)<=0.5/travel+1e-8
        # touch starts at y70, ends y84 (volume ends y70; transport starts y84).
        assert l-5<=draw_center<r+5
    print(f'{name}: 101 posiciones; sprite confinado y error de centro ≤ 0.5 px')

for name,file in EXTERNAL.items():
    assert '"'+name+'"' in bar
    sprite=posbar(file)
    atlas=Image.open(ATLAS/(name+'.png')).convert('RGBA')
    assert atlas.size==(1100,312)
    assert not same(atlas.crop((0,0,1100,104)), atlas.crop((0,104,1100,208)))
    for i,x in enumerate((248,278)):
        assert same(atlas.crop((i*116,240,(i+1)*116,280)),sprite.crop((x*4,0,(x+29)*4,40)))
    for w in [275,320,393,691,720,1080,1440]:
        margin=rnd(w*17/275)
        for step in range(101):
            center=margin+(w-2*margin)*step/100
            assert center-14.5*w/275>=0 and center+14.5*w/275<=w
    print(f'{name}: ambos sprites exactos, atlas válido; 707 posiciones sin recortes')
