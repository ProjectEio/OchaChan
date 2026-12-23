"""Isolated Windows x64 FEXCore build for pvzfusion. Never modifies the PE32 build."""

import argparse
import hashlib
import inspect
import json
import os
import subprocess
import sys
import tarfile
import tempfile
import urllib.request
from pathlib import Path

if __package__:
    from . import pvz_fex
    from .android_env import LLVM, NDK, ROOT, SDK
    from .engine_pack import distribute, package_module
else:
    import pvz_fex
    from android_env import LLVM, NDK, ROOT, SDK
    from engine_pack import distribute, package_module

PROJECT = ROOT / 'plugins/pvzfusion/fex'
OUT = ROOT / 'build/pvzfusion/fex'


def patch(src):
    # Share only the pinned NDK compatibility and IR generation recipe.
    # This copy has its own private 64-bit yield instruction. No 32-bit gates.
    pvz_fex.modify(src)
    path = src / 'FEXCore/Source/Interface/Core/OpcodeDispatcher.cpp'
    data = path.read_text(encoding='utf8')
    start = data.index('    if (!Is64BitMode && Literal == 0xf1) {')
    end = data.index(
        '      CalculateDeferredFlags();', data.index('if (!Is64BitMode && Literal == 0xf2)', start)
    )
    data = data[:start] + '    if (Is64BitMode && Literal == 0xf2) {\n' + data[end:]
    path.write_text(data, encoding='utf8', newline='\n')


def prepare(offline):
    deps = json.loads((PROJECT / 'sources.json').read_text())
    sources = {'': (pvz_fex.SOURCE, pvz_fex.SHA), **deps}
    recipe = json.dumps(sources) + inspect.getsource(pvz_fex.modify) + inspect.getsource(patch)
    stamp = hashlib.sha256(recipe.encode()).hexdigest()
    src = OUT / ('src-' + stamp[:12])
    if (src / 'recipe').is_file() and (src / 'recipe').read_text() == stamp:
        return src
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        stage = Path(tmp) / 'source'
        for name, (url, digest) in sources.items():
            file = OUT / (f'fex-{name}.tgz' if name else 'fexsrc.tgz')
            if not file.is_file() or hashlib.sha256(file.read_bytes()).hexdigest() != digest:
                if offline:
                    raise ValueError(f'Invalid or missing FEX archive {file}')
                data = urllib.request.urlopen(url, timeout=120).read()
                if hashlib.sha256(data).hexdigest() != digest:
                    raise ValueError(f'Source mismatch {url}')
                file.write_bytes(data)
            folder = stage / 'External' / name if name else stage
            with tarfile.open(file) as archive:
                for member in archive:
                    if member.isfile() and '/' in member.name:
                        member.name = member.name.split('/', 1)[1]
                        archive.extract(member, folder, filter='data')
        patch(stage)
        (stage / 'recipe').write_text(stamp)
        stage.rename(src)
    return src


def licenses(src):
    header = src / 'External/SoftFloat-3e/include/SoftFloat-3e/softfloat.h'
    yield 'External/SoftFloat-3e/LICENSE', header.read_bytes().split(b'*/', 1)[0] + b'*/\n'
    folders = ('fmt', 'xxhash', 'range-v3', 'unordered_dense', 'SoftFloat-3e', 'cephes', 'tiny-json')
    for folder in (src, src / 'FEXCore', *(src / 'External' / k for k in folders)):
        for file in sorted(folder.iterdir()):
            if file.is_file() and file.name.lower().startswith(('license', 'copying', 'copyright')):
                yield file.relative_to(src).as_posix(), file.read_bytes()


def configure(offline):
    src = prepare(offline)
    cmake = SDK / 'cmake/3.22.1/bin/cmake.exe'
    obj = OUT / ('arm64-' + src.name[4:])
    options = {
        'CMAKE_TOOLCHAIN_FILE': (NDK / 'build/cmake/android.toolchain.cmake').as_posix(),
        'CMAKE_MAKE_PROGRAM': cmake.with_name('ninja.exe').as_posix(),
        'ANDROID_ABI': 'arm64-v8a',
        'ANDROID_PLATFORM': 'android-34',
        'ANDROID_STL': 'c++_static',
        'OVERRIDE_VERSION': 'FEX-2611.1-pvzfusion64',
        'OVERRIDE_HASH': '4f9c1f1e36443d22d7655477e34f51b95b685bf1',
        'CMAKE_BUILD_TYPE': 'Release',
        'TUNE_CPU': 'generic',
        'ENABLE_FEX_ALLOCATOR': 'OFF',
        'ENABLE_JEMALLOC_GLIBC_ALLOC': 'OFF',
        'ENABLE_OFFLINE_TELEMETRY': 'OFF',
        'ENABLE_LTO': 'ON',
        'BUILD_TESTING': 'OFF',
        'BUILD_FEXCONFIG': 'OFF',
        'ENABLE_CCACHE': 'OFF',
        'OCHA_FEX': PROJECT.as_posix(),
        'Python_EXECUTABLE': Path(sys.executable).as_posix(),
    }
    subprocess.run(
        [cmake, '-S', src, '-B', obj, '-GNinja', *(f'-D{k}={v}' for k, v in options.items())], check=True
    )
    return src, obj, cmake


def build(offline, jobs, output=None):
    src, obj, cmake = configure(offline)
    subprocess.run([cmake, '--build', obj, '--target', 'pvzfusion', '--parallel', str(jobs)], check=True)
    dist = Path(output) if output else ROOT / 'build/plugins'
    dist.mkdir(parents=True, exist_ok=True)
    subprocess.run([LLVM / 'llvm-strip.exe', '-o', dist / 'pvzfusion.so', obj / 'pvzfusion.so'], check=True)
    package_module('pvzfusion', dist, android=True, licenses=licenses(src))
    if output is None:
        distribute(dist, ROOT / 'dist/engines', ['pvzfusion'])


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--offline', action='store_true', default=os.getenv('OCHA_OFFLINE') == '1')
    parser.add_argument('-j', type=int, default=6)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    build(args.offline, args.j, args.output)
