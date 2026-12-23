"""Export movie-dw sample tables when the ETL checkout lacks its Spark exporter."""
import argparse
from contextlib import closing
from datetime import date
from pathlib import Path
import re
import sqlite3

import pyarrow as pa
import pyarrow.parquet as pq


DDL = Path(__file__).with_name("hive_ddl.sql")
TABLE = re.compile(
    r"CREATE EXTERNAL TABLE IF NOT EXISTS (\w+) \((.*?)\)\s*USING PARQUET"
    r"(?:\s*PARTITIONED BY \((.*?)\))?", re.S
)
TYPES = {"STRING": pa.string(), "INT": pa.int32(), "BIGINT": pa.int64(),
         "DOUBLE": pa.float64(), "DATE": pa.date32()}


def columns(definition):
    return dict(item.split() for item in definition.split(",")) if definition else {}


def export(source, output):
    tables = TABLE.findall(DDL.read_text(encoding="utf-8-sig"))
    if len(tables) != 10:
        raise ValueError("Unexpected movie-dw Hive DDL, check the sample exporter")
    # Never append to an earlier export, or use SQLite's create-if-absent mode.
    output.mkdir(parents=True, exist_ok=False)
    with closing(sqlite3.connect(source.resolve().as_uri() + "?mode=ro", uri=True)) as db:
        db.execute("BEGIN")
        for name, definition, part in tables:
            fields, partitions = columns(definition), columns(part)
            available = {c[1] for c in db.execute(f"PRAGMA table_info({name})")}
            selected = list(fields) + ([] if name == "review" else list(partitions))
            missing = set(selected) - available
            if missing:
                raise ValueError(f"{name} missing columns: {sorted(missing)}")
            rows = db.execute(f"SELECT {','.join(selected)} FROM {name}").fetchall()
            if not rows:
                raise ValueError(f"Empty sample table: {name}")
            data = {}
            for index, (key, kind) in enumerate({**fields, **partitions}.items()):
                if name == "review" and key in partitions:
                    dates = data["review_date"].to_pylist()
                    if any(d is None for d in dates):
                        raise ValueError("Cannot partition a sample with missing review dates")
                    values = [getattr(d, key.removeprefix("review_")) for d in dates]
                else:
                    values = [row[index] for row in rows]
                    if kind == "DATE":
                        values = [date.fromisoformat(v) if v else None for v in values]
                    elif kind == "STRING":
                        values = [str(v) if v is not None else None for v in values]
                data[key] = pa.array(values, type=TYPES[kind])
            pq.write_to_dataset(pa.table(data), root_path=str(output / name),
                                partition_cols=list(partitions), basename_template="part-{i}.parquet")
            print(f"{name}: {len(rows)}", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    export(args.source, args.output)
