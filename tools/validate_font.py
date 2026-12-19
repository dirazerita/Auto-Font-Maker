#!/usr/bin/env python3
"""Validasi font hasil Auto Font Maker dengan fontTools dan OTS (OpenType Sanitizer).

Pemakaian:  python3 tools/validate_font.py font.ttf [font.otf ...]
Butuh:      pip install fonttools opentype-sanitizer
"""
import subprocess
import sys

from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.recordingPen import RecordingPen
from fontTools.ttLib import TTFont


def check(path):
    problems = []
    font = TTFont(path)
    # Paksa semua tabel di-decode (error biner akan muncul di sini).
    for tag in font.keys():
        if tag != "GlyphOrder":
            font[tag]
    gs = font.getGlyphSet()
    cmap = font.getBestCmap()
    if not cmap:
        problems.append("cmap kosong")
    order = font.getGlyphOrder()
    if order[0] != ".notdef":
        problems.append("glif pertama bukan .notdef")
    for name in order:
        rp = RecordingPen()
        gs[name].draw(rp)
        bp = BoundsPen(gs)
        gs[name].draw(bp)
        starts = sum(1 for op, args in rp.value
                     if op == "moveTo" or (op == "qCurveTo" and args and args[-1] is None))
        if starts != sum(1 for op, _ in rp.value if op == "closePath"):
            problems.append(f"{name}: kontur tidak tertutup")
        if name not in (".notdef", "space") and bp.bounds is None:
            problems.append(f"{name}: kosong")
    head = font["head"]
    if head.unitsPerEm != 1000:
        problems.append("unitsPerEm bukan 1000")
    try:
        subprocess.run([sys.executable, "-m", "ots", path, "/dev/null"], check=True,
                       capture_output=True, text=True)
        ots = "lolos"
    except subprocess.CalledProcessError as e:
        ots = "GAGAL: " + (e.stderr or e.stdout).strip()
        problems.append("OTS menolak font")
    name = font["name"].getDebugName(4)
    print(f"{path}: '{name}', {len(order)} glif, {len(cmap or {})} karakter di cmap, OTS {ots}")
    for p in problems:
        print("  -", p)
    return not problems


if __name__ == "__main__":
    ok = all([check(p) for p in sys.argv[1:]])
    sys.exit(0 if ok else 1)
