#!/usr/bin/env python3
"""The widget clock's seven-segment digits as a font (a widget can only tick seconds in text).

    make_segfont.py OUT.ttf      same segment shapes as MagiPanel
"""
import sys
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

H, W = 1000, 555
T, G, SKEW = W * 0.2, 16, 0.09
LIT = ["abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcfgd"]

def across(cy):
    return [(G, cy), (T / 2 + G, cy - T / 2), (W - T / 2 - G, cy - T / 2), (W - G, cy),
            (W - T / 2 - G, cy + T / 2), (T / 2 + G, cy + T / 2)]

def down(cx, a, b):
    return [(cx, a + G), (cx + T / 2, a + T / 2 + G), (cx + T / 2, b - T / 2 - G), (cx, b - G),
            (cx - T / 2, b - T / 2 - G), (cx - T / 2, a + T / 2 + G)]

SEG = {"a": across(T / 2), "g": across(H / 2), "d": across(H - T / 2), "f": down(T / 2, T / 2, H / 2),
       "b": down(W - T / 2, T / 2, H / 2), "e": down(T / 2, H / 2, H - T / 2), "c": down(W - T / 2, H / 2, H - T / 2)}

def glyph(shapes):
    pen = TTGlyphPen(None)
    for points in shapes:
        # y runs down in these coordinates and up in a font; the lean is to the right at the top
        flipped = [(round(x + (H - y) * SKEW), round(H - y)) for x, y in points]
        area = sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(flipped, flipped[1:] + flipped[:1]))
        if area > 0:   # TrueType outlines run clockwise
            flipped.reverse()
        pen.moveTo(flipped[0])
        for p in flipped[1:]:
            pen.lineTo(p)
        pen.closePath()
    return pen.glyph()

def square(x, y, s):
    return [(x, y), (x + s, y), (x + s, y + s), (x, y + s)]

names = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"]
glyphs = {".notdef": glyph([]), "space": glyph([]), "colon": glyph([square(30, 280, 95), square(10, 660, 95)])}
for i, n in enumerate(names):
    glyphs[n] = glyph([SEG[k] for k in LIT[i]])
order = [".notdef", "space", "colon"] + names
advance = {n: (216 if n == "colon" else 655) for n in order}

fb = FontBuilder(1000, isTTF=True)
fb.setupGlyphOrder(order)
fb.setupCharacterMap({32: "space", ord(":"): "colon", **{48 + i: n for i, n in enumerate(names)}})
fb.setupGlyf(glyphs)
for g in glyphs.values():
    g.recalcBounds(None)
fb.setupHorizontalMetrics({n: (advance[n], getattr(glyphs[n], "xMin", 0)) for n in order})
fb.setupHorizontalHeader(ascent=1000, descent=0)
fb.setupNameTable({"familyName": "MAGI Segments", "styleName": "Regular"})
fb.setupOS2(sTypoAscender=1000, sTypoDescender=0, usWinAscent=1000, usWinDescent=0)
fb.setupPost()
fb.save(sys.argv[1])
