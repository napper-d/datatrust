#!/usr/bin/env python3
"""兼容入口：等价于 `python scripts/loaders/pg_load.py --database movie_dw_sample --guard-suffix _sample ...`。

把 sample.sqlite 装进 PostgreSQL 的 movie_dw_sample（10 张基础表 + 3 张派生表 + 行数核对）。
建表与派生表 SQL 位于 `packs/movie-dw/bootstrap/`；通用装载逻辑在 `scripts/loaders/pg_load.py`。

用法（在仓库根目录）：
    python scripts/load_sample_pg.py --sqlite "D:/.../final/data/sample.sqlite"
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts" / "loaders"))

import pg_load  # noqa: E402

PACK_BOOTSTRAP = ROOT / "packs" / "movie-dw" / "bootstrap"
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


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="把 sample.sqlite 装进 movie_dw_sample")
    parser.add_argument("--sqlite", type=Path, required=True, help="sample.sqlite 路径")
    parser.add_argument("--database", default="movie_dw_sample")
    parser.add_argument("--container", default="datatrust-postgres")
    parser.add_argument("--user", default="datatrust")
    parser.add_argument("--force", action="store_true", help="允许重建不以 _sample 结尾的库")
    args = parser.parse_args(argv)

    forwarded = [
        "--sqlite",
        str(args.sqlite),
        "--database",
        args.database,
        "--container",
        args.container,
        "--user",
        args.user,
        "--schema",
        str(PACK_BOOTSTRAP / "schema.sql"),
        "--derived",
        str(PACK_BOOTSTRAP / "derived.sql"),
        "--tables",
        ",".join(LOAD_ORDER),
        "--guard-suffix",
        "_sample",
    ]
    if args.force:
        forwarded.append("--force")
    return pg_load.main(forwarded)


if __name__ == "__main__":
    raise SystemExit(main())
