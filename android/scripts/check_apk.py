#!/usr/bin/env python3
"""Refuses an APK with anything of the game in it.

    check_apk.py [--with-shaders] <apk> <native build folder> <game folder>

--with-shaders allows the game's shaders (see build_apk.sh), and nothing else.

Compares with what was made from the game on this computer: the translated
program's own code and the game's files.
"""
import array
import io
import re
import sys
import zipfile
from pathlib import Path

with_shaders = "--with-shaders" in sys.argv
if with_shaders:
    sys.argv.remove("--with-shaders")
apk, build, game = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
translated = re.compile(r"(^|/)(rr6_recomp_(recomp|funcs|init|register|pch)\b[^/]*|sources\.cmake|"
                        r"libmain\.so|codegen\.[^/]*|.*\.(xex|iso|xsh|xpso|sfd|dat))$", re.I)


def contents(data, name):
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        for entry in archive.infolist():
            if entry.is_dir():
                continue
            inner, path = archive.read(entry), f"{name}/{entry.filename}"
            yield path, inner
            if entry.filename.endswith(".zip"):
                yield from contents(inner, path)


# Pieces of the game's executable and of the machine code made from it.
pieces = {}
xex = (game / "default.xex").read_bytes()
for at in range(0x4000, len(xex) - 64, len(xex) // 400):
    pieces[xex[at:at + 48]] = "default.xex"
objects = sorted(build.glob("CMakeFiles/rr6_recompiled.dir/**/*.cpp.o"))
for path in objects:
    data = path.read_bytes()
    for at in range(len(data) // 8, len(data) // 2, len(data) // 60):
        pieces[data[at & ~3:(at & ~3) + 48]] = path.name
# The native renderer's shaders, if this build has them.
if not with_shaders:
    for path in build.glob("**/shader_cache.cpp.o"):
        data = path.read_bytes()
        for at in range(len(data) // 8, len(data) * 7 // 8, len(data) // 200):
            pieces[data[at & ~3:(at & ~3) + 48]] = "the game's shaders"
pieces = {piece: source for piece, source in pieces.items() if len(set(piece)) > 12}
if len(objects) < 40 or len(pieces) < 1000:
    sys.exit("check_apk.py: nothing to compare with")
# By their first eight bytes. Machine code always starts at a multiple of four.
starts = {}
for piece, source in pieces.items():
    starts.setdefault(int.from_bytes(piece[:8], "little"), []).append((piece, source))


def first_piece(data):
    for shift in (0, 4):
        words = array.array("Q", data[shift:shift + (len(data) - shift) // 8 * 8])
        for start in starts.keys() & set(words):
            for piece, source in starts[start]:
                if piece in data:
                    return source
    return None


def check(files):
    problems = []
    for name, data in files:
        if translated.search(name):
            problems.append(f"{name}: comes from the game")
        if source := first_piece(data):
            problems.append(f"{name}: holds a piece of {source}")
        if str(Path.home()).encode() in data:
            problems.append(f"{name}: names a folder of this computer")
    return problems


reference = build / "libmain.so"
if not check([("reference", reference.read_bytes())]):
    sys.exit("check_apk.py: the check does not even find the game in the game's own library")
files = list(contents(apk.read_bytes(), apk.name))
problems = check(files)
if problems:
    sys.exit("Something of the game is in the APK:\n  " + "\n  ".join(problems))
print(f"Checked {len(files)} files against {len(pieces)} pieces of the game: none in the APK"
      + (" BUT ITS SHADERS: never pass it on." if with_shaders else "."))
