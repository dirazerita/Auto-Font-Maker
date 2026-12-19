#!/usr/bin/env python3
"""Bantu CI: ubah error Gradle/JUnit menjadi anotasi GitHub, dan ringkas tangkapan layar uji UI."""
import base64
import glob
import io
import os
import re
import sys
import xml.etree.ElementTree as ET


def esc(s):
    return s.replace("%", "%25").replace("\r", "").replace("\n", "%0A")


def errors(log_path):
    root = os.getcwd().replace("\\", "/")
    n = 0
    if os.path.exists(log_path):
        for line in open(log_path, encoding="utf-8", errors="replace"):
            m = re.match(r"^e: file:///?(.*?):(\d+):(\d+) (.*)$", line.strip())
            if m and n < 40:
                path = m.group(1).replace("\\", "/")
                if path.startswith(root.lstrip("/")) or path.startswith(root):
                    path = path[path.find(root.lstrip("/")) + len(root.lstrip("/")):].lstrip("/")
                print(f"::error file={path},line={m.group(2)},col={m.group(3)}::{esc(m.group(4))}")
                n += 1
    for xml in glob.glob("**/build/test-results/test/*.xml", recursive=True):
        for case in ET.parse(xml).getroot().iter("testcase"):
            for f in list(case.findall("failure")) + list(case.findall("error")):
                msg = (f.get("message") or "") + "\n" + (f.text or "")[:1500]
                print(f"::error title=Test {case.get('classname')}.{case.get('name')}::{esc(msg)}")
                n += 1
    if os.path.exists(log_path):
        tail = open(log_path, encoding="utf-8", errors="replace").read()[-3000:]
        print(f"::error title=Akhir log build::{esc(tail)}")


def shot(path):
    from PIL import Image
    if not os.path.exists(path):
        print(f"::warning::tidak ada {path}")
        return
    src = Image.open(path).convert("RGB")
    # Anotasi dibatasi 4096 karakter dan 10 per langkah: kecilkan sampai muat.
    size, limit = 3900, 9
    for width, q in ((1100, 60), (960, 55), (860, 50), (760, 45), (640, 40), (520, 35)):
        img = src.copy()
        img.thumbnail((width, width))
        buf = io.BytesIO()
        img.save(buf, "WEBP", quality=q, method=6)
        data = base64.b64encode(buf.getvalue()).decode()
        if len(data) <= size * limit:
            break
    parts = [data[i:i + size] for i in range(0, len(data), size)][:limit]
    name = os.path.basename(path)
    for i, p in enumerate(parts):
        print(f"::notice title=shot {name} {i + 1}/{len(parts)}::{p}")


if __name__ == "__main__":
    try:
        {"errors": errors, "shot": shot}[sys.argv[1]](sys.argv[2])
    except Exception:
        import traceback
        print(f"::error title=ci_report gagal::{esc(traceback.format_exc())}")
        if os.path.exists("build.log"):
            print(f"::error title=Akhir log build::{esc(open('build.log', encoding='utf-8', errors='replace').read()[-3000:])}")
