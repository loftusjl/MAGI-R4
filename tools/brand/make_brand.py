#!/usr/bin/env python3
"""MAGI-R4 boot logo, boot animation, charger and bootloader battery screens.

The design is board "15 MAGI-R4 branding v2 - MAGI UI kit" in MAGIr4_OS.pen; coordinates here are its 750x1334 ones.

    make_brand.py OUTDIR  ->  boot_logo.png, bootanimation.zip, charger/{animation.txt,magir4_*.png},
                              symbols/<name>.png (4 colours), preview_*.png
"""
import io
import math
import sys
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont, PngImagePlugin

FONTS = Path(__file__).resolve().parent / "fonts"
MINCHO = FONTS / "ShipporiMinchoB1-ExtraBold-subset.ttf"
MONO = FONTS / "ShareTechMono-Regular.ttf"

W, H, FPS = 750, 1334, 30
SS = 2  # supersampling for everything that may be antialiased

ORANGE, AMBER, GREEN, RED = (255, 115, 0), (255, 196, 0), (124, 255, 58), (232, 17, 45)
TXT, MUTED, BLACK = (242, 237, 255), (140, 132, 120), (0, 0, 0)
PLATE, UNLIT, NODE_ON, NODE_OFF = (20, 16, 24), (30, 23, 18), (184, 36, 14), (20, 12, 8)
NODE_DONE = (11, 58, 28)   # a finished node, as on the MAGI consensus lock screen
WAIT = (107, 90, 74)
DIM4 = (107, 102, 96)


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


_fonts = {}


def font(path, px):
    key = (str(path), px)
    if key not in _fonts:
        _fonts[key] = ImageFont.truetype(str(path), px)
    return _fonts[key]


class Canvas:
    """Draws in design coordinates onto an image k times larger."""

    def __init__(self, w, h, k=SS, im=None):
        self.w, self.h, self.k = w, h, k
        self.im = im or Image.new("RGB", (w * k, h * k), BLACK)
        self.d = ImageDraw.Draw(self.im)

    def pts(self, p):
        return [(x * self.k, y * self.k) for x, y in p]

    def poly(self, p, fill):
        self.d.polygon(self.pts(p), fill=fill)

    def rect(self, x, y, w, h, fill):
        self.poly([(x, y), (x + w, y), (x + w, y + h), (x, y + h)], fill)

    def line(self, p, width, fill):
        """A thick polyline with near-mitred joints (the design only bends by 45 or 90 degrees)."""
        for i, ((x0, y0), (x1, y1)) in enumerate(zip(p, p[1:])):
            n = math.hypot(x1 - x0, y1 - y0)
            if not n:
                continue
            ux, uy = (x1 - x0) / n, (y1 - y0) / n
            ext = width / 2 * math.tan(math.pi / 8)
            a = ext if i > 0 else 0
            b = ext if i < len(p) - 2 else 0
            x0, y0, x1, y1 = x0 - ux * a, y0 - uy * a, x1 + ux * b, y1 + uy * b
            px, py = -uy * width / 2, ux * width / 2
            self.poly([(x0 + px, y0 + py), (x1 + px, y1 + py), (x1 - px, y1 - py), (x0 - px, y0 - py)], fill)

    def _face(self, ch, size, face):
        # Share Tech Mono has no Japanese: those characters come from the Mincho face, as in the design
        return font(MINCHO if ord(ch) > 0x2000 else face, int(round(size * self.k)))

    def width(self, s, size, face=MONO, spacing=0):
        return sum(self._face(c, size, face).getlength(c) / self.k + spacing for c in s) - spacing

    def text(self, x, y, s, size, fill, face=MONO, spacing=0):
        base = y + size * (1.03 if face == MINCHO else 0.88)
        for c in s:
            f = self._face(c, size, face)
            if c in "●○":
                r = size * 0.22
                cx, cy = x + size * 0.3, base - size * 0.32
                box = [(cx - r) * self.k, (cy - r) * self.k, (cx + r) * self.k, (cy + r) * self.k]
                self.d.ellipse(box, fill=fill if c == "●" else None, outline=fill, width=max(1, int(2 * self.k)))
            else:
                self.d.text((x * self.k, base * self.k), c, font=f, fill=fill, anchor="ls")
            x += f.getlength(c) / self.k + spacing

    def centre(self, cx, y, s, size, fill, face=MONO, spacing=0):
        self.text(cx - self.width(s, size, face, spacing) / 2, y, s, size, fill, face, spacing)

    def gradient(self, y0, y1, stops, draw):
        """Fill whatever draw(mask_canvas) paints with a vertical gradient from y0 to y1."""
        mask = Canvas(self.w, self.h, self.k, Image.new("L", self.im.size, 0))
        draw(mask)
        column = Image.new("RGB", (1, self.h))
        for y in range(self.h):
            t = min(1.0, max(0.0, (y - y0) / (y1 - y0)))
            for (p0, c0), (p1, c1) in zip(stops, stops[1:]):
                if t <= p1 or p1 == stops[-1][0]:
                    column.putpixel((0, y), mix(c0, c1, min(1.0, max(0.0, (t - p0) / (p1 - p0)))))
                    break
        self.im.paste(column.resize(self.im.size), (0, 0), mask.im)

    def out(self):
        return self.im.resize((self.w, self.h), Image.LANCZOS) if self.k > 1 else self.im


def octagon(x, y, r):
    c = r * 0.586
    return [(x - r + c, y - r), (x + r - c, y - r), (x + r, y - r + c), (x + r, y + r - c),
            (x + r - c, y + r), (x - r + c, y + r), (x - r, y + r - c), (x - r, y - r + c)]


def ring(cv, x, y, r, width, fill):
    outer, inner = octagon(x, y, r + width / 2), octagon(x, y, r - width / 2)
    for i in range(8):
        j = (i + 1) % 8
        cv.poly([outer[i], outer[j], inner[j], inner[i]], fill)


def mark(cv, cx, cy, r, bars=(5, 9, 13, 9, 5)):
    """The badge: angular headphones with signal bars on an octagon plate."""
    u = r / 22

    def P(p):
        return [(cx + (x - 24) * u, cy + (y - 24) * u) for x, y in p]

    cv.poly(octagon(cx, cy, r), PLATE)
    ring(cv, cx, cy, r, r * 0.04, ORANGE)
    cv.line(P([(11, 27), (11, 17), (18, 10), (30, 10), (37, 17), (37, 27)]), 3.6 * u, ORANGE)
    cv.poly(P([(10, 24), (16, 24), (16, 39), (10, 39), (7, 36), (7, 27)]), ORANGE)
    cv.poly(P([(38, 24), (32, 24), (32, 39), (38, 39), (41, 36), (41, 27)]), ORANGE)
    cv.poly(P([(11, 27), (13, 27), (13, 36), (11, 36)]), PLATE)
    cv.poly(P([(35, 27), (37, 27), (37, 36), (35, 36)]), PLATE)
    for i, v in enumerate(bars):
        x = 18.2 + i * 2.5
        cv.poly(P([(x, 31.5 - v / 2), (x + 1.5, 31.5 - v / 2), (x + 1.5, 31.5 + v / 2), (x, 31.5 + v / 2)]), GREEN)


def hazard(cv, x, y, w, h, col):
    i = x
    while i < x + w:
        e = min(i + h, x + w)
        cv.poly([(i, y + h), (min(i + h, x + w), y), (min(e + h, x + w), y), (e, y + h)], col)
        i += h * 2


def brackets(cv, x, y, w, h, col, arm=44, t=8):
    for px, py, dx, dy in ((x, y, 1, 1), (x + w, y, -1, 1), (x + w, y + h, -1, -1), (x, y + h, 1, -1)):
        cv.line([(px, py + dy * arm), (px, py), (px + dx * arm, py)], t, col)


SEG = {"0": "abcdef", "1": "bc", "2": "abged", "3": "abgcd", "4": "fgbc", "5": "afgcd",
       "6": "afgedc", "7": "abc", "8": "abcdefg", "9": "abcdfg"}


def seg7(cv, s, cx, y, h, col):
    w, t, gap = h * 0.54, h * 0.13, h * 0.14
    x = cx - (len(s) * w + (len(s) - 1) * gap) / 2

    def hbar(x, y, n):
        return [(x, y), (x + t / 2, y - t / 2), (x + n - t / 2, y - t / 2), (x + n, y),
                (x + n - t / 2, y + t / 2), (x + t / 2, y + t / 2)]

    def vbar(x, y, n):
        return [(x, y), (x + t / 2, y + t / 2), (x + t / 2, y + n - t / 2), (x, y + n),
                (x - t / 2, y + n - t / 2), (x - t / 2, y + t / 2)]

    for ch in s:
        bars = {"a": hbar(x + t / 2, y + t / 2, w - t), "g": hbar(x + t / 2, y + h / 2, w - t),
                "d": hbar(x + t / 2, y + h - t / 2, w - t), "f": vbar(x + t / 2, y + t / 2, h / 2 - t / 2),
                "b": vbar(x + w - t / 2, y + t / 2, h / 2 - t / 2), "e": vbar(x + t / 2, y + h / 2, h / 2 - t / 2),
                "c": vbar(x + w - t / 2, y + h / 2, h / 2 - t / 2)}
        for k, p in bars.items():
            cv.poly(p, col if k in SEG[ch] else UNLIT)
        x += w + gap


def chevrons(cv, x, y, w, h, n, lit, col, pulse=-1):
    step = w / n
    cw, s = step * 0.55, h * 0.42
    for i in range(n):
        a = x + i * step
        c = (mix(col, TXT, 0.55) if i == pulse else col) if i < lit else UNLIT
        cv.poly([(a, y), (a + cw, y), (a + cw + s, y + h / 2), (a + cw, y + h), (a, y + h), (a + s, y + h / 2)], c)


# ---- boot logo and animation -------------------------------------------------

def logo(cv, mx=375, my=530, mr=170, fade=1.0, bars=(5, 9, 13, 9, 5)):
    def f(c):
        return mix(BLACK, c, fade)

    brackets(cv, 110, 250, 530, 560, f(ORANGE))
    mark(cv, mx, my, mr, bars)
    size, word = 112, "MAGI-R4"
    w = cv.width(word, size, MINCHO)
    cv.gradient(880 + 40, 880 + 130, [(0, f(AMBER)), (1, f(ORANGE))],
                lambda m: m.text(375 - w / 2, 880, word, size, 255, MINCHO))
    hazard(cv, 195, 1050, 360, 20, f(AMBER))
    cv.centre(375, 1095, "起動  AUDIO SYSTEM", 32, f(ORANGE), spacing=6)


NETWORK = ([(40, 330), (150, 440), (300, 440), (375, 515), (375, 1010)],
           [(710, 330), (600, 440), (450, 440), (375, 515)],
           [(375, 690), (250, 815), (160, 815), (160, 860)],
           [(375, 690), (500, 815), (590, 815), (590, 860)],
           [(375, 860), (375, 900)])
NODES = (("1", "STORAGE 記憶", 160), ("2", "AUDIO 音声", 375), ("3", "LIBRARY 書庫", 590))


def network_screen(cv, states, sync, bars, online=False, reveal=1.0, plates=3, march=-1, mpos=(375, 560, 112),
                   pulse=0.0):
    col = GREEN if online else ORANGE
    hazard(cv, 0, 56, 750, 26, col)
    cv.text(48, 108, "完了" if online else "起動", 104, col, MINCHO)
    cv.text(286, 166, "ONLINE" if online else "BOOT", 46, TXT, MINCHO)
    cv.text(52, 250, "MAGI-R4 / 本部", 28, col, spacing=4)
    bottom = 320 + (1010 - 320) * reveal

    def lines(m):
        for p in NETWORK:
            m.line(p, 22, 255)
        if bottom < 1010:
            m.rect(0, bottom, 750, 1100 - bottom, 0)

    cv.gradient(330, 1010, [(0, GREEN), (0.55, AMBER), (1, RED)], lines)
    mark(cv, *mpos, bars)
    for i, (n, name, x) in enumerate(NODES[:plates]):
        s = states[i]
        c = GREEN if s == 2 else AMBER if s == 1 else WAIT
        fill = NODE_OFF if s == 0 else NODE_DONE if s == 2 else mix(NODE_ON, AMBER, pulse)
        cv.poly(octagon(x, 935, 82), fill)
        ring(cv, x, 935, 82, 10, ORANGE if s == 1 else c)
        cv.centre(x, 896, n, 58, c if s == 0 else TXT, MINCHO)
        cv.centre(x, 1035, name, 28, c)
        cv.centre(x, 1072, ("● 承認 READY", "● 同期 SYNC", "○ 待機 WAIT")[2 - s], 22, c)
    cv.text(48, 1138, "同期  SYNCHRONISING", 24, ORANGE)
    seg7(cv, str(sync), 630, 1140, 104, GREEN if sync == 100 else AMBER)
    chevrons(cv, 48, 1190, 450, 56, 14, round(14 * sync / 100), GREEN, march)


def smooth(t):
    t = min(1.0, max(0.0, t))
    return t * t * (3 - 2 * t)


def part0():
    for i in range(18):  # the logo holds, octagon fields ring outward
        cv = Canvas(W, H)
        for k, (r, a) in enumerate(((235, 0.67), (300, 0.33), (360, 0.13))):
            t = smooth((i - k * 3) / 10)
            if t > 0:
                ring(cv, 375, 530, 170 + (r - 170) * t, 5, mix(BLACK, ORANGE, a * min(1.0, (18 - i) / 4)))
        logo(cv)
        yield cv.out()
    for i in range(30):  # the badge settles, lines draw down, plates flip on, sync counts up
        cv = Canvas(W, H)
        m = smooth(i / 8)
        mpos = (375, 530 + 30 * m, 170 - 58 * m)
        plates = min(3, max(0, (i - 10) // 3))
        states = (2 if i >= 20 else 1, 2 if i >= 25 else 1 if i >= 20 else 0, 1 if i >= 25 else 0)
        network_screen(cv, states, min(78, max(0, (i - 12) * 5)), (4, 9, 5, 11, 6), reveal=smooth((i - 3) / 14),
                       plates=plates, mpos=mpos)
        yield cv.out()


def part1():
    n = 30  # one second, seamless
    for i in range(n):
        cv = Canvas(W, H)
        ph = i / n
        bars = [round(8.5 + 3.5 * math.sin(2 * math.pi * (ph + k * 0.23)), 1) for k in range(5)]
        network_screen(cv, (2, 2, 1), 78, bars, march=int(ph * 14) % 11,
                       pulse=0.45 * (0.5 - 0.5 * math.cos(2 * math.pi * ph)))
        yield cv.out()


def part2():
    cv = Canvas(W, H)
    network_screen(cv, (2, 2, 2), 100, (5, 9, 13, 9, 5), online=True)
    done = cv.out()
    black = Image.new("RGB", (W, H), BLACK)
    for _ in range(10):
        yield done
    for i in range(1, 7):
        yield Image.blend(done, black, i / 6)


def bootanimation(path):
    parts = {"part0": list(part0()), "part1": list(part1()), "part2": list(part2())}
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_STORED) as z:  # bootanimation needs STORED entries
        z.writestr("desc.txt", "%d %d %d\nc 1 0 part0\np 0 0 part1\nc 1 0 part2\n" % (W, H, FPS))
        for name, frames in parts.items():
            for i, f in enumerate(frames):
                b = io.BytesIO()
                f.save(b, "PNG")
                z.writestr("%s/%05d.png" % (name, i), b.getvalue())
    return parts


# ---- charger -------------------------------------------------------------------

FW = FH = 488  # square frame, centred on the screen by the charger
PHASES, PHASE_MS = 4, 160


def panel(cv, col, word):
    brackets(cv, 4, 4, FW - 8, FH - 8, col)
    cv.poly([(24, 24), (354, 24), (332, 68), (24, 68)], col)
    cv.text(38, 32, "電源  POWER CELL", 26, BLACK)
    cv.centre(FW / 2, 414, word, 32, col, spacing=4)


def charge_frame(level, phase):
    cv = Canvas(FW, FH)
    col = GREEN if level >= 100 else RED if level < 15 else ORANGE
    word = "充電完了  CHARGED" if level >= 100 else "警告  LOW POWER" if level < 15 else "充電中  CHARGING"
    panel(cv, col, word)
    seg7(cv, str(level), FW / 2 - 6, 100, 200, col)
    cv.text(451 if level >= 100 else 432, 262, "%", 44, col)
    lit = max(1, round(12 * level / 100))
    pulse = -1 if level >= 100 else int(round((lit - 1) * phase / max(1, PHASES - 1)))
    chevrons(cv, 32, 330, 410, 60, 12, lit, col, pulse)
    if col == RED:
        hazard(cv, 24, 458, 440, 18, RED)
    return cv.out()


def fail_frame():
    cv = Canvas(FW, FH)
    panel(cv, RED, "異常  CHARGE ERROR")
    cv.centre(FW / 2, 120, "警告", 150, RED, MINCHO)
    hazard(cv, 32, 330, 410, 40, RED)
    return cv.out()


def charger(out):
    out.mkdir(parents=True, exist_ok=True)
    spec = [(charge_frame(lv, k), PHASE_MS, lv) for lv in range(100) for k in range(PHASES)]
    spec.append((charge_frame(100, 0), 1000, 100))
    n = len(spec)
    # minui's multi-frame PNG: row y of frame k at row y*N + k; tEXt Frames=N
    raw = [f.tobytes() for f, _, _ in spec]
    row = FW * 3
    sheet = Image.frombytes("RGB", (FW, FH * n), b"".join(r[y * row:(y + 1) * row] for y in range(FH) for r in raw))
    meta = PngImagePlugin.PngInfo()
    meta.add_text("Frames", str(n))
    sheet.save(out / "magir4_scale.png", pnginfo=meta)
    fail_frame().save(out / "magir4_error.png")
    # the percent is part of each frame: the charger's own text is drawn transparent with an empty font
    Image.new("L", (96 * 8, 2 * 16), 0).save(out / "magir4_font.png")
    desc = ["# MAGI-R4 charging animation (generated by magir4/branding/make_brand.py)",
            "animation: 30 1 charger/magir4_scale",
            "fail: charger/magir4_error",
            "percent_display: c c 0 0 0 0 charger/magir4_font"]
    desc += ["frame: %d %d %d" % (ms, lv, lv) for _, ms, lv in spec]
    (out / "animation.txt").write_text("\n".join(desc) + "\n")
    return spec


# ---- bootloader battery screens (4 colours, no antialiasing) --------------------

PAL = [BLACK, DIM4, TXT, ORANGE]
SYMBOLS = {  # name: (w, h, Japanese, English, note)
    "battery_symbol_LowBattery": (606, 270, "警告", "LOW BATTERY", "Connect a charger"),
    "battery_symbol_LowBatteryCharging": (606, 270, "充電中", "CHARGING", "Boot when power is safe"),
    "battery_symbol_Nocharger": (606, 270, "接続", "NO CHARGER", "Plug in USB-C"),
    "battery_symbol_NoBattery": (551, 318, "電池無し", "NO BATTERY", "Battery not detected"),
    "battery_symbol_Soc10": (545, 237, "残量", "10%", "Low power"),
    "tsens_thermal_symbol": (551, 318, "高温", "TOO HOT", "Cooling down, please wait"),
    "tsens_thermal_err_symbol": (551, 318, "異常", "SENSOR ERROR", "Temperature cannot be read"),
    "battery_symbol_DebugBoot": (606, 270, "診断", "DEBUG BOOT", "Booting with low battery"),
    "battery_symbol_DebugStay": (584, 270, "待機", "DEBUG HOLD", "Staying in bootloader"),
}


def symbol(name):
    w, h, jp, en, note = SYMBOLS[name]
    cv = Canvas(w, h, 1)
    cv.d.fontmode = "1"
    brackets(cv, 6, 6, w - 12, h - 12, ORANGE)
    hazard(cv, 40, 24, w - 80, 22, ORANGE)
    if name == "battery_symbol_Soc10":
        rows = ((56, 54), (132, 52), (196, 22))
    else:
        rows = ((62, 78), (h * 0.62, 40), (h * 0.8, 24))
    for (y, size), s, col, face in zip(rows, (jp, en, note), (ORANGE, TXT, DIM4), (MINCHO, MONO, MONO)):
        cv.centre(w / 2, int(y), s, size, col, face)
    flat = Image.new("P", (1, 1))
    flat.putpalette([c for p in PAL for c in p])
    im = cv.im.quantize(palette=flat, dither=Image.Dither.NONE)
    return im


def main(out):
    out = Path(out)
    (out / "symbols").mkdir(parents=True, exist_ok=True)
    cv = Canvas(W, H)
    logo(cv)
    boot = cv.out()
    boot.save(out / "boot_logo.png")
    syms = []
    for n in SYMBOLS:
        im = symbol(n)
        im.save(out / "symbols" / (n + ".png"))
        syms.append(im.convert("RGB"))
    parts = bootanimation(out / "bootanimation.zip")
    spec = charger(out / "charger")

    # previews for a human to check: boot frames, charger levels, symbols
    picks = [boot, parts["part0"][14], parts["part0"][34], parts["part1"][8], parts["part2"][0]]
    sheet = Image.new("RGB", (len(picks) * 385, 667), (60, 60, 60))
    for i, f in enumerate(picks):
        sheet.paste(f.resize((375, 667), Image.LANCZOS), (i * 385, 0))
    sheet.save(out / "preview_boot.png")
    chg = [spec[12 * PHASES][0], spec[58 * PHASES + 2][0], spec[-1][0], fail_frame()]
    sheet = Image.new("RGB", (len(chg) * 500, FH), (60, 60, 60))
    for i, f in enumerate(chg):
        sheet.paste(f, (i * 500, 0))
    sheet.save(out / "preview_charger.png")
    sheet = Image.new("RGB", (5 * 620, 2 * 330), (60, 60, 60))
    for i, s in enumerate(syms):
        sheet.paste(s, ((i % 5) * 620, (i // 5) * 330))
    sheet.save(out / "preview_symbols.png")
    print("ok: %d boot frames, %d charger frames" % (sum(map(len, parts.values())), len(spec)))


if __name__ == "__main__":
    main(sys.argv[1])
