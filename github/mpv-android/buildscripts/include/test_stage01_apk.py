"""Contract tests for stage 1 verification. External SDK tools are simulated."""

import hashlib
import importlib.util
import json
from pathlib import Path
import struct
import subprocess
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch
import zipfile


HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("stage01_apk", HERE / "stage01-apk.py")
CHECK = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(CHECK)
BUILD_SPEC = importlib.util.spec_from_file_location("stage01_build", HERE.parent / "stage01-build.py")
BUILD = importlib.util.module_from_spec(BUILD_SPEC)
BUILD_SPEC.loader.exec_module(BUILD)


class Stage01ApkTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.native = self.root / "native" / "x86_64"
        self.native.mkdir(parents=True)
        self.contract_path = HERE / "stage01-contract.json"
        self.contract = json.loads(self.contract_path.read_text())
        self.app = self.root / "app.apk"
        self.metadata = self.root / "output-metadata.json"
        self.test_apk = self.root / "test.apk"
        self.test_metadata = self.root / "test-output-metadata.json"
        self.signer = "ab" * 32
        self.args = SimpleNamespace(contract=self.contract_path, role="Candidate", apk=self.app,
                                    metadata=self.metadata, native_output=self.native.parent,
                                    build_tools=self.root, readelf=self.root / "llvm-readelf",
                                    test_signer_sha256=self.signer, test_apk=None, test_metadata=None)
        self.identity_abi = "x86_64"
        self.needed = {"libmpv.so": ["libc.so"], "libplayer.so": ["libmpv.so", "liblog.so"]}
        self.sonames = {"libmpv.so": "libmpv.so", "libplayer.so": "libplayer.so"}
        self.debuggable = True
        self.actual_signer = self.signer
        self.version_offset = self.contract["abiVersionCodeOffset"]
        self.manifest_code = self.contract["versionCode"] + self.version_offset
        self.manifest_version = self.contract["versionName"]
        self.test_target = self.contract["applicationId"]
        self.test_badging_version_code = "1"
        self.mock_tools = patch.object(CHECK, "run", side_effect=self.tools)
        self.mock_tools.start()
        self.addCleanup(self.mock_tools.stop)
        self.write_app()

    def write_app(self, *, qa_seams=False, extra=None, omit=(), player_suffix=b"", dex_suffix=b"", bind=True):
        header = b"\x7fELF\x02\x01\x01" + b"\0" * 9 + struct.pack("<HH", 3, 62) + b"\0" * 44
        libs = {"libmpv.so": header + b"mpv", "libplayer.so": header + b"player" + player_suffix}
        if qa_seams:
            libs["libplayer.so"] += b" ".join(CHECK.NATIVE_SEAM_TOKENS)
        entries = {"AndroidManifest.xml": b"manifest", "classes.dex": b"dex" + dex_suffix}
        if qa_seams:
            entries["classes.dex"] += b" ".join(CHECK.DEX_SEAM_TOKENS)
        for name, content in libs.items():
            if name not in omit:
                entries[f"lib/x86_64/{name}"] = content
            if bind:
                (self.native / name).write_bytes(content)
        entries.update(extra or {})
        with zipfile.ZipFile(self.app, "w") as archive:
            for name, content in entries.items():
                archive.writestr(name, content)
        app_id = self.contract["applicationId"]
        variant = self.contract["roles"][self.args.role]["variant"]
        self.metadata.write_text(json.dumps({
            "artifactType": {"type": "APK"}, "applicationId": app_id, "variantName": variant,
            "elements": [{"outputFile": self.app.name, "type": "ONE_OF_MANY",
                          "filters": [{"filterType": "ABI", "value": "x86_64"}],
                          "versionCode": self.contract["versionCode"] + self.version_offset,
                          "versionName": self.contract["versionName"]}],
        }))

    def write_test(self, version_code=1):
        self.args.test_apk = self.test_apk
        self.args.test_metadata = self.test_metadata
        with zipfile.ZipFile(self.test_apk, "w") as archive:
            archive.writestr("AndroidManifest.xml", b"instrumentation manifest")
            archive.writestr("classes.dex", b"tests")
        element = {"outputFile": self.test_apk.name, "type": "SINGLE", "filters": []}
        if version_code is not None:
            element["versionCode"] = version_code
        self.test_metadata.write_text(json.dumps({
            "artifactType": {"type": "APK"}, "applicationId": self.contract["testApplicationId"],
            "variantName": self.contract["roles"]["QaSeam"]["androidTestVariant"],
            "elements": [element],
        }))

    def tools(self, *argv):
        tool = argv[0].name
        name = argv[-1].name
        if tool == "aapt2":
            if "xmltree" in argv:
                output = "  E: manifest (line=1)\n"
                if name == self.test_apk.name:
                    runner = self.contract['testInstrumentationRunner']
                    output += ("    E: instrumentation (line=2)\n"
                               f'      A: http://schemas.android.com/apk/res/android:name(0x01010003)="{runner}"\n'
                               f'      A: http://schemas.android.com/apk/res/android:targetPackage(0x01010021)="{self.test_target}"\n')
                return subprocess.CompletedProcess(argv, 0, output, "")
            if name == self.test_apk.name:
                package = self.contract['testApplicationId']
                output = (f"package: name='{package}' versionCode='{self.test_badging_version_code}' "
                          "versionName=''\napplication-debuggable\n")
            else:
                package = self.contract['applicationId']
                output = f"package: name='{package}' versionCode='{self.manifest_code}' versionName='{self.manifest_version}'\n"
                if self.debuggable:
                    output += "application-debuggable\n"
                output += f"native-code: '{self.identity_abi}'\n"
            return subprocess.CompletedProcess(argv, 0, output, "")
        if tool == "apksigner":
            if self.actual_signer is None:
                return subprocess.CompletedProcess(argv, 1, "", "DOES NOT VERIFY\nERROR: Missing META-INF/MANIFEST.MF\n")
            return subprocess.CompletedProcess(argv, 0, f"Signer #1 certificate SHA-256 digest: {self.actual_signer}\n", "")
        output = "Dynamic section:\n"
        if name in self.sonames:
            output += f" 0x000e (SONAME) Library soname: [{self.sonames[name]}]\n"
        output += "".join(f" 0x0001 (NEEDED) Shared library: [{dependency}]\n" for dependency in self.needed[name])
        return subprocess.CompletedProcess(argv, 0, output, "")

    def update_metadata(self, edit):
        metadata = json.loads(self.metadata.read_text())
        edit(metadata)
        self.metadata.write_text(json.dumps(metadata))

    def make_receipt(self, artifact):
        self.args.source_commit = "1" * 40
        self.args.source_tree = "2" * 40
        self.args.receipt = self.root / "receipt.json"
        self.write_receipt({"schemaVersion": 1, "artifact": artifact,
                            "source": {"commit": self.args.source_commit, "tree": self.args.source_tree,
                                       "contractSha256": artifact["contractSha256"]}})

    def write_receipt(self, receipt):
        self.args.receipt.write_text(json.dumps(receipt))
        self.args.receipt_sha256 = hashlib.sha256(self.args.receipt.read_bytes()).hexdigest()

    def test_candidate_accepts_matching_manifest_gradle_signature_and_elf(self):
        artifact = CHECK.inspect(self.args)
        self.assertEqual(artifact["application"]["nativeLibraries"]["libplayer.so"]["needed"], ["liblog.so", "libmpv.so"])
        self.make_receipt(artifact)
        self.assertEqual(CHECK.verify_receipt(self.args, artifact)["source"]["commit"], self.args.source_commit)

    def test_qa_accepts_seams_and_matching_android_test(self):
        self.args.role = "QaSeam"
        self.write_app(qa_seams=True)
        self.write_test()
        artifact = CHECK.inspect(self.args)
        self.assertEqual(artifact["application"]["signature"], artifact["androidTest"]["signature"])
        self.assertTrue(artifact["application"]["nativeSeamTokens"])

    def test_qa_accepts_a_versionless_android_test_only_with_matching_metadata(self):
        self.args.role = "QaSeam"
        self.write_app(qa_seams=True)
        self.test_badging_version_code = ""
        for metadata_code in (None, 0):
            with self.subTest(metadata_code=metadata_code):
                self.write_test(version_code=metadata_code)
                manifest = CHECK.inspect(self.args)["androidTest"]["manifest"]
                self.assertIsNone(manifest["versionCode"])
        self.write_test()
        with self.assertRaisesRegex(CHECK.VerificationError, "APK version code mismatch"):
            CHECK.inspect(self.args)

    def test_universal_output_uses_contract_offset(self):
        self.version_offset = self.contract["universalVersionCodeOffset"]
        self.manifest_code = self.contract["versionCode"] + self.version_offset
        self.write_app()
        self.update_metadata(lambda row: row["elements"][0].update(type="UNIVERSAL", filters=[]))
        self.assertEqual(CHECK.inspect(self.args)["application"]["outputType"], "UNIVERSAL")

    def test_wrong_manifest_or_output_version_is_rejected(self):
        self.manifest_code -= 1
        with self.assertRaisesRegex(CHECK.VerificationError, "version code mismatch"):
            CHECK.inspect(self.args)
        self.manifest_code = ""
        with self.assertRaisesRegex(CHECK.VerificationError, "version code mismatch"):
            CHECK.inspect(self.args)
        self.manifest_code = self.contract["versionCode"] + self.version_offset
        self.update_metadata(lambda row: row["elements"][0].update(versionName="yesterday"))
        with self.assertRaisesRegex(CHECK.VerificationError, "version name mismatch"):
            CHECK.inspect(self.args)

    def test_wrong_abi_in_manifest_filter_or_zip_is_rejected(self):
        self.identity_abi = "arm64-v8a"
        with self.assertRaisesRegex(CHECK.VerificationError, "manifest ABI mismatch"):
            CHECK.inspect(self.args)
        self.identity_abi = "x86_64"
        self.update_metadata(lambda row: row["elements"][0]["filters"][0].update(value="arm64-v8a"))
        with self.assertRaisesRegex(CHECK.VerificationError, "ABI filter mismatch"):
            CHECK.inspect(self.args)
        self.write_app(extra={"lib/arm64-v8a/libmpv.so": b"wrong"})
        with self.assertRaisesRegex(CHECK.VerificationError, "unexpected native ABI"):
            CHECK.inspect(self.args)

    def test_wrong_roles_and_signers_are_rejected(self):
        self.update_metadata(lambda row: row.update(variantName="defaultQa"))
        with self.assertRaisesRegex(CHECK.VerificationError, "metadata role mismatch"):
            CHECK.inspect(self.args)
        self.write_app()
        self.debuggable = False
        with self.assertRaisesRegex(CHECK.VerificationError, "debug role mismatch"):
            CHECK.inspect(self.args)
        self.debuggable = True
        self.actual_signer = "cd" * 32
        with self.assertRaisesRegex(CHECK.VerificationError, "certificate mismatch"):
            CHECK.inspect(self.args)

    def test_native_seams_required_only_on_qa(self):
        self.write_app(qa_seams=True)
        with self.assertRaisesRegex(CHECK.VerificationError, "Candidate APK contains QA seam"):
            CHECK.inspect(self.args)
        self.args.role = "QaSeam"
        self.write_app()
        self.write_test()
        with self.assertRaisesRegex(CHECK.VerificationError, "QA APK does not contain"):
            CHECK.inspect(self.args)
        self.write_app(qa_seams=True)
        self.test_target = "unrelated.application"
        with self.assertRaisesRegex(CHECK.VerificationError, "instrumentation runner/target mismatch"):
            CHECK.inspect(self.args)

    def test_release_check_rejects_jar_or_apk_signing(self):
        self.args.role = "ReleaseCheck"
        self.args.test_signer_sha256 = None
        self.actual_signer = None
        self.debuggable = False
        self.write_app()
        self.assertEqual(CHECK.inspect(self.args)["application"]["signature"]["mode"], "unsigned")
        self.write_app(extra={"META-INF/TEST.SF": b"signature"})
        with self.assertRaisesRegex(CHECK.VerificationError, "contains a JAR signature"):
            CHECK.inspect(self.args)
        self.write_app()
        raw = self.app.read_bytes()
        eocd = raw.rindex(b"PK\x05\x06")
        offset = struct.unpack_from("<I", raw, eocd + 16)[0]
        magic = CHECK.APK_SIGNING_MAGIC
        self.app.write_bytes(raw[:offset] + magic + raw[offset:eocd + 16]
                             + struct.pack("<I", offset + len(magic)) + raw[eocd + 20:])
        with self.assertRaisesRegex(CHECK.VerificationError, "contains an APK signing block"):
            CHECK.inspect(self.args)

    def test_missing_player_dependencies_and_stale_native_are_rejected(self):
        self.write_app(omit=("libplayer.so",))
        with self.assertRaisesRegex(CHECK.VerificationError, "required native library missing: libplayer.so"):
            CHECK.inspect(self.args)
        self.write_app()
        self.needed["libmpv.so"].append("libc++_shared.so")
        with self.assertRaisesRegex(CHECK.VerificationError, r"dependencies missing for libmpv.so: libc\+\+_shared.so"):
            CHECK.inspect(self.args)
        self.needed["libmpv.so"].pop()
        self.needed["libplayer.so"].remove("libmpv.so")
        with self.assertRaisesRegex(CHECK.VerificationError, "does not link to libmpv.so"):
            CHECK.inspect(self.args)
        self.needed["libplayer.so"].append("libmpv.so")
        self.write_app(player_suffix=b"old", bind=False)
        with self.assertRaisesRegex(CHECK.VerificationError, "does not match the current native build output"):
            CHECK.inspect(self.args)

    def test_missing_or_versioned_mpv_soname_is_rejected(self):
        del self.sonames["libmpv.so"]
        with self.assertRaisesRegex(CHECK.VerificationError, "must declare SONAME libmpv.so"):
            CHECK.inspect(self.args)
        self.sonames["libmpv.so"] = "libmpv.so.2"
        with self.assertRaisesRegex(CHECK.VerificationError, "ELF SONAME and APK path mismatch"):
            CHECK.inspect(self.args)

    def test_old_artifact_and_wrong_source_or_receipt_are_rejected(self):
        artifact = CHECK.inspect(self.args)
        self.make_receipt(artifact)
        for key in ("commit", "tree"):
            with self.subTest(source=key), patch.object(self.args, f"source_{key}", "3" * 40):
                with self.assertRaisesRegex(CHECK.VerificationError, f"Receipt source {key} mismatch"):
                    CHECK.verify_receipt(self.args, artifact)
        receipt = json.loads(self.args.receipt.read_text())
        wrong_source = receipt["source"] | {"contractSha256": "0" * 64}
        self.write_receipt(receipt | {"source": wrong_source})
        with self.assertRaisesRegex(CHECK.VerificationError, "Receipt source contract SHA-256 mismatch"):
            CHECK.verify_receipt(self.args, artifact)
        self.write_receipt(receipt)
        self.write_app(dex_suffix=b"previously built application", bind=False)
        stale = CHECK.inspect(self.args)
        self.assertEqual(stale["application"]["nativeLibraries"], artifact["application"]["nativeLibraries"])
        with self.assertRaisesRegex(CHECK.VerificationError, "Receipt APK, native, role, ABI or metadata"):
            CHECK.verify_receipt(self.args, stale)
        self.args.receipt.write_text(self.args.receipt.read_text() + "\n")
        with self.assertRaisesRegex(CHECK.VerificationError, "Receipt SHA-256 does not match"):
            CHECK.verify_receipt(self.args, artifact)


class Stage01ReceiptPublicationTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.evidence = self.root / "evidence"
        self.evidence.mkdir()
        (self.evidence / "build-inputs.json").write_text("{}")
        self.output = self.root / "role"
        self.output.mkdir()
        self.identity = {"commit": "1" * 40, "tree": "2" * 40}
        self.rows = [
            {"path": f"{name}.apk", "metadataPath": "output-metadata.json", "inspection": {}}
            for name in ("split", "universal")
        ]
        (self.output / "package-results.json").write_text(json.dumps({"status": "PASS", "apkResults": self.rows}))

    def verify(self, fail_second=False):
        checks = []

        def independent_check(argv, cwd, env, evidence, step):
            self.assertFalse(list(self.output.glob("*.receipt.json")))
            self.assertFalse(list(self.evidence.glob("verify-*.json")))
            staged = argv[argv.index("--receipt") + 1]
            self.assertTrue(staged.is_file())
            self.assertEqual(BUILD.digest(staged), argv[argv.index("--receipt-sha256") + 1])
            checks.append(step)
            if fail_second and len(checks) == 2:
                raise subprocess.CalledProcessError(1, argv)

        with patch.object(BUILD, "run", side_effect=independent_check):
            BUILD.verify_package(self.root, self.output, "Candidate", self.identity, self.root,
                                 self.root, self.evidence, {})
        self.assertEqual(len(checks), 2)

    def test_receipts_publish_with_durable_recheck_paths_after_both_checks(self):
        self.verify()
        for name in ("split", "universal"):
            receipt = self.output / f"{name}.receipt.json"
            recheck = json.loads((self.evidence / f"verify-Candidate-{name}.json").read_text())
            argv = recheck["argv"]
            self.assertEqual(Path(argv[argv.index("--receipt") + 1]), receipt)
            self.assertEqual(argv[argv.index("--receipt-sha256") + 1], BUILD.digest(receipt))
            self.assertEqual(recheck["executedCheck"], f"check-Candidate-{name}.json")

    def test_second_failed_check_publishes_no_receipts(self):
        with self.assertRaises(subprocess.CalledProcessError):
            self.verify(fail_second=True)
        self.assertFalse(list(self.output.glob("*.receipt.json")))
        self.assertFalse(list(self.output.glob(".receipts-*")))
        self.assertFalse(list(self.evidence.glob("verify-*.json")))


if __name__ == "__main__":
    unittest.main()
