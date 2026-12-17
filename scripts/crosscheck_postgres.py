"""Compare Java PostgresSampleIT output with Amazon Movies' Python Bench, read-only."""
import argparse
import csv
import json
import os
import sys
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parents[1]
RUN = ROOT / "backend/target/m2-benchmark"
CASES = "B01 B02 B05 B06 B07 B08 B09 B11 B12 B13 B14 B14.series".split()


def summarize_series(rows):
    """B14 Bench emits film details, while DataTrust specifies a single summary row."""
    first = rows[0]
    return [dict(entity_count=len(rows),
                 product_count=sum(r["product_count"] for r in rows),
                 review_count=sum(r["review_count"] for r in rows),
                 first_entity_id=first["entity_id"], first_title=first["display_title"],
                 first_year=first["year"], first_version_count=len(json.loads(first["products"])),
                 first_product_count=first["product_count"], first_review_count=first["review_count"])]


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("warehouse", type=Path, help="Amazon Movies checkout with bench/ and warehouse/")
    args = parser.parse_args()
    source = args.warehouse.resolve()
    sys.path.insert(0, str(source))
    from bench.compare import check_golden, compare_rows, result_hash
    from warehouse.relational.adapter import Adapter
    from psycopg.conninfo import make_conninfo

    os.environ["RELATIONAL_SCHEMA"] = "public"
    os.environ["RELATIONAL_DSN"] = make_conninfo(
        host="127.0.0.1", port=5432, dbname="movie_dw_sample", user="datatrust",
        password=os.environ["POSTGRES_PASSWORD"],
        options="-c default_transaction_read_only=on -c statement_timeout=60000",
    )
    # The adapter calls the canonical table names "full". The database itself is the sample.
    adapter = Adapter(scope="full", base_tables=True)
    checks = []
    timings = []
    try:
        adapter.connect()
        target = adapter.connection.execute(
            "SELECT current_database() AS db, current_schema() AS s, current_setting('transaction_read_only') AS ro"
        ).fetchone()
        if target != {"db": "movie_dw_sample", "s": "public", "ro": "on"}:
            raise RuntimeError("Unexpected database, schema or transaction mode")
        print(adapter.engine_version, target)
        for name in CASES:
            query = name.split(".")[0]
            file = name + ".json"
            jd = load(RUN / "java" / file)
            golden = load(ROOT / "packs/movie-dw/golden" / file)
            path = source / "bench/catalog/golden" / file
            upstream = load(path)
            if jd["goldenVersion"] != upstream["dataset_version"] or jd["columns"] != golden["columns"]:
                raise ValueError(f"{name} version or output mismatch")
            if jd["params"] != {k: v for k, v in upstream["params"].items() if v is not None}:
                raise ValueError(f"{name} parameter mismatch")
            py = adapter.execute(query, jd["params"])
            native = check_golden(py, upstream["columns"], path)
            columns = jd["columns"]
            projected = summarize_series(py) if query == "B14" else py
            java_rows = [dict(zip(columns, row, strict=True)) for row in jd["rows"]]
            expected = [dict(zip(columns, row, strict=True)) for row in golden["rows"]]
            same = compare_rows(projected, java_rows, columns)["equal"]
            baseline = compare_rows(java_rows, expected, columns)["equal"]
            py_hash = result_hash(projected, columns)
            jd_hash = result_hash(java_rows, columns)
            passed = native["equal"] and baseline and same and py_hash == jd_hash
            checks.append(dict(case=name, rows=len(java_rows), python_rows=len(py),
                               python_golden=native["equal"], java_golden=baseline,
                               rows_equal=same, passed=passed, python_native=native["result_hash"],
                               java_native=jd["resultHash"], python_common=py_hash, java_common=jd_hash))
            times = [v / 1e6 for v in jd["elapsedNs"]]
            if len(times) != 7:
                raise ValueError(f"{name} missing benchmark rounds")
            timings.extend(dict(case=name, round=i, elapsed_ms=f"{v:.6f}") for i, v in enumerate(times, 1))
            print(f"{name} rows={len(java_rows)} median={median(times):.3f} ms "
                  f"max={max(times):.3f} ms pass={passed}")
    finally:
        adapter.close()

    for filename, records in [("crosscheck.csv", checks), ("postgres.csv", timings)]:
        with (RUN / filename).open("w", newline="", encoding="utf-8") as output:
            writer = csv.DictWriter(output, fieldnames=records[0], lineterminator="\n")
            writer.writeheader()
            writer.writerows(records)
    if not all(c["passed"] for c in checks):
        raise SystemExit("Cross-check failed. See crosscheck.csv")


if __name__ == "__main__":
    main()
