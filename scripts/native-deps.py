#!/usr/bin/env python3
"""Pack a local x86_64 build prefix or install a verified release archive."""

import argparse
import hashlib
import json
import re
import shutil
import sys
import tarfile
import tempfile
from pathlib import Path, PurePosixPath


PROJECT = Path(__file__).resolve().parents[1] / "github/mpv-android"
DESTINATION = PROJECT / "buildscripts/prefix/x86_64"
SMB2_ARCHIVE = PROJECT / "app/src/main/jni/smb2/lib/libsmb2.a"
HEADER_SUFFIXES = {".h", ".hpp", ".hxx", ".inc", ".inl"}
REQUIRED_FILES = {
    "lib/libmpv.so", "lib/libswresample.so", "lib/libavutil.so", "lib/libavcodec.so",
    "lib/libavformat.so", "lib/libswscale.so", "lib/libavfilter.so", "lib/libavdevice.so",
    "lib/libva.so", "lib/libva-drm.so", "lib/libdrm.so", "lib/libdrm_intel.so",
    "lib/libigdgmm.so", "lib/iHD_drv_video.so", "include/mpv/client.h", "include/mpv/stream_cb.h",
}
EXCLUDED_LIBRARIES = {"libplayer.so", "libc++_shared.so"}
SOURCE_COMPONENTS = {
    "mpv": ("mpv", "libmpv"),
    "ffmpeg": ("libav", "libsw", "libpostproc"),
    "libass": ("ass", "libass"),
    "libplacebo": ("libplacebo",),
    "libva": ("va", "libva"),
    "libdrm": ("libdrm", "xf86drm"),
    "redroid-vaapi": ("iHD_drv_video", "libigdgmm"),
}


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def allowed_path(name):
    path = PurePosixPath(name)
    if path.as_posix() != name or not all(re.fullmatch(r"[A-Za-z0-9_+.-]+", part)
                                         and part not in (".", "..") for part in path.parts):
        return False
    if len(path.parts) == 2 and path.parts[0] == "lib":
        return path.suffix == ".so" and path.name not in EXCLUDED_LIBRARIES
    return len(path.parts) >= 2 and path.parts[0] == "include" and path.suffix in HEADER_SUFFIXES


def source_component(path):
    name = PurePosixPath(path).parts[1]
    for component, prefixes in SOURCE_COMPONENTS.items():
        if name.startswith(prefixes):
            return component
    return "build"


def check_manifest(manifest):
    if manifest["schemaVersion"] != 1 or manifest["abi"] != "x86_64":
        raise ValueError("Expected a schema 1 x86_64 manifest")
    sources = manifest["sources"]
    versions = sources["prefix"]
    if not isinstance(versions, dict) or not all(isinstance(value, str) and value.strip() for value in versions.values()):
        raise ValueError("Record the source versions of the exported prefix")
    smb2 = sources["libsmb2"]
    patches = smb2["patches"]
    if not re.fullmatch(r"[a-fA-F0-9]{40}", smb2["commit"]) or not isinstance(patches, list) or not all(
        isinstance(patch, str) and patch.strip() for patch in patches
    ):
        raise ValueError("Record the libsmb2 commit and patch list")
    if smb2["archiveSha256"] != sha256(SMB2_ARCHIVE):
        raise ValueError("Bundle was made for a different checked-in libsmb2.a")

    files = manifest["files"]
    if not isinstance(files, list):
        raise ValueError("Expected a list of files in the manifest")
    names = set()
    for item in files:
        name = item["path"]
        if not allowed_path(name) or name in names:
            raise ValueError(f"Unexpected or duplicate manifest path: {name!r}")
        if type(item["size"]) is not int or item["size"] < 0 or not re.fullmatch(r"[a-f0-9]{64}", item["sha256"]):
            raise ValueError(f"Invalid size or SHA-256 for {name}")
        component = source_component(name)
        if item["source"] != component or component not in versions:
            raise ValueError(f"Missing {component} source version for {name}")
        names.add(name)
    missing = REQUIRED_FILES - names
    if missing:
        raise ValueError(f"Missing required native files: {', '.join(sorted(missing))}")
    return names


def pack(prefix, source_path, output):
    prefix = prefix.resolve(strict=True)
    if output.exists() or output.is_symlink():
        raise ValueError(f"Archive already exists: {output}")
    sources = json.loads(source_path.read_text(encoding="utf-8"))
    sources["libsmb2"]["archiveSha256"] = sha256(SMB2_ARCHIVE)

    paths = {}
    for path in sorted(list((prefix / "lib").glob("*.so")) + list((prefix / "include").rglob("*"))):
        name = path.relative_to(prefix).as_posix()
        if not allowed_path(name):
            continue
        source = path.resolve(strict=True)
        if not source.is_relative_to(prefix) or not source.is_file():
            raise ValueError(f"Native input must resolve to a file within the prefix: {name}")
        paths[name] = source

    manifest = {
        "schemaVersion": 1, "abi": "x86_64", "sources": sources,
        "files": [{"path": name, "size": path.stat().st_size, "sha256": sha256(path), "source": source_component(name)}
                  for name, path in paths.items()],
    }
    check_manifest(manifest)
    with tempfile.TemporaryDirectory(prefix="native-deps-", dir=output.resolve().parent) as directory:
        work = Path(directory)
        metadata = work / "manifest.json"
        metadata.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        temporary_archive = work / output.name
        with tarfile.open(temporary_archive, "w:gz") as archive:
            archive.add(metadata, arcname=metadata.name)
            for name, path in paths.items():
                archive.add(path, arcname=name)
        # Verify a readback before publishing the file, including changes while it was packed.
        unpack(temporary_archive, work / "verified")
        temporary_archive.rename(output)
    print(f"Packed {len(paths)} files into {output}")


def verify_file(path, item):
    if not path.is_file() or path.is_symlink() or path.stat().st_size != item["size"] or sha256(path) != item["sha256"]:
        raise ValueError(f"Size or SHA-256 mismatch for {item['path']}")


def unpack(archive_path, target):
    with tarfile.open(archive_path, "r:gz") as archive:
        members = {}
        for member in archive.getmembers():
            if not member.isfile() or member.name in members:
                raise ValueError(f"Unexpected or duplicate tar entry: {member.name!r}")
            members[member.name] = member
        manifest_bytes = archive.extractfile(members.pop("manifest.json")).read()
        manifest = json.loads(manifest_bytes)
        if check_manifest(manifest) != members.keys():
            raise ValueError("Release file list does not match manifest.json")

        target.mkdir()
        for item in manifest["files"]:
            name = item["path"]
            if members[name].size != item["size"]:
                raise ValueError(f"Tar size does not match manifest for {name}")
            path = target / name
            path.parent.mkdir(parents=True, exist_ok=True)
            with archive.extractfile(members[name]) as source, path.open("xb") as output:
                shutil.copyfileobj(source, output)
            verify_file(path, item)
        (target / "manifest.json").write_bytes(manifest_bytes)
    return manifest


def install(archive_path, destination):
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="native-deps-", dir=destination.parent) as directory:
        staged = Path(directory) / "prefix"
        manifest = unpack(archive_path, staged)
        if destination.exists() or destination.is_symlink():
            existing_manifest = destination / "manifest.json"
            if destination.is_symlink() or not existing_manifest.is_file() or existing_manifest.is_symlink():
                raise ValueError(f"An existing build prefix occupies {destination}; use a clean checkout")
            if json.loads(existing_manifest.read_bytes()) != manifest:
                raise ValueError(f"A different build prefix is installed at {destination}; use a clean checkout")
            files = {path.relative_to(destination).as_posix() for path in destination.rglob("*")
                     if path.is_file() or path.is_symlink()}
            expected = {item["path"] for item in manifest["files"]} | {"manifest.json"}
            if files != expected:
                raise ValueError(f"Installed file list differs from the manifest at {destination}")
            for item in manifest["files"]:
                verify_file(destination / item["path"], item)
        else:
            staged.rename(destination)
    print(f"Verified and installed {len(manifest['files'])} files at {destination}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    subparsers = parser.add_subparsers(dest="command", required=True)
    pack_parser = subparsers.add_parser("pack")
    for name in ("prefix", "sources", "output"):
        pack_parser.add_argument(f"--{name}", type=Path, required=True)
    install_parser = subparsers.add_parser("install")
    install_parser.add_argument("archive", type=Path)
    args = parser.parse_args()
    try:
        if args.command == "pack":
            pack(args.prefix, args.sources, args.output)
        else:
            install(args.archive, DESTINATION)
    except (OSError, ValueError, KeyError, TypeError, tarfile.TarError) as error:
        print(f"native-deps: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
