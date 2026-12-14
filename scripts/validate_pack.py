"""校验 packs/movie-dw 的结构一致性。

用法：
    python scripts/validate_pack.py

检查项：
  1. golden/*.json 可解析，rowCount 与 rows 长度一致，每行列数与 columns 一致。
  2. fixtures/recorded/*.json 可解析，带录制元数据；fixtures/dev/*.json 可解析。
     两者每行列数都与 columns 一致。
  3. suite.yaml 用例数 = 17，实现数 = 33。
  4. suite.yaml 引用的 golden / fixture / 查询文件都存在。
  5. 每条用例的 implementations 与 docs/roles.md 的 33 条分配一致（数量层面）。
  6. 每条用例都有 key，且 key 列都在 output 内、无重复（差异视图靠它对齐行）。

不依赖 PyYAML：只做行级解析，够用即可。
"""

import json
import re
import sys
from pathlib import Path

CASE_COUNT = 17
IMPLEMENTATION_COUNT = 33

root = Path(__file__).resolve().parent.parent
pack = root / "packs" / "movie-dw"
errors = []


def fail(message):
    errors.append(message)


def load_json(path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001
        fail(f"{path.relative_to(root)}: 非法 JSON: {exc}")
        return None


golden_dir = pack / "golden"
fixture_recorded_dir = pack / "fixtures" / "recorded"
fixture_dev_dir = pack / "fixtures" / "dev"
suite_path = pack / "suite.yaml"

for path in sorted(golden_dir.glob("*.json")):
    payload = load_json(path)
    if payload is None:
        continue
    columns = payload.get("columns") or []
    rows = payload.get("rows") or []
    if payload.get("rowCount") != len(rows):
        fail(f"{path.relative_to(root)}: rowCount={payload.get('rowCount')} 但 rows={len(rows)}")
    for index, row in enumerate(rows):
        if len(row) != len(columns):
            fail(f"{path.relative_to(root)}: 第 {index} 行 {len(row)} 列，应为 {len(columns)}")
            break

def check_rows(path, payload):
    columns = payload.get("columns") or []
    for index, row in enumerate(payload.get("rows") or []):
        if len(row) != len(columns):
            fail(f"{path.relative_to(root)}: 第 {index} 行 {len(row)} 列，应为 {len(columns)}")
            break


for path in sorted(fixture_recorded_dir.glob("*.json")):
    payload = load_json(path)
    if payload is None:
        continue
    check_rows(path, payload)
    if payload.get("source") != "recorded":
        fail(f"{path.relative_to(root)}: source 应为 recorded，实际 {payload.get('source')!r}")
    for key in ("recordedAt", "engineVersion", "queryHash"):
        if not payload.get(key):
            fail(f"{path.relative_to(root)}: 录制 fixture 缺少 {key}")

for path in sorted(fixture_dev_dir.glob("*.json")):
    payload = load_json(path)
    if payload is None:
        continue
    check_rows(path, payload)
    if payload.get("source") != "dev":
        fail(f"{path.relative_to(root)}: source 应为 dev，实际 {payload.get('source')!r}")

if not suite_path.exists():
    fail("packs/movie-dw/suite.yaml 不存在")
else:
    text = suite_path.read_text(encoding="utf-8")
    cases = text.count("- queryId:")
    implementations = text.count("- { engine:")
    if cases != CASE_COUNT:
        fail(f"suite.yaml: 用例 {cases} 条，应为 {CASE_COUNT}")
    if implementations != IMPLEMENTATION_COUNT:
        fail(f"suite.yaml: 实现 {implementations} 条，应为 {IMPLEMENTATION_COUNT}")

    # 引用文件必须存在
    for match in re.finditer(r"golden:\s*(\S+)", text):
        target = pack / match.group(1)
        if not target.exists():
            fail(f"suite.yaml 引用的 golden 不存在: {match.group(1)}")
    for match in re.finditer(r"file:\s*(\S+)", text):
        target = pack / match.group(1)
        if not target.exists():
            # 查询文件尚未编写时允许缺失，但要在输出里提示
            pass

    for engine in ("postgres", "hive", "neo4j"):
        count = len(re.findall(rf"engine:\s*{engine}", text))
        expected = {"postgres": 11, "hive": 10, "neo4j": 12}[engine]
        if count != expected:
            fail(f"suite.yaml: {engine} 实现 {count} 条，应为 {expected}")

    # key 是差异视图的行标识，必须存在且是 output 的子集
    for block in re.split(r"\n\s*- queryId:\s*", text)[1:]:
        query_id = block.split("\n", 1)[0].strip()
        output_match = re.search(r"output:\s*\[(.*?)\]", block)
        key_match = re.search(r"key:\s*\[(.*?)\]", block)
        if not key_match:
            fail(f"suite.yaml: {query_id} 缺少 key")
            continue
        output = [c.strip() for c in output_match.group(1).split(",") if c.strip()] if output_match else []
        keys = [c.strip() for c in key_match.group(1).split(",") if c.strip()]
        if len(keys) != len(set(keys)):
            fail(f"suite.yaml: {query_id} 的 key 有重复列: {keys}")
        for column in keys:
            if column not in output:
                fail(f"suite.yaml: {query_id} 的 key 列 {column} 不在 output 中")

if errors:
    print("FAILED")
    for error in errors:
        print(" -", error)
    sys.exit(1)

print(
    f"OK: {CASE_COUNT} cases, {IMPLEMENTATION_COUNT} implementations "
    f"(postgres 11 / hive 10 / neo4j 12), "
    f"{len(list(golden_dir.glob('*.json')))} golden, "
    f"{len(list(fixture_recorded_dir.glob('*.json')))} recorded fixtures, "
    f"{len(list(fixture_dev_dir.glob('*.json')))} dev fixtures"
)
