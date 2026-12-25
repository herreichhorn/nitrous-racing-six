#!/usr/bin/env python3
"""Puts together what the app needs to make the game on the device.

    make_kit.py [--with-shaders] <native build folder> <output folder> [<clang resource folder>]

--with-shaders allows the native renderer's table of the game's shaders (see
build_apk.sh). Such a kit is for one's own devices only.

The kit holds our own code (compiled), the SDK's and Android's headers and link
libraries, and the options of this very build. It holds nothing of the game: the
device translates and compiles default.xex from the player's own disc
(GameBuilder.java). The folder's layout:

    include/<n>/      the headers the translated code uses, by include folder
    sysroot/, clang/  the same of the NDK and of clang
    lib/              our code, start files and link libraries
    project/          the manifest for the translator
    compile, compile-O0, link    one option per line, with @KIT@, @WORK@
                      and @LIBS@ (the app's library folder)
    ID                changes whenever the kit would build something else
"""
import hashlib
import re
import shlex
import shutil
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

with_shaders = "--with-shaders" in sys.argv
if with_shaders:
    sys.argv.remove("--with-shaders")
build, kit = Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve()
clang_folder = Path(sys.argv[3]).resolve() if len(sys.argv) > 3 else None


def run(*command, **options):
    return subprocess.run([str(word) for word in command], check=True, capture_output=True,
                          text=True, cwd=build, **options).stdout


def fail(text):
    sys.exit("make_kit.py: " + text)


commands = [line for line in run("ninja", "-t", "commands", "main").splitlines()]
compiles = {}
for line in commands:
    match = re.search(r" -c (\S+)$", line)
    if match:
        compiles[Path(match[1]).name] = shlex.split(line)
link = shlex.split(commands[-1].removeprefix(": && ").removesuffix(" && :"))
clang = Path(link[0])
toolchain = clang.parent.parent
sysroot = toolchain / "sysroot"
resources = Path(run(clang, "-print-resource-dir").strip())
generated = next(Path(words[-1]).parent for name, words in compiles.items()
                 if name == "rr6_recomp_init.cpp")
game = generated.parent.parent
translated = sorted(generated.glob("*.cpp"))
if kit.exists():
    shutil.rmtree(kit)
kit.mkdir(parents=True)


def options(name):
    """The options of one source, without input, output and precompiled header."""
    words, result = compiles[name][1:], []
    skip = 0
    for i, word in enumerate(words):
        if skip:
            skip -= 1
        elif word in ("-o", "-c", "-MF", "-MT"):
            skip = 1
        elif word == "-Xclang":
            if i + 1 < len(words) and words[i + 1] not in ("-include-pch", "-include") and \
                    not words[i + 1].startswith("/"):
                fail(f"unknown option for the compiler itself: {words[i + 1]}")
            skip = 1
        elif not re.match(r"-MD$|-g$|-g0$|-W|-ffile-prefix-map=", word):
            result.append(word)
    return result


common = options("rr6_recomp_recomp.0.cpp")
registry = options("rr6_recomp_init.cpp")
for source in translated:
    if options(source.name) not in (common, registry):
        fail(f"{source.name} has options of its own")

# Which headers are used, and from where.
folders = []
words = iter(common)
for word in words:
    if word in ("-isystem", "-I"):
        folders.append(Path(next(words)))
    elif word.startswith("-I"):
        folders.append(Path(word[2:]))


def headers_of(source):
    output = run(clang, *common, "-include", generated / "rr6_recomp_pch.h", "-M", source)
    return {Path(name) for name in shlex.split(output.replace("\\\n", " "))[1:]}


used = set()
with ThreadPoolExecutor(8) as pool:
    for headers in pool.map(headers_of, translated):
        used |= headers
names = {folder: f"include/{i:02d}" for i, folder in enumerate(folders)}
for path in sorted(used):
    if path.is_relative_to(generated):
        continue
    if path.is_relative_to(resources):
        target = kit / "clang" / path.relative_to(resources)
    elif path.is_relative_to(sysroot):
        target = kit / "sysroot" / path.relative_to(sysroot)
    else:
        # The deepest include folder: one can lie inside another.
        home = max((f for f in folders if path.is_relative_to(f)), key=lambda f: len(f.parts),
                   default=None)
        if home is None:
            fail(f"{path} is in no include folder")
        for folder in folders:  # reachable by the same name from each of them
            if path.is_relative_to(folder):
                target = kit / names[folder] / path.relative_to(folder)
                target.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(path, target)
        continue
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(path, target)
if clang_folder:  # the device's compiler needs its own headers, not the NDK's
    shutil.rmtree(kit / "clang", ignore_errors=True)
    source = clang_folder / "include"
    wanted = [str(path.relative_to(resources / "include")) for path in used
              if path.is_relative_to(resources / "include")]
    done = set()
    while wanted:  # and whatever those include
        name = wanted.pop()
        if name in done or not (source / name).is_file():
            continue
        done.add(name)
        target = kit / "clang/include" / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source / name, target)
        wanted += re.findall(r'^\s*#\s*include(?:_next)?\s*[<"]([^>"]+)[>"]',
                             (source / name).read_text(errors="replace"), re.M)
    if not done:
        fail(f"no headers in {source}")


def compile_options(words):
    result, words = [], iter(words)
    for word in words:
        if word in ("-isystem", "-I") or word.startswith("-I"):
            folder = Path(next(words)) if word in ("-isystem", "-I") else Path(word[2:])
            if folder == generated:
                result += ["-isystem", "@WORK@/project/generated/default"]
            elif (kit / names[folder]).exists():
                result += ["-isystem", f"@KIT@/{names[folder]}"]
        elif word.startswith("--sysroot="):
            result.append("--sysroot=@KIT@/sysroot")
        else:
            result.append(word)
    return ["--driver-mode=g++", "-resource-dir", "@KIT@/clang", *result, "-g0", "-w"]


def write(name, lines):
    text = "\n".join(lines) + "\n"
    for folder in (Path.home(), build, toolchain):
        if str(folder) in text:
            fail(f"a folder of this computer got into {name}")
    (kit / name).write_text(text)


write("compile", compile_options(common))
write("compile-O0", compile_options(registry))

# The link, as the compiler would call the linker.
lines = subprocess.run([*link, "-###"], cwd=build, capture_output=True, text=True).stderr
linker = shlex.split(next(line for line in lines.splitlines() if "ld.lld" in line))[1:]
(kit / "lib").mkdir()
strip = toolchain / "bin/llvm-strip"
arguments, own, skip = [], 0, 0
for i, word in enumerate(linker):
    path = build / word
    if skip:
        skip -= 1
    elif word == "-o":
        arguments += ["-o", "@WORK@/libmain.so", "-L@KIT@/lib"]
        skip = 1
    elif word.startswith(("--sysroot", "--dependency-file", "-L")):
        continue
    elif word.endswith((".cpp.o", ".c.o")):
        if Path(word.removesuffix(".o")).name in {source.name for source in translated}:
            continue
        if not own:
            arguments.append("@OBJECTS@")
        if Path(word).name == "shader_cache.cpp.o" and not with_shaders:
            fail("the game's shaders are among our own code (RR6_NATIVE_GPU)")
        name = f"{own:02d}-{Path(word).name}"
        run(strip, "-g", "-o", kit / "lib" / name, path)
        arguments.append(f"@KIT@/lib/{name}")
        own += 1
    elif "/" in word and word.endswith(".so"):
        arguments.append(f"@LIBS@/{Path(word).name}")
    elif word == "-lc++":  # it is in the app anyway
        arguments.append("@LIBS@/libc++_shared.so")
    elif word.startswith("/") or (word.endswith(".a") and not word.startswith("-")):
        run(strip, "-g", "-o", kit / "lib" / path.name, path)
        arguments.append(f"@KIT@/lib/{path.name}")
    else:
        arguments.append(word)
write("link", ["-flavor", "gnu", *arguments])
triple = sysroot / "usr/lib/aarch64-linux-android"
for word in sorted({word for word in arguments if word.startswith("-l")}):
    name = word[3:] if word.startswith("-l:") else f"lib{word[2:]}"
    choices = [triple / "29" / name, triple / name,
               resources / "lib/linux/aarch64" / name] if word.startswith("-l:") else [
        triple / "29" / f"{name}.so", triple / f"{name}.so", triple / f"{name}.a",
        resources / "lib/linux/aarch64" / f"{name}.a"]
    source = next((choice for choice in choices if choice.exists()), None)
    if source is None:
        fail(f"no library for {word}")
    shutil.copyfile(source, kit / "lib" / source.name)
    if source.read_bytes()[:4] not in (b"\x7fELF", b"!<ar"):  # a script naming others
        for other in re.findall(r"-l([\w+]+)", source.read_text()):
            for folder in (triple / "29", triple):
                for end in (".so", ".a"):
                    if (folder / f"lib{other}{end}").exists() and \
                            not list((kit / "lib").glob(f"lib{other}.*")):
                        shutil.copyfile(folder / f"lib{other}{end}",
                                        kit / "lib" / f"lib{other}{end}")

(kit / "project").mkdir()
shutil.copyfile(game / "rr6_recomp_manifest.toml", kit / "project/rr6_recomp_manifest.toml")

# Nothing of the game may be in here.
for path in kit.rglob("*"):
    if path.is_file() and (re.fullmatch(r"(rr6_recomp_(recomp|funcs|init|register|pch)\b.*|"
                                        r"sources\.cmake|codegen\..*)", path.name)
                           or path.suffix.lower() in {".xex", ".iso", ".xsh", ".xpso"}):
        fail(f"{path} comes from the game")
translated_symbols = re.compile(r" [TtDdRrBb] (__imp__)?sub_[0-9A-F]{8}$", re.M)
for path in (kit / "lib").glob("*.cpp.o"):
    found = translated_symbols.search(run(toolchain / "bin/llvm-nm", path))
    if found and "__imp__" in found[0]:
        fail(f"{path} defines a function of the game: {found[0]}")
for path in kit.rglob("*"):
    if path.is_file() and str(Path.home()).encode() in path.read_bytes():
        fail(f"{path} names a folder of this computer")

digest = hashlib.sha256()
for path in sorted(kit.rglob("*")):
    if path.is_file():
        digest.update(str(path.relative_to(kit)).encode() + b"\0")
        digest.update(hashlib.sha256(path.read_bytes()).digest())
(kit / "ID").write_text(digest.hexdigest() + "\n")
size = sum(path.stat().st_size for path in kit.rglob("*") if path.is_file())
print(f"Kit: {sum(1 for p in kit.rglob('*') if p.is_file())} files, {size / 1e6:.1f} MB")
