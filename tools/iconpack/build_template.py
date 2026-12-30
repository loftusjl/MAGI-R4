#!/usr/bin/env python3
"""Writes the sources of the MAGI-R4 icon pack template (pen board 25).

  build_template.py OUT_DIR

The app fills a copy of this pack on the device (IconPacks.java): it draws each installed app's art into a slot
(res/drawable-nodpi/gNNN.png), lists the apps in assets/appfilter.xml, and puts the chosen style's plate in place of
"under" and "over". The plates use Android's system colours, so the icons follow the theme without being redrawn.
"""
import sys
from pathlib import Path

SLOTS = 400   # IconPacks.SLOTS
ANDROID = "http://schemas.android.com/apk/res/android"
ACCENT, DARK = "@android:color/system_accent1_100", "@android:color/system_neutral1_800"
CLEAR = "#00000000"
# The theme colour ramps (IconPacks.RAMP and SOLID_RAMP): kind of drawable -> the tint of each mask, plate first
RAMPS = {"t": ("neutral1_800", "accent1_600", "accent1_100", "neutral1_50"),
         "s": ("accent1_100", "accent1_600", "neutral1_800", "neutral1_900")}


def octagon(inset):
    """An octagon in a 96x96 space, `inset` in from the edge; IconPacks.octagon() draws the same one."""
    lo, hi = inset, 96 - inset
    cut = (hi - lo) * 0.29
    return f"M{lo + cut:g},{lo:g}H{hi - cut:g}L{hi:g},{lo + cut:g}V{hi - cut:g}L{hi - cut:g},{hi:g}H{lo + cut:g}L{lo:g},{hi - cut:g}V{lo + cut:g}Z"


def icon(layers):
    """A finished icon: a plain picture. An adaptive one is masked to Lawnchair's shape, black where it is clear."""
    return f'<layer-list xmlns:android="{ANDROID}">\n{layers}</layer-list>\n'


def vector(*paths):
    body = "".join(f'  <path android:pathData="{d}" android:fillColor="{fill}" android:strokeColor="{stroke}" '
                   f'android:strokeWidth="{width}"/>\n' for d, fill, stroke, width in paths)
    return (f'<vector xmlns:android="{ANDROID}" android:width="96dp" android:height="96dp"\n'
            f'    android:viewportWidth="96" android:viewportHeight="96">\n{body}</vector>\n')


PLATES = {   # style -> (under the art, over it)
    "octagon": (vector((octagon(3), DARK, CLEAR, 0)), vector((octagon(3), CLEAR, ACCENT, 6))),
    "double": (vector((octagon(2), DARK, ACCENT, 4)), vector((octagon(10), CLEAR, "@android:color/system_accent1_600", 4))),
    "solid": (vector((octagon(2), ACCENT, CLEAR, 0)), vector((octagon(2), CLEAR, CLEAR, 0))),
    "none": (vector((octagon(2), CLEAR, CLEAR, 0)), vector((octagon(2), CLEAR, CLEAR, 0))),   # theme colours only
}


def main(out):
    res, assets = out / "res", out / "assets"
    for d in (res / "drawable", res / "drawable-nodpi", assets):
        d.mkdir(parents=True, exist_ok=True)
    for style, (under, over) in PLATES.items():
        (res / "drawable" / f"under_{style}.xml").write_text(under)
        (res / "drawable" / f"over_{style}.xml").write_text(over)
    (res / "drawable/under.xml").write_text(PLATES["octagon"][0])
    (res / "drawable/over.xml").write_text(PLATES["octagon"][1])
    png = bytes.fromhex("89504e470d0a1a0a0000000d4948445200000001000000010806000000"
                        "1f15c4890000000b49444154789c6360000200000500017a5eab3f0000000049454e44ae426082")
    for i in range(SLOTS):
        (res / "drawable-nodpi" / f"g{i:03d}.png").write_bytes(png)
        (res / "drawable" / f"i{i:03d}.xml").write_text(icon(
            '    <item android:drawable="@drawable/under"/>\n'
            f'    <item android:drawable="@drawable/g{i:03d}"/>\n    <item android:drawable="@drawable/over"/>\n'))
        for m in range(4):
            (res / "drawable-nodpi" / f"m{i:03d}_{m}.png").write_bytes(png)
        for kind, ramp in RAMPS.items():
            masks = "".join(f'  <item><bitmap android:src="@drawable/m{i:03d}_{m}" '
                            f'android:tint="@android:color/system_{colour}"/></item>\n' for m, colour in enumerate(ramp))
            (res / "drawable" / f"{kind}{i:03d}.xml").write_text(icon(
                f'    <item android:drawable="@drawable/under"/>\n{masks}    <item android:drawable="@drawable/over"/>\n'))
    (assets / "appfilter.xml").write_text("<resources/>\n")
    # target 29: the app rewrites this zip on the device, and newer targets demand an aligned resource table
    (out / "AndroidManifest.xml").write_text(
        f'<manifest xmlns:android="{ANDROID}" package="org.magir4.icons" android:versionCode="1">\n'
        '  <application android:hasCode="false" android:label="MAGI-R4 icons">\n'
        '    <activity android:name="android.app.Activity" android:exported="true">\n'
        '      <intent-filter><action android:name="org.adw.ActivityStarter.THEMES"/></intent-filter>\n'
        '      <intent-filter><action android:name="com.novalauncher.THEME"/></intent-filter>\n'
        '    </activity>\n  </application>\n</manifest>\n')


if __name__ == "__main__":
    main(Path(sys.argv[1]))
