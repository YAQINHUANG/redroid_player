"""阶段 0C 工件共用的 RFC 8785 序列化与哈希工具。"""

from __future__ import annotations

import hashlib
from pathlib import Path
import sys
from typing import Any


RFC8785_VERSION = "0.1.4"
RFC8785_WHEEL = Path("/mnt/d/Dev/stage0c-rfc8785/rfc8785-0.1.4-py3-none-any.whl")


class Stage0cCanonicalizationError(RuntimeError):
    """表示受控 RFC 8785 实现不可用。"""


def sha256_bytes(value: bytes) -> str:
    return hashlib.sha256(value).hexdigest().upper()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest().upper()


def file_record(path: Path) -> dict[str, object]:
    resolved = path.resolve(strict=True)
    return {
        "byteLength": resolved.stat().st_size,
        "path": str(resolved),
        "sha256": sha256_file(resolved),
    }


def canonical_json_bytes(value: Any) -> bytes:
    if not RFC8785_WHEEL.is_file():
        raise Stage0cCanonicalizationError(f"缺少锁定 RFC 8785 wheel：{RFC8785_WHEEL}")
    wheel = str(RFC8785_WHEEL)
    if wheel not in sys.path:
        sys.path.insert(0, wheel)
    try:
        import rfc8785
    except ImportError as error:
        raise Stage0cCanonicalizationError("无法导入锁定 RFC 8785 实现") from error
    return rfc8785.dumps(value)


def write_jcs_json(path: Path, value: Any) -> dict[str, object]:
    encoded = canonical_json_bytes(value)
    path.write_bytes(encoded)
    return {
        "artifact": path.name,
        "byteLength": len(encoded),
        "sha256": sha256_bytes(encoded),
    }


def canonicalizer_record() -> dict[str, object]:
    return {
        "implementation": "trailofbits/rfc8785.py",
        "package": "rfc8785",
        "serialization": "RFC 8785 JSON Canonicalization Scheme",
        "version": RFC8785_VERSION,
        "wheel": file_record(RFC8785_WHEEL),
    }
