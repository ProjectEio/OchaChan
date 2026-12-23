"""Standalone ARM64 FEXCore plugin. Does not use Wine or rebuild the APK."""
import argparse
import hashlib
import inspect
import json
import os
import shutil
import subprocess
import sys
import tarfile
import tempfile
import urllib.request
from pathlib import Path

if __package__:
    from .android_env import LLVM, NDK, ROOT, SDK
    from .engine_pack import distribute, package_module
else:
    from android_env import LLVM, NDK, ROOT, SDK
    from engine_pack import distribute, package_module

PROJECT = ROOT / "plugins/pvz/fex"
OUT = ROOT / "build/pvz/fex"
SOURCE = "https://codeload.github.com/FEX-Emu/FEX/tar.gz/refs/tags/FEX-2611.1"
SHA = "d173f6e1cb30bca4fbb86456a4c8ae33bfcae20350057f7c665b6bd8e3dd3fce"

def modify(root):
    def edit(name, a, b):
        file = root / name
        s = file.read_text(encoding="utf8")
        if s.count(a) != 1:
            raise ValueError(f"Unknown source {file}: {a}")
        file.write_text(s.replace(a, b), encoding="utf8", newline="\n")

    top = root / "CMakeLists.txt"
    s = top.read_text(encoding="utf8").split("add_subdirectory(FEXCore/)")[0]
    s = s.replace("WIN32 OR CMAKE_SYSTEM_NAME", "ANDROID OR WIN32 OR CMAKE_SYSTEM_NAME")
    s += """add_compile_options(-include ${OCHA_FEX}/atomic_ref.hpp)
add_subdirectory(FEXCore/)
include("${OCHA_FEX}/android.cmake")
"""
    top.write_text(s, encoding="utf8", newline="\n")
    source = "FEXCore/Source/"
    for file in (root / "FEXCore").rglob("*"):
        if file.suffix in (".cpp", ".h") and file.is_file():
            text = file.read_text(encoding="utf8")
            if "std::atomic_ref" in text:
                file.write_text(text.replace("std::atomic_ref", "ocha_ndk::atomic_ref"),
                                encoding="utf8", newline="\n")
    file = root / source / "CMakeLists.txt"
    file.write_text(file.read_text().replace('"python3"', '"${Python_EXECUTABLE}"')
                    .replace('  DEPENDS "${OUTPUT_MAN_NAME_COMPRESS}")', ')'), newline="\n")
    edit(source + "Utils/AllocatorHooks.cpp", "return ::valloc(size);",
         "return ::memalign(sysconf(_SC_PAGESIZE), size);")
    file = root / source / "Utils/FileUtils.cpp"
    file.write_text("#include <sys/syscall.h>\n" + file.read_text().replace(
        "getdents64(", "syscall(SYS_getdents64, "), newline="\n")
    # Private 32-bit gates. Fast calls resume in the dispatcher. Frame waits
    # return directly to the host, without POSIX signals or unwinding the JIT.
    edit(source + "Interface/Core/OpcodeDispatcher.cpp", "    uint8_t Literal = Op->Src[0].Literal();",
         """    uint8_t Literal = Op->Src[0].Literal();
    if (!Is64BitMode && Literal == 0xf1) {
      SyscallOp(Op, false);
      return;
    }
    if (!Is64BitMode && Literal == 0xf2) {
      CalculateDeferredFlags();
      _StoreContextGPR(GetGPROpSize(), GetRelocatedPC(Op, -Op->InstSize), offsetof(FEXCore::Core::CPUState, rip));
      FlushRegisterCache();
      _OchaYield();
      return;
    }""")
    edit(source + "Interface/IR/IR.json", '      "Syscall": {',
         '      "OchaYield": {"HasSideEffects": true},\n      "Syscall": {')
    edit(source + "Interface/Core/JIT/BranchOps.cpp", "DEF_OP(Syscall) {",
         """DEF_OP(OchaYield) {
  ldr(TMP1, STATE, offsetof(FEXCore::Core::CpuStateFrame, ReturningStackLocation));
  add(ARMEmitter::Size::i64Bit, ARMEmitter::Reg::rsp, TMP1.R(), 0);
  ldr(TMP1, STATE, offsetof(FEXCore::Core::CpuStateFrame, Pointers.ThreadStopHandlerSpillSRA));
  br(TMP1);
}

DEF_OP(Syscall) {""")


def prepare(offline):
    sources = json.loads((PROJECT / "sources.json").read_text())
    stamp = hashlib.sha256(inspect.getsource(modify).encode() + (PROJECT / "sources.json").read_bytes()).hexdigest()
    dest = OUT / "src"
    marker = dest / "recipe"
    if marker.exists() and marker.read_text() == stamp:
        return dest
    with tempfile.TemporaryDirectory(dir=OUT) as stage:
        for name, (url, digest) in {"": (SOURCE, SHA), **sources}.items():
            file = OUT / (f"fex-{name}.tgz" if name else "fexsrc.tgz")
            if not file.is_file() or hashlib.sha256(file.read_bytes()).hexdigest() != digest:
                if offline:
                    raise ValueError(f"Missing offline input {file}")
                data = urllib.request.urlopen(url, timeout=120).read()
                if hashlib.sha256(data).hexdigest() != digest:
                    raise ValueError(f"Source mismatch {url}")
                file.write_bytes(data)
            folder = Path(stage) / "External" / name if name else Path(stage)
            with tarfile.open(file) as archive:
                for item in archive:
                    if item.isfile() and "/" in item.name:
                        item.name = item.name.split("/", 1)[1]
                        archive.extract(item, folder, filter="data")
        modify(Path(stage))
        shutil.copytree(stage, dest, dirs_exist_ok=True)
        marker.write_text(stamp)
    return dest


def licenses(src):
    yield "External/freetype/LICENSE", (src / "External/freetype/docs/FTL.TXT").read_bytes()
    header = src / "External/SoftFloat-3e/include/SoftFloat-3e/softfloat.h"
    yield "External/SoftFloat-3e/LICENSE", header.read_bytes().split(b"*/", 1)[0] + b"*/\n"
    deps = ("fmt", "xxhash", "range-v3", "unordered_dense", "SoftFloat-3e", "cephes", "tiny-json")
    for folder in (src, src / "FEXCore", *(src / "External" / k for k in deps)):
        for file in sorted(folder.iterdir()):
            if file.is_file() and file.name.lower().startswith(("license", "copying", "copyright")):
                yield file.relative_to(src).as_posix(), file.read_bytes()


def build(offline, jobs, output=None):
    OUT.mkdir(exist_ok=True, parents=True)
    src = prepare(offline)
    cmake = SDK / "cmake/3.22.1/bin/cmake.exe"
    obj = OUT / "android"
    obj.mkdir(exist_ok=True)
    # Bionic iconv has no CP936. Keep the generated lookup table in the build tree.
    table = obj / "pvz_gbk.inc"
    rows = []
    for lead in range(0x81, 0xff):
        codes = [bytes((lead, trail)).decode("gbk", "ignore") for trail in range(64, 255)]
        rows.append(",".join(str(ord(char)) if char else "0" for char in codes) + ",\n")
    content = "".join(rows)
    if not table.exists() or table.read_text(encoding="ascii") != content:
        table.write_text(content, encoding="ascii")
    options = {"CMAKE_TOOLCHAIN_FILE": (NDK / "build/cmake/android.toolchain.cmake").as_posix(),
                   "CMAKE_MAKE_PROGRAM": cmake.with_name("ninja.exe").as_posix(),
                   "ANDROID_ABI": "arm64-v8a", "ANDROID_PLATFORM": "android-34", "ANDROID_STL": "c++_static",
                   "OVERRIDE_VERSION": "FEX-2611.1-ocha", "OVERRIDE_HASH": "4f9c1f1e36443d22d7655477e34f51b95b685bf1",
                   "CMAKE_BUILD_TYPE": "Release", "TUNE_CPU": "generic", "ENABLE_FEX_ALLOCATOR": "OFF",
                   "ENABLE_JEMALLOC_GLIBC_ALLOC": "OFF", "ENABLE_OFFLINE_TELEMETRY": "OFF", "ENABLE_LTO": "ON",
                   "BUILD_TESTING": "OFF", "BUILD_FEXCONFIG": "OFF", "ENABLE_CCACHE": "OFF",
                   "OCHA_FEX": PROJECT.as_posix(), "Python_EXECUTABLE": Path(sys.executable).as_posix()}
    subprocess.run([cmake, "-S", src, "-B", obj, "-GNinja",
                    *(f"-D{k}={v}" for k,v in options.items())], check=True)
    subprocess.run([cmake, "--build", obj, "--target", "pvzfex", "--parallel", str(jobs)], check=True)
    binary = obj / "pvz.so"
    dist = Path(output) if output else ROOT / "build/plugins"
    dist.mkdir(parents=True, exist_ok=True)
    module = dist / "pvz.so"
    subprocess.run([LLVM / "llvm-strip.exe", "-o", module, binary], check=True)
    package_module("pvz", dist, android=True, licenses=licenses(src))
    if output is None:
        release = ROOT / "dist/engines"
        distribute(dist, release, ["pvz"])
        print(release / "pvz.zip")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--offline", action="store_true", default=os.getenv("OCHA_OFFLINE") == "1")
    parser.add_argument("--output", type=Path, help="Build directory, without updating dist")
    parser.add_argument("-j", type=int, default=8)
    args = parser.parse_args()
    build(args.offline, args.j, args.output)
