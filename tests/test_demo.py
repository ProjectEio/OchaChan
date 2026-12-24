import subprocess
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

from tools import artifacts

ROOT = Path(__file__).resolve().parents[1]


class SdkPackageTest(unittest.TestCase):
    def test_release_sdk_runs_outside_the_checkout(self):
        with TemporaryDirectory() as temp:
            output = Path(temp) / 'sdk.zip'
            artifacts.package_sdk(ROOT, output, signing=True)
            with ZipFile(output) as sdk:
                self.assertIn('sdk/include/ocha.h', sdk.namelist())
                self.assertIn('sdk/root.pub', sdk.namelist())
                sdk.extractall(temp)
            subprocess.run([sys.executable, '-B', 'tools/signing.py', '--help'],
                           cwd=temp, check=True, stdout=subprocess.DEVNULL)

    def test_non_signing_sdk_contains_only_headers(self):
        with TemporaryDirectory() as temp:
            root = Path(temp)
            for name in ('sdk/include/ocha.h', 'sdk/include/ocha/abi.h', 'sdk/include/local.tmp'):
                path = root / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(name.encode())
            output = root / 'sdk.zip'
            artifacts.package_sdk(root, output, signing=False)
            with ZipFile(output) as sdk:
                self.assertEqual(set(sdk.namelist()), {
                    'sdk/include/ocha.h', 'sdk/include/ocha/abi.h',
                })
