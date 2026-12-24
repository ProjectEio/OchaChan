"""Offline checks for builtin-plugins.zip validation and APK asset check."""

import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from tools import check_pack, fetch_builtin


class BuiltinBundleTest(unittest.TestCase):
    def test_validate_bundle_accepts_signed_ocha_names_only(self):
        with tempfile.TemporaryDirectory() as tmp:
            good = Path(tmp) / 'good.zip'
            with ZipFile(good, 'w') as z:
                z.writestr('ink.ocha', b'OCHA')
                z.writestr('webgal.ocha', b'OCHA')
            self.assertEqual(fetch_builtin.validate_bundle(good), 2)

            empty = Path(tmp) / 'empty.zip'
            with ZipFile(empty, 'w'):
                pass
            with self.assertRaises(ValueError):
                fetch_builtin.validate_bundle(empty)

            for bad_name in ('../evil.ocha', 'dir/ink.ocha', 'ink.zip', 'Upper.ocha'):
                bad = Path(tmp) / 'bad.zip'
                with ZipFile(bad, 'w') as z:
                    z.writestr(bad_name, b'OCHA')
                with self.subTest(bad_name=bad_name), self.assertRaises(ValueError):
                    fetch_builtin.validate_bundle(bad)

    def test_verify_host_optionally_requires_builtin_bundle(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = Path(tmp) / 'app.apk'
            libs = [f'lib/arm64-v8a/lib{name}.so' for name in ('ocha', 'ocha_import', 'vorbis', 'lzma')]
            with ZipFile(apk, 'w') as z:
                for name in libs:
                    z.writestr(name, b'so')
            check_pack.verify_host(apk)
            with self.assertRaises(ValueError):
                check_pack.verify_host(apk, expect_builtin=True)
            with ZipFile(apk, 'a') as z:
                z.writestr('assets/builtin_plugins.zip', b'zip')
            check_pack.verify_host(apk, expect_builtin=True)


if __name__ == '__main__':
    unittest.main()
