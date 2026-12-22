#!/usr/bin/env python3
"""把一份可信来源的结果编码成 DataTrust golden，并登记来源。

定位：**格式编码器 + 校验器 + 来源登记器**。
- 不执行 SQL，也不连接任何数据库；
- 不判定数值对错，只校验结构（列唯一、行宽、rowCount）与来源声明；
- 拒绝 `source: candidate:*`（候选快照属于 P1，必须人工复核后才能登记）；
- 不应用被测查询自身的输出生成 golden，除非该结果已由独立 oracle 或人工确认。

用法示例：
    python scripts/make_golden.py \\
      --case-id Q01 --columns id,name --rows rows.json \\
      --out packs/my-pack/golden/Q01.json \\
      --source independent-oracle --source-db data/sample.sqlite \\
      --version 20261222-sample \\
      --params '{"id": 1}'

`--rows` 支持：
- JSON 数组：`[[1, "alpha"], [2, null]]`
- JSON 对象：`{"columns": ["id", "name"], "rows": [[1, "alpha"]]}`（columns 必须与 --columns 一致）
- JSON 对象数组：`[{"id": 1, "name": "alpha"}]`（按 --columns 取值）
- CSV：首行为表头，必须与 --columns 一致；非空单元格保留为字符串，空单元格为 null。
  需要保留数字/布尔/null 类型时请用 JSON。

`--out` 以 `.json` 结尾时作为输出文件，否则视为目录并写入 `<caseId>.json`。
同目录下的 `SOURCES.md` 会被幂等更新（同一文件重复生成只替换对应行）。
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


def parse_columns(raw: str) -> list[str]:
    text = raw.strip()
    if text.startswith("["):
        try:
            value = json.loads(text)
        except json.JSONDecodeError as exc:
            raise ValueError(f"--columns 不是合法 JSON 数组：{exc}") from exc
        if not isinstance(value, list) or any(not isinstance(item, str) for item in value):
            raise ValueError("--columns 必须是字符串数组")
        columns = [item.strip() for item in value]
    else:
        columns = [item.strip() for item in text.split(",")]
    if not columns or any(not column for column in columns):
        raise ValueError("--columns 不能为空，且列名不能为空")
    duplicates = sorted({column for column in columns if columns.count(column) > 1})
    if duplicates:
        raise ValueError(f"columns 有重复列：{duplicates}")
    return columns


def parse_params(raw: str | None) -> dict[str, Any]:
    if raw is None or not raw.strip():
        return {}
    try:
        value = json.loads(raw)
    except json.JSONDecodeError as exc:
        raise ValueError(f"--params 不是合法 JSON：{exc}") from exc
    if not isinstance(value, dict):
        raise ValueError("--params 必须是 JSON 对象")
    return value


def load_rows(path: Path, columns: list[str]) -> list[list[Any]]:
    if not path.is_file():
        raise ValueError(f"rows 文件不存在：{path}")
    suffix = path.suffix.lower()
    if suffix == ".csv":
        return _load_csv(path, columns)
    if suffix == ".json":
        return _load_json(path, columns)
    raise ValueError(f"rows 文件只支持 .json 或 .csv，收到：{path.name}")


def _load_csv(path: Path, columns: list[str]) -> list[list[Any]]:
    with path.open("r", encoding="utf-8-sig", newline="") as handle:
        reader = csv.reader(handle)
        rows_raw = list(reader)
    if not rows_raw:
        raise ValueError(f"{path.name}: CSV 为空（至少需要表头）")
    header = [cell.strip() for cell in rows_raw[0]]
    if header != columns:
        raise ValueError(f"{path.name}: CSV 表头 {header} 与 --columns {columns} 不一致")
    rows: list[list[Any]] = []
    for index, raw_row in enumerate(rows_raw[1:], 2):
        if len(raw_row) != len(columns):
            raise ValueError(
                f"{path.name}: 第 {index} 行 {len(raw_row)} 列，应为 {len(columns)} 列"
            )
        rows.append([None if cell == "" else cell for cell in raw_row])
    return rows


def _load_json(path: Path, columns: list[str]) -> list[list[Any]]:
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise ValueError(f"{path.name}: 非法 JSON：{exc}") from exc
    if isinstance(payload, dict):
        if "columns" not in payload or "rows" not in payload:
            raise ValueError(f"{path.name}: JSON 对象需要同时包含 columns 与 rows")
        if list(payload["columns"]) != columns:
            raise ValueError(
                f"{path.name}: 文件里的 columns {payload['columns']} 与 --columns {columns} 不一致"
            )
        raw_rows = payload["rows"]
    elif isinstance(payload, list):
        raw_rows = payload
    else:
        raise ValueError(f"{path.name}: 顶层必须是数组或含 columns/rows 的对象")
    if not isinstance(raw_rows, list):
        raise ValueError(f"{path.name}: rows 必须是数组")

    rows: list[list[Any]] = []
    for index, row in enumerate(raw_rows):
        if isinstance(row, dict):
            missing = [column for column in columns if column not in row]
            if missing:
                raise ValueError(f"{path.name}: 第 {index} 行缺少列 {missing}")
            rows.append([row[column] for column in columns])
        elif isinstance(row, list):
            if len(row) != len(columns):
                raise ValueError(
                    f"{path.name}: 第 {index} 行 {len(row)} 列，应为 {len(columns)} 列"
                )
            rows.append(row)
        else:
            raise ValueError(f"{path.name}: 第 {index} 行必须是数组或对象")
    return rows


def validate_rows(rows: list[list[Any]], columns: list[str]) -> None:
    for index, row in enumerate(rows):
        if len(row) != len(columns):
            raise ValueError(f"第 {index} 行 {len(row)} 列，应为 {len(columns)} 列")
    # 确认所有值都能写成 JSON（不允许 NaN/Infinity 以外的自定义对象等）。
    try:
        json.dumps(rows, ensure_ascii=False, allow_nan=False)
    except (TypeError, ValueError) as exc:
        raise ValueError(f"rows 含无法编码为 JSON 的值：{exc}") from exc


def validate_source(source: str) -> str:
    cleaned = source.strip()
    if not cleaned:
        raise ValueError("--source 必须显式填写（例如 manual-spec / independent-oracle / etl-bench）")
    if cleaned.lower().startswith("candidate:"):
        raise ValueError(
            "source: candidate:* 是候选快照，属于 P1 且必须人工复核；"
            "请先用独立 oracle 或人工确认，再以可信来源登记"
        )
    return cleaned


def _cell(value: str) -> str:
    return value.replace("|", "\\|").replace("\n", " ")


def update_sources(sources_path: Path, file_name: str, row: dict[str, Any]) -> None:
    begin = "<!-- make_golden:begin -->"
    end = "<!-- make_golden:end -->"
    table_header = (
        "| 文件 | 用例 | 变体 | source | sourceDb | goldenVersion | recordedAt | 行数 |\n"
        "|---|---|---|---|---|---|---|---|"
    )
    existing: dict[str, str] = {}
    if sources_path.exists():
        text = sources_path.read_text(encoding="utf-8")
        if begin in text and end in text:
            before, remainder = text.split(begin, 1)
            middle, after = remainder.split(end, 1)
            for line in middle.splitlines():
                stripped = line.strip()
                if not stripped.startswith("|") or stripped.startswith("|---"):
                    continue
                cells = [cell.strip() for cell in stripped.strip("|").split("|")]
                if not cells or cells[0] in ("文件", ""):
                    continue
                existing[cells[0].strip("`")] = stripped
        else:
            before = text.rstrip() + "\n\n"
            after = "\n"
    else:
        before = (
            "# golden 来源登记\n\n"
            "> 由 `scripts/make_golden.py` 幂等维护，请勿手工修改下表。\n"
            "> 只登记格式合法的 golden 与来源声明，不代表脚本验证过数值正确性。\n\n"
        )
        after = "\n"

    cells = [
        f"`{file_name}`",
        _cell(str(row["caseId"])),
        _cell(str(row.get("variant") or "—")),
        _cell(str(row["source"])),
        _cell(str(row.get("sourceDb") or "—")),
        _cell(str(row["goldenVersion"])),
        _cell(str(row["recordedAt"])),
        str(row["rowCount"]),
    ]
    existing[file_name] = "| " + " | ".join(cells) + " |"
    body = "\n".join([begin, table_header] + [existing[key] for key in sorted(existing)] + [end])
    sources_path.write_text(before + body + after, encoding="utf-8")


def build_payload(args: argparse.Namespace) -> dict[str, Any]:
    columns = parse_columns(args.columns)
    source = validate_source(args.source)
    if not args.case_id.strip():
        raise ValueError("--case-id 不能为空")
    if not args.version.strip():
        raise ValueError("--version 不能为空")
    recorded_at = args.recorded_at.strip() if args.recorded_at else datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    if not recorded_at:
        raise ValueError("--recorded-at 不能为空")
    params = parse_params(args.params)
    rows = load_rows(Path(args.rows), columns)
    validate_rows(rows, columns)
    payload: dict[str, Any] = {
        "caseId": args.case_id.strip(),
        "goldenVersion": args.version.strip(),
        "recordedAt": recorded_at,
        "source": source,
        "sourceDb": args.source_db.strip() if args.source_db else "",
        "params": params,
        "columns": columns,
        "rowCount": len(rows),
        "rows": rows,
    }
    if args.variant and args.variant.strip():
        payload["variant"] = args.variant.strip()
    return payload


def resolve_output(out: str, case_id: str) -> Path:
    target = Path(out)
    if target.suffix.lower() == ".json":
        return target
    return target / f"{case_id.strip()}.json"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="编码并登记 DataTrust golden（不执行 SQL）")
    parser.add_argument("--case-id", required=True, help="用例编号，如 B01")
    parser.add_argument("--columns", required=True, help="输出列，逗号分隔或 JSON 数组")
    parser.add_argument("--rows", required=True, help="rows 文件（.json 或 .csv）")
    parser.add_argument("--out", required=True, help="输出 .json 文件，或 golden 目录")
    parser.add_argument("--source", required=True, help="可信来源，如 manual-spec / independent-oracle / etl-bench")
    parser.add_argument("--source-db", default="", help="来源库或数据文件说明")
    parser.add_argument("--version", required=True, help="goldenVersion，如 20261222-sample")
    parser.add_argument("--params", default="{}", help="生成 golden 时使用的参数（JSON 对象）")
    parser.add_argument("--recorded-at", default="", help="ISO8601 UTC 时间，默认当前时间")
    parser.add_argument("--variant", default="", help="可选变体名，如 quarter / series")
    args = parser.parse_args(argv)

    try:
        payload = build_payload(args)
        output = resolve_output(args.out, payload["caseId"])
    except ValueError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1

    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(
        json.dumps(payload, ensure_ascii=False, indent=2, allow_nan=False) + "\n",
        encoding="utf-8",
    )
    update_sources(output.parent / "SOURCES.md", output.name, payload)
    print(
        f"wrote {output} (caseId={payload['caseId']}, rows={payload['rowCount']}, "
        f"source={payload['source']}, version={payload['goldenVersion']})"
    )
    print(f"updated {output.parent / 'SOURCES.md'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
