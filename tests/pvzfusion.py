"""Check the PC package and exercise translated functions on a connected ARM64 device."""

import argparse
import json
import re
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
    run_device(test, library)
    native = WORK / 'libpvzfusion_native.so'
    run(
        LLVM / 'clang++.exe',
        '--target=aarch64-linux-android34',
        '-O2',
        '-std=c++20',
        '-nostdlib++',
        '-DPFZ_TYPED',
        '-I',
        PLUGIN / 'include',
        'tests/pvzfusion_native.cpp',
        native,
        '-Wl,--gc-sections,-rpath,$ORIGIN',
        '-o',
        test,
    )
    run_device(test, native)


def run_device(test, library=None):
    remote = '/data/local/tmp/pvzfusion-test-' + uuid.uuid4().hex
    binary = remote + '/test'
    methods = [remote + '/' + library.name] if library else []
    adb = SDK / 'platform-tools/adb.exe'
    run(adb, 'shell', 'mkdir', remote)
    try:
        run(adb, 'push', test, binary)
        if library:
            run(adb, 'push', library, methods[0])
        run(adb, 'shell', 'chmod', '700', binary, *methods)
        run(adb, 'shell', binary)
    finally:
        run(adb, 'shell', 'rm', '-f', binary, *methods)
        run(adb, 'shell', 'rmdir', remote)


def verify_remill(mode):
    path = WORK / 'remill' / mode
    lib = path / 'libpvzfusion_remill.so'
    binary = path / 'device-test'
    run(
        LLVM / 'clang++.exe',
        '--target=aarch64-linux-android34',
        '-std=c++20',
        '-O2',
        '-nostdlib++',
        '-DPFZ_TYPED',
        '-DPFZ_REMILL',
        '-I',
        PLUGIN / 'include',
        'tests/pvzfusion_native.cpp',
        lib,
        '-Wl,--no-undefined,-rpath,$ORIGIN',
        '-o',
        binary,
    )
    run_device(binary, lib)


def verify_mix():
    sys.path.insert(0, str(PLUGIN / 'tools'))
    from data_link import BASE, Image

    typed = WORK / 'typed'
    directory = WORK / 'mix-test'
    directory.mkdir(exist_ok=True)
    states = json.loads((typed / 'arm64/0000.json').read_text())
    rows = {}
    for line in (typed / 'c/0000.jsonl').read_text(encoding='utf8').splitlines():
        row = json.loads(line)
        if states[str(row['rva'])]['status'] == 'object' and not row['partial']:
            rows[row['rva']] = row['c']
    groups = (0x51C190, 0x51E640, 0x51AD50, 0x51D950, 0x51D630, 0x51E700)
    needed = (*groups, 0x515040, 0x515250, 0x51F150, 0x51F2B0, 0x51F0C0, 0x8C72C0, 0xE859A0)
    code = '\n'.join(rows[a] for a in needed)
    slots = sorted(set(re.findall(r'pfslot_(18[0-9A-F]{7})', code)))
    image = Image(WORK / 'fixture/data/GameAssembly.dll')
    with (directory / 'mix_slots.inc').open('w') as f:
        for address in slots:
            _, data, _ = image.scalar(int(address, 16) - BASE, 8)
            print(f'PF_SLOT(qword_{address}, {int.from_bytes(data, "little")}LL)', file=f)
    with (directory / 'mix_expected.inc').open('w') as f:
        for a in groups:
            matches = re.findall(r'pfz_00515040\((\d+), (\d+), (\d+), 0\);', rows[a])
            if not matches or len(matches) != rows[a].count('pfz_00515040('):
                raise ValueError('Expected only direct literal registrations in the six test groups')
            for triple in matches:
                print('{' + ', '.join(triple) + '},', file=f)
    test = directory / 'mix-test'
    run(
        LLVM / 'clang++.exe',
        '--target=aarch64-linux-android34',
        '-std=c++20',
        '-O2',
        '-static-libstdc++',
        '-ffunction-sections',
        '-fdata-sections',
        '-I',
        directory,
        'tests/pvzfusion_mix.cpp',
        typed / 'mapped/GameAssembly.arm64.o',
        '-Wl,--gc-sections,--no-undefined',
        '-o',
        test,
    )
    run_device(test)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument(
        '--remill', choices=('smoke', 'all'), help='Verify AMD64 to ARM64 translation without IDA'
    )
    parser.add_argument('--device', action='store_true')
    parser.add_argument(
        '--mix',
        action='store_true',
        help='Test original MixData functions on Android with fixture collections',
    )
    parser.add_argument(
        '--compiled-only', action='store_true', help='Skip package parsing after all.py has validated the ZIP'
    )
    options = parser.parse_args()
    if options.compiled_only and not (options.device or options.mix or options.remill):
        parser.error('--compiled-only requires a native test')
    if not options.compiled_only:
        verify_input()
    if options.device:
        verify_device()
    if options.mix:
        verify_mix()
    if options.remill:
        verify_remill(options.remill)
