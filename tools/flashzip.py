#!/usr/bin/env python3
"""Pack system.img as a zip for TWRP on the R4, with the installer of the Android 14 build (test19).

The installer checks the model, vendor, slot and vbmeta, grows system_<slot> if needed, writes only that partition and
reads it back. A "test" zip runs the checks and writes nothing.

usage: flashzip.py <system.img> <test19 zip> <version> <out folder>
"""
import hashlib
import os
import sys
import zipfile

PART = 512 << 20


def main(image, donor, version, out):
    size = os.path.getsize(image)
    digest = hashlib.sha256()
    with open(image, "rb") as f:
        for block in iter(lambda: f.read(1 << 22), b""):
            digest.update(block)
    with zipfile.ZipFile(donor) as z:
        installer = z.read("META-INF/com/google/android/update-binary").decode()
        script = z.read("META-INF/com/google/android/updater-script")
    done = 'ui_print "MAGI-R4 $VERSION installed."\n'
    assert installer.count(done) == 1
    installer = installer.replace(done, done + 'ui_print "Coming from Android 14: Wipe > Format Data now, or it will '
                                  'not start."\n')
    for kind in ("test", "full"):
        prop = {"device": "R4", "version": version, "kind": kind, "system_size": size,
                "system_sha256": digest.hexdigest(), "system_parts": (size + PART - 1) // PART, "system_part_size": PART}
        path = os.path.join(out, f"magi-r4-{version}-{kind}.zip")
        with zipfile.ZipFile(path + ".tmp", "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
            z.writestr("META-INF/com/google/android/update-binary", installer)
            z.writestr("META-INF/com/google/android/updater-script", script)
            z.writestr("magir4/ota.prop", "".join(f"{k}={v}\n" for k, v in prop.items()))
            if kind == "full":
                with open(image, "rb") as f:
                    for i in range(prop["system_parts"]):
                        with z.open(f"system.img.{i:02d}", "w", force_zip64=True) as piece:
                            left = min(PART, size - i * PART)
                            while left:
                                block = f.read(min(left, 1 << 22))
                                piece.write(block)
                                left -= len(block)
        os.replace(path + ".tmp", path)
        print(path, os.path.getsize(path))


main(*sys.argv[1:])
