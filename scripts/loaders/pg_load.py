#!/usr/bin/env python3
"""通用 PostgreSQL 装载器：把 SQLite 表装进 Docker 里的 PostgreSQL 库。

定位：**与具体 pack 无关**的 loader，由 `bootstrap.yaml` 的 `loader: pg` 步骤或命令行调用。
它不知道 movie_dw / movie_dw_sample 这些名字，只做：

  1. 校验参数与守卫（可选 `--guard-suffix`，防止误删生产库）
  2. 重建目标库（DROP + CREATE）
  3. 在目标库执行 `--schema` 指定的建表 SQL
  4. 把 SQLite 里的表按 `--tables` 顺序导出 CSV，`COPY` 进 PostgreSQL
  5. 可选：执行 `--derived` 指定的派生表重算 SQL
  6. 逐表核对行数（SQLite vs PostgreSQL）

依赖：本机 `docker` 可执行；目标容器内能执行 `psql`。仅用 Python 标准库。

用法示例：
    python scripts/loaders/pg_load.py --sqlite data/sample.sqlite \\
      --database movie_dw_sample --guard-suffix _sample \\
      --schema packs/movie-dw/bootstrap/schema.sql \\
      --derived packs/movie-dw/bootstrap/derived.sql \\
      --tables genre_dim,product,review
"""

from __future__ import annotations

import argparse
import csv
import re
import shutil
import sqlite3
import subprocess
import sys
import tempfile
from pathlib import Path

DEFAULT_CONTAINER = "datatrust-postgres"
DEFAULT_USER = "datatrust"
INSERT_TARGET = re.compile(r"INSERT\s+INTO\s+(?:public\.)?\"?([A-Za-z_][A-Za-z0-9_]*)\"?", re.IGNORECASE)


def run(cmd: list[str], **kwargs) -> subprocess.CompletedProcess:
    return subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace", **kwargs)


def psql(container: str, user: str, database: str, sql: str, check: bool = True) -> subprocess.CompletedProcess:
    result = run(
        [
            "docker",
            "exec",
            container,
            "psql",
            "-U",
            user,
            "-d",
            database,
            "-v",
            "ON_ERROR_STOP=1",
            "-c",
            sql,
        ]
    )
    if check and result.returncode != 0:
        raise RuntimeError(f"psql 失败：{result.stderr.strip() or result.stdout.strip()}")
    return result


def run_sql_file(container: str, user: str, database: str, local_path: Path, label: str) -> None:
    """把 SQL 文件复制进容器再执行（避免管道喂 SQL 的编码/换行问题）。"""
    remote = f"/tmp/datatrust-load/{label}"
    run(["docker", "exec", container, "rm", "-rf", "/tmp/datatrust-load"])
    mkdir = run(["docker", "exec", container, "mkdir", "-p", "/tmp/datatrust-load"])
    if mkdir.returncode != 0:
        raise RuntimeError(f"准备容器目录失败：{mkdir.stderr.strip()}")
    result = run(["docker", "cp", str(local_path), f"{container}:{remote}"])
    if result.returncode != 0:
        raise RuntimeError(f"docker cp {label} 失败：{result.stderr.strip()}")
    result = run(
        [
            "docker",
            "exec",
            container,
            "psql",
            "-U",
            user,
            "-d",
            database,
            "-v",
            "ON_ERROR_STOP=1",
            "-f",
            remote,
        ]
    )
    if result.returncode != 0:
        raise RuntimeError(f"执行 {label} 失败：{result.stderr.strip() or result.stdout.strip()}")


def sqlite_tables(sqlite_path: Path) -> list[str]:
    connection = sqlite3.connect(f"file:{sqlite_path.as_posix()}?mode=ro", uri=True)
    try:
        rows = connection.execute(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY rowid"
        ).fetchall()
    finally:
        connection.close()
    return [row[0] for row in rows]


def export_csv(sqlite_path: Path, tables: list[str], out_dir: Path) -> dict[str, int]:
    counts: dict[str, int] = {}
    connection = sqlite3.connect(f"file:{sqlite_path.as_posix()}?mode=ro", uri=True)
    try:
        existing = {
            row[0]
            for row in connection.execute("SELECT name FROM sqlite_master WHERE type='table'").fetchall()
        }
        missing = [table for table in tables if table not in existing]
        if missing:
            raise RuntimeError(f"SQLite 里没有这些表：{', '.join(missing)}")
        for table in tables:
            cursor = connection.execute(f'SELECT * FROM "{table}"')
            columns = [d[0] for d in cursor.description]
            target = out_dir / f"{table}.csv"
            rows = 0
            with target.open("w", encoding="utf-8", newline="") as handle:
                writer = csv.writer(handle, lineterminator="\n")
                for row in cursor:
                    # None 写成 \N，PG 端用 NULL '\N' 识别；空串保持空串。
                    writer.writerow([r"\N" if value is None else value for value in row])
                    rows += 1
            counts[table] = rows
            print(f"  导出 {table:16s} {rows:>8d} 行（{len(columns)} 列）")
    finally:
        connection.close()
    return counts


def build_copy_sql(tables: list[str]) -> str:
    lines = []
    for table in tables:
        lines.append(
            f"COPY public.\"{table}\" FROM '/tmp/datatrust-load/{table}.csv' "
            f"WITH (FORMAT csv, NULL '\\N');"
        )
    return "\n".join(lines) + "\n"


def derived_targets(derived_sql: str) -> list[str]:
    """从派生 SQL 里提取 INSERT INTO 的目标表，用于核对行数（仅诊断）。"""
    targets: list[str] = []
    for match in INSERT_TARGET.finditer(derived_sql):
        table = match.group(1)
        if table.lower() not in {t.lower() for t in targets}:
            targets.append(table)
    return targets


def load(args: argparse.Namespace) -> int:
    sqlite_path = Path(args.sqlite).resolve()
    schema_sql = Path(args.schema).resolve()
    derived_sql = Path(args.derived).resolve() if args.derived else None
    if not sqlite_path.is_file():
        print(f"找不到 SQLite 文件：{sqlite_path}", file=sys.stderr)
        return 1
    if not schema_sql.is_file():
        print(f"找不到建表 SQL：{schema_sql}", file=sys.stderr)
        return 1
    if derived_sql is not None and not derived_sql.is_file():
        print(f"找不到派生表 SQL：{derived_sql}", file=sys.stderr)
        return 1

    # 守卫：可选的库名后缀限制，防止把非抽样库当成一次性库重建。
    if args.guard_suffix and not args.database.endswith(args.guard_suffix) and not args.force:
        print(
            f"拒绝重建 {args.database}：库名不以 {args.guard_suffix} 结尾。\n"
            f"确认要重建请加 --force。",
            file=sys.stderr,
        )
        return 1

    tables = [t.strip() for t in (args.tables or "").split(",") if t.strip()]
    if not tables:
        tables = sqlite_tables(sqlite_path)
    if not tables:
        print(f"SQLite 里没有可装载的表：{sqlite_path}", file=sys.stderr)
        return 1

    print(f"容器 {args.container} / 库 {args.database}")
    psql(args.container, args.user, "postgres", f'DROP DATABASE IF EXISTS "{args.database}" WITH (FORCE);')
    psql(args.container, args.user, "postgres", f'CREATE DATABASE "{args.database}";')
    print("  建库完成")

    run_sql_file(args.container, args.user, args.database, schema_sql, "schema.sql")
    print("  建表完成")

    work_dir = Path(tempfile.mkdtemp(prefix="datatrust-load-"))
    try:
        expected = export_csv(sqlite_path, tables, work_dir)
        (work_dir / "load.sql").write_text(build_copy_sql(tables), encoding="utf-8")

        run(["docker", "exec", args.container, "rm", "-rf", "/tmp/datatrust-load"])
        result = run(["docker", "cp", str(work_dir), f"{args.container}:/tmp/datatrust-load"])
        if result.returncode != 0:
            raise RuntimeError(f"docker cp 数据失败：{result.stderr.strip()}")
        run(["docker", "exec", "-u", "root", args.container, "chmod", "-R", "a+rX", "/tmp/datatrust-load"])

        result = run(
            [
                "docker",
                "exec",
                args.container,
                "psql",
                "-U",
                args.user,
                "-d",
                args.database,
                "-v",
                "ON_ERROR_STOP=1",
                "-f",
                "/tmp/datatrust-load/load.sql",
            ]
        )
        if result.returncode != 0:
            raise RuntimeError(f"装载失败：{result.stderr.strip()}")
        print("  基础表装载完成")

        derived_names: list[str] = []
        if derived_sql is not None:
            text = derived_sql.read_text(encoding="utf-8")
            run_sql_file(args.container, args.user, args.database, derived_sql, "derived.sql")
            derived_names = derived_targets(text)
            print("  派生表重算完成" + (f"（{', '.join(derived_names)}）" if derived_names else ""))
    finally:
        shutil.rmtree(work_dir, ignore_errors=True)
        run(["docker", "exec", args.container, "rm", "-rf", "/tmp/datatrust-load"])

    print("\n核对行数（目标 = SQLite）：")
    ok = True
    for table, wanted in expected.items():
        result = run(
            [
                "docker",
                "exec",
                args.container,
                "psql",
                "-U",
                args.user,
                "-d",
                args.database,
                "-t",
                "-A",
                "-c",
                f'SELECT count(*) FROM public."{table}";',
            ]
        )
        raw = result.stdout.strip()
        got = int(raw) if raw.isdigit() else -1
        flag = "OK " if got == wanted else "BAD"
        if got != wanted:
            ok = False
        print(f"  {flag} {table:16s} sqlite={wanted:>8d} pg={got:>8d}")

    if derived_names:
        print("\n派生表：")
        for table in derived_names:
            result = run(
                [
                    "docker",
                    "exec",
                    args.container,
                    "psql",
                    "-U",
                    args.user,
                    "-d",
                    args.database,
                    "-t",
                    "-A",
                    "-c",
                    f'SELECT count(*) FROM public."{table}";',
                ]
            )
            raw = result.stdout.strip()
            print(f"  {table:24s} {raw:>8s} 行")

    return 0 if ok else 2


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="把 SQLite 表装进 Docker 中的 PostgreSQL 库（通用 loader）")
    parser.add_argument("--sqlite", required=True, help="SQLite 文件路径")
    parser.add_argument("--database", required=True, help="目标库名（会被重建）")
    parser.add_argument("--container", default=DEFAULT_CONTAINER, help="运行 PostgreSQL 的容器名")
    parser.add_argument("--user", default=DEFAULT_USER, help="psql 用户名")
    parser.add_argument("--schema", required=True, help="建表 SQL 文件")
    parser.add_argument("--derived", default="", help="可选：基础表导入后执行的派生表 SQL 文件")
    parser.add_argument("--tables", default="", help="逗号分隔的装载顺序；省略时用 SQLite 里的全部表")
    parser.add_argument("--guard-suffix", default="", help="可选：库名必须以此结尾，否则拒绝重建")
    parser.add_argument("--force", action="store_true", help="忽略 --guard-suffix 守卫")
    return parser


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    try:
        return load(args)
    except RuntimeError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
