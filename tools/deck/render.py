#!/usr/bin/env python3
"""The lock screen's tape deck, drawn from M4RT33's own code so the two match.

    python3 -I os/tools/deck/render.py <m4rt33 checkout>

Writes deck_under/over/front/hub.png into the app's res/drawable-nodpi: M4RT33's orange entry plug housing and its
cassette in the MAGI Amber colours, upright on a 750x1334 screen. LockView draws the cover, tape, reels and titles
between the layers. Needs chromium."""
import os, re, subprocess, sys, tempfile

src = open(os.path.join(sys.argv[1], "core/web/index.html")).read()
out = os.path.abspath(os.path.join(os.path.dirname(__file__), "../../vendor/magir4/app/res/drawable-nodpi"))

def between(start, end):
    a = src.index(start)
    return src[a:src.index(end, a)]

kit = between("function bayKit(pre)", "/* Each returns {seat:")
bays = between("const BAY_SEAT", "/* Put the wanted housing")
cassette = between("const P = (a, r, cx, cy)", "box.innerHTML = '<div class=\"cs-stage\">")
styles = "\n".join(l for l in src.splitlines()
                   if re.match(r'\s*(\.cs-|#np-cassette\.art \.cs-strip|/\* outline glow|@font-face\{font-family:"M4RT33 Bay)', l))
# MAGI Amber, as --cs-* work out under it
theme = """:root{--theme-colors-background:#0a0402;--theme-colors-background-alternate:#2a0904;--theme-colors-primary:#ffb020;
--cs-edge:#ffb020;--cs-base:color-mix(in srgb,var(--theme-colors-background) 75%,#101012);
--cs-shell:color-mix(in srgb,var(--cs-edge) 42%,var(--cs-base));--cs-hub:color-mix(in srgb,var(--cs-edge) 16%,#fff);
--cs-hub-d:color-mix(in srgb,var(--cs-edge) 30%,#c8c8c8);--cs-line:var(--cs-edge);
--cs-dark:color-mix(in srgb,var(--cs-base) 60%,#000);--cs-inner:color-mix(in srgb,var(--cs-base) 40%,#000);
--cs-win:color-mix(in srgb,var(--cs-edge) 22%,color-mix(in srgb,var(--theme-colors-background-alternate) 80%,#000))}
html,body{margin:0;padding:0;background:transparent}svg{display:block}
text{font-family:"M4RT33 Bay Mono","M4RT33 Bay Kanji",monospace;letter-spacing:2px}
text.hz-kanji{font-family:"M4RT33 Bay Kanji",serif;font-weight:800}
.hz-off{display:none}.hz-lamp{fill:#7cff3a!important}.hz-chev1{opacity:.72}.hz-chev2{opacity:.44}.cs-chrome,.cs-btn,.cs-keyglow,.cs-hit{display:none}"""

script = """
const vtStub = 0;
%s
%s
%s
const K = bayKit("h-"), b = BAYS["plug-hiby"](K), [sx, sy, sw] = b.seat, k = sw / 711;
const turn = body => '<g transform="translate(750 0) rotate(90)">' + body + '</g>';
const seated = body => turn('<g transform="translate(' + sx + ' ' + sy + ') scale(' + k + ')">' + body + '</g>');
const cut = BACK.indexOf('<path class="cs-rim"'), art = BACK.indexOf('<g id="cs-art"');
const layers = {
  under: turn(b.back) + seated(BACK.slice(0, art)),
  over: seated(BACK.slice(cut)),
  front: seated(FRONT) + turn(b.front),
};
const want = location.hash.slice(1), W = want === "hub" ? 162 : 750, H = want === "hub" ? 162 : 1334;
const view = want === "hub" ? (185.5 - 162 / k / 2) + " " + (179.6 - 162 / k / 2) + " " + 162 / k + " " + 162 / k : "0 0 750 1334";
document.body.innerHTML = '<svg width="' + W + '" height="' + H + '" viewBox="' + view + '">' + DEFS +
  '<defs>' + K.defs.join("") + '</defs>' + (want === "hub" ? hub("l", 185.5, 179.6) : layers[want]) + '</svg>';
""" % (kit, bays, cassette)

with tempfile.TemporaryDirectory() as tmp:
    page = os.path.join(tmp, "deck.html")
    open(page, "w").write('<!doctype html><meta charset="utf-8"><style>%s\n%s</style><body><script>%s</script>'
                          % (theme, styles, script))
    for name in ("under", "over", "front", "hub"):
        w, h = (162, 162) if name == "hub" else (750, 1334)
        shot = os.path.join(out, "deck_%s.png" % name)
        # headless chromium keeps some of the window for itself: ask for more and crop
        subprocess.run(["chromium", "--headless", "--disable-gpu", "--hide-scrollbars", "--user-data-dir=" + tmp + "/p",
                        "--default-background-color=00000000", "--force-device-scale-factor=1",
                        "--virtual-time-budget=4000", "--window-size=%d,%d" % (max(w, 500), h + 200),
                        "--screenshot=" + shot, "file://" + page + "#" + name], check=True, capture_output=True)
        if os.environ.get("DUMP"):
            print(subprocess.run(["chromium", "--headless", "--disable-gpu", "--enable-logging=stderr", "--v=0", "--virtual-time-budget=2000", "--screenshot=" + tmp + "/x.png", "file://" + page + "#" + name], capture_output=True, text=True).stderr[-1500:]); return_ = sys.exit()
        from PIL import Image
        Image.open(shot).crop((0, 0, w, h)).save(shot, optimize=True)
        print(name, os.path.getsize(shot))
