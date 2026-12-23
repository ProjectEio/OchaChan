"""Public SDK files and streaming SHA-256 sums shared by demo and stable builds."""

import hashlib
from zipfile import ZIP_DEFLATED, ZipFile


def checksums(files):
    lines = []
    for file in files:
        with file.open('rb') as stream:
            digest = hashlib.file_digest(stream, 'sha256').hexdigest()
        lines.append(f'{digest}  {file.name}\n')
    return ''.join(lines).encode('ascii')


def package_sdk(root, output):
    with ZipFile(output, 'w', ZIP_DEFLATED) as archive:
        for name in ('sdk/root.pub', 'sdk/README.md', 'sdk/signing.md', 'tools/signing.py'):
            archive.write(root / name, name)
        for header in sorted((root / 'sdk/include').rglob('*.h')):
            archive.write(header, header.relative_to(root).as_posix())
