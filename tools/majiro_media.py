"""Build a private local-file decoder for Majiro movie commands."""
from pathlib import Path

if __package__:
    from .native_media import build, dependencies
else:
    from native_media import build, dependencies


DEST = Path(__file__).resolve().parents[1] / "build/majiro"
CODECS = (
    "avi,asf,mpegps,mpegvideo,mp3",
    "mpegvideo,mpegaudio,vc1,mpeg4video,h264",
    "cinepak,msvideo1,mpeg1video,mpeg2video,mpeg4,msmpeg4v3,h264,wmv1,wmv2,wmv3,vc1,"
    "wmav1,wmav2,wmapro,mp2,mp3,pcm_s16le,pcm_u8,adpcm_ms,adpcm_ima_wav",
)


def stage(jobs, platform="android"):
    work = dependencies(platform, dest=DEST, codecs=CODECS, jobs=jobs)
    config = (work / "out-ffmpeg/config_components.h").read_text()
    for names, kind in zip(CODECS, ("DEMUXER", "PARSER", "DECODER")):
        for name in names.split(","):
            if f"#define CONFIG_{name.upper()}_{kind} 1\n" not in config:
                raise RuntimeError(f"Missing FFmpeg {kind.lower()}: {name}")
    name = "libmajiro_media.so" if platform == "android" else "majiro_media.dll"
    notice = "license.txt" if platform == "android" else "license-win.txt"
    return build(platform, work, target=DEST / name, notice=DEST / notice,
                 builder=Path(__file__).name)


if __name__ == "__main__":
    print(stage(6))
