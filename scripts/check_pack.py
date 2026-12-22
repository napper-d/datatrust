#!/usr/bin/env python3
"""通用 pack 契约校验器（不绑定任何具体 pack 或样本数据）。

用法：
    python scripts/check_pack.py                 # 检查 packs/ 下所有非 _ 前缀的 pack
    python scripts/check_pack.py movie-dw        # 检查单个 pack（id 或目录）
    python scripts/check_pack.py packs/_template # 显式检查模板

检查项：
  - suite.yaml：结构、用例/实现数量、engine 名格式、tables、golden 引用、query 文件
  - engines/*.yaml：字段完整、只读、密码只写 ${ENV:default} 占位符、文件名与 name 一致
  - golden/*.json 与 goldenVariants：JSON 合法、rowCount 与行宽一致、列名与 output 一致
  - fixtures/recorded 与 fixtures/dev：JSON 合法、行宽一致、来源标记与录制元数据
  - rules.yaml：规则类型、目标、参数、severity，engine 必须已在 engines/ 声明
  - gate.yaml：策略字段类型
  - bootstrap.yaml：步骤 id 唯一、loader 已知、script 逃生口文件存在

退出码：0 全部通过（允许有警告）；1 存在错误。
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Any

from packyaml import YamlError, load_file

ROOT = Path(__file__).resolve().parents[1]
PACKS_DIR = ROOT / "packs"

ENGINE_NAME = re.compile(r"^[a-z0-9][a-z0-9_-]*$")
TABLE_NAME = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*$")
COLUMN_REF = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*\.[A-Za-z_][A-Za-z0-9_]*$")
RULE_ID = re.compile(r"^[A-Za-z][A-Za-z0-9_]*$")
PLACEHOLDER = re.compile(r"^\$\{[A-Za-z_][A-Za-z0-9_]*(?::[^}]*)?\}$")

TIERS = {"core", "coverage", "showcase"}
SEVERITIES = {"CRITICAL", "HIGH", "MEDIUM", "LOW"}
RULE_TYPES = {"UNIQUENESS", "FOREIGN_KEY", "NULL_RATE", "VALUE_RANGE"}
LOADERS = {"pg", "hive", "neo4j", "script"}


def _is_text(value: Any) -> bool:
    return isinstance(value, str) and bool(value.strip())


def _is_number(value: Any) -> bool:
    return isinstance(value, (int, float)) and not isinstance(value, bool)


def _is_int(value: Any) -> bool:
    return isinstance(value, int) and not isinstance(value, bool)


def _inside_pack(pack_dir: Path, relative: str) -> Path | None:
    if not _is_text(relative) or Path(relative).is_absolute():
        return None
    target = (pack_dir / relative).resolve()
    try:
        target.relative_to(pack_dir.resolve())
    except ValueError:
        return None
    return target


class Report:
    def __init__(self, pack_dir: Path) -> None:
        self.pack_dir = pack_dir
        self.errors: list[str] = []
        self.warnings: list[str] = []
        self.stats: dict[str, Any] = {}

    def error(self, message: str) -> None:
        self.errors.append(message)

    def warn(self, message: str) -> None:
        self.warnings.append(message)

    def load_yaml(self, path: Path, label: str) -> Any | None:
        try:
            return load_file(path)
        except YamlError as exc:
            self.error(f"{label}: YAML 解析失败：{exc}")
        except OSError as exc:
            self.error(f"{label}: 读取失败：{exc}")
        return None

    def load_json(self, path: Path, label: str) -> Any | None:
        try:
            return json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as exc:
            self.error(f"{label}: 非法 JSON：{exc}")
        return None


def check_pack(pack_dir: Path) -> Report:
    report = Report(pack_dir)
    if not pack_dir.is_dir():
        report.error(f"pack 目录不存在：{pack_dir}")
        return report

    engines = _check_engines(report)
    suite = _check_suite(report, engines)
    _check_goldens(report, suite)
    _check_fixtures(report)
    _check_rules(report, suite, engines)
    _check_gate(report)
    _check_bootstrap(report, suite)
    return report


# ---------------------------------------------------------------------------
# engines/*.yaml
# ---------------------------------------------------------------------------


def _check_engines(report: Report) -> dict[str, dict[str, Any]]:
    engines_dir = report.pack_dir / "engines"
    engines: dict[str, dict[str, Any]] = {}
    if not engines_dir.is_dir():
        report.error("缺少 engines/ 目录（至少需要一个 engines/<name>.yaml）")
        return engines
    files = sorted(engines_dir.glob("*.yaml"))
    if not files:
        report.error("engines/ 目录下没有 *.yaml")
        return engines
    for path in files:
        label = f"engines/{path.name}"
        data = report.load_yaml(path, label)
        if data is None:
            continue
        engine = data.get("engine") if isinstance(data, dict) else None
        if not isinstance(engine, dict):
            report.error(f"{label}: 缺少顶层 engine 映射")
            continue
        name = engine.get("name")
        if not _is_text(name):
            report.error(f"{label}: 缺少 name")
            continue
        name = name.strip().lower()
        if not ENGINE_NAME.match(name):
            report.error(f"{label}: name 非法：{name!r}")
        if name != path.stem:
            report.error(f"{label}: 文件名应与 name 一致（name={name}）")
        if name in engines:
            report.error(f"{label}: 引擎 {name} 重复声明")
        if not _is_text(engine.get("type")):
            report.error(f"{label}: 缺少 type")
        if not _is_text(engine.get("language")):
            report.error(f"{label}: 缺少 language")
        if engine.get("readOnly") is not True:
            report.error(f"{label}: readOnly 必须为 true（平台只做只读查询）")
        if not (_is_text(engine.get("url")) or _is_text(engine.get("uri"))):
            report.error(f"{label}: 缺少 url（JDBC）或 uri（Neo4j）")
        password = engine.get("password")
        if password is not None and not (isinstance(password, str) and PLACEHOLDER.match(password)):
            report.error(f"{label}: password 必须写成 ${{ENV}} 或 ${{ENV:default}} 占位符，不能明文")
        for key in ("timeoutMs", "maxRows"):
            if key in engine and engine[key] is not None and not (_is_int(engine[key]) and engine[key] > 0):
                report.error(f"{label}: {key} 必须是正整数")
        engines[name] = engine
    return engines


# ---------------------------------------------------------------------------
# suite.yaml
# ---------------------------------------------------------------------------


def _check_suite(report: Report, engines: dict[str, dict[str, Any]]) -> dict[str, Any] | None:
    path = report.pack_dir / "suite.yaml"
    if not path.is_file():
        report.error("缺少 suite.yaml")
        return None
    data = report.load_yaml(path, "suite.yaml")
    if data is None:
        return None
    suite = data.get("suite") if isinstance(data, dict) else None
    if not isinstance(suite, dict):
        report.error("suite.yaml: 缺少顶层 suite 映射")
        return None

    for key in ("id", "dataset", "version"):
        if not _is_text(suite.get(key)):
            report.error(f"suite.yaml: 缺少 suite.{key}")
    suite_id = str(suite.get("id", "")).strip()

    defaults = suite.get("defaults")
    default_severity = "HIGH"
    if defaults is not None:
        if not isinstance(defaults, dict):
            report.error("suite.yaml: suite.defaults 必须是映射")
        else:
            if "tolerance" in defaults and not _is_number(defaults["tolerance"]):
                report.error("suite.yaml: defaults.tolerance 必须是数字")
            if "severity" in defaults:
                severity = str(defaults["severity"]).upper()
                if severity not in SEVERITIES:
                    report.error(f"suite.yaml: defaults.severity 非法：{defaults['severity']!r}")
                else:
                    default_severity = severity
            for key in ("timeoutMs", "maxRows"):
                if key in defaults and not (_is_int(defaults[key]) and defaults[key] > 0):
                    report.error(f"suite.yaml: defaults.{key} 必须是正整数")

    cases = suite.get("cases")
    if not isinstance(cases, list) or not cases:
        report.error("suite.yaml: suite.cases 不能为空")
        return {"id": suite_id, "cases": []}

    seen_ids: set[str] = set()
    engine_counts: dict[str, int] = {}
    missing_queries: list[str] = []
    parsed_cases: list[dict[str, Any]] = []

    for index, case in enumerate(cases):
        where = f"suite.yaml: cases[{index}]"
        if not isinstance(case, dict):
            report.error(f"{where} 必须是映射")
            continue
        query_id = case.get("queryId")
        if not _is_text(query_id):
            report.error(f"{where}: 缺少 queryId")
            continue
        query_id = query_id.strip()
        where = f"suite.yaml: 用例 {query_id}"
        if query_id in seen_ids:
            report.error(f"{where} 重复定义")
        seen_ids.add(query_id)

        tier = str(case.get("tier", "core")).lower()
        if tier not in TIERS:
            report.error(f"{where}: tier 非法：{case.get('tier')!r}")
        severity = str(case.get("severity", default_severity)).upper()
        if severity not in SEVERITIES:
            report.error(f"{where}: severity 非法：{case.get('severity')!r}")

        tables = case.get("tables")
        table_names: list[str] = []
        if tables is None:
            report.warn(f"{where}: 未声明 tables（血缘将没有表节点）")
        elif not isinstance(tables, list) or not tables:
            report.error(f"{where}: tables 必须是非空列表")
        else:
            for table in tables:
                if not _is_text(table) or not TABLE_NAME.match(str(table).strip()):
                    report.error(f"{where}: tables 含非法表名：{table!r}")
                elif str(table).strip() in table_names:
                    report.error(f"{where}: tables 重复声明 {table}")
                else:
                    table_names.append(str(table).strip())

        output = case.get("output")
        if not isinstance(output, list) or not output:
            report.error(f"{where}: 缺少 output 列定义")
            output = []
        else:
            if any(not _is_text(col) for col in output):
                report.error(f"{where}: output 含空列名")
            if len(output) != len(set(output)):
                report.error(f"{where}: output 有重复列")
        key = case.get("key")
        if not isinstance(key, list):
            report.error(f"{where}: 缺少 key（单行结果写 key: []）")
            key = []
        if len(key) != len(set(key)):
            report.error(f"{where}: key 有重复列：{key}")
        for column in key:
            if column not in output:
                report.error(f"{where}: key 列 {column!r} 不在 output 中")

        golden = case.get("golden")
        golden_path = None
        if not _is_text(golden):
            report.error(f"{where}: 缺少 golden")
        else:
            golden_path = _inside_pack(report.pack_dir, str(golden).strip())
            if golden_path is None:
                report.error(f"{where}: golden 路径越出 pack 目录：{golden!r}")
            elif not golden_path.is_file():
                report.error(f"{where}: golden 文件不存在：{golden}")

        variants = case.get("goldenVariants")
        variant_files: list[tuple[str, str, Path | None]] = []
        if variants is not None:
            if not isinstance(variants, dict):
                report.error(f"{where}: goldenVariants 必须是映射")
            else:
                for variant, rel in variants.items():
                    if not _is_text(variant) or not _is_text(rel):
                        report.error(f"{where}: goldenVariants 条目非法：{variant!r}")
                        continue
                    target = _inside_pack(report.pack_dir, str(rel).strip())
                    if target is None:
                        report.error(f"{where}: 变体 {variant} 路径越出 pack 目录：{rel!r}")
                    elif not target.is_file():
                        report.error(f"{where}: 变体 {variant} 的 golden 不存在：{rel}")
                    variant_files.append((str(variant), str(rel), target))

        implementations = case.get("implementations")
        declared_engines: set[str] = set()
        if not isinstance(implementations, list) or not implementations:
            report.error(f"{where}: 至少需要一个 implementations 条目")
        else:
            for impl in implementations:
                if not isinstance(impl, dict):
                    report.error(f"{where}: implementation 必须是映射")
                    continue
                engine = impl.get("engine")
                if not _is_text(engine) or not ENGINE_NAME.match(str(engine).strip().lower()):
                    report.error(f"{where}: implementation.engine 非法：{engine!r}")
                    engine_name = None
                else:
                    engine_name = str(engine).strip().lower()
                    if engine_name in declared_engines:
                        report.error(f"{where}: 重复声明引擎 {engine_name}")
                    declared_engines.add(engine_name)
                    engine_counts[engine_name] = engine_counts.get(engine_name, 0) + 1
                    if engine_name not in engines:
                        report.error(f"{where}: 实现引擎 {engine_name} 没有对应的 engines/{engine_name}.yaml")
                language = impl.get("language")
                if language is not None and not _is_text(language):
                    report.error(f"{where}: implementation.language 非法：{language!r}")
                file_rel = impl.get("file")
                if not _is_text(file_rel):
                    report.error(f"{where}: implementation 缺少 file")
                else:
                    query_path = _inside_pack(report.pack_dir, str(file_rel).strip())
                    if query_path is None:
                        report.error(f"{where}: 查询文件路径越出 pack 目录：{file_rel!r}")
                    elif not query_path.is_file():
                        missing_queries.append(str(file_rel).strip())

        parsed_cases.append(
            {
                "queryId": query_id,
                "output": list(output),
                "golden": str(golden).strip() if _is_text(golden) else None,
                "goldenPath": golden_path,
                "variants": variant_files,
            }
        )

    for rel in missing_queries:
        report.warn(f"查询文件尚未提供（导入不阻断，运行会得到 ERROR）：{rel}")

    report.stats.update(
        {
            "id": suite_id,
            "cases": len(parsed_cases),
            "implementations": sum(engine_counts.values()),
            "engineCounts": engine_counts,
        }
    )
    return {"id": suite_id, "cases": parsed_cases}


# ---------------------------------------------------------------------------
# golden / fixtures
# ---------------------------------------------------------------------------


def _check_golden_payload(report: Report, label: str, payload: Any) -> tuple[list[str], list[Any]] | None:
    if not isinstance(payload, dict):
        report.error(f"{label}: 顶层必须是对象")
        return None
    columns = payload.get("columns")
    rows = payload.get("rows")
    if not isinstance(columns, list) or not columns or any(not _is_text(col) for col in columns):
        report.error(f"{label}: columns 必须是非空字符串列表")
        return None
    if len(columns) != len(set(columns)):
        report.error(f"{label}: columns 有重复列")
    if not isinstance(rows, list):
        report.error(f"{label}: rows 必须是数组")
        return None
    row_count = payload.get("rowCount")
    if not _is_int(row_count):
        report.error(f"{label}: 缺少整数 rowCount")
    elif row_count != len(rows):
        report.error(f"{label}: rowCount={row_count} 但 rows 实际 {len(rows)} 行")
    for index, row in enumerate(rows):
        if not isinstance(row, list):
            report.error(f"{label}: 第 {index} 行不是数组")
            break
        if len(row) != len(columns):
            report.error(f"{label}: 第 {index} 行 {len(row)} 列，应为 {len(columns)}")
            break
    for key in ("caseId", "goldenVersion", "recordedAt", "source"):
        if not _is_text(payload.get(key)):
            report.error(f"{label}: 缺少 {key}")
    source = payload.get("source")
    if isinstance(source, str) and source.strip().lower().startswith("candidate:"):
        report.error(f"{label}: 候选快照（candidate:*）必须人工复核后才能进入 pack")
    return columns, rows


def _check_goldens(report: Report, suite: dict[str, Any] | None) -> None:
    golden_dir = report.pack_dir / "golden"
    files = sorted(golden_dir.glob("*.json")) if golden_dir.is_dir() else []
    report.stats["goldenFiles"] = len(files)
    for path in files:
        label = f"golden/{path.name}"
        payload = report.load_json(path, label)
        if payload is not None:
            _check_golden_payload(report, label, payload)

    if suite is None:
        return
    for case in suite.get("cases", []):
        query_id = case["queryId"]
        expected = case["output"]
        targets: list[tuple[str, Path | None]] = [("golden", case["goldenPath"])]
        for variant, rel, target in case["variants"]:
            targets.append((f"goldenVariants.{variant}（{rel}）", target))
        for label, path in targets:
            if path is None or not path.is_file():
                continue
            payload = report.load_json(path, f"{query_id} {label}")
            if not isinstance(payload, dict):
                continue
            columns = payload.get("columns")
            if isinstance(columns, list) and expected and list(columns) != list(expected):
                report.error(
                    f"用例 {query_id}: {label} 的 columns 与 suite output 不一致："
                    f"{columns} != {expected}"
                )


def _check_fixture_rows(report: Report, label: str, payload: Any) -> None:
    if not isinstance(payload, dict):
        report.error(f"{label}: 顶层必须是对象")
        return
    columns = payload.get("columns")
    rows = payload.get("rows")
    if not isinstance(columns, list) or not columns:
        report.error(f"{label}: columns 必须是非空列表")
        return
    if not isinstance(rows, list):
        report.error(f"{label}: rows 必须是数组")
        return
    for index, row in enumerate(rows):
        if not isinstance(row, list) or len(row) != len(columns):
            report.error(f"{label}: 第 {index} 行列数与 columns 不一致")
            break


def _check_fixtures(report: Report) -> None:
    recorded_dir = report.pack_dir / "fixtures" / "recorded"
    dev_dir = report.pack_dir / "fixtures" / "dev"
    recorded = sorted(recorded_dir.glob("*.json")) if recorded_dir.is_dir() else []
    dev = sorted(dev_dir.glob("*.json")) if dev_dir.is_dir() else []
    report.stats["recordedFixtures"] = len(recorded)
    report.stats["devFixtures"] = len(dev)

    for path in recorded:
        label = f"fixtures/recorded/{path.name}"
        payload = report.load_json(path, label)
        if payload is None:
            continue
        _check_fixture_rows(report, label, payload)
        if isinstance(payload, dict):
            if payload.get("source") != "recorded":
                report.error(f"{label}: source 应为 recorded，实际 {payload.get('source')!r}")
            for key in ("recordedAt", "engineVersion", "queryHash"):
                if not _is_text(payload.get(key)):
                    report.error(f"{label}: 录制 fixture 缺少 {key}")

    for path in dev:
        label = f"fixtures/dev/{path.name}"
        payload = report.load_json(path, label)
        if payload is None:
            continue
        _check_fixture_rows(report, label, payload)
        if isinstance(payload, dict) and payload.get("source") != "dev":
            report.error(f"{label}: source 应为 dev，实际 {payload.get('source')!r}")


# ---------------------------------------------------------------------------
# rules.yaml
# ---------------------------------------------------------------------------


def _check_rules(
    report: Report, suite: dict[str, Any] | None, engines: dict[str, dict[str, Any]]
) -> None:
    path = report.pack_dir / "rules.yaml"
    if not path.is_file():
        report.warn("未提供 rules.yaml（该 pack 没有数据断言）")
        report.stats["rules"] = 0
        return
    data = report.load_yaml(path, "rules.yaml")
    if data is None:
        report.stats["rules"] = 0
        return
    if not isinstance(data, dict):
        report.error("rules.yaml: 顶层必须是映射")
        return
    pack_info = data.get("pack")
    if isinstance(pack_info, dict) and suite and suite.get("id"):
        declared = pack_info.get("id")
        if declared is not None and str(declared).strip() != suite["id"]:
            report.error(f"rules.yaml: pack.id={declared!r} 与 suite.id={suite['id']!r} 不一致")
    rules = data.get("rules")
    if not isinstance(rules, list):
        report.error("rules.yaml: 缺少 rules 列表")
        report.stats["rules"] = 0
        return
    report.stats["rules"] = len(rules)
    seen: set[str] = set()
    for index, rule in enumerate(rules):
        where = f"rules.yaml: rules[{index}]"
        if not isinstance(rule, dict):
            report.error(f"{where} 必须是映射")
            continue
        rule_id = rule.get("id")
        if not _is_text(rule_id) or not RULE_ID.match(str(rule_id).strip()):
            report.error(f"{where}: id 非法：{rule_id!r}")
        else:
            rule_id = str(rule_id).strip()
            where = f"rules.yaml: 规则 {rule_id}"
            if rule_id in seen:
                report.error(f"{where} 重复定义")
            seen.add(rule_id)
        rule_type = rule.get("type")
        if rule_type not in RULE_TYPES:
            report.error(f"{where}: type 必须是 {sorted(RULE_TYPES)} 之一，收到 {rule_type!r}")
        severity = rule.get("severity")
        if severity not in SEVERITIES:
            report.error(f"{where}: severity 必须是 {sorted(SEVERITIES)} 之一，收到 {severity!r}")
        engine = rule.get("engine")
        if engine is not None:
            if not _is_text(engine) or str(engine).strip().lower() not in engines:
                report.error(f"{where}: engine={engine!r} 未在 engines/ 声明")
        target = rule.get("target")
        if not _is_text(target):
            report.error(f"{where}: 缺少 target")
        elif rule_type in ("UNIQUENESS", "FOREIGN_KEY"):
            if not TABLE_NAME.match(str(target).strip()):
                report.error(f"{where}: target 应为表名：{target!r}")
        elif rule_type in ("NULL_RATE", "VALUE_RANGE"):
            if not COLUMN_REF.match(str(target).strip()):
                report.error(f"{where}: target 应为 表.列：{target!r}")
        params = rule.get("params")
        if not isinstance(params, dict):
            report.error(f"{where}: 缺少 params 映射")
            continue
        if rule_type == "UNIQUENESS":
            columns = params.get("columns")
            if not isinstance(columns, list) or not columns or any(not _is_text(c) for c in columns):
                report.error(f"{where}: UNIQUENESS 需要非空 columns 列表")
        elif rule_type == "FOREIGN_KEY":
            child = params.get("childColumns")
            parent = params.get("parentColumns")
            parent_table = params.get("parentTable")
            if not isinstance(child, list) or not child or any(not _is_text(c) for c in child):
                report.error(f"{where}: FOREIGN_KEY 需要非空 childColumns")
            if not isinstance(parent, list) or not parent or any(not _is_text(c) for c in parent):
                report.error(f"{where}: FOREIGN_KEY 需要非空 parentColumns")
            if isinstance(child, list) and isinstance(parent, list) and len(child) != len(parent):
                report.error(f"{where}: childColumns 与 parentColumns 长度不一致")
            if not _is_text(parent_table) or not TABLE_NAME.match(str(parent_table).strip()):
                report.error(f"{where}: FOREIGN_KEY 需要合法 parentTable")
        elif rule_type == "NULL_RATE":
            max_rate = params.get("maxRate")
            if not _is_number(max_rate) or not 0 <= float(max_rate) <= 1:
                report.error(f"{where}: NULL_RATE 需要 0..1 的 maxRate")
        elif rule_type == "VALUE_RANGE":
            allowed = params.get("allowed")
            has_allowed = isinstance(allowed, list) and bool(allowed)
            if "allowed" in params and not has_allowed:
                report.error(f"{where}: VALUE_RANGE 的 allowed 必须是非空列表")
            minimum = params.get("min")
            maximum = params.get("max")
            if minimum is not None and not _is_number(minimum):
                report.error(f"{where}: VALUE_RANGE 的 min 必须是数字")
            if maximum is not None and not _is_number(maximum):
                report.error(f"{where}: VALUE_RANGE 的 max 必须是数字")
            if _is_number(minimum) and _is_number(maximum) and minimum > maximum:
                report.error(f"{where}: VALUE_RANGE 的 min 不能大于 max")
            if not has_allowed and minimum is None and maximum is None:
                report.error(f"{where}: VALUE_RANGE 需要 allowed 或 min/max")


# ---------------------------------------------------------------------------
# gate.yaml
# ---------------------------------------------------------------------------


def _check_gate(report: Report) -> None:
    path = report.pack_dir / "gate.yaml"
    if not path.is_file():
        report.warn("未提供 gate.yaml（将使用后端默认 Gate 策略）")
        return
    data = report.load_yaml(path, "gate.yaml")
    if data is None:
        return
    gate = data.get("gate") if isinstance(data, dict) else None
    if not isinstance(gate, dict):
        report.error("gate.yaml: 缺少顶层 gate 映射")
        return
    policy = gate.get("policy")
    if not isinstance(policy, dict):
        report.error("gate.yaml: 缺少 gate.policy 映射")
    else:
        for key in (
            "requireAllPass",
            "blockOnCaseFailure",
            "blockOnCriticalAssertion",
            "blockOnCoreQueryFailure",
            "warnOnAcceptedOnly",
            "warnOnFixtureOnly",
        ):
            if key in policy and not isinstance(policy[key], bool):
                report.error(f"gate.yaml: policy.{key} 必须是布尔值")
        if "warnPerformanceRegression" in policy and not _is_number(policy["warnPerformanceRegression"]):
            report.error("gate.yaml: policy.warnPerformanceRegression 必须是数字")
        if "ignoreSeverity" in policy:
            ignored = policy["ignoreSeverity"]
            if not isinstance(ignored, list) or any(not _is_text(item) for item in ignored):
                report.error("gate.yaml: policy.ignoreSeverity 必须是字符串列表")
    exit_codes = gate.get("exitCodes")
    if exit_codes is not None:
        if not isinstance(exit_codes, dict):
            report.error("gate.yaml: exitCodes 必须是映射")
        else:
            for key, value in exit_codes.items():
                if not _is_int(value):
                    report.error(f"gate.yaml: exitCodes.{key} 必须是整数")


# ---------------------------------------------------------------------------
# bootstrap.yaml
# ---------------------------------------------------------------------------


def _check_bootstrap(report: Report, suite: dict[str, Any] | None) -> None:
    path = report.pack_dir / "bootstrap.yaml"
    if not path.is_file():
        report.warn("未提供 bootstrap.yaml（页面一键装载不可用，可用脚本手工装载）")
        report.stats["bootstrapSteps"] = 0
        return
    data = report.load_yaml(path, "bootstrap.yaml")
    if data is None:
        report.stats["bootstrapSteps"] = 0
        return
    bootstrap = data.get("bootstrap") if isinstance(data, dict) else None
    if not isinstance(bootstrap, dict):
        report.error("bootstrap.yaml: 缺少顶层 bootstrap 映射")
        report.stats["bootstrapSteps"] = 0
        return
    bootstrap_id = bootstrap.get("id")
    if bootstrap_id is not None and suite and suite.get("id"):
        if str(bootstrap_id).strip() != suite["id"]:
            report.error(
                f"bootstrap.yaml: id={bootstrap_id!r} 与 suite.id={suite['id']!r} 不一致"
            )
    variables = bootstrap.get("variables")
    if variables is not None:
        if not isinstance(variables, dict):
            report.error("bootstrap.yaml: variables 必须是映射")
        else:
            for key, value in variables.items():
                if not _is_text(key) or not isinstance(value, (str, int, float, bool)):
                    report.error(f"bootstrap.yaml: variables.{key} 必须是标量")
    steps = bootstrap.get("steps")
    if not isinstance(steps, list) or not steps:
        report.error("bootstrap.yaml: bootstrap.steps 不能为空")
        report.stats["bootstrapSteps"] = 0
        return
    report.stats["bootstrapSteps"] = len(steps)
    seen: set[str] = set()
    for index, step in enumerate(steps):
        where = f"bootstrap.yaml: steps[{index}]"
        if not isinstance(step, dict):
            report.error(f"{where} 必须是映射")
            continue
        step_id = step.get("id")
        if not _is_text(step_id):
            report.error(f"{where}: 缺少 id")
        else:
            step_id = str(step_id).strip()
            where = f"bootstrap.yaml: 步骤 {step_id}"
            if step_id in seen:
                report.error(f"{where} 重复定义")
            seen.add(step_id)
        loader = step.get("loader")
        if not _is_text(loader) or str(loader).strip().lower() not in LOADERS:
            report.error(f"{where}: loader 必须是 {sorted(LOADERS)} 之一，收到 {loader!r}")
            continue
        loader = str(loader).strip().lower()
        options = step.get("options")
        if options is not None and not isinstance(options, dict):
            report.error(f"{where}: options 必须是映射")
        if loader == "script":
            script = step.get("script")
            if not _is_text(script):
                report.error(f"{where}: loader=script 需要 script 字段")
            elif "${" not in str(script):
                target = _inside_pack(report.pack_dir, str(script).strip())
                if target is None:
                    report.error(f"{where}: script 路径越出 pack 目录：{script!r}")
                elif not target.is_file():
                    report.error(f"{where}: script 不存在：{script}")


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------


def _resolve_targets(names: list[str]) -> tuple[list[Path], list[str]]:
    if not names:
        if not PACKS_DIR.is_dir():
            return [], [f"packs 目录不存在：{PACKS_DIR}"]
        targets = [
            path
            for path in sorted(PACKS_DIR.iterdir())
            if path.is_dir() and not path.name.startswith("_")
        ]
        if not targets:
            return [], ["packs/ 下没有可检查的 pack"]
        return targets, []
    targets: list[Path] = []
    problems: list[str] = []
    for name in names:
        direct = Path(name)
        if direct.is_dir():
            targets.append(direct.resolve())
        elif (PACKS_DIR / name).is_dir():
            targets.append((PACKS_DIR / name).resolve())
        else:
            problems.append(f"找不到 pack：{name}")
    return targets, problems


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="通用 pack 契约校验器")
    parser.add_argument("packs", nargs="*", help="pack id 或目录；省略则检查 packs/ 下所有非 _ 前缀 pack")
    parser.add_argument("--quiet", action="store_true", help="只输出错误与汇总")
    args = parser.parse_args(argv)

    targets, problems = _resolve_targets(args.packs)
    for problem in problems:
        print(f"ERROR: {problem}")
    if problems:
        return 1

    failed = False
    for pack_dir in targets:
        report = check_pack(pack_dir)
        stats = report.stats
        header = f"[{pack_dir.name}]"
        if report.errors:
            failed = True
            print(f"{header} FAILED（{len(report.errors)} 个错误，{len(report.warnings)} 个警告）")
            for error in report.errors:
                print(f"  ERROR: {error}")
        elif not args.quiet:
            counts = stats.get("engineCounts", {})
            engine_text = " / ".join(f"{name} {count}" for name, count in sorted(counts.items()))
            print(
                f"{header} OK: {stats.get('cases', 0)} cases, "
                f"{stats.get('implementations', 0)} implementations"
                + (f" ({engine_text})" if engine_text else "")
                + f", {stats.get('goldenFiles', 0)} golden, "
                f"{stats.get('recordedFixtures', 0)} recorded fixtures, "
                f"{stats.get('devFixtures', 0)} dev fixtures, "
                f"{stats.get('rules', 0)} rules, "
                f"{stats.get('bootstrapSteps', 0)} bootstrap steps"
            )
        if not args.quiet or report.errors:
            for warning in report.warnings:
                print(f"  WARN: {warning}")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
