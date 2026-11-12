"""S1 原生校验 XML 纯转换合同；执行须另获 Root 许可。"""

from collections import Counter
import copy
import hashlib
import importlib.util
import json
from pathlib import Path
import unittest
from xml.dom import minidom


TEST_ROOT = Path(__file__).resolve().parent
REPO_ROOT = next(parent for parent in TEST_ROOT.parents if (parent / "AGENTS.md").is_file())
SNAPSHOT = REPO_ROOT / "tmp/data/delivery-20261025/android-native-rebind-03/cache-acquire-03/acquisition-input-snapshot-v1.json"
PREFIX = "gradle-home/caches/modules-2/files-2.1/"
NAMESPACE = "https://schema.gradle.org/dependency-verification"


def fixed_artifact_records():
    raw = SNAPSHOT.read_bytes()
    if len(raw) != 482957 or hashlib.sha256(raw).hexdigest() != "17f39226540f916ebc077ee3c4a083890642deb44a03ee480e1a55be7b55167e":
        raise RuntimeError("NOT_READY: 独立输入快照身份不符")
    snapshot = json.loads(raw)
    rows = sorted(
        ({key: row[key] for key in ("path", "bytes", "sha256")}
         for source in snapshot["sources"] for row in source["rows"]
         if row["path"].startswith(PREFIX)),
        key=lambda row: row["path"],
    )
    canonical = json.dumps(rows, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    if len(rows) != 774 or len(canonical) != 192733 or hashlib.sha256(canonical).hexdigest() != "eeb5815a2d6a20c76a83865996f4f1ddc4cae5d9caaf5a1ea01e6f3edc65c4d3":
        raise RuntimeError("NOT_READY: 独立774记录投影身份不符")
    return rows


def elements(node):
    return [child for child in node.childNodes if child.nodeType == child.ELEMENT_NODE]


class NativeVerificationXmlTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        path = TEST_ROOT.parent / "derive_contextual_request_sources_v2.py"
        if not path.is_file():
            raise RuntimeError("NOT_READY: 生产模块尚未提供")
        spec = importlib.util.spec_from_file_location("native_xml_s1", path)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        if not callable(getattr(module, "derive_native_verification_xml", None)):
            raise RuntimeError("NOT_READY: XML新API尚未提供，不能计作业务RED")
        cls.derive = staticmethod(module.derive_native_verification_xml)

    def setUp(self):
        self.records = fixed_artifact_records()

    def assert_refused_unchanged(self, records):
        original = copy.deepcopy(records)
        messages = []
        for _ in range(2):
            with self.assertRaises(ValueError) as caught:
                self.derive(records)
            messages.append(str(caught.exception))
            self.assertEqual(records, original)
        self.assertTrue(messages[0])
        self.assertEqual(messages[0], messages[1])

    def test_all_774_artifacts_metadata_policy_and_literal_qnames(self):
        before = copy.deepcopy(self.records)
        raw = self.derive(self.records)
        self.assertIs(type(raw), bytes)
        self.assertEqual(self.records, before)
        text = raw.decode("utf-8")
        self.assertNotIn("<!DOCTYPE", text)
        self.assertNotIn("<!ENTITY", text)
        document = minidom.parseString(raw)
        root = document.documentElement
        self.assertEqual(root.tagName, "verification-metadata")
        self.assertEqual(root.getAttribute("xmlns"), NAMESPACE)
        # minidom 保留原始 qName，不能让前缀 ns0 被命名空间展开掩盖。
        for node in document.getElementsByTagName("*"):
            self.assertIsNone(node.prefix)
            self.assertNotIn(":", node.tagName)
            self.assertEqual(node.namespaceURI, NAMESPACE)
        self.assertEqual([node.tagName for node in elements(root)], ["configuration", "components"])
        configuration, components = elements(root)
        flags = elements(configuration)
        self.assertEqual([node.tagName for node in flags], ["verify-metadata", "verify-signatures"])
        self.assertEqual(["".join(child.data for child in flag.childNodes if child.nodeType == child.TEXT_NODE) for flag in flags], ["true", "false"])
        for flag in flags:
            self.assertEqual(elements(flag), [])

        expected = Counter()
        for row in self.records:
            group, module, version, source_hash, artifact = row["path"][len(PREFIX):].split("/")
            self.assertTrue(source_hash)
            expected[(group, module, version, artifact, row["sha256"])] += 1
        actual = Counter()
        component_ids = []
        for component in elements(components):
            self.assertEqual(component.tagName, "component")
            self.assertEqual(set(component.attributes.keys()), {"group", "name", "version"})
            gav = tuple(component.getAttribute(key) for key in ("group", "name", "version"))
            component_ids.append(gav)
            names = []
            self.assertTrue(elements(component))
            for artifact in elements(component):
                self.assertEqual(artifact.tagName, "artifact")
                self.assertEqual(set(artifact.attributes.keys()), {"name"})
                name = artifact.getAttribute("name")
                names.append(name)
                hashes = elements(artifact)
                self.assertEqual(len(hashes), 1)
                digest = hashes[0]
                self.assertEqual(digest.tagName, "sha256")
                self.assertEqual(set(digest.attributes.keys()), {"value"})
                self.assertEqual(elements(digest), [])
                actual[(*gav, name, digest.getAttribute("value"))] += 1
            self.assertEqual(names, sorted(set(names)))
        self.assertEqual(component_ids, sorted(set(component_ids)))
        self.assertEqual(actual, expected)
        self.assertEqual(sum(actual.values()), 774)
        metadata = Counter()
        for (_, _, _, name, _), count in actual.items():
            if name.endswith(".pom"):
                metadata["pom"] += count
            elif name.endswith(".module"):
                metadata["module"] += count
            else:
                metadata["binary"] += count
        self.assertEqual(metadata, Counter({"pom": 371, "module": 145, "binary": 258}))
        self.assertEqual(metadata["pom"] + metadata["module"], 516)

    def test_input_order_does_not_change_xml_bytes(self):
        original = copy.deepcopy(self.records)
        reverse = list(reversed(copy.deepcopy(self.records)))
        reverse_before = copy.deepcopy(reverse)
        self.assertEqual(self.derive(self.records), self.derive(reverse))
        self.assertEqual(self.records, original)
        self.assertEqual(reverse, reverse_before)

    def test_missing_duplicate_or_additional_record_is_rejected(self):
        extra = copy.deepcopy(self.records[0])
        extra["path"] = extra["path"] + ".other"
        for label, records in (("missing", self.records[:-1]), ("duplicate", self.records + [copy.deepcopy(self.records[0])]), ("additional", self.records + [extra])):
            with self.subTest(case=label):
                self.assert_refused_unchanged(records)

    def test_changed_sha_size_or_path_cannot_rebind_fixed_projection(self):
        for key, value in (("sha256", "0" * 64), ("bytes", self.records[0]["bytes"] + 1), ("path", self.records[0]["path"].replace("activity-ktx", "activity-other"))):
            with self.subTest(field=key):
                records = copy.deepcopy(self.records)
                records[0][key] = value
                # 连同合法新SHA/大小一起传入也不是授权新来源；固定整体身份必须拒绝。
                self.assert_refused_unchanged(records)

    def test_input_types_are_strict_without_coercion(self):
        for records in (None, {}, "records", tuple(self.records), [None, *self.records[1:]]):
            with self.subTest(input_type=type(records).__name__):
                self.assert_refused_unchanged(records)
        for key, value in (("bytes", True), ("bytes", str(self.records[0]["bytes"])), ("path", None), ("sha256", b"0" * 64)):
            with self.subTest(field=key, value_type=type(value).__name__):
                records = copy.deepcopy(self.records)
                records[0][key] = value
                self.assert_refused_unchanged(records)


class DependencyClosurePolicyTests(unittest.TestCase):
    """仅检查真实 JSON 接纳函数；不证明 Gradle 图、来源或 STRICT 运行。"""

    @classmethod
    def setUpClass(cls):
        path = TEST_ROOT.parent / "cache-offline-preparation-01/prepare_owned_cache_v2.py"
        spec = importlib.util.spec_from_file_location("dependency_closure_policy_s3", path)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cls.validate = staticmethod(module.validate_unknown_dispositions)
        manifest = json.loads((TEST_ROOT.parent / "contextual-request-sources-v1.json").read_text(encoding="utf-8"))
        cls.candidates = manifest["rows"]
        if len(cls.candidates) != 6:
            raise RuntimeError("正式候选清单不是六行")

    def setUp(self):
        run_id = "s3-policy-json-control-01"
        build_id = "00000000-0000-4000-8000-000000000003"
        self.policy = {"unknownRequests": []}
        self.receipt = {"runId": run_id, "buildId": build_id, "graphResults": [], "unknownDispositions": []}
        for index, (configuration, usage) in enumerate((
                ("defaultQaCompileClasspath", "java-api"),
                ("defaultQaRuntimeClasspath", "java-runtime"))):
            identity = {"runId": run_id, "buildId": build_id, "owner": ":app",
                        "configuration": configuration, "configToken": f"{build_id}:configuration:{index}"}
            window = 10 + index
            event = 20 + index
            candidates = [row["candidateId"] for row in self.candidates
                          if row["sourceVariant"]["attributes"]["org.gradle.usage"] == usage]
            self.policy["unknownRequests"].append({
                **identity, "event": event, "window": window, "source": "eachDependency",
                "group": "org.jetbrains.kotlin", "module": "kotlin-stdlib", "version": "",
                "deferred": True, "fullAllowed": False, "disposition": "DEFERRED_VERSIONLESS"})
            self.receipt["graphResults"].append({
                **identity, "window": window, "activeEmpty": [{"candidateId": value} for value in candidates]})
            self.receipt["unknownDispositions"].append({
                **identity, "unknownEvent": event, "disposition": "CLOSED_BY_SAME_CONFIGURATION_ACTIVE_EDGES",
                "candidateIds": candidates})

    def test_same_configuration_edges_accept_formal_candidates(self):
        self.assertEqual(sum(len(graph["activeEmpty"]) for graph in self.receipt["graphResults"]), 6)
        self.assertIsNone(self.validate(self.policy, self.receipt))

    def test_foreign_run_or_build_is_rejected(self):
        for field in ("runId", "buildId"):
            for source in ("unknownRequests", "unknownDispositions"):
                with self.subTest(field=field, source=source):
                    policy, receipt = copy.deepcopy((self.policy, self.receipt))
                    target = policy if source == "unknownRequests" else receipt
                    target[source][0][field] = "foreign"
                    with self.assertRaises(AssertionError):
                        self.validate(policy, receipt)

    def test_wrong_owner_configuration_or_token_is_rejected(self):
        for source in ("graphResults", "unknownDispositions"):
            for field in ("owner", "configuration", "configToken"):
                with self.subTest(source=source, field=field):
                    receipt = copy.deepcopy(self.receipt)
                    receipt[source][0][field] = "foreign"
                    with self.assertRaises(AssertionError):
                        self.validate(self.policy, receipt)

    def test_graph_window_mismatch_is_rejected(self):
        receipt = copy.deepcopy(self.receipt)
        receipt["graphResults"][0]["window"] += 100
        with self.assertRaises(AssertionError):
            self.validate(self.policy, receipt)

    def test_other_configuration_edges_cannot_close_empty_graph(self):
        receipt = copy.deepcopy(self.receipt)
        receipt["graphResults"][0]["activeEmpty"] = []
        with self.assertRaises(AssertionError):
            self.validate(self.policy, receipt)

    def test_deferred_cannot_be_promoted_to_full_allowed(self):
        policy = copy.deepcopy(self.policy)
        policy["unknownRequests"][0]["fullAllowed"] = True
        with self.assertRaises(AssertionError):
            self.validate(policy, self.receipt)

    def test_missing_or_duplicate_disposition_is_rejected(self):
        for mode in ("missing", "duplicate_same_length"):
            with self.subTest(mode=mode):
                receipt = copy.deepcopy(self.receipt)
                if mode == "missing":
                    receipt["unknownDispositions"].pop()
                else:
                    receipt["unknownDispositions"][1] = copy.deepcopy(receipt["unknownDispositions"][0])
                with self.assertRaises(AssertionError):
                    self.validate(self.policy, receipt)

    def test_other_configuration_candidates_cannot_replace_actual_edges(self):
        receipt = copy.deepcopy(self.receipt)
        receipt["unknownDispositions"][0]["candidateIds"] = list(receipt["unknownDispositions"][1]["candidateIds"])
        with self.assertRaises(AssertionError):
            self.validate(self.policy, receipt)


if __name__ == "__main__":
    unittest.main(verbosity=2)
