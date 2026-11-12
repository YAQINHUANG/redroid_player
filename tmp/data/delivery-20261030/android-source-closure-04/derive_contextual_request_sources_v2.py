"""只从固定 MODULE 原字节导出上下文缺版本增量；不执行文件或网络操作。"""

import hashlib
import json
import re
import xml.etree.ElementTree as ET


_LEGACY = (
    "tmp/data/delivery-20261026/dependency-request-diagnosis-01/finite-request-source-set-v1.json",
    4973575,
    "25cf722358a47fb4d66429e284e047e121da7b823887f7a3e0bec57101ef9117",
    5190,
    True,
)
_BOUND_PARENTS = (
    (
        "gradle-home/caches/modules-2/files-2.1/androidx.core/core-ktx/1.16.0/a69f472f935159d122ce40c0080a10a79e08ca8/core-ktx-1.16.0.module",
        4922,
        "89fb92ca127594cdcd11c5efb5ab0e8eb23466bc41b8df7579514d2fef6e1281",
        "androidx.core:core-ktx:1.16.0",
    ),
    (
        "gradle-home/caches/modules-2/files-2.1/androidx.core/core-viewtree/1.0.0/92b5b7859841ee23c909c295ba4b595e53ba67e0/core-viewtree-1.0.0.module",
        4164,
        "11386cfa46cbbfddb6a4059f14354c00691cf65d3d63c3618818a83326ef3c7f",
        "androidx.core:core-viewtree:1.0.0",
    ),
    (
        "gradle-home/caches/modules-2/files-2.1/androidx.core/core/1.16.0/fe20801097c6cbbb933cec754da8222110859aac/core-1.16.0.module",
        7605,
        "4ab4a3b0bc1664e3a2c60dec699af635778e15c6ee373971690948f073dd721e",
        "androidx.core:core:1.16.0",
    ),
)


def derive_native_verification_xml(artifact_records):
    """将冻结的 774 条原始文件记录转换为原生 STRICT 校验 XML 字节。"""
    if type(artifact_records) is not list:
        raise ValueError("INVALID_ARTIFACT_RECORDS")
    if len(artifact_records) != 774:
        raise ValueError("ARTIFACT_BINDING_MISMATCH")
    paths = set()
    components = {}
    for record in artifact_records:
        if (
            type(record) is not dict or set(record) != {"path", "bytes", "sha256"}
            or type(record.get("path")) is not str
            or type(record.get("bytes")) is not int or record["bytes"] <= 0
            or type(record.get("sha256")) is not str
            or not re.fullmatch(r"[0-9a-f]{64}", record["sha256"])
        ):
            raise ValueError("INVALID_ARTIFACT_RECORDS")
        parts = record["path"].split("/")
        if (
            len(parts) != 9
            or parts[:4] != ["gradle-home", "caches", "modules-2", "files-2.1"]
            or any(part in ("", ".", "..") or "\\" in part for part in parts)
            or not re.fullmatch(r"[0-9a-f]+", parts[7])
            or record["path"] in paths
        ):
            raise ValueError("ARTIFACT_BINDING_MISMATCH")
        paths.add(record["path"])
        artifacts = components.setdefault(tuple(parts[4:7]), {})
        if parts[8] in artifacts:
            raise ValueError("ARTIFACT_BINDING_MISMATCH")
        artifacts[parts[8]] = record["sha256"]
    canonical = json.dumps(
        sorted(artifact_records, key=lambda record: record["path"]),
        ensure_ascii=False, sort_keys=True, separators=(",", ":"),
    ).encode("utf-8")
    if (
        len(canonical) != 192733
        or hashlib.sha256(canonical).hexdigest()
        != "eeb5815a2d6a20c76a83865996f4f1ddc4cae5d9caaf5a1ea01e6f3edc65c4d3"
    ):
        raise ValueError("ARTIFACT_BINDING_MISMATCH")

    # 固定 9.3.1 reader 按 qName 读元素；字面 tag 配默认 xmlns，避免 ns0 前缀。
    root = ET.Element("verification-metadata", {"xmlns": "https://schema.gradle.org/dependency-verification"})
    configuration = ET.SubElement(root, "configuration")
    ET.SubElement(configuration, "verify-metadata").text = "true"
    ET.SubElement(configuration, "verify-signatures").text = "false"
    component_list = ET.SubElement(root, "components")
    for (group, module, version), artifacts in sorted(components.items()):
        component = ET.SubElement(component_list, "component", {"group": group, "name": module, "version": version})
        for name, digest in sorted(artifacts.items()):
            artifact = ET.SubElement(component, "artifact", {"name": name})
            ET.SubElement(artifact, "sha256", {"value": digest})
    return ET.tostring(root, encoding="utf-8", xml_declaration=True)


def _unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("INVALID_MODULE_DOCUMENT")
        result[key] = value
    return result


def _exact_version(group, module, version):
    # 沿用旧 add() 的精确版本条件，包含原有单值 [v] 语法。
    if not all(type(value) is str for value in (group, module, version)):
        return False
    exact = version[1:-1] if re.fullmatch(r"\[[^,\[\]()]+\]", version) else version
    return bool(
        group and module and exact
        and not re.search(r"[\s+*\[\](),{}$]", exact)
        and not exact.startswith("latest.")
    )


def _public_attributes(component_attributes, variant_attributes):
    # 固定 Gradle 9.3.1：组件与 variant 合并，后者覆盖；缺 status 使用默认值。
    attributes = dict(component_attributes)
    attributes.setdefault("org.gradle.status", "integration")
    attributes.update(variant_attributes)
    usage = attributes.get("org.gradle.usage")
    if type(usage) is str:
        for suffix, library_elements in (("-jars", "jar"), ("-classes", "classes"), ("-resources", "resources")):
            if usage.endswith(suffix):
                attributes["org.gradle.usage"] = usage[:-len(suffix)]
                attributes.setdefault("org.gradle.libraryelements", library_elements)
                break
    result = {}
    for name, value in attributes.items():
        if type(name) is not str or type(value) not in (str, bool, int):
            raise ValueError("INVALID_MODULE_DOCUMENT")
        if type(value) is bool:
            result[name] = {"javaType": "java.lang.Boolean", "value": value}
        else:
            # 公开属性反糖仅保留 Boolean/String，其余已证 Integer 转 String。
            result[name] = {"javaType": "java.lang.String", "value": str(value)}
    return result


def _contextual_row(path, source_bytes, source_sha256, parent_gav, document,
                    variant, variant_index, dependency, pointer):
    if (
        "version" in dependency
        or dependency != {"group": "org.jetbrains.kotlin", "module": "kotlin-stdlib"}
        or "available-at" in variant
    ):
        raise ValueError("UNKNOWN_NON_EXACT_OR_UNRESOLVED")
    constraints = variant.get("dependencyConstraints", [])
    matches = [
        (index, constraint) for index, constraint in enumerate(constraints)
        if type(constraint) is dict
        and (constraint.get("group"), constraint.get("module"))
        == (dependency["group"], dependency["module"])
    ]
    if len(matches) != 1 or matches[0][1] != {
        "group": dependency["group"], "module": dependency["module"],
        "version": {"requires": "1.8.22"},
    }:
        raise ValueError("UNKNOWN_NON_EXACT_OR_UNRESOLVED")
    constraint_index, constraint = matches[0]
    component_attributes = document["component"].get("attributes", {})
    variant_attributes = variant.get("attributes", {})
    capabilities = variant.get("capabilities", [])
    if (
        type(component_attributes) is not dict or type(variant_attributes) is not dict
        or capabilities != [] or type(variant.get("name")) is not str
    ):
        raise ValueError("INVALID_MODULE_DOCUMENT")
    row = {
        "recordKind": "CONTEXTUAL_VERSIONLESS_DEPENDENCY",
        "parentGav": parent_gav,
        "source": {"path": path, "bytes": source_bytes, "sha256": source_sha256},
        "sourceVariant": {
            "declaredNameDiagnosticOnly": variant["name"],
            "declaredIndexDiagnosticOnly": variant_index,
            "attributes": dict(variant_attributes),
            "declaredCapabilities": list(capabilities),
        },
        "dependencyPointer": pointer,
        "dependency": dict(dependency),
        "versionPresence": "ABSENT",
        "sameVariantUniqueConstraint": {
            "pointer": f"/variants/{variant_index}/dependencyConstraints/{constraint_index}",
            "value": {"group": constraint["group"], "module": constraint["module"],
                      "version": dict(constraint["version"])},
        },
    }
    row["candidateId"] = hashlib.sha256(
        json.dumps(row, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    ).hexdigest()
    group, module, version = parent_gav.split(":")
    row.update({
        "rawComponentAttributes": dict(component_attributes),
        "expectedPublicAttributesBeforeUnknownRules": _public_attributes(component_attributes, variant_attributes),
        "expectedPublicCapabilitiesBeforeUnknownRules": [{"group": group, "name": module, "version": version}],
        "expectedOriginalEmptyRich": {"branch": None, "required": "", "preferred": "", "strict": "", "rejected": []},
        "declaredAvailableAt": None,
        "normalizationLimit": "仅固定普通MODULE声明及已证默认/兼容/投影；未知metadata rule差异、循环/外链、多义继续拒绝。此表不是runtime PASS。",
    })
    return row


def derive_contextual_manifest(legacy_record, source_documents):
    """只解析调用方传入字节；固定来源不可由调用方重新绑定。

    source_documents 每项为 path、raw(bytes)、expectedBytes(int)、expectedSha256(str)。
    保留旧精确版本投影；只为已冻结的缺 version、同 variant 唯一 constraint 导出增量。
    """
    expected_legacy = dict(zip(
        ("path", "bytes", "sha256", "sourceEdgeCount", "unchanged"), _LEGACY
    ))
    if type(legacy_record) is not dict or any(
        type(legacy_record.get(key)) is not type(value)
        for key, value in expected_legacy.items()
    ):
        raise ValueError("INVALID_INPUT")
    if legacy_record != expected_legacy:
        raise ValueError("LEGACY_BINDING_MISMATCH")
    if type(source_documents) not in (list, tuple):
        raise ValueError("INVALID_INPUT")
    if len(source_documents) != len(_BOUND_PARENTS):
        raise ValueError("SOURCE_BINDING_MISMATCH")

    bound_by_path = {parent[0]: parent for parent in _BOUND_PARENTS}
    documents = {}
    for source in source_documents:
        fields = {"path": str, "raw": bytes, "expectedBytes": int, "expectedSha256": str}
        if type(source) is not dict or set(source) != set(fields) or any(
            type(source.get(key)) is not field_type for key, field_type in fields.items()
        ):
            raise ValueError("INVALID_INPUT")
        path, raw = source["path"], source["raw"]
        bound = bound_by_path.get(path)
        if bound is None or path in documents:
            raise ValueError("SOURCE_BINDING_MISMATCH")
        if (
            source["expectedBytes"] != bound[1]
            or source["expectedSha256"] != bound[2]
            or len(raw) != bound[1]
            or hashlib.sha256(raw).hexdigest() != bound[2]
        ):
            raise ValueError("SOURCE_BINDING_MISMATCH")
        try:
            document = json.loads(raw.decode("utf-8"), object_pairs_hook=_unique_object)
        except (UnicodeDecodeError, json.JSONDecodeError) as error:
            raise ValueError("INVALID_MODULE_DOCUMENT") from error
        if type(document) is not dict or document.get("formatVersion") != "1.1":
            raise ValueError("INVALID_MODULE_DOCUMENT")
        component = document.get("component")
        if type(component) is not dict or tuple(
            component.get(key) for key in ("group", "module", "version")
        ) != tuple(bound[3].split(":")):
            raise ValueError("INVALID_MODULE_DOCUMENT")
        documents[path] = document

    unsupported_edges = []
    exact_source_edges = []
    rows = []
    for path, source_bytes, source_sha256, parent_gav in _BOUND_PARENTS:
        variants = documents[path].get("variants")
        if type(variants) is not list:
            raise ValueError("INVALID_MODULE_DOCUMENT")
        for variant_index, variant in enumerate(variants):
            if type(variant) is not dict:
                raise ValueError("INVALID_MODULE_DOCUMENT")
            for kind in ("dependencies", "dependencyConstraints"):
                dependencies = variant.get(kind, [])
                if type(dependencies) is not list:
                    raise ValueError("INVALID_MODULE_DOCUMENT")
                for dependency_index, dependency in enumerate(dependencies):
                    if type(dependency) is not dict:
                        raise ValueError("INVALID_MODULE_DOCUMENT")
                    pointer = f"/variants/{variant_index}/{kind}/{dependency_index}"
                    version = dependency.get("version", {})
                    if type(version) is not dict:
                        raise ValueError("UNKNOWN_NON_EXACT_OR_UNRESOLVED")
                    modes = [mode for mode in ("requires", "strictly", "prefers") if mode in version]
                    for mode in modes:
                        if not _exact_version(dependency.get("group", ""), dependency.get("module", ""), version[mode]):
                            raise ValueError("UNKNOWN_NON_EXACT_OR_UNRESOLVED")
                        exact_source_edges.append({"source": path, "pointer": pointer + "/version/" + mode})
                    if not modes:
                        # 旧 MODULE 循环在这里不调用 add()，因此该边不能进入旧精确来源集合。
                        unsupported_edges.append({
                            "parentGav": parent_gav,
                            "source": path,
                            "pointer": pointer,
                            "versionPresence": "PRESENT" if "version" in dependency else "ABSENT",
                            "reason": "NO_SUPPORTED_VERSION_MODE",
                        })
                        if kind != "dependencies":
                            raise ValueError("UNKNOWN_NON_EXACT_OR_UNRESOLVED")
                        rows.append(_contextual_row(
                            path, source_bytes, source_sha256, parent_gav, documents[path],
                            variant, variant_index, dependency, pointer,
                        ))

    if len(rows) != 6 or len({row["candidateId"] for row in rows}) != len(rows):
        raise ValueError("INVALID_MODULE_DOCUMENT")
    return {
        "status": "DERIVED_CONTEXTUAL_SOURCE_CANDIDATE_NOT_RUNTIME_PROOF",
        "schemaVersion": 1,
        "existingSourceInventory": dict(legacy_record),
        "sourceDocuments": [dict(zip(("path", "bytes", "sha256"), parent[:3])) for parent in _BOUND_PARENTS],
        "additionalContextualCount": len(rows),
        "compositeCandidateCount": _LEGACY[3] + len(rows),
        "rows": rows,
        "legacyProjectionDiagnostics": {
            "exactSourceEdgeCount": len(exact_source_edges),
            "unsupportedEdgeCount": len(unsupported_edges),
            "unsupportedEdges": unsupported_edges,
        },
        "fixedDomains": {
            "exactSourceGavs": 743,
            "requestUnionGavs": 808,
            "selectedGavs": 371,
            "immutableInputs": 1093,
            "metadataDocuments": 516,
        },
        "invariants": {
            "contextualRows": len(rows),
            "composite": _LEGACY[3] + len(rows),
            "legacySourceEdges": 5190, "sourceGav": 743, "requestUnion": 808,
            "selected": 371, "immutable": 1093, "mavenRaw": 774,
            "metadataIncludingBootstrap": 516, "otherGuards": 319,
            "moduleOldProjection": 145, "selectedStdlib": "2.2.21",
        },
    }
