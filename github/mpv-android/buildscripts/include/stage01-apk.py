"""Check a stage 1 APK and optionally bind it to a trusted build receipt."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile


ROLES = ("Candidate", "UnsignedCandidate", "QaSeam", "ReleaseCheck")
APK_SIGNING_MAGIC = b"APK Sig Block 42"
# Public Android libraries available to the current API 23 NDK target.
ANDROID_SYSTEM_LIBRARIES = frozenset(
    "libandroid.so libc.so libdl.so libEGL.so libGLESv1_CM.so libGLESv2.so "
    "libGLESv3.so libjnigraphics.so liblog.so libm.so libmediandk.so "
    "libOpenMAXAL.so libOpenSLES.so libz.so".split()
)
NATIVE_SEAM_TOKENS = (b"NASPLAYER_TEST_SEAMS", b"nasplayer_test_seam_sentinel", b"nativeArmMarkerTamper")
DEX_SEAM_TOKENS = (b"ArchiveQaControl", b"nativeArmMarkerTamper")


class VerificationError(ValueError):
    pass


def require(condition, message):
    if not condition:
        raise VerificationError(message)


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def json_with_digest(path):
    raw = path.read_bytes()

    def unique_keys(items):
        result = dict(items)
        require(len(items) == len(result), f"Duplicate JSON key in {path.name}")
        return result

    return json.loads(raw, object_pairs_hook=unique_keys), hashlib.sha256(raw).hexdigest()


def run(*argv):
    return subprocess.run(argv, capture_output=True, text=True, errors="replace", check=False)


def manifest_instrumentation(aapt2, apk):
    result = run(aapt2, "dump", "xmltree", "--file", "AndroidManifest.xml", apk)
    require(result.returncode == 0, f"aapt2 manifest XML tree failed for {apk.name}: {result.stderr.strip()}")
    lines = result.stdout.splitlines()
    runners = []
    for index, line in enumerate(lines):
        node = re.match(r"^([ \t]*)E: instrumentation(?:\s|$)", line)
        if not node:
            continue
        fields = {}
        for child in lines[index + 1:]:
            if len(child) - len(child.lstrip()) <= len(node[1]):
                break
            attribute = re.match(r'^\s+A: http://schemas\.android\.com/apk/res/android:'
                                 r'(name|targetPackage)\(0x[0-9a-fA-F]+\)="([^"]+)"', child)
            if attribute:
                require(attribute[1] not in fields, f"Duplicate instrumentation attribute in {apk.name}")
                fields[attribute[1]] = attribute[2]
        require(set(fields) == {"name", "targetPackage"}, f"Incomplete instrumentation in {apk.name}")
        runners.append({"runner": fields["name"], "target": fields["targetPackage"]})
    return runners


def aapt_identity(aapt2, apk):
    result = run(aapt2, "dump", "badging", apk)
    require(result.returncode == 0, f"aapt2 failed for {apk.name} ({result.returncode}): {result.stderr.strip()}")
    packages = re.findall(r"^package: name='([^']+)' versionCode='([0-9]*)' versionName='([^']*)'", result.stdout, re.M)
    require(len(packages) == 1, f"No unique manifest package/version in {apk.name}")
    package, code, version = packages[0]
    abi_lines = re.findall(r"^native-code:(.*)$", result.stdout, re.M)
    require(len(abi_lines) <= 1, f"Multiple manifest ABI listings in {apk.name}")
    return {
        "applicationId": package,
        "versionCode": int(code) if code else None,
        "versionName": version,
        "debuggable": bool(re.search(r"^application-debuggable(?:\s|$)", result.stdout, re.M)),
        "abis": [] if not abi_lines else re.findall(r"'([^']+)'", abi_lines[0]),
        "instrumentation": manifest_instrumentation(aapt2, apk),
    }


def metadata_element(metadata_path, apk, expected_package, expected_variant):
    metadata, digest = json_with_digest(metadata_path)
    require(metadata["artifactType"]["type"] == "APK", "Gradle metadata does not describe APKs")
    require(metadata["applicationId"] == expected_package, "Gradle metadata package mismatch")
    require(metadata["variantName"] == expected_variant, "Gradle metadata role mismatch")
    matches = [row for row in metadata["elements"] if row["outputFile"] == apk.name]
    require(len(matches) == 1, f"No unique Gradle output row for {apk.name}")
    return matches[0], digest


def output_version(contract, element, is_test):
    output_type = element["type"]
    filters = element["filters"]
    if is_test:
        require(output_type == "SINGLE" and not filters, "AndroidTest output must be a single test APK")
        # AGP represents an omitted AndroidTest version code as either absent or zero.
        code = element.get("versionCode", 0)
        require(type(code) is int and code >= 0, "Invalid AndroidTest version code in Gradle metadata")
        return code or None
    if output_type == "UNIVERSAL" and not filters:
        return contract["versionCode"] + contract["universalVersionCodeOffset"]
    if output_type == "ONE_OF_MANY" and filters == [{"filterType": "ABI", "value": contract["abi"]}]:
        return contract["versionCode"] + contract["abiVersionCodeOffset"]
    raise VerificationError("Gradle APK output type or ABI filter mismatch")


def has_signing_block(apk):
    with apk.open("rb") as stream:
        size = stream.seek(0, 2)
        tail_size = min(size, 22 + 65535)
        stream.seek(-tail_size, 2)
        tail = stream.read()
        index = tail.rfind(b"PK\x05\x06")
        while index >= 0:
            if index + 22 <= len(tail):
                comment_size = struct.unpack_from("<H", tail, index + 20)[0]
                if index + 22 + comment_size == len(tail):
                    break
            index = tail.rfind(b"PK\x05\x06", 0, index)
        require(index >= 0, "APK has no valid end of ZIP central directory")
        directory_size, offset = struct.unpack_from("<II", tail, index + 12)
        require(offset >= len(APK_SIGNING_MAGIC) and offset + directory_size == size - tail_size + index,
                "APK central directory offsets do not match the file")
        stream.seek(offset - len(APK_SIGNING_MAGIC))
        return stream.read(len(APK_SIGNING_MAGIC)) == APK_SIGNING_MAGIC


def signer_identity(apksigner, apk, names, signing, expected_signer):
    result = run(apksigner, "verify", "--print-certs", apk)
    output = result.stdout + result.stderr
    certs = re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest:\s*([a-fA-F0-9:]+)\s*$", output, re.M)
    if signing == "test":
        require(len(certs) == 1 and result.returncode == 0, f"Test APK signature verification failed: {apk.name}")
        cert = certs[0].replace(":", "").lower()
        require(cert == expected_signer, f"Test signing certificate mismatch: {apk.name}")
        return {"mode": "test", "certificateSha256": cert}
    require(signing == "unsigned", "Unknown APK signing contract")
    require(not any(re.fullmatch(r"META-INF/[^/]+\.(RSA|DSA|EC|SF)", name, re.I) for name in names),
            f"Unsigned APK contains a JAR signature: {apk.name}")
    require(not has_signing_block(apk), f"Unsigned APK contains an APK signing block: {apk.name}")
    require(result.returncode == 1 and not certs and "DOES NOT VERIFY" in output,
            f"apksigner did not confirm the APK is unsigned: {apk.name}")
    return {"mode": "unsigned", "certificateSha256": None}


def dynamic_libraries(readelf, path):
    with path.open("rb") as stream:
        header = stream.read(64)
    require(len(header) == 64 and header.startswith(b"\x7fELF\x02\x01\x01")
            and struct.unpack_from("<HH", header, 16) == (3, 62),
            f"{path.name} is not an x86_64 ELF64 shared library")
    result = run(readelf, "--wide", "--dynamic", path)
    require(result.returncode == 0 and "Dynamic section" in result.stdout,
            f"ELF dynamic section could not be read for {path.name}: {result.stderr.strip()}")
    needed = re.findall(r"\(NEEDED\).*?\[([^\]]+)\]", result.stdout)
    soname = re.findall(r"\(SONAME\).*?\[([^\]]+)\]", result.stdout)
    require(not soname or soname == [path.name], f"ELF SONAME and APK path mismatch for {path.name}: {soname}")
    return {"needed": sorted(set(needed)), "soname": next(iter(soname), None)}


def find_tokens(stream, tokens):
    remaining = set(tokens)
    overlap = max(map(len, tokens)) - 1
    prefix = b""
    while remaining and (chunk := stream.read(1024 * 1024)):
        data = prefix + chunk
        remaining = {token for token in remaining if token not in data}
        prefix = data[-overlap:]
    return set(tokens) - remaining


def inspect_zip(archive, contract, readelf, native_output, is_test):
    names = archive.namelist()
    require(len(names) == len(set(names)), "APK contains duplicate ZIP entries")
    require(archive.testzip() is None, "APK contains a damaged ZIP entry")
    require("AndroidManifest.xml" in names, "APK manifest entry is missing")
    dex = [name for name in names if re.fullmatch(r"classes(?:[0-9]+)?\.dex", name)]
    require("classes.dex" in dex, "APK has no primary DEX")
    native_entries = [name for name in names if name.startswith("lib/") and not name.endswith("/")]
    abi = re.escape(contract["abi"])
    require(all(re.fullmatch(rf"lib/{abi}/[a-zA-Z0-9_.+\-]+\.so", name) for name in native_entries),
            "APK contains an unexpected native ABI or library path")
    inventory = {}
    native_hits = set()
    dex_hits = set()
    with tempfile.TemporaryDirectory(prefix="stage01-elf-") as directory:
        for name in sorted(native_entries):
            path = Path(directory) / name.rsplit("/", 1)[1]
            with archive.open(name) as source, path.open("wb") as target:
                shutil.copyfileobj(source, target)
            record = {"path": name, "bytes": path.stat().st_size, "sha256": sha256(path)}
            record.update(dynamic_libraries(readelf, path))
            if path.name == "libplayer.so":
                with path.open("rb") as stream:
                    native_hits = find_tokens(stream, NATIVE_SEAM_TOKENS)
            inventory[path.name] = record
    platform_or_packaged = ANDROID_SYSTEM_LIBRARIES | inventory.keys()
    for name, record in inventory.items():
        missing = set(record["needed"]) - platform_or_packaged
        require(not missing, f"APK ELF dependencies missing for {name}: {', '.join(sorted(missing))}")
    if not is_test:
        for name in contract["requiredNativeLibraries"]:
            require(name in inventory, f"APK required native library missing: {name}")
            built = native_output / contract["abi"] / name
            require(built.is_file() and sha256(built) == inventory[name]["sha256"],
                    f"APK library does not match the current native build output: {name}")
        require(inventory["libmpv.so"]["soname"] == "libmpv.so", "libmpv.so must declare SONAME libmpv.so")
        require("libmpv.so" in inventory["libplayer.so"]["needed"], "libplayer.so does not link to libmpv.so")
        for name in dex:
            with archive.open(name) as stream:
                dex_hits.update(find_tokens(stream, DEX_SEAM_TOKENS))
    return inventory, native_hits, dex_hits


def inspect_one(apk, metadata, contract, role, tools, native_output, signer, is_test=False):
    expected = contract["roles"][role]
    package = contract["testApplicationId" if is_test else "applicationId"]
    variant = expected["androidTestVariant" if is_test else "variant"]
    element, metadata_sha = metadata_element(metadata, apk, package, variant)
    version_code = output_version(contract, element, is_test)
    identity = aapt_identity(tools["aapt2"], apk)
    require(identity["applicationId"] == package, f"APK manifest application ID mismatch: {apk.name}")
    require(identity["versionCode"] == version_code and (is_test or element["versionCode"] == version_code),
            f"APK version code mismatch: {apk.name}")
    version_name = element.get("versionName", "") if is_test else contract["versionName"]
    require(identity["versionName"] == element.get("versionName", "") == version_name,
            f"APK version name mismatch: {apk.name}")
    require(identity["debuggable"] == expected["debuggable"], f"APK debug role mismatch: {apk.name}")
    allowed_abis = ([], [contract["abi"]]) if is_test else ([contract["abi"]],)
    require(identity["abis"] in allowed_abis, f"APK manifest ABI mismatch: {apk.name}")
    if is_test:
        runners = identity["instrumentation"]
        matching = [row for row in runners if row["runner"] == contract["testInstrumentationRunner"]]
        require(len(matching) == 1 and all(row["target"] == contract["applicationId"] for row in runners),
                f"APK instrumentation runner/target mismatch: {apk.name}")
    else:
        require(not identity["instrumentation"], f"Application APK unexpectedly contains instrumentation: {apk.name}")
    with zipfile.ZipFile(apk) as archive:
        native, native_hits, dex_hits = inspect_zip(archive, contract, tools["readelf"], native_output, is_test)
        zip_abis = [contract["abi"]] if native else []
        require(identity["abis"] == zip_abis, f"APK manifest ABI differs from actual library paths: {apk.name}")
        signature = signer_identity(tools["apksigner"], apk, archive.namelist(), expected["signing"], signer)
    if not is_test:
        if expected["nativeTestSeams"]:
            require(native_hits == set(NATIVE_SEAM_TOKENS) and dex_hits == set(DEX_SEAM_TOKENS),
                    "QA APK does not contain the required native and DEX seam entries")
        else:
            require(not native_hits and not dex_hits, f"{role} APK contains QA seam entries")
    return {
        "filename": apk.name,
        "bytes": apk.stat().st_size,
        "sha256": sha256(apk),
        "gradleMetadataSha256": metadata_sha,
        "outputType": element["type"],
        "filters": element["filters"],
        "manifest": identity,
        "signature": signature,
        "nativeLibraries": native,
        "nativeSeamTokens": sorted(token.decode() for token in native_hits),
        "dexSeamTokens": sorted(token.decode() for token in dex_hits),
    }


def inspect(args):
    contract, contract_sha = json_with_digest(args.contract)
    require(type(contract["schemaVersion"]) is int and contract["schemaVersion"] == 1,
            "Unsupported stage 1 contract schema")
    require(contract["abi"] == "x86_64", "Stage 1 verifier supports only x86_64")
    require(set(contract["requiredNativeLibraries"]) == {"libmpv.so", "libplayer.so"},
            "Stage 1 contract must require both libmpv.so and libplayer.so")
    require(args.native_output.is_dir(), "Current native output directory does not exist")
    role = args.role
    is_qa = role == "QaSeam"
    require(is_qa == bool(args.test_apk) == bool(args.test_metadata),
            "QaSeam requires both AndroidTest APK and metadata; other roles accept neither")
    raw_signer = args.test_signer_sha256
    signer = raw_signer.replace(":", "").lower() if raw_signer else None
    signed = contract["roles"][role]["signing"] == "test"
    require((signed and signer and re.fullmatch(r"[a-f0-9]{64}", signer)) or (not signed and signer is None),
            "A current test certificate SHA-256 is required for test-signed roles only")
    tools = {"aapt2": args.build_tools / "aapt2", "apksigner": args.build_tools / "apksigner", "readelf": args.readelf}
    artifact = {
        "schemaVersion": 1,
        "role": role,
        "abi": contract["abi"],
        "contractSha256": contract_sha,
        "application": inspect_one(args.apk, args.metadata, contract, role, tools, args.native_output, signer),
    }
    if is_qa:
        artifact["androidTest"] = inspect_one(args.test_apk, args.test_metadata, contract, role,
                                              tools, args.native_output, signer, is_test=True)
    return artifact


def verify_receipt(args, artifact):
    receipt, digest = json_with_digest(args.receipt)
    require(re.fullmatch(r"[a-f0-9]{64}", args.receipt_sha256) and digest == args.receipt_sha256,
            "Receipt SHA-256 does not match the independently supplied digest")
    require(type(receipt["schemaVersion"]) is int and receipt["schemaVersion"] == 1, "Unsupported receipt schema")
    source = receipt["source"]
    for identity in ("commit", "tree"):
        expected = getattr(args, f"source_{identity}")
        require(re.fullmatch(r"[a-f0-9]{40}", expected) and source[identity] == expected,
                f"Receipt source {identity} mismatch")
    require(source.get("contractSha256") == artifact["contractSha256"], "Receipt source contract SHA-256 mismatch")
    require(receipt["artifact"] == artifact, "Receipt APK, native, role, ABI or metadata identity mismatch")
    return {"receiptSha256": digest, "source": {"commit": source["commit"], "tree": source["tree"]}, "artifact": artifact}


def parser():
    cli = argparse.ArgumentParser(description=__doc__)
    commands = cli.add_subparsers(dest="command", required=True)
    for command in ("inspect", "verify"):
        sub = commands.add_parser(command)
        sub.add_argument("--contract", type=Path, required=True)
        sub.add_argument("--role", choices=ROLES, required=True)
        sub.add_argument("--apk", type=Path, required=True)
        sub.add_argument("--metadata", type=Path, required=True)
        sub.add_argument("--native-output", type=Path, required=True, help="fresh native build output directory containing <abi>/")
        sub.add_argument("--build-tools", type=Path, required=True)
        sub.add_argument("--readelf", type=Path, required=True)
        sub.add_argument("--test-signer-sha256")
        sub.add_argument("--test-apk", type=Path)
        sub.add_argument("--test-metadata", type=Path)
        if command == "verify":
            sub.add_argument("--receipt", type=Path, required=True)
            sub.add_argument("--receipt-sha256", required=True)
            sub.add_argument("--source-commit", required=True)
            sub.add_argument("--source-tree", required=True)
    return cli


def main():
    args = parser().parse_args()
    try:
        artifact = inspect(args)
        output = verify_receipt(args, artifact) if args.command == "verify" else artifact
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile) as error:
        print(f"APK verification failed: {error}", file=sys.stderr)
        return 1
    print(json.dumps(output, indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
