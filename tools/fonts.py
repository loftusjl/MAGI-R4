#!/usr/bin/env python3
"""Adds MAGI-R4's font families to LineageOS's fonts_customization.xml and puts Inter where it had Google Sans.
Safe to run again."""
import re
import sys
from pathlib import Path

FAMILIES = """    <family customizationType="new-named-family" name="inter">
        <font weight="400" style="normal">Inter-Regular.ttf</font>
        <font weight="600" style="normal">Inter-SemiBold.ttf</font>
        <font weight="700" style="normal">Inter-Bold.ttf</font>
        <font weight="800" style="normal">Inter-ExtraBold.ttf</font>
    </family>
    <alias name="inter-medium" to="inter" weight="600" />
    <alias name="inter-bold" to="inter" weight="700" />
    <family customizationType="new-named-family" name="magir4-mincho">
        <font weight="400" style="normal">ShipporiMinchoB1-ExtraBold.ttf</font>
    </family>
"""
SEGMENTS = """    <family customizationType="new-named-family" name="magi-seg">
        <font weight="400" style="normal">MagiSegments.ttf</font>
    </family>
"""
# Android 16's screens ask for Google Sans Flex under many family names: give them all Inter
INTER = {400: "Inter-Regular.ttf", 500: "Inter-SemiBold.ttf", 600: "Inter-SemiBold.ttf", 700: "Inter-Bold.ttf",
         800: "Inter-ExtraBold.ttf"}


def inter(family):
    fonts = re.findall(r'<font\b[^>]*>\s*GoogleSans.*?</font>', family.group(0), re.S)
    if not fonts:
        return family.group(0)
    weights = sorted({int((re.search(r'weight="(\d+)"', f) or [0, 400])[1]) for f in fonts})
    if len(weights) > 1:
        weights = [400, 500, 600, 700, 800]
    body = "".join(f'        <font weight="{w}" style="normal">{INTER[min(INTER, key=lambda k: abs(k - w))]}</font>\n'
                   for w in weights)
    opening = family.group(0)[:family.group(0).index(">") + 1]
    return f"{opening}\n{body}    </family>"


p = Path(sys.argv[1])
s = p.read_text()
s = re.sub(r'<family\b[^>]*>.*?</family>', inter, s, flags=re.S)
if 'magir4-mincho' not in s:
    end = '</fonts-modification>'
    assert end in s, p
    s = s.replace(end, FAMILIES + end)
if 'magi-seg' not in s:   # the widget clock's digits: a launcher only uses system families
    s = s.replace('</fonts-modification>', SEGMENTS + '</fonts-modification>')
p.write_text(s)
