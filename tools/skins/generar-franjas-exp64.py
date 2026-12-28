#!/usr/bin/env python3
"""Atlas de dos franjas adicionales, a partir del POSBAR HD original (Pillow).
Uso: python tools/skins/generar-franjas-exp64.py [directorio-de-wsz]
No modifica .wsz. Cada fila 1100x104, perillas 116x104 en la tercera.
"""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
from PIL import Image, ImageDraw
import sys

ROOT = Path(__file__).resolve().parents[2]
SKINS = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'app/src/main/assets/skins_bundled'
DEST = ROOT / 'app/src/main/assets/franjas_exp63'
S, W, H = 4, 1100, 104

def rect(d, xy, fill, outline=None, width=1):
    d.rectangle(tuple(round(v*S) for v in xy), fill=fill, outline=outline, width=width*S)

def polygon(d, xy, fill, outline=None):
    d.polygon([(round(x*S), round(y*S)) for x,y in xy], fill=fill, outline=outline)

def lerp(a,b,t):
    return tuple(round(x+(y-x)*t) for x,y in zip(a,b))

def grad(im, top, middle, bottom):
    d=ImageDraw.Draw(im)
    for y in range(H):
        f=y/(H-1)
        c=lerp(top,middle,f*2) if f<.5 else lerp(middle,bottom,(f-.5)*2)
        d.line((0,y,W-1,y), fill=c)

def bionica(active):
    im=Image.new('RGBA',(W,H))
    grad(im,(33,38,43),(113,124,135),(24,29,33))
    d=ImageDraw.Draw(im)
    polygon(d,[(0,0),(275,0),(275,3),(269,7),(269,19),(275,23),(275,26),(0,26),(0,23),(6,19),(6,7),(0,3)], '#313940')
    polygon(d,[(7,3),(268,3),(273,8),(273,18),(268,23),(7,23),(2,18),(2,8)], '#858e98')
    polygon(d,[(8,4),(267,4),(271,8),(271,18),(267,22),(8,22),(4,18),(4,8)], '#3c444c')
    polygon(d,[(12,7),(263,7),(268,12),(268,14),(263,19),(12,19),(7,14),(7,12)], '#11171c')
    rect(d,(13,9,262,17),'#6d756a')
    rect(d,(14,10,261,16),'#242a24')
    rect(d,(15,11,260,15),'#353c23' if not active else '#a49a22')
    rect(d,(16,12,259,14),'#4e5129' if not active else '#dfd040')
    if active: rect(d,(17,12,258,12.5),'#fff1a3')
    for x in (7,268):
        d.ellipse((round((x-2)*S),round(11*S),round((x+2)*S),round(15*S)),fill='#141a1f',outline='#b4bec7',width=S)
    for x in range(28,250,16):
        rect(d,(x,6,x+2,7),'#20272c')
        rect(d,(x,19,x+2,20),'#77828b')
    return im

def city(active):
    im=Image.new('RGBA',(W,H),'#071923'); d=ImageDraw.Draw(im)
    rect(d,(0,0,274.75,25.75),'#071923')
    rect(d,(0,0,274.75,1),'#163444')
    rect(d,(0,25,274.75,25.75),'#01070b')
    rect(d,(4,3,270,22),'#112c3e')
    rect(d,(5,4,269,21),'#245e7d')
    rect(d,(6,5,268,20),'#081b29')
    rect(d,(12,8,263,17),'#051018')
    # Pixel signs and a stepped, horizontally segmented route. No decorative graphics cross the thumb.
    for x in range(16,258,7):
        rect(d,(x,10,x+5,15),'#14384d' if not active else '#2789b8')
        rect(d,(x,10,x+5,11),'#2c5971' if not active else '#9ee9ff')
        rect(d,(x,14,x+5,15),'#0c2336' if not active else '#155a83')
    for x in range(9,268,10):
        rect(d,(x,5,x+2,6),'#30516a')
        rect(d,(x,19,x+2,20),'#30516a')
    for x in (8,266):
        rect(d,(x-1,12,x+1,14),'#e6b52f')
    return im

def generate(filename, name, renderer):
    with ZipFile(SKINS / filename) as z:
        pb=Image.open(BytesIO(z.read('kosmofonic-hd/posbar.webp'))).convert('RGBA')
    assert pb.width>=1228 and pb.height>=40
    atlas=Image.new('RGBA',(W,H*3))
    atlas.paste(renderer(False),(0,0))
    atlas.paste(renderer(True),(0,H))
    # 29x10 logical pixels: preserve the native sprite, aspect and both states at 4x.
    for index,x in enumerate((248,278)):
        sprite=pb.crop((x*S,0,(x+29)*S,10*S))
        atlas.paste(sprite,(index*29*S,H*2+8*S))
    DEST.mkdir(parents=True,exist_ok=True)
    atlas.save(DEST/(name+'.png'),optimize=True)

if __name__=='__main__':
    generate('Bionica_v2_classic_green.wsz','bionicav2classicgreen',bionica)
    generate('snes_sim_city_by_hankola.wsz','snessimcitybyhankola',city)
