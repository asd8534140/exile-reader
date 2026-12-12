"""JSON 讀寫與雜湊。輸出格式固定（UTF-8、縮排 4、不轉義中文），讓雜湊可重現。"""
from __future__ import annotations

import copy
import hashlib
import json
from pathlib import Path
from typing import Any


def load(path: Path) -> Any:
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def dumps(obj: Any) -> bytes:
    return (json.dumps(obj, ensure_ascii=False, indent=4) + "\n").encode("utf-8")


def dump(obj: Any, path: Path) -> str:
    """寫檔並回傳 sha256。先寫暫存檔再改名，避免寫到一半留下壞檔。"""
    path.parent.mkdir(parents=True, exist_ok=True)
    data = dumps(obj)
    tmp = path.with_name(path.name + ".maapro-tmp")
    tmp.write_bytes(data)
    tmp.replace(path)
    return sha256_bytes(data)


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    return sha256_bytes(path.read_bytes())


def clone(obj: Any) -> Any:
    return copy.deepcopy(obj)
