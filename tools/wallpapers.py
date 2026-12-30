#!/usr/bin/env python3
"""Put the pictures in os/wallpapers into the build tree's copy of MAGI-R4 Audio.

    wallpapers.py SOURCE_DIR BUILD_APP_DIR
"""
import os, re, subprocess, sys
from PIL import Image, ImageOps

src, app = sys.argv[1], sys.argv[2]
if not os.path.isdir(src):
    sys.exit(0)
SCREEN = (750, 1334)
# the picture each theme puts up; MAGI-R4's own one stays in the picker as wp_<theme>_magi
THEME = {"unit_01": "shinji/wp12767628.jpg", "unit_00": "rei/1018819.png",
         "unit_02": "asuka/wp12767647.jpg", "magi_amber": "evangelion/777463.png"}
drawable = os.path.join(app, "res/drawable-nodpi")
for f in os.listdir(drawable):
    if f.startswith("wp_own_"):
        os.remove(os.path.join(drawable, f))

def put(picture, name):
    ImageOps.fit(Image.open(picture).convert("RGB"), SCREEN, Image.LANCZOS).save(
        os.path.join(drawable, name + ".jpg"), quality=92)

xml = os.path.join(app, "res/xml/wallpapers.xml")
text = open(xml).read()
for theme, picture in THEME.items():
    picture = os.path.join(src, picture)
    if not os.path.exists(picture):
        continue
    own = os.path.join(drawable, f"wp_{theme}.png")
    if os.path.exists(own):   # MAGI-R4's one stays in its collection under another name
        os.replace(own, os.path.join(drawable, f"wp_{theme}_magi.png"))
        text = text.replace(f'"@drawable/wp_{theme}"', f'"@drawable/wp_{theme}_magi"')
    put(picture, "wp_" + theme)

collections, titles, videos, count = "", "", [], 0
for folder in sorted(os.listdir(src)):
    path = os.path.join(src, folder)
    if not os.path.isdir(path):
        continue
    key = re.sub(r"[^a-z0-9]", "_", folder.lower())
    entries = []
    for f in sorted(os.listdir(path)):
        if f.lower().endswith((".jpg", ".jpeg", ".png", ".webp")):
            name = f"wp_own_{key}_{len(entries) + 1:02d}"
            put(os.path.join(path, f), name)
            entries.append(f'        <static-wallpaper id="{name}" src="@drawable/{name}" />\n')
        elif f.lower().endswith(".mp4"):
            videos.append(os.path.join(path, f))
    if entries:
        count += len(entries)
        titles += f'    <string name="wp_folder_{key}" translatable="false">{folder.capitalize()}</string>\n'
        collections += (f'    <category id="{key}" title="@string/wp_folder_{key}">\n'
                        + "".join(entries) + "    </category>\n")
open(xml, "w").write(text.replace("</wallpapers>", collections + "</wallpapers>"))
strings = os.path.join(app, "res/values/wallpapers.xml")
text = open(strings).read()
open(strings, "w").write(text.replace("</resources>", titles + "</resources>"))

if videos:
    raw = os.path.join(app, "res/raw")
    os.makedirs(raw, exist_ok=True)
    # no sound track: a wallpaper must not open an audio output
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", videos[0], "-an", "-c:v", "copy",
                    os.path.join(raw, "live_wallpaper.mp4")], check=True)
    # its picture in the live wallpaper list
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", "2", "-i", videos[0], "-frames:v", "1",
                    "-vf", "scale=360:-2", os.path.join(drawable, "live_wallpaper_thumb.jpg")], check=True)
    open(os.path.join(app, "res/xml/video_wallpaper.xml"), "w").write(
        '<?xml version="1.0" encoding="utf-8"?>\n<wallpaper xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:thumbnail="@drawable/live_wallpaper_thumb" />\n')
    manifest = os.path.join(app, "AndroidManifest.xml")
    text = open(manifest).read()
    if ".VideoWallpaper" not in text:
        service = """        <service android:name=".VideoWallpaper" android:exported="true" android:label="Unit-01 live"
            android:permission="android.permission.BIND_WALLPAPER">
            <intent-filter><action android:name="android.service.wallpaper.WallpaperService" /></intent-filter>
            <meta-data android:name="android.service.wallpaper" android:resource="@xml/video_wallpaper" />
        </service>
    </application>"""
        open(manifest, "w").write(text.replace("    </application>", service))
print(f"wallpapers: {count} added, live: {len(videos[:1])}")
