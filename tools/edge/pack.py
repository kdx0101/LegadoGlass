"""Build the offline ARM64 runtime asset. See README.md for the input versions."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import sys

src = Path(__file__).resolve().parent
work = Path(sys.argv[1])
lib = work / "voice83/prefix/lib"
dest = src.parents[1] / "app/src/main/assets/edge-arm64.zip"
dest.parent.mkdir(exist_ok=True)
with ZipFile(dest, "w", ZIP_DEFLATED, compresslevel=7) as out:
    out.write(work / "libinkvoice.so", "lib/libinkvoice.so")
    for name in ("libpython3.14.so", "libssl_python.so", "libcrypto_python.so"):
        out.write(lib / name, "lib/" + name)
    for folder in (lib / "python3.14", work / "edge-probe-lib"):
        for item in sorted(folder.rglob("*")):
            rel = item.relative_to(folder)
            if not item.is_file() or item.suffix in {".pyc", ".pyd", ".exe"}:
                continue
            if "__pycache__" in rel.parts or rel.parts[0] in {"bin","test","idlelib","tkinter","ensurepip","turtledemo"}:
                continue
            # Keep networking, TLS, CJK/Unicode handling and package licences.
            # Omit CPython development tools and optional database/compression modules.
            if folder == lib / "python3.14":
                if rel.parts[0] in {"pydoc_data", "_pyrepl", "unittest", "sqlite3", "venv",
                                    "turtle.py", "pdb.py", "doctest.py", "lib2to3", "dbm",
                                    "config-3.14-aarch64-linux-android"}:
                    continue
                if rel.parts[0] == "lib-dynload" and item.name.startswith(
                    ("_test", "_ctypes_test.", "_sqlite3.", "_zstd.", "_remote_debugging.")):
                    continue
            out.write(item, "lib/python3.14/" + rel.as_posix())
    out.write(src / "ink_voice.py", "lib/python3.14/ink_voice.py")
