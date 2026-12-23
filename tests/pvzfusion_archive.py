"""Run the production streaming UnityFS decoder on a host JVM without Android storage."""

import argparse
import hashlib
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / 'build/pvzfusion/fex'


def run(full):
    jdk = Path(os.environ['JAVA_HOME']) / 'bin'
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        context = work / 'Context.java'
        context.write_text('package android.content; public abstract class Context {'
                           ' public abstract java.io.File getFilesDir(); }')
        assets = work / 'AssetManager.java'
        assets.write_text('package android.content.res; import java.io.*; public class AssetManager {'
                          ' private final File dir; public AssetManager(File dir){this.dir=dir;}'
                          ' public InputStream open(String name) throws IOException {'
                          ' return new FileInputStream(new File(dir, name)); }}')
        subprocess.run([jdk / 'javac', '-encoding', 'UTF-8', '-d', work, context, assets,
                        ROOT / 'android/app/src/main/java/dev/ocha/GameFiles.java',
                        ROOT / 'plugins/pvzfusion/android/java/dev/ocha/FusionArchive.java',
                        ROOT / 'tests/android/FusionArchiveTest.java'], check=True)
        args = [jdk / 'java', '-Xmx40m', '-cp', work, 'dev.ocha.FusionArchiveTest']
        actual = work / 'data.obb'
        if full:
            args.extend([BUILD / 'fusion42.dat', BUILD.parent / 'fixture/data/PlantsVsZombiesRH_Data',
                         actual, ROOT / 'build/pvzfusion_android/assets'])
        subprocess.run(args, check=True)
        if full:
            with actual.open('rb') as out, (BUILD / 'fusion.obb').open('rb') as ref:
                if hashlib.file_digest(out, 'sha256').digest() != hashlib.file_digest(ref, 'sha256').digest():
                    raise ValueError('Cached expansion differs from local reference')
            print('PASS byte-for-byte Android expansion', actual.stat().st_size)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--full', action='store_true')
    run(parser.parse_args().full)
