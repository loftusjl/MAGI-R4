#!/usr/bin/env python3
"""Put Widevine L3 into the layer from Google's Pixel 3a firmware (Android 11, RQ3A.211001.001).

Google's files: for a personal build only, never committed or redistributed (docs/drm-playback.md).
usage: widevine.py <factory zip> <vndk30 arm64 libcrypto.so> <vendor/magir4/widevine>
"""
import hashlib
import io
import pathlib
import shutil
import subprocess
import sys
import tempfile
import zipfile

SHA256 = "2a1befeafe28dc9709681a3517ca30637b6ea5dcfa70b3a69ab9750e9faa601c"
SERVICE = "android.hardware.drm@1.3-service.widevine"
FILES = {"/bin/hw/" + SERVICE: SERVICE, "/lib64/libwvhidl.so": "libwvhidl.so",
         "/lib64/libprotobuf-cpp-lite-3.9.1.so": "libprotobuf-cpp-lite-3.9.1.so"}


def swap(data, old, new):
    """Replace one NUL-terminated string with one of the same length: the code holds the length, not just the bytes."""
    assert len(new) == len(old) and data.count(old + b"\0") == 1, old
    return data.replace(old + b"\0", new + b"\0")


def main(factory, libcrypto, out):
    with open(factory, "rb") as f:
        assert hashlib.file_digest(f, "sha256").hexdigest() == SHA256, "not the expected firmware"
    out = pathlib.Path(out)
    blobs = out / "blobs"
    blobs.mkdir(parents=True, exist_ok=True)
    for f in (pathlib.Path(__file__).parent.parent / "widevine").iterdir():
        shutil.copy(f, out)
    with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(factory) as z:
        inner = next(n for n in z.namelist() if "/image-" in n)
        with zipfile.ZipFile(io.BytesIO(z.read(inner))) as images:
            images.extract("vendor.img", tmp)
        raw = f"{tmp}/vendor.raw"
        subprocess.run(["simg2img", f"{tmp}/vendor.img", raw], check=True)
        for path, name in FILES.items():
            subprocess.run(["debugfs", "-R", f"dump {path} {blobs / name}", raw], check=True, capture_output=True)
            assert (blobs / name).stat().st_size, path
    library = blobs / "libwvhidl.so"
    data = swap(library.read_bytes(), b"libcrypto.so", b"libcryptv.so")
    # /data/vendor is closed to system services
    library.write_bytes(swap(data, b"/data/vendor/mediadrm/IDM", b"/data/misc/magidrm////IDM"))
    (blobs / "libcryptv.so").write_bytes(swap(pathlib.Path(libcrypto).read_bytes(), b"libcrypto.so", b"libcryptv.so"))


main(*sys.argv[1:])
