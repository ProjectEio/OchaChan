"""Check the PC package and exercise six actual IDA functions on the connected ARM64 device."""

import argparse
import json
import subprocess
import sys
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WORK = ROOT / 'build/pvzfusion'
PLUGIN = ROOT / 'plugins/pvzfusion'
sys.path.insert(0, str(ROOT / 'tools'))
from android_env import LLVM, SDK  # noqa: E402


def run(*args):
    subprocess.run(args, cwd=ROOT, check=True)


def verify_input():
    exe = WORK / 'parse.exe'
    run(
        'clang++',
        '-std=c++20',
        '-O2',
        '-Wall',
        '-Wextra',
        '-Werror',
        '-D_CRT_SECURE_NO_WARNINGS',
        '-I',
        PLUGIN / 'src',
        '-Iplugins/shared',
        '-Isdk/include',
        'tests/pvzfusion_parse.cpp',
        '-o',
        exe,
    )
    run(exe, WORK / 'fixture/data')


def verify_device():
    wanted = {0x781C00, 0x782070, 0xB6E5A0, 0x74B9C0, 0x74BAA0, 0x74B580}
    library = WORK / 'libpvzfusion_direct.so'
    for f in sorted((WORK / 'full/arm64').glob('*.json')):
        state = json.loads(f.read_text())
        group = wanted.intersection(int(rva) for rva in state)
        if not group:
            continue
        for rva in group:
            row = state[str(rva)]
            if row['status'] != 'object' or row['partial']:
                raise ValueError(f'No complete IDA output for RVA {rva:x}')
        wanted.difference_update(group)
    if wanted:
        raise ValueError('Missing generated objects')
    test = WORK / 'native-test'
    run(
        LLVM / 'clang++.exe',
        '--target=aarch64-linux-android34',
        '-O2',
        '-std=c++20',
        '-nostdlib++',
        '-I',
        PLUGIN / 'include',
        'tests/pvzfusion_native.cpp',
        library,
        '-Wl,--gc-sections,-rpath,$ORIGIN',
        '-o',
        test,
    )
    remote = '/data/local/tmp/pvzfusion-test-' + uuid.uuid4().hex
    binary = remote + '/test'
    methods = remote + '/' + library.name
    adb = SDK / 'platform-tools/adb.exe'
    run(adb, 'shell', 'mkdir', remote)
    try:
        run(adb, 'push', test, binary)
        run(adb, 'push', library, methods)
        run(adb, 'shell', 'chmod', '700', binary, methods)
        run(adb, 'shell', binary)
    finally:
        run(adb, 'shell', 'rm', '-f', binary, methods)
        run(adb, 'shell', 'rmdir', remote)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--device', action='store_true')
    options = parser.parse_args()
    verify_input()
    if options.device:
        verify_device()
