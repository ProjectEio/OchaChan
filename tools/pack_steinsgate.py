"""Create a local Ocha data archive from an extracted STEINS;GATE USRDIR."""
import argparse
import os
from pathlib import Path
from tempfile import NamedTemporaryFile
from zipfile import ZIP_STORED, ZipFile


def pack(source: Path, output: Path, resolution: str) -> None:
    names = ("script", "system", "bg", "chara", "bgm", "voice", "se", "manual")
    files = [source / (name + ".mpk") for name in names]
    for item in files:
        with item.open("rb") as stream:
            if stream.read(8) != b"MPK\0\0\0\2\0":
                raise ValueError(f"Expected MPK v2 in {item}")
    movies = sorted((source / "movie" / resolution).glob("*.bk2"))
    if len(movies) != 37:
        raise ValueError(f"Expected 37 {resolution} videos, found {len(movies)}")
    for movie in movies:
        with movie.open("rb") as stream:
            header = stream.read(32)
        size = "x".join(str(int.from_bytes(header[i:i + 4], "little")) for i in (20, 24))
        if header[:3] != b"KB2" or size != resolution:
            raise ValueError(f"Expected Bink 2 {resolution} video in {movie}")
    output.parent.mkdir(parents=True, exist_ok=True)
    with NamedTemporaryFile(dir=output.parent, delete=False) as tmp:
        tmp_name = Path(tmp.name)
    try:
        with ZipFile(tmp_name, "w", ZIP_STORED, allowZip64=True) as z:
            for item in files + movies:
                z.write(item, "USRDIR/" + item.relative_to(source).as_posix())
        with ZipFile(tmp_name) as z:
            bad = z.testzip()
            if bad:
                raise ValueError(f"Failed CRC on {bad}")
        os.replace(tmp_name, output)
    finally:
        tmp_name.unlink(missing_ok=True)
    print(f"{len(files) + len(movies)} files, {output.stat().st_size} bytes, {output}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("usrdir", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--resolution", choices=["1920x1080", "1280x720"], default="1920x1080")
    args = parser.parse_args()
    pack(args.usrdir, args.output, args.resolution)
