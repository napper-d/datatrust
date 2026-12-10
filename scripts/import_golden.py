#!/usr/bin/env python3
"""把 ETL bench 的 golden 结果转换成 DataTrust 的 golden 契约格式。

用法：
    python scripts/import_golden.py --source <etl>/bench/catalog/golden --target packs/movie-dw/golden

规则：
- 不重新计算、不重新录制，只做结构转换。
- bench 的 rows 是对象数组；DataTrust 用按 columns 顺序的数组，便于多重集比较。
- 保留 params 与 row_count，供差异定位和参数化重放使用。
- 文件名中的变体（B03.quarter、B14.series）写入 variant 字段。
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_TARGET = ROOT / "packs" / "movie-dw" / "golden"
DEFAULT_RECORDED_AT = "2026-12-02T00:00:00Z"


def convert_one(path: Path, recorded_at: str) -> dict:
    raw = json.loads(path.read_text(encoding="utf-8"))
    columns = raw["columns"]
    rows = [[row.get(column) for column in columns] for row in raw["rows"]]

    stem_parts = path.stem.split(".")
    case_id = stem_parts[0]
    result = {
        "caseId": case_id,
        "goldenVersion": raw.get("dataset_version", "unknown"),
        "recordedAt": recorded_at,
        "source": "etl-bench",
        "sourceDb": raw.get("source_db"),
        "params": raw.get("params", {}),
        "columns": columns,
        "rowCount": raw.get("row_count", len(rows)),
        "rows": rows,
    }
    if len(stem_parts) > 1:
        result["variant"] = ".".join(stem_parts[1:])
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description="转换 ETL bench golden 为 DataTrust 格式")
    parser.add_argument("--source", type=Path, required=True, help="bench/catalog/golden 目录")
    parser.add_argument("--target", type=Path, default=DEFAULT_TARGET)
    parser.add_argument("--recorded-at", default=DEFAULT_RECORDED_AT)
    args = parser.parse_args()

    if not args.source.is_dir():
        print(f"source not found: {args.source}")
        return 1

    args.target.mkdir(parents=True, exist_ok=True)
    converted = 0
    for path in sorted(args.source.glob("*.json")):
        payload = convert_one(path, args.recorded_at)
        output = args.target / path.name
        output.write_text(
            json.dumps(payload, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        converted += 1
        print(f"{path.name:24} -> {output.name:24} rows={len(payload['rows'])}")

    print(f"converted {converted} golden files into {args.target}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
