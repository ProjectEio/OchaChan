"""Collect only the verified Android demo outputs from tools/package.ps1."""

import hashlib
import shutil
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

if __package__:
    from .engine_pack import ALL_ENGINES, ROOT
else:
    from engine_pack import ALL_ENGINES, ROOT


def checksums(files):
    lines = []
    for file in files:
        with file.open('rb') as stream:
            digest = hashlib.file_digest(stream, 'sha256').hexdigest()
        lines.append(f'{digest}  {file.name}\n')
    return ''.join(lines).encode('ascii')


def collect(root: Path, engines):
    dist = root / 'dist'
    folder = dist / 'engines'
    output = dist / 'demo'
    output.mkdir(parents=True, exist_ok=True)
    apk, sdk, plugins = (output / name for name in ('Ocha.apk', 'sdk.zip', 'plugins.zip'))
    shutil.copyfile(dist / apk.name, apk)
    with ZipFile(sdk, 'w', ZIP_DEFLATED) as archive:
        archive.write(root / 'sdk/README.md', 'sdk/README.md')
        for header in sorted((root / 'sdk/include').rglob('*.h')):
            archive.write(header, header.relative_to(root).as_posix())
    # Other ZIPs in dist/engines may belong to a previous checkout.
    files = [folder / (key + '.zip') for key in engines]
    files.extend((folder / 'plugins.csv', folder / 'remaining.csv'))
    with ZipFile(plugins, 'w') as archive:
        for file in files:
            archive.write(file, file.name)
        archive.writestr('SHA256SUMS.txt', checksums(files))
    (output / 'SHA256SUMS.txt').write_bytes(checksums([apk, sdk, plugins]))
    print(f'Collected demo with {len(engines)} engine packages in {output}')


if __name__ == '__main__':
    collect(ROOT, ALL_ENGINES)
