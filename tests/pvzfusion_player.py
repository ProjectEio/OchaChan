"""Prepare a private Android test host. Never stage Unity in a distributable plugin."""

import argparse
import hashlib
import lzma
import shutil
import struct
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / 'build/pvzfusion/fex'

# Unity China 2022.3.62f1c1_b0109b07edb8, Android IL2CPP release variant.
# These NSIS record offsets are valid only for the exact signed installer.
INSTALLER_SHA = '84d06c87b494e70509f0577e273e992bd737efab260884b9190e6b7c7117e9e3'
PAYLOADS = {
    'classes.jar': (342935816, 160368, '0c3bebf73d081fbfa0653e76405b018f41db49772875ff27c5f17b8a8a5931a0'),
    'libmain.so': (343075092, 6736, '651ae221c6e14b37e5688d73fdca2e1d1c6609e026e8aa7fba12633005f7ef26'),
    'libunity.so': (343077308, 25197056, '006cae00803d392171d2dc8b53725b19750045dd0ae7dbd5284264fb97645ad1'),
}


def read_player(installer):
    with installer.open('rb') as stream:
        if hashlib.file_digest(stream, 'sha256').hexdigest() != INSTALLER_SHA:
            raise ValueError('Expected the pinned Android support installer for 2022.3.62f1c1')
        for name, (offset, size, digest) in PAYLOADS.items():
            stream.seek(offset)
            (length,) = struct.unpack('<I', stream.read(4))
            if length >> 31 != 1 or stream.read(5) != bytes.fromhex('5d00008000'):
                raise ValueError(f'Wrong compressed record for {name}')
            decoder = lzma.LZMADecompressor(
                format=lzma.FORMAT_RAW,
                filters=[
                    {
                        'id': lzma.FILTER_LZMA1,
                        'lc': 3,
                        'lp': 0,
                        'pb': 2,
                        'dict_size': 8 << 20,
                    }
                ],
            )
            data = decoder.decompress(stream.read((length & 0x7FFFFFFF) - 5), max_length=size + 1)
            if len(data) != size or hashlib.sha256(data).hexdigest() != digest:
                raise ValueError(f'Incorrect Android runtime payload {name}')
            yield name, data


def build_host(installer):
    # Use the production Ocha host and native libraries, with a disposable
    # Flutter entry point and Java test channel. Keep the production APK intact.
    BUILD.mkdir(parents=True, exist_ok=True)
    # Keep Windows Gradle transform paths below the legacy path length limit.
    with tempfile.TemporaryDirectory(dir=ROOT / 'build', prefix='fu-') as tmp:
        host = Path(tmp)
        skip = shutil.ignore_patterns('.gradle', '.git', '.dart_tool', 'build', '.kotlin', 'key.properties')
        for part in ('lib', 'assets', 'third_party/file_selector_android', 'android', 'build/host_libs'):
            shutil.copytree(ROOT / part, host / part, ignore=skip)
        for part in (
            'pubspec.yaml',
            'pubspec.lock',
            'tools/android_players.py',
            'build/debug.p12',
            'tests/pvzfusion_device.dart',
        ):
            (host / part).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(ROOT / part, host / part)
        android = host / 'android/app'
        for name, data in read_player(installer):
            where = (
                android / 'unity-player.jar'
                if name == 'classes.jar'
                else host / 'build/host_libs/arm64-v8a' / name
            )
            where.write_bytes(data)
        java = android / 'src/main/java'
        package = java / 'com/unity3d/player'
        package.mkdir(parents=True)
        shutil.copy2(ROOT / 'tests/android/FusionUnityProbe.java', package)
        for path, anchor, insert in [
            (
                java / 'dev/ocha/MainActivity.java',
                'super.configureFlutterEngine(engine);',
                'com.unity3d.player.FusionUnityProbe.register(this, engine);',
            ),
            (android / 'build.gradle.kts', 'dependencies {', 'implementation(files("unity-player.jar"))'),
        ]:
            source = path.read_text(encoding='utf8')
            if source.count(anchor) != 1:
                raise ValueError(f'Host test anchor changed in {path}')
            path.write_text(source.replace(anchor, anchor + '\n        ' + insert), encoding='utf8')
        flutter = shutil.which('flutter')
        if not flutter:
            raise FileNotFoundError('Flutter SDK not found')
        subprocess.run([flutter, 'pub', 'get', '--offline'], cwd=host, check=True)
        subprocess.run(
            [
                flutter,
                'build',
                'apk',
                '--debug',
                '--no-pub',
                '--target-platform',
                'android-arm64',
                '--dart-define=PVZFUSION_TEST_FEX=true',
                '--dart-define=PVZFUSION_TEST_UNITY=true',
                '-t',
                'tests/pvzfusion_device.dart',
            ],
            cwd=host,
            check=True,
        )
        output = BUILD / 'ocha-local-test.apk'
        shutil.copyfile(host / 'build/app/outputs/flutter-apk/app-debug.apk', output)
        print(output)
        subprocess.run([flutter, 'clean'], cwd=host, check=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('installer', type=Path)
    build_host(parser.parse_args().installer)
