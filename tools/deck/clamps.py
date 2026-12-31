"""The lock screen deck's clamps, rail and latch: shaded metal parts, written into the app's res/drawable-nodpi."""
import os, numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont
OUT = os.path.abspath(os.path.join(os.path.dirname(__file__), "../../vendor/magir4/app/res/drawable-nodpi"))
S = 4
rng = np.random.default_rng(3)
# the jaws cast no shadow outside themselves: the lock screen's light is under them, and a shadow would dim it
CAST_OUT = True
STEEL, DARK, ORANGE, RUBBER, CHROME = (122,128,138), (52,55,62), (214,104,18), (30,30,33), (186,192,200)

def canvas(w, h): return Image.new("RGBA", (w*S, h*S))
def mask_of(size, draw):
    m = Image.new("L", size); draw(ImageDraw.Draw(m)); return m
def P(pts): return [(x*S, y*S) for x, y in pts]

def part(img, draw, color, bevel=3.0, spec=0.55, brush=10, shadow=6, wear=0.0):
    m = mask_of(img.size, draw)
    a = np.asarray(m, float)/255
    if shadow:
        sh = m.filter(ImageFilter.GaussianBlur(shadow*S*.6))
        s = Image.new("RGBA", img.size, (0,0,0,0)); s.putalpha(sh.point(lambda v: int(v*.7)))
        cast = Image.new("RGBA", img.size)
        cast.alpha_composite(s, (int(shadow*S*.5), int(shadow*S*.8)))
        if not CAST_OUT:   # only onto what is already there
            cast.putalpha(ImageChops.darker(cast.getchannel("A"), img.getchannel("A")))
        img.alpha_composite(cast)
    h = np.asarray(m.filter(ImageFilter.GaussianBlur(bevel*S)), float)/255 * a
    gy, gx = np.gradient(h*bevel*S*2.2)
    n = np.dstack([-gx, -gy, np.ones_like(h)]); n /= np.linalg.norm(n, axis=2, keepdims=True)
    l = np.array([-.45, -.65, .62]); l /= np.linalg.norm(l)
    d = n @ l
    hv = l + [0,0,1]; hv = hv/np.linalg.norm(hv)
    sp = np.clip(n @ hv, 0, 1)**22 * spec
    yy = np.linspace(0, 1, img.size[1])[:, None]
    streak = np.asarray(Image.fromarray((rng.random((img.size[1], 4))*255).astype(np.uint8)).resize(img.size), float)/255 - .5
    grain = rng.random(h.shape) - .5
    shade = (.42 + .75*d) * (1.08 - .2*yy)
    rgb = np.array(color, float)[None,None,:]*shade[...,None] + (sp*230)[...,None] + ((streak*brush*1.6)+grain*brush)[...,None]
    if wear:
        edge = a * (1 - np.clip((h-.55)*2.5, 0, 1))
        chips = np.asarray(Image.fromarray((rng.random((img.size[1]//9, img.size[0]//9))*255).astype(np.uint8)).resize(img.size, Image.BICUBIC), float)/255
        k = ((chips > 1-wear) * (edge > .15))[...,None]
        rgb = np.where(k, np.array(STEEL, float)*shade[...,None] + 40, rgb)
    out = np.dstack([np.clip(rgb, 0, 255), a*255]).astype(np.uint8)
    img.alpha_composite(Image.fromarray(out, "RGBA"))

def rect(x, y, w, h, r=3): return lambda d: d.rounded_rectangle([x*S, y*S, (x+w)*S, (y+h)*S], r*S, fill=255)
def poly(pts): return lambda d: d.polygon(P(pts), fill=255)
def disc(x, y, r): return lambda d: d.ellipse([(x-r)*S, (y-r)*S, (x+r)*S, (y+r)*S], fill=255)
def hexagon(x, y, r, a=.3): return poly([(x+r*np.cos(a+i*np.pi/3), y+r*np.sin(a+i*np.pi/3)) for i in range(6)])

def bolt(img, x, y, r=8):
    part(img, disc(x, y, r), DARK, 1.5, .4, 5, 2)
    part(img, disc(x, y, r*.78), CHROME, 2.5, .8, 6, 0)
    part(img, hexagon(x, y, r*.45, rng.random()), (26,27,30), .6, .1, 2, 0)

def cylinder(img, x, y, w, h, color=CHROME):
    t = np.linspace(-1, 1, h*S)
    v = .28 + .62*np.sqrt(np.clip(1-t*t, 0, 1)) + .7*np.exp(-((t+.45)/.16)**2) + .18*np.exp(-((t-.75)/.1)**2)
    rgb = np.clip(np.array(color)[None,:]*v[:,None], 0, 255)
    a = np.dstack([np.repeat(rgb[:,None,:], w*S, 1), np.full((h*S, w*S), 255)]).astype(np.uint8)
    img.alpha_composite(Image.fromarray(a, "RGBA"), (x*S, y*S))

def stripes(img, x, y, w, h):
    layer = Image.new("RGBA", img.size); d = ImageDraw.Draw(layer)
    d.rectangle([x*S, y*S, (x+w)*S, (y+h)*S], fill=(20,18,16,255))
    for i in range(-h, w, 14):
        d.polygon(P([(x+i, y+h), (x+i+h, y), (x+i+h+7, y), (x+i+7, y+h)]), fill=(232,150,20,255))
    m = mask_of(img.size, rect(x, y, w, h, 1))
    img.paste(layer, (0,0), Image.fromarray(np.minimum(np.asarray(m), np.asarray(layer)[...,3])))

def text(img, x, y, s, size, color, font):
    ImageDraw.Draw(img).text((x*S, y*S), s, font=ImageFont.truetype(font, size*S), fill=color)

JP = next(p for p in ["/usr/share/fonts/noto-cjk/NotoSansCJK-Bold.ttc", "/usr/share/fonts/noto-cjk/NotoSerifCJK-Bold.ttc"] if os.path.exists(p))

def label(c, x): text(c, x, 148, "固\n定", 15, (228,206,160,235), JP)
def jaw(lamp):
    c = canvas(120, 360)
    part(c, poly([(0,30),(38,30),(52,8),(88,8),(96,18),(96,66),(80,82),(62,82),(62,278),(80,278),(96,294),(96,342),(88,352),(52,352),(38,330),(0,330)]), STEEL, 5, .5, 14, 9)
    part(c, poly([(8,44),(40,44),(54,90),(54,270),(40,316),(8,316)]), DARK, 4, .35, 9, 3)
    for y in (18, 292):
        part(c, poly([(54,y),(84,y),(90,y+8),(90,y+42),(80,y+50),(54,y+50)]), ORANGE, 3.5, .45, 8, 3, .28)
        bolt(c, 64, y+25, 8); bolt(c, 80, y+25, 5)
    for y in (22, 296):
        part(c, rect(88, y, 14, 42, 4), RUBBER, 2.5, .18, 5, 3)
        for i in range(6): part(c, rect(94, y+4+i*6, 9, 3, 1), (48,48,52), 1, .15, 2, 0)
    part(c, rect(10, 100, 38, 26), DARK, 2, .2, 4, 2); stripes(c, 14, 104, 30, 18)
    part(c, rect(10, 234, 38, 26), DARK, 2, .2, 4, 2); stripes(c, 14, 238, 30, 18)
    part(c, rect(13, 142, 33, 76), (38,40,45), 2.5, .3, 5, 3)
    g = canvas(120, 360); ImageDraw.Draw(g).ellipse([17*S, 188*S, 42*S, 213*S], fill=lamp+(170,))
    c.alpha_composite(g.filter(ImageFilter.GaussianBlur(7*S)))
    part(c, disc(29.5, 200.5, 10), CHROME, 2, .8, 4, 2)
    part(c, disc(29.5, 200.5, 7), lamp, 3, 1.0, 0, 0)
    for x, y in ((12,52),(40,52),(12,308),(40,308),(54,96),(54,264)): bolt(c, x, y, 5)
    return c

def housing():
    c = canvas(70, 360)
    for y in (46, 290): cylinder(c, 0, y, 62, 16)
    cylinder(c, 0, 164, 40, 32, (128,134,144)); cylinder(c, 30, 170, 34, 20)
    for x in (22, 30): part(c, rect(x, 160, 5, 40, 1), DARK, 1.2, .5, 3, 2)
    part(c, rect(-8, 20, 22, 320, 4), DARK, 4, .35, 12, 7)
    for y in (34, 100, 180, 260, 326): bolt(c, 6, y, 4)
    return c

def rail():
    c = canvas(331, 70)
    part(c, rect(2, 4, 325, 58, 10), STEEL, 5, .45, 14, 6)
    part(c, rect(16, 14, 297, 30, 8), (24,25,28), 3, .15, 3, 0)
    cylinder(c, 24, 23, 281, 9, (150,156,164))
    for i in range(17): part(c, poly([(26+i*16.5,54),(34+i*16.5,46),(38+i*16.5,46),(38+i*16.5,54)]), (40,42,47), .8, .3, 2, 0)
    for x in (9, 320): bolt(c, x, 33, 5)
    return c

def latch():
    c = canvas(74, 66)
    part(c, rect(4, 4, 64, 54, 8), ORANGE, 5, .55, 9, 6, .25)
    part(c, rect(14, 10, 44, 42, 5), DARK, 3, .35, 6, 2)
    for i in range(5): part(c, rect(18+i*8, 14, 4, 34, 2), CHROME, 1.6, .7, 5, 1)
    return c

def save(img, name): img.resize((img.width//2, img.height//2), Image.LANCZOS).save(f"{OUT}/deck_{name.replace('-', '_')}.png", optimize=True)
CAST_OUT = False
for name, col in (("locked",(232,28,40)), ("moving",(255,170,20)), ("open",(110,235,60))):
    j = jaw(col); r = j.transpose(Image.FLIP_LEFT_RIGHT); label(j, 22); label(r, 83); save(j, f"jaw-l-{name}"); save(r, f"jaw-r-{name}")
CAST_OUT = True
h = housing(); save(h, "housing-l"); save(h.transpose(Image.FLIP_LEFT_RIGHT), "housing-r")
save(rail(), "rail"); save(latch(), "latch")
