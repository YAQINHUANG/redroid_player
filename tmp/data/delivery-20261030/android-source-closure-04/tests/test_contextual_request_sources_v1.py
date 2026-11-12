"""S1 固定来源纯数据合同；执行须另获 Root 许可，不代表 Gradle 或 STRICT 结果。"""

import copy
import hashlib
import importlib.util
import json
from pathlib import Path
import unittest


TEST_ROOT = Path(__file__).resolve().parent
FIXTURES = TEST_ROOT / "fixtures"
BINDING = json.loads((FIXTURES / "fixture-source-binding-v1.json").read_text(encoding="utf-8"))
EXPECTED_INVARIANTS = {
    "legacySourceEdges": 5190,
    "contextualRows": 6,
    "composite": 5196,
    "sourceGav": 743,
    "requestUnion": 808,
    "selected": 371,
    "immutable": 1093,
    "mavenRaw": 774,
    "metadataIncludingBootstrap": 516,
    "otherGuards": 319,
    "moduleOldProjection": 145,
    "selectedStdlib": "2.2.21",
}
EXPECTED_DOMAINS = {
    "exactSourceGavs": 743,
    "requestUnionGavs": 808,
    "selectedGavs": 371,
    "immutableInputs": 1093,
    "metadataDocuments": 516,
}


def documents():
    return [
        {
            "path": source["path"],
            "raw": (FIXTURES / source["fixture"]).read_bytes(),
            "expectedBytes": source["bytes"],
            "expectedSha256": source["sha256"],
        }
        for source in BINDING["sources"]
    ]


def pointer(document, location):
    value = document
    for token in location.lstrip("/").split("/"):
        value = value[int(token)] if isinstance(value, list) else value[token]
    return value


class ContextualManifestTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        # 缺模块或缺接口是 NOT_READY，不能计作需求 RED。
        path = TEST_ROOT.parent / "derive_contextual_request_sources_v2.py"
        if not path.is_file():
            raise RuntimeError("NOT_READY: 生产模块尚未提供")
        spec = importlib.util.spec_from_file_location("contextual_source_s1", path)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cls.derive = staticmethod(module.derive_contextual_manifest)

    def setUp(self):
        self.legacy = copy.deepcopy(BINDING["existingSourceInventory"])
        self.docs = documents()

    def assert_refused_unchanged(self, legacy, docs, reason):
        original = copy.deepcopy((legacy, docs))
        # 重复同一纯数据调用，验证失败原因稳定且无输入污染。
        failures = []
        for _ in range(2):
            with self.assertRaises(ValueError) as caught:
                self.derive(legacy, docs)
            failures.append(str(caught.exception))
            self.assertEqual((legacy, docs), original)
        self.assertEqual(failures, [reason, reason])

    def test_fixture_bytes_and_independent_six_row_oracle(self):
        """预期从冻结 C4 原件独立复制，不能从生产返回结果生成。"""
        self.assertEqual(len(self.docs), 3)
        self.assertEqual(len(BINDING["expectedRows"]), 6)
        by_path = {}
        for doc in self.docs:
            self.assertEqual(len(doc["raw"]), doc["expectedBytes"])
            self.assertEqual(hashlib.sha256(doc["raw"]).hexdigest(), doc["expectedSha256"])
            by_path[doc["path"]] = json.loads(doc["raw"])
        parent_usage = set()
        for row in BINDING["expectedRows"]:
            source = by_path[row["source"]["path"]]
            component = source["component"]
            self.assertEqual(row["parentGav"], ":".join(component[k] for k in ("group", "module", "version")))
            dependency = pointer(source, row["dependencyPointer"])
            self.assertEqual(dependency, {"group": "org.jetbrains.kotlin", "module": "kotlin-stdlib"})
            self.assertNotIn("version", dependency)
            variant = source["variants"][row["sourceVariant"]["declaredIndexDiagnosticOnly"]]
            matching = [c for c in variant["dependencyConstraints"] if (c.get("group"), c.get("module")) == ("org.jetbrains.kotlin", "kotlin-stdlib")]
            self.assertEqual(matching, [{"group": "org.jetbrains.kotlin", "module": "kotlin-stdlib", "version": {"requires": "1.8.22"}}])
            self.assertEqual(pointer(source, row["sameVariantUniqueConstraint"]["pointer"]), matching[0])
            parent_usage.add((row["parentGav"], row["sourceVariant"]["attributes"]["org.gradle.usage"]))
        self.assertEqual(parent_usage, {(parent, usage) for parent in ("androidx.core:core-ktx:1.16.0", "androidx.core:core-viewtree:1.0.0", "androidx.core:core:1.16.0") for usage in ("java-api", "java-runtime")})

    def test_positive_manifest_preserves_exact_oracle_and_original_inputs(self):
        original = copy.deepcopy((self.legacy, self.docs))
        result = self.derive(self.legacy, self.docs)
        self.assertEqual((self.legacy, self.docs), original)
        self.assertEqual(result["schemaVersion"], 1)
        self.assertEqual(result["existingSourceInventory"], self.legacy)
        self.assertEqual(result["additionalContextualCount"], 6)
        self.assertEqual(result["compositeCandidateCount"], 5196)
        # 完整行核对父、typed attributes、默认 capabilities、原始 rich、constraint、ID。
        actual = sorted(result["rows"], key=lambda row: row["candidateId"])
        expected = sorted(BINDING["expectedRows"], key=lambda row: row["candidateId"])
        self.assertEqual(actual, expected)
        self.assertEqual(result["fixedDomains"], EXPECTED_DOMAINS)
        self.assertEqual(result["invariants"], EXPECTED_INVARIANTS)
        self.assertEqual(result["sourceDocuments"], [{k: source[k] for k in ("path", "bytes", "sha256")} for source in BINDING["sources"]])

    def test_source_order_does_not_change_manifest(self):
        self.assertEqual(self.derive(self.legacy, self.docs), self.derive(self.legacy, list(reversed(self.docs))))

    def test_fixed_legacy_identity_cannot_be_rebound(self):
        for key, value in (("path", "other.json"), ("bytes", 1), ("sha256", "0" * 64), ("sourceEdgeCount", 5189), ("unchanged", False)):
            with self.subTest(field=key):
                legacy = copy.deepcopy(self.legacy)
                legacy[key] = value
                self.assert_refused_unchanged(legacy, self.docs, "LEGACY_BINDING_MISMATCH")

    def test_source_set_requires_exact_three_unique_bound_modules(self):
        for label, docs in (("missing", self.docs[:-1]), ("duplicate", self.docs + [copy.deepcopy(self.docs[0])]), ("wrong-path", [{**self.docs[0], "path": "other.pom"}, *self.docs[1:]])):
            with self.subTest(case=label):
                self.assert_refused_unchanged(self.legacy, docs, "SOURCE_BINDING_MISMATCH")

    def test_declared_source_size_or_digest_cannot_override_freeze(self):
        for key, value in (("expectedBytes", 1), ("expectedSha256", "0" * 64)):
            with self.subTest(field=key):
                docs = copy.deepcopy(self.docs)
                docs[0][key] = value
                self.assert_refused_unchanged(self.legacy, docs, "SOURCE_BINDING_MISMATCH")

    def test_changed_versionless_semantics_cannot_be_caller_rebound(self):
        # 固定 SHA 是第一层边界。这些反例只证明身份变化拒绝，不冒充解析分支覆盖。
        def change(case):
            source = json.loads(self.docs[0]["raw"])
            variant = source["variants"][1]
            dependency = variant["dependencies"][2]
            if case == "null-version":
                dependency["version"] = None
            elif case == "blank-version":
                dependency["version"] = {"requires": " "}
            elif case == "wrong-ga":
                dependency["module"] = "kotlin-stdlib-other"
            elif case == "wrong-parent":
                source["component"]["version"] = "1.16.1"
            elif case == "missing-constraint":
                variant["dependencyConstraints"] = []
            elif case == "duplicate-constraint":
                variant["dependencyConstraints"] *= 2
            elif case == "wrong-rich":
                dependency["version"] = {"prefers": "1.8.22"}
            elif case == "changed-attribute-type":
                variant["attributes"]["org.gradle.usage"] = True
            elif case == "explicit-other-capability":
                variant["capabilities"] = [{"group": "other", "name": "other", "version": "1"}]
            elif case == "external-variant":
                variant["available-at"] = {"url": "other.module", "group": "other", "module": "other", "version": "1"}
            return json.dumps(source, ensure_ascii=False).encode("utf-8")

        for case in ("null-version", "blank-version", "wrong-ga", "wrong-parent", "missing-constraint", "duplicate-constraint", "wrong-rich", "changed-attribute-type", "explicit-other-capability", "external-variant"):
            raw = change(case)
            for rebind in (False, True):
                with self.subTest(case=case, caller_rebind=rebind):
                    docs = copy.deepcopy(self.docs)
                    docs[0]["raw"] = raw
                    if rebind:
                        docs[0]["expectedBytes"] = len(raw)
                        docs[0]["expectedSha256"] = hashlib.sha256(raw).hexdigest()
                    self.assert_refused_unchanged(self.legacy, docs, "SOURCE_BINDING_MISMATCH")

    def test_raw_and_record_types_are_not_silently_coerced(self):
        for legacy, docs in ((None, self.docs), (self.legacy, None), (self.legacy, [{**self.docs[0], "raw": self.docs[0]["raw"].decode("utf-8")}, *self.docs[1:]])):
            with self.subTest(legacy_type=type(legacy).__name__, documents_type=type(docs).__name__):
                self.assert_refused_unchanged(legacy, docs, "INVALID_INPUT")


if __name__ == "__main__":
    unittest.main(verbosity=2)
