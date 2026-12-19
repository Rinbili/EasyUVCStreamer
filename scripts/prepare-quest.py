"""Prepare the unchanged EasyUVCStreamer 1.7 arm64 libraries for -PquestPrebuilt=true."""
from pathlib import Path
import hashlib
import io
import urllib.request
import zipfile

URL = ("https://github.com/ShirasawaSama/EasyUVCStreamer/releases/download/1.7/"
       "EasyUVCStreamer-1.7-20261124-123524-release.apk")
SHA256 = "3cc8a34febeeade761dcaa920f6551378cc426a22a5aa670e0269583763989c0"


def main():
    with urllib.request.urlopen(URL, timeout=60) as response:
        apk = response.read()
    if hashlib.sha256(apk).hexdigest() != SHA256:
        raise ValueError("Unexpected upstream APK checksum")
    dest = Path(__file__).resolve().parents[1] / "app/quest-libs/arm64-v8a"
    dest.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(io.BytesIO(apk)) as source:
        for lib in ("libc++_shared.so", "libsimpleuvcstreamer.so"):
            (dest / lib).write_bytes(source.read("lib/arm64-v8a/" + lib))
    print("Verified upstream 1.7 arm64 libraries")


if __name__ == "__main__":
    main()
