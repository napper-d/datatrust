#!/usr/bin/env python3
"""按 pack 的 `bootstrap.yaml` 执行数据装载步骤（与具体 pack 无关的编排器）。

设计：
- 通用 loader 只有三种：`pg`（scripts/loaders/pg_load.py）、`hive`、`neo4j`
  （scripts/loaders/*.ps1）；另有 `script` 逃生口执行 pack 内任意脚本。
- `bootstrap.yaml` 只描述步骤与选项，具体命令由本脚本拼装。
- 变量：内置 `${REPO_ROOT}`、`${PACK_DIR}`、`${DATA_DIR}`、`${ETL_REPO}`；
  `bootstrap.variables` 可定义派生变量；`${ENV:default}` 读环境变量。
- 不启动容器（由 scripts/bootstrap_demo.ps1 或人工负责）。

用法：
    python scripts/run_bootstrap.py --pack movie-dw --data-dir <ETL 仓库> --etl-repo <ETL 仓库>
    python scripts/run_bootstrap.py --pack movie-dw --data-dir <dir> --steps postgres,hive
    python scripts/run_bootstrap.py --pack packs/_template --dry-run
"""

from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
PACKS_DIR = ROOT / "packs"
LOADERS_DIR = Path(__file__).resolve().parent / "loaders"

sys.path.insert(0, str(Path(__file__).resolve().parent))
from packyaml import YamlError, load_file  # noqa: E402

PLACEHOLDER = re.compile(r"\$\{([A-Za-z_][A-Za-z0-9_]*)(?::([^}]*))?\}")

ALLOWED_OPTIONS: dict[str, set[str]] = {
    "pg": {"database", "container", "user", "sqlite", "schema", "derived", "tables", "guardSuffix"},
    "hive": {
        "database",
        "container",
        "jdbcUrl",
        "ddl",
        "containerRoot",
        "tables",
        "parquetDir",
        "sqlite",
        "exportScript",
        "fallbackExportScript",
        "exportPython",
    },
    "neo4j": {"csvDir", "container", "volume", "image", "password", "nodes", "rels", "idType"},
    "script": set(),
}
PACK_RELATIVE_PATHS = {"schema", "derived", "ddl"}
REPO_RELATIVE_PATHS = {"sqlite", "parquetDir", "csvDir", "exportScript", "exportPython"}


class BootstrapError(RuntimeError):
    pass


def resolve_pack(name: str | None) -> Path:
    if name:
        direct = Path(name)
        if direct.is_dir():
            return direct.resolve()
        candidate = PACKS_DIR / name
        if candidate.is_dir():
            return candidate.resolve()
        raise BootstrapError(f"找不到 pack：{name}")
    candidates = [
        path
        for path in sorted(PACKS_DIR.iterdir())
        if path.is_dir() and not path.name.startswith("_") and (path / "bootstrap.yaml").is_file()
    ]
    if len(candidates) == 1:
        return candidates[0].resolve()
    if not candidates:
        raise BootstrapError("packs/ 下没有带 bootstrap.yaml 的 pack，请用 --pack 指定")
    names = ", ".join(path.name for path in candidates)
    raise BootstrapError(f"packs/ 下有多个 pack（{names}），请用 --pack 指定")


def resolve_placeholders(text: str, variables: dict[str, str], where: str) -> str:
    current = text
    for _ in range(10):
        def replace(match: re.Match[str]) -> str:
            name, default = match.group(1), match.group(2)
            if name in variables:
                return variables[name]
            if name in os.environ:
                return os.environ[name]
            if default is not None:
                return default
            raise BootstrapError(f"{where}: 未定义变量 ${{{name}}}（可通过 --data-dir/--etl-repo/--var 或环境变量提供）")

        updated = PLACEHOLDER.sub(replace, current)
        if updated == current:
            return updated
        current = updated
    raise BootstrapError(f"{where}: 变量展开层数过多：{text}")


def resolve_value(value: Any, variables: dict[str, str], where: str) -> Any:
    if isinstance(value, str):
        return resolve_placeholders(value, variables, where)
    if isinstance(value, list):
        return [resolve_value(item, variables, where) for item in value]
    if isinstance(value, dict):
        return {key: resolve_value(item, variables, where) for key, item in value.items()}
    return value


def as_list(value: Any) -> list[str]:
    if value is None:
        return []
    if isinstance(value, list):
        return [str(item).strip() for item in value if str(item).strip()]
    return [item.strip() for item in str(value).split(",") if item.strip()]


def load_bootstrap(pack_dir: Path) -> dict[str, Any]:
    path = pack_dir / "bootstrap.yaml"
    if not path.is_file():
        raise BootstrapError(f"{pack_dir} 没有 bootstrap.yaml")
    try:
        data = load_file(path)
    except YamlError as exc:
        raise BootstrapError(f"{path} 解析失败：{exc}") from exc
    bootstrap = data.get("bootstrap") if isinstance(data, dict) else None
    if not isinstance(bootstrap, dict):
        raise BootstrapError(f"{path}: 缺少顶层 bootstrap 映射")
    steps = bootstrap.get("steps")
    if not isinstance(steps, list) or not steps:
        raise BootstrapError(f"{path}: bootstrap.steps 不能为空")
    return bootstrap


def build_variables(
    pack_dir: Path,
    bootstrap: dict[str, Any],
    data_dir: str | None,
    etl_repo: str | None,
    overrides: list[str],
    python: str,
    powershell: str,
) -> dict[str, str]:
    env_data = os.environ.get("DATATRUST_DATA_DIR") or os.environ.get("DATATRUST_ETL_REPO")
    env_etl = os.environ.get("DATATRUST_ETL_REPO") or os.environ.get("DATATRUST_DATA_DIR")
    data = data_dir or env_data or etl_repo or ""
    etl = etl_repo or env_etl or data_dir or ""
    variables: dict[str, str] = {
        "REPO_ROOT": str(ROOT),
        "PACK_DIR": str(pack_dir),
        "PYTHON": python,
        "POWERSHELL": powershell,
    }
    if data:
        variables["DATA_DIR"] = str(Path(data).resolve())
    if etl:
        variables["ETL_REPO"] = str(Path(etl).resolve())

    declared = bootstrap.get("variables")
    if isinstance(declared, dict):
        for key, value in declared.items():
            if not isinstance(key, str) or not key.strip():
                raise BootstrapError("bootstrap.yaml: variables 的 key 必须是非空字符串")
            if not isinstance(value, (str, int, float, bool)):
                raise BootstrapError(f"bootstrap.yaml: variables.{key} 必须是标量")
            text = str(value)
            if isinstance(value, bool):
                text = "true" if value else "false"
            variables[key.strip()] = resolve_placeholders(text, variables, f"bootstrap.yaml: variables.{key}")

    for item in overrides:
        if "=" not in item:
            raise BootstrapError(f"--var 需要 KEY=VALUE 形式，收到：{item!r}")
        key, value = item.split("=", 1)
        key = key.strip()
        if not key:
            raise BootstrapError(f"--var 的 KEY 不能为空：{item!r}")
        variables[key] = value
    return variables


def resolve_path(value: str, base: Path, where: str, must_exist: bool = True) -> str:
    path = Path(value)
    if not path.is_absolute():
        path = base / path
    path = path.resolve()
    if must_exist and not path.exists():
        raise BootstrapError(f"{where}: 找不到路径 {path}")
    return str(path)


def build_command(
    step: dict[str, Any],
    step_id: str,
    pack_dir: Path,
    variables: dict[str, str],
    force: bool,
    python: str,
    powershell: str,
) -> tuple[list[str], dict[str, str] | None]:
    where = f"步骤 {step_id}"
    loader = step.get("loader")
    if not isinstance(loader, str) or loader.strip().lower() not in ALLOWED_OPTIONS:
        raise BootstrapError(f"{where}: 未知 loader：{loader!r}")
    loader = loader.strip().lower()
    raw_options = step.get("options") or {}
    if not isinstance(raw_options, dict):
        raise BootstrapError(f"{where}: options 必须是映射")
    options = resolve_value(raw_options, variables, where)

    if loader == "script":
        script = step.get("script")
        if not isinstance(script, str) or not script.strip():
            raise BootstrapError(f"{where}: loader=script 需要 script 字段")
        script_path = resolve_path(script.strip(), pack_dir, where)
        if script_path.lower().endswith(".py"):
            cmd = [python, "-X", "utf8", "-B", script_path]
        else:
            cmd = [powershell, "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script_path]
        env = os.environ.copy()
        env.update({key: value for key, value in variables.items()})
        env["BOOTSTRAP_STEP_ID"] = step_id
        env["BOOTSTRAP_PACK_DIR"] = str(pack_dir)
        for key, value in options.items():
            env["BOOTSTRAP_" + str(key).upper()] = str(value)
        return cmd, env

    unknown = sorted(set(options) - ALLOWED_OPTIONS[loader])
    if unknown:
        raise BootstrapError(f"{where}: loader={loader} 不支持选项 {unknown}")

    def text(key: str, required: bool = False, default: str = "") -> str:
        value = options.get(key)
        if value is None:
            if required:
                raise BootstrapError(f"{where}: loader={loader} 缺少选项 {key}")
            return default
        if isinstance(value, bool):
            return "true" if value else "false"
        result = str(value).strip()
        if required and not result:
            raise BootstrapError(f"{where}: loader={loader} 缺少选项 {key}")
        return result

    def path_option(key: str, required: bool = False, base: Path | None = None, must_exist: bool = True) -> str:
        value = text(key, required)
        if not value:
            return ""
        return resolve_path(value, base or ROOT, f"{where}.{key}", must_exist=must_exist)

    if loader == "pg":
        cmd = [
            python,
            "-X",
            "utf8",
            "-B",
            str(LOADERS_DIR / "pg_load.py"),
            "--sqlite",
            path_option("sqlite", required=True),
            "--database",
            text("database", required=True),
            "--container",
            text("container", default="datatrust-postgres"),
            "--user",
            text("user", default="datatrust"),
            "--schema",
            path_option("schema", required=True, base=pack_dir),
        ]
        derived = path_option("derived", base=pack_dir)
        if derived:
            cmd += ["--derived", derived]
        tables = as_list(options.get("tables"))
        if tables:
            cmd += ["--tables", ",".join(tables)]
        guard = text("guardSuffix")
        if guard:
            cmd += ["--guard-suffix", guard]
        if force:
            cmd.append("--force")
        return cmd, None

    if loader == "hive":
        cmd = [
            powershell,
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            str(LOADERS_DIR / "hive_load.ps1"),
            "-ParquetDir",
            path_option("parquetDir", required=True, must_exist=False),
            "-DdlFile",
            path_option("ddl", required=True, base=pack_dir),
            "-Container",
            text("container", default="datatrust-spark"),
            "-JdbcUrl",
            text("jdbcUrl", default="jdbc:hive2://localhost:10000"),
            "-Database",
            text("database", default="movie_dw"),
            "-ContainerRoot",
            text("containerRoot", default="/tmp/spark-warehouse/movie_dw.db"),
        ]
        tables = as_list(options.get("tables"))
        if tables:
            cmd += ["-Tables", ",".join(tables)]
        sqlite = path_option("sqlite")
        if sqlite:
            cmd += ["-Sqlite", sqlite]
        export_script = path_option("exportScript", must_exist=False)
        export_python = path_option("exportPython", must_exist=False)
        if text("fallbackExportScript") and not Path(export_script).is_file():
            export_script = path_option("fallbackExportScript", base=pack_dir)
            export_python = python
            cmd.append("-LocalExport")
        if export_script:
            cmd += ["-ExportScript", export_script, "-ExportPython",
                    export_python if Path(export_python).is_file() else python]
        if force:
            cmd.append("-ForceExport")
        return cmd, None

    # neo4j
    cmd = [
        powershell,
        "-NoProfile",
        "-ExecutionPolicy",
        "Bypass",
        "-File",
        str(LOADERS_DIR / "neo4j_load.ps1"),
        "-CsvDir",
        path_option("csvDir", required=True),
        "-Container",
        text("container", default="datatrust-neo4j"),
        "-Volume",
        text("volume", default="datatrust_neo4jdata"),
        "-Image",
        text("image", default="neo4j:5.26-community"),
        "-Password",
        text("password", default="datatrust123"),
    ]
    nodes = as_list(options.get("nodes"))
    rels = as_list(options.get("rels"))
    if nodes:
        cmd += ["-Nodes", ",".join(nodes)]
    if rels:
        cmd += ["-Rels", ",".join(rels)]
    id_type = text("idType")
    if id_type:
        cmd += ["-IdType", id_type]
    return cmd, None


def format_command(cmd: list[str], env: dict[str, str] | None) -> str:
    text = subprocess.list2cmdline(cmd)
    if env is not None:
        text = f"DATA_DIR={env.get('DATA_DIR', '')} ETL_REPO={env.get('ETL_REPO', '')} " + text
    return text


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="按 bootstrap.yaml 执行 pack 数据装载")
    parser.add_argument("--pack", default="", help="pack id 或目录；省略时要求 packs/ 下只有一个带 bootstrap.yaml 的 pack")
    parser.add_argument("--data-dir", default="", help="数据目录（默认 DATATRUST_DATA_DIR / DATATRUST_ETL_REPO 环境变量）")
    parser.add_argument("--etl-repo", default="", help="ETL 仓库目录（默认 DATATRUST_ETL_REPO / DATATRUST_DATA_DIR 环境变量）")
    parser.add_argument("--steps", default="", help="只执行这些步骤（逗号分隔的 id）；省略则执行全部")
    parser.add_argument("--var", action="append", default=[], help="覆盖/补充变量：KEY=VALUE，可重复")
    parser.add_argument("--force", action="store_true", help="强制重建（传给 loader 的 force 开关）")
    parser.add_argument("--dry-run", action="store_true", help="只打印解析后的命令，不执行")
    parser.add_argument("--python", default=sys.executable, help="Python 可执行文件")
    parser.add_argument("--powershell", default="powershell", help="PowerShell 可执行文件")
    args = parser.parse_args(argv)

    try:
        pack_dir = resolve_pack(args.pack or None)
        bootstrap = load_bootstrap(pack_dir)
        variables = build_variables(
            pack_dir, bootstrap, args.data_dir or None, args.etl_repo or None, args.var, args.python, args.powershell
        )
        steps = [step for step in bootstrap["steps"] if isinstance(step, dict)]
        wanted = [item.strip() for item in args.steps.split(",") if item.strip()]
        by_id = {str(step.get("id", "")).strip(): step for step in steps}
        if wanted:
            unknown = [item for item in wanted if item not in by_id]
            if unknown:
                raise BootstrapError(f"--steps 里有未知步骤：{unknown}；可用：{list(by_id)}")
            steps = [step for step in steps if str(step.get("id", "")).strip() in wanted]
    except BootstrapError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1

    print(f"Pack: {pack_dir.name} ({pack_dir})")
    for key in ("DATA_DIR", "ETL_REPO"):
        if key in variables:
            print(f"{key}: {variables[key]}")
    print(f"Steps: {', '.join(str(step.get('id', '')) for step in steps)}")

    for index, step in enumerate(steps, 1):
        step_id = str(step.get("id", "")).strip() or f"step{index}"
        description = str(step.get("description", "")).strip()
        try:
            cmd, env = build_command(step, step_id, pack_dir, variables, args.force, args.python, args.powershell)
        except BootstrapError as exc:
            print(f"ERROR: {exc}", file=sys.stderr)
            return 1
        print(f"\n==> [{index}/{len(steps)}] {step_id}" + (f" — {description}" if description else ""), flush=True)
        print(f"    $ {format_command(cmd, env)}", flush=True)
        if args.dry_run:
            continue
        result = subprocess.run(cmd, cwd=str(ROOT), env=env)
        if result.returncode != 0:
            print(f"\nERROR: 步骤 {step_id} 失败（exit {result.returncode}）", file=sys.stderr)
            return result.returncode

    if args.dry_run:
        print("\nDry run only; nothing executed.")
    else:
        print(f"\nBootstrap finished: {len(steps)} step(s) OK.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
