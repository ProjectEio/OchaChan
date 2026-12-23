"""Process one complete PC 4.2 package locally. No game binaries are distributed."""

import argparse
import hashlib
import json
import shutil
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
WORK = ROOT / 'build/pvzfusion'
DLL = 'GameAssembly.dll'
METADATA = 'PlantsVsZombiesRH_Data/il2cpp_data/Metadata/global-metadata.dat'
EXPECTED = {
    DLL: (62642176, 'e28041c9de2a36f884bd28f7ea16cd8635f7e68dd7cfab8968c3893408871c21'),
    METADATA: (14444160, 'b98fc5e84b2ce9716773c1ab0a18621991cabbb9bfd23156248371b030ad2563'),
}


def extract(archive):
    with ZipFile(archive) as z:
        chosen = [p for p in z.namelist() if p.split('/')[-1] == 'PlantsVsZombiesRH.exe']
        if len(chosen) != 1:
            raise ValueError('Expected one PlantsVsZombiesRH.exe')
        root = chosen[0][: -len('PlantsVsZombiesRH.exe')]
        for key, (size, digest) in EXPECTED.items():
            info = z.getinfo(root + key)
            if info.file_size != size:
                raise ValueError('Unexpected size for ' + key)
            data = z.read(info)
            if hashlib.sha256(data).hexdigest() != digest:
                raise ValueError('Unexpected build for ' + key)
            target = WORK / 'fixture/data' / key
            if not target.exists():
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(data)
            elif target.read_bytes() != data:
                raise ValueError('Conflicting local input ' + str(target))


def dump(dumper, ida):
    directory = WORK / 'dump'
    directory.mkdir(exist_ok=True)
    inputs = WORK / 'fixture/data'
    if not (directory / 'script.json').is_file():
        tool = WORK / 'dumper-local'
        tool.mkdir(exist_ok=True)
        for name in dumper.parent.iterdir():
            if name.is_file() and name.suffix.lower() in ('.json', '.dll', '.exe'):
                shutil.copyfile(name, tool / name.name)
        cfg = tool / 'config.json'
        settings = json.loads(cfg.read_text(encoding='utf-8-sig'))
        settings.update(RequireAnyKey=False, GenerateStruct=True, GenerateDummyDll=True)
        cfg.write_text(json.dumps(settings), encoding='utf8')
        cmd = ['dotnet', '--roll-forward', 'Major'] if dumper.suffix.lower() == '.dll' else []
        subprocess.run([*cmd, tool / dumper.name, inputs / DLL, inputs / METADATA, directory], check=True)
    export = WORK / 'ida'
    export.mkdir(exist_ok=True)
    if not (export / 'fusion.i64').is_file() or not (export / 'column.c').is_file():
        script = HERE / 'ida_export.py'
        subprocess.run(
            [
                ida,
                '-A',
                '-a',
                f'-L{export / "ida.log"}',
                f'-o{export / "fusion.i64"}',
                f'-S"{script}"',
                inputs / DLL,
            ],
            check=True,
        )


def run(script, *args):
    subprocess.run([sys.executable, '-B', HERE / script, *args], cwd=ROOT, check=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('zip', type=Path)
    parser.add_argument('--ida', type=Path, required=True, help='IDA Pro idat.exe')
    parser.add_argument('--dumper', type=Path, required=True, help='Il2CppDumper.dll or .exe')
    parser.add_argument('--llvm', type=Path, required=True, help='NDK LLVM bin directory')
    parser.add_argument('--jobs', type=int, default=4)
    parser.add_argument(
        '--device', action='store_true', help='Run the native subsets and MixData fixture over adb'
    )
    parser.add_argument(
        '--from-objects',
        action='store_true',
        help='Reuse completed full and invoker batches for this exact dump',
    )
    args = parser.parse_args()
    ida = args.ida.resolve(strict=True)
    llvm = args.llvm.resolve(strict=True)
    extract(args.zip)
    dump(args.dumper.resolve(strict=True), ida)
    if args.from_objects:
        digest = hashlib.sha256((WORK / 'dump/script.json').read_bytes()).hexdigest()
        for group in ('full', 'invokers'):
            manifest = json.loads((WORK / group / 'manifest.json').read_text())
            if manifest['script'] != digest:
                raise ValueError('Cached objects belong to a different dump')
        required = (
            'resolved/results.tsv',
            'resolved/summary.json',
            'resolved/GameAssembly.arm64.o',
            'resolved/link.log',
        )
        if not all((WORK / p).is_file() for p in required):
            raise ValueError('Full compilation required before --from-objects')
    else:
        for phase in ([], ['--invokers']):
            run('batch.py', '--ida', ida, '--jobs', str(args.jobs), *phase)
            run('compile_all.py', '--ida', ida.parent, '--llvm', llvm, *phase)
        run('dependencies.py', ida)
        run('resolve.py', llvm, ida.parent)
    run('link_subset.py', llvm)
    run('data_link.py', llvm)
    run('typed.py', ida, llvm)
    run('closed.py', llvm)
    run('report.py')
    run(ROOT / 'tools/build.py', '--plugin', 'pvzfusion')
    if args.device:
        run(ROOT / 'tests/pvzfusion.py', '--device', '--mix', '--compiled-only')
    summary = json.loads((WORK / 'resolved/summary.json').read_text())
    mapped = json.loads((WORK / 'mapped/summary.json').read_text())
    if not mapped['native_link'] or any(
        g.get('compile_failed') or g.get('decompile_failed') for g in summary['groups'].values()
    ):
        sys.exit(
            'Incomplete native build. See build/pvzfusion/resolved/REPORT.md and build/pvzfusion/mapped/link.log.'
        )


if __name__ == '__main__':
    main()
