"""Prepare a stable release from verified build outputs. Never uploads or reads GitHub credentials."""

import argparse
import json
import os
import re
import shutil
import subprocess
import time
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

if __package__:
    from . import signing as sig
else:
    import signing as sig

ROOT = Path(__file__).resolve().parents[1]


def metadata(path, version):
    data = path.read_bytes()
    return {'size': len(data), 'sha256': sig.digest(data), 'version': version}


def checksums(folder):
    paths = sorted(p for p in folder.iterdir() if p.name != 'SHA256SUMS.txt')
    (folder / 'SHA256SUMS.txt').write_text(''.join(
        f'{sig.digest(p.read_bytes())}  {p.name}\n' for p in paths
    ), encoding='ascii', newline='\n')


def sign_channel(channel, root, dest):
    now = int(time.time())
    if channel.get('issued', 0) >= now:
        raise ValueError('The next channel must be newer')
    channel.update(issued=now, expires=now + 180 * sig.DAY)
    output = sig.encode(sig.seal('channel', channel, root)) + b'\n'
    if len(output) > 2 << 20:
        raise ValueError('Channel exceeds client limit')
    dest.write_bytes(output)
    print('Channel expires:', time.strftime('%Y-%m-%d %H:%M:%S UTC', time.gmtime(channel['expires'])))


def check_apk(keys, version, code):
    java = Path(os.environ['JAVA_HOME']) / 'bin'
    tools = Path(os.environ['ANDROID_HOME']) / 'build-tools/35.0.0'
    apk = ROOT / 'dist/Ocha.apk'
    cert = subprocess.check_output([java / 'keytool.exe', '-exportcert', '-keystore', keys / 'android.p12',
                                    '-storepass:file', keys / 'android.pass', '-alias', 'ocha'])
    result = subprocess.check_output([java / 'java.exe', '-jar', tools / 'lib/apksigner.jar',
                                      'verify', '--print-certs', apk])
    if b'Signer #1 certificate SHA-256 digest: ' + sig.digest(cert).encode() not in result:
        raise ValueError('Not signed by the production Android key')
    package = subprocess.check_output([tools / 'aapt.exe', 'dump', 'badging', apk])
    if f"package: name='dev.ocha' versionCode='{code}' versionName='{version}'".encode() not in package:
        raise ValueError('APK package name or version mismatch')


def prepare(keys, root, previous, output):
    version, code = re.search(r'^version: ([0-9.]+)\+(\d+)$',
                              (ROOT / 'pubspec.yaml').read_text(), re.M).groups()
    models = (ROOT / 'lib/core/models.dart').read_text(encoding='utf8')
    if f"const appVersion = '{version}';" not in models or f'const appBuild = {code};' not in models:
        raise ValueError('Flutter version mismatch')
    if int(code) <= previous['app']['build']:
        raise ValueError('Build code must increase')
    check_apk(keys, version, code)
    app = output / 'app'
    app.mkdir(parents=True)
    shutil.copyfile(ROOT / 'dist/Ocha.apk', app / 'Ocha.apk')
    with ZipFile(app / 'sdk.zip', 'w', ZIP_DEFLATED) as archive:
        for name in ('sdk/root.pub', 'sdk/README.md', 'sdk/signing.md', 'tools/signing.py'):
            archive.write(ROOT / name, name)
        for header in sorted((ROOT / 'sdk/include').rglob('*.h')):
            archive.write(header, header.relative_to(ROOT).as_posix())
    # The first public client still reads the v1.0.0 plugin list from this
    # channel. New store indexes and binaries have their own release cycle.
    channel = dict(previous, app=dict(metadata(app / 'Ocha.apk', version),
                                     id='dev.ocha', build=int(code)))
    sign_channel(channel, root, output / 'channel.json')
    checksums(app)
    print(f'Prepared {version}+{code} in {output}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('--previous', type=Path, required=True, help='Current channel.json from plugin repository')
    parser.add_argument('--refresh', action='store_true', help='Only renew the signed channel')
    parser.add_argument('--revoke', action='append', default=[], help='Permanently revoke this serial')
    args = parser.parse_args()
    keys = Path(os.environ['OCHA_SIGNING_DIR'])
    anchor = (ROOT / 'sdk/root.pub').read_text().strip()
    root = sig.private(keys / 'root.key')
    if anchor != sig.public(root) or anchor not in (ROOT / 'lib/core/release_key.dart').read_text():
        raise ValueError('Wrong trust anchor')
    old = sig.verify('channel', json.loads(args.previous.read_bytes()), anchor)
    if args.refresh or args.revoke:
        if not all(re.fullmatch('[0-9a-f]{32}', value) for value in args.revoke):
            parser.error('Supply --previous and use 32-character lowercase hex serials')
        old['revoked'] = sorted(set(old['revoked']) | set(args.revoke))
        sign_channel(old, root, args.output)
    else:
        prepare(keys, root, old, args.output)
