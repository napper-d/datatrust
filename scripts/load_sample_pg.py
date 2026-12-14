#!/usr/bin/env python3
"""把 sample.sqlite 装进 PostgreSQL，建成验收用的 movie_dw_sample。

为什么要单独一个库：19 份 golden 全部来自 `sample.sqlite`（product 10,228 /
review 63,740 / entity 5,000）。拿全量库 `movie_dw` 去跑，B01 这类计数查询会
全部误报不一致。两个库各司其职：

    movie_dw         全量，只能展示
    movie_dw_sample  抽样，验收运行必须连它

用法（在仓库根目录）：

    python scripts/load_sample_pg.py --sqlite "D:/.../final/data/sample.sqlite"

脚本做四件事：
  1. 建库（已存在则重建，只允许名字以 `_sample` 结尾，防止误删 movie_dw）
  2. 建表（scripts/sql/movie_dw_sample_schema.sql，与 movie_dw 完全一致）
  3. 装载 10 张基础表（metadata 不在 PG 里）
  4. 重算 3 张派生表（B02 / B08 / B11 要用）

依赖：Docker 里跑着 datatrust-postgres，容器内能执行 psql。
"""
from __future__ import annotations

import argparse
import csv
import os
import shutil
import sqlite3
import subprocess
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[1]
SCHEMA_SQL = REPO_ROOT / "scripts" / "sql" / "movie_dw_sample_schema.sql"

# 装载顺序受外键约束：被引用的表先来。
LOAD_ORDER = [
    "genre_dim",
    "product",
    "entity",
    "entity_product",
    "review",
    "entity_genre",
    "person",
    "person_alias",
    "entity_person",
    "product_genre",
]

DERIVED_SQL = """
INSERT INTO public.entity_review_score (entity_id, review_count, avg_rating_raw)
SELECT ep.entity_id, COUNT(*), AVG(r.rating::numeric)
FROM public.entity_product AS ep
JOIN public.review AS r ON r.asin = ep.asin
GROUP BY ep.entity_id;

INSERT INTO public.movie_review_year (year, review_count, rated_count, rating_sum)
SELECT EXTRACT(YEAR FROM r.review_date::date)::integer,
       COUNT(*),
       COUNT(r.rating),
       SUM(r.rating::numeric)
FROM public.review AS r
JOIN public.product AS p ON p.asin = r.asin
WHERE p.v8_class = 'movie' AND r.review_date IS NOT NULL
GROUP BY 1;

INSERT INTO public.genre_entity_count (genre_id, imdb_entity_count, covered_entity_count)
SELECT genre_id,
       COUNT(*) FILTER (WHERE has_imdb),
       COUNT(*)
FROM (
    SELECT genre_id, entity_id, BOOL_OR(source = 'imdb') AS has_imdb
    FROM public.entity_genre
    GROUP BY genre_id, entity_id
) AS distinct_pairs
GROUP BY genre_id;

ANALYZE;
"""


def run(cmd: list[str], **kwargs) -> subprocess.CompletedProcess:
    return subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", **kwargs)


def psql(container: str, user: str, database: str, sql: str, check: bool = True):
    result = run(["docker", "exec", container, "psql", "-U", user, "-d", database,
                  "-v", "ON_ERROR_STOP=1", "-c", sql])
    if check and result.returncode != 0:
        raise RuntimeError(f"psql 失败：{result.stderr.strip()}")
    return result


def export_csv(sqlite_path: Path, out_dir: Path) -> dict[str, int]:
    counts: dict[str, int] = {}
    connection = sqlite3.connect(f"file:{sqlite_path.as_posix()}?mode=ro", uri=True)
    try:
        for table in LOAD_ORDER:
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


def build_copy_sql() -> str:
    lines = []
    for table in LOAD_ORDER:
        lines.append(
            f"COPY public.\"{table}\" FROM '/tmp/datatrust-load/{table}.csv' "
            f"WITH (FORMAT csv, NULL '\\N');"
        )
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="把 sample.sqlite 装进 movie_dw_sample")
    parser.add_argument("--sqlite", type=Path, required=True, help="sample.sqlite 路径")
    parser.add_argument("--database", default="movie_dw_sample")
    parser.add_argument("--container", default="datatrust-postgres")
    parser.add_argument("--user", default="datatrust")
    parser.add_argument("--force", action="store_true", help="允许重建不以 _sample 结尾的库")
    args = parser.parse_args()

    if not args.sqlite.exists():
        print(f"找不到 {args.sqlite}", file=sys.stderr)
        return 1
    if not SCHEMA_SQL.exists():
        print(f"找不到建表脚本 {SCHEMA_SQL}", file=sys.stderr)
        return 1

    # 守卫：绝不默认重建全量库。
    if not args.database.endswith("_sample") and not args.force:
        print(
            f"拒绝重建 {args.database}：库名不以 _sample 结尾。\n"
            f"这是为了防止把全量 movie_dw 删掉。确认要这么做请加 --force。",
            file=sys.stderr,
        )
        return 1

    print(f"容器 {args.container} / 库 {args.database}")
    psql(args.container, args.user, "postgres",
         f'DROP DATABASE IF EXISTS "{args.database}" WITH (FORCE);')
    psql(args.container, args.user, "postgres",
         f'CREATE DATABASE "{args.database}";')
    print("  建库完成")

    result = run(["docker", "cp", str(SCHEMA_SQL),
                  f"{args.container}:/tmp/movie_dw_sample_schema.sql"])
    if result.returncode != 0:
        raise RuntimeError(f"docker cp 建表脚本失败：{result.stderr.strip()}")
    result = run(["docker", "exec", args.container, "psql", "-U", args.user,
                  "-d", args.database, "-v", "ON_ERROR_STOP=1",
                  "-f", "/tmp/movie_dw_sample_schema.sql"])
    if result.returncode != 0:
        raise RuntimeError(f"建表失败：{result.stderr.strip()}")
    print("  建表完成（13 张表 + 索引 + 外键）")

    work_dir = Path(tempfile.mkdtemp(prefix="datatrust-load-"))
    try:
        expected = export_csv(args.sqlite, work_dir)
        (work_dir / "load.sql").write_text(build_copy_sql(), encoding="utf-8")

        run(["docker", "exec", args.container, "rm", "-rf", "/tmp/datatrust-load"])
        result = run(["docker", "cp", str(work_dir),
                      f"{args.container}:/tmp/datatrust-load"])
        if result.returncode != 0:
            raise RuntimeError(f"docker cp 数据失败：{result.stderr.strip()}")
        run(["docker", "exec", "-u", "root", args.container,
             "chmod", "-R", "a+rX", "/tmp/datatrust-load"])

        result = run(["docker", "exec", args.container, "psql", "-U", args.user,
                      "-d", args.database, "-v", "ON_ERROR_STOP=1",
                      "-f", "/tmp/datatrust-load/load.sql"])
        if result.returncode != 0:
            raise RuntimeError(f"装载失败：{result.stderr.strip()}")
        print("  基础表装载完成")

        result = run(["docker", "exec", args.container, "psql", "-U", args.user,
                      "-d", args.database, "-v", "ON_ERROR_STOP=1",
                      "-c", DERIVED_SQL])
        if result.returncode != 0:
            raise RuntimeError(f"派生表计算失败：{result.stderr.strip()}")
        print("  派生表重算完成（entity_review_score / movie_review_year / genre_entity_count）")
    finally:
        shutil.rmtree(work_dir, ignore_errors=True)
        run(["docker", "exec", args.container, "rm", "-rf", "/tmp/datatrust-load"])

    print("\n核对行数（目标 = sample.sqlite）：")
    ok = True
    for table, wanted in expected.items():
        result = run(["docker", "exec", args.container, "psql", "-U", args.user,
                      "-d", args.database, "-t", "-A", "-c",
                      f'SELECT count(*) FROM public."{table}";'])
        got = int(result.stdout.strip())
        flag = "OK " if got == wanted else "BAD"
        if got != wanted:
            ok = False
        print(f"  {flag} {table:16s} sqlite={wanted:>8d} pg={got:>8d}")

    print("\n派生表：")
    for table in ("entity_review_score", "movie_review_year", "genre_entity_count"):
        result = run(["docker", "exec", args.container, "psql", "-U", args.user,
                      "-d", args.database, "-t", "-A", "-c",
                      f'SELECT count(*) FROM public."{table}";'])
        print(f"  {table:24s} {int(result.stdout.strip()):>8d} 行")

    return 0 if ok else 2


if __name__ == "__main__":
    raise SystemExit(main())
