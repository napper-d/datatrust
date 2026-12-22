"""Paid local DeepSeek E2E. Compare live rows with independent Python aggregation of sample.sqlite."""
import argparse
from collections import defaultdict
import json
from math import isclose
from pathlib import Path
import sqlite3
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from check_agent import check


def expected_rows(db):
    # Read columns only. Perform all joins, filters, distinct counts and ranking here.
    works = {key: (year, runtime) for key, year, runtime in
             db.execute("SELECT entity_id, year, runtime_minutes FROM entity")}
    people = dict(db.execute("SELECT person_id, name FROM person"))
    genres = dict(db.execute("SELECT genre_id, name_zh FROM genre_dim"))
    credits = {"actor": defaultdict(set), "director": defaultdict(set)}
    for work, person, role in db.execute("SELECT entity_id, person_id, role FROM entity_person"):
        year = works[work][0]
        if year is None:
            continue
        if (role == "director" and 2000 <= year <= 2010) or (role == "actor" and 1990 <= year <= 2005):
            credits[role][person].add(work)

    def ranking(buckets, labels, minimum=1):
        data = [[key, labels[key], len(ids)] for key, ids in buckets.items() if len(ids) >= minimum]
        return sorted(data, key=lambda r: (-r[2], r[0]))

    tags = defaultdict(set)
    for work, genre, source in db.execute("SELECT entity_id, genre_id, source FROM entity_genre"):
        year, runtime = works[work]
        if source == "imdb" and runtime is not None and year is not None and 1990 <= year <= 2010:
            tags[genre].add(work)
    classes = dict(db.execute("SELECT asin, v8_class FROM product"))
    ratings = defaultdict(list)
    by_year = defaultdict(int)
    links = dict(db.execute("SELECT asin, entity_id FROM entity_product"))
    for asin, score in db.execute("SELECT asin, rating FROM review"):
        if score is not None and classes.get(asin) is not None:
            ratings[classes[asin]].append(score)
        if score is not None and asin in links:
            year = works[links[asin]][0]
            if year is not None and 2000 <= year <= 2010:
                by_year[year] += 1
    stats = [[key, len(values), sum(values)/len(values)] for key, values in sorted(ratings.items()) if len(values) >= 10]
    return [
        ("directors", "核对三库 2000 到 2010 年（含）执导不同作品最多的前 10 位导演，包含所有来源，输出 person_id、name、work_count，按作品数降序，同数按 person_id 升序。", ranking(credits["director"], people)[:10]),
        ("actors", "改成统计演员，年份改为 1990 到 2005 年（含），取前 7 名，保留所有来源、三库和其余口径。", ranking(credits["actor"], people)[:7]),
        ("genres", "核对三库中各类型下 1990 到 2010 年（含）有时长记录的不同作品数，只看 IMDb 来源的类型关联，至少 5 部才保留。输出 genre_id、name_zh、work_count，按作品数降序，再按 genre_id 升序。", ranking(tags, genres, 5)),
        ("ratings", "三库核对每个商品分类 v8_class 的有评分评论数和平均评分。只统计评分非空、分类非空的记录，保留至少 10 条评论的分类。输出 category、review_count、avg_rating，按 category 升序，不要四舍五入。", stats),
        ("yearly", "在三库核对 2000 到 2010 年（含）作品通过所属商品关联到的有评分评论数，按作品年份分组，只保留有评论的年份，每条评论计一次。输出 work_year 和 review_count，按年份升序。", [[y, n] for y, n in sorted(by_year.items())]),
    ]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://127.0.0.1:15173")
    parser.add_argument("--sample", required=True, type=Path)
    parser.add_argument("--evidence", type=Path)
    args = parser.parse_args()

    def request(path, data=None):
        body = json.dumps(data).encode() if data is not None else None
        url = args.base.rstrip("/") + "/api/agent/" + path
        try:
            with urlopen(Request(url, body, {"Content-Type": "application/json"}), timeout=240) as response:
                return json.load(response)
        except HTTPError as ex:
            raise RuntimeError(json.load(ex).get("message")) from ex

    db = sqlite3.connect(args.sample.resolve().as_uri() + "?mode=ro", uri=True)
    cases = expected_rows(db)
    db.close()
    parent = None
    for name, prompt, expected in cases:
        revision = request("plans", {"mode": "NATIVE", "prompt": prompt,
                                     "parentId": parent if name == "actors" else None})
        parent = revision["id"]
        plan = revision["plan"]
        usage = plan["usage"]
        check(plan["planner"] == "NATIVE" and usage["model"].lower().startswith("deepseek")
              and usage["completionTokens"] > 0, "missing DeepSeek usage")
        check(plan["nativeSpec"]["tools"][0].startswith("inspect_schema"), "missing tool evidence")
        check(plan["nativeSpec"]["audit"]["decision"] == "APPROVE", "missing semantic review")
        check(plan["nativeSpec"]["ordered"], "ranking not checked")
        run = request(f"plans/{parent}/runs", {})
        deadline = time.monotonic() + 240
        while run["status"] in ("QUEUED", "RUNNING") and time.monotonic() < deadline:
            time.sleep(0.75)
            run = request("runs/" + run["id"])
        if args.evidence:
            args.evidence.mkdir(parents=True, exist_ok=True)
            (args.evidence / (name + ".json")).write_text(json.dumps(
                dict(revision=revision, run=run, expected=expected), ensure_ascii=False, indent=2), encoding="utf8")
        check(run["status"] == "DONE", run["id"])
        report = run["report"]
        results = report["results"]
        check(len(results) == 3 and {r["engine"] for r in results} == {"POSTGRES", "HIVE", "NEO4J"}, "missing engine")
        check(not report["incomplete"] and len(report["checks"]) == 3
              and all(c["matched"] for c in report["checks"]), f"{name} incomplete or mismatched: {run['id']}")
        check(len(report["assertions"]) == 3 * len(plan["nativeSpec"]["audit"]["tests"])
              and all(a["status"] == "PASS" for a in report["assertions"]), f"{name} assertion failed: {run['id']}")
        for result in results:
            check(result["source"] == "LIVE" and not result["truncated"], "incomplete results")
            check(len(result["rows"]) == len(expected) > 0, f"{name} row count")
            for actual, reference in zip(result["rows"], expected):
                check(len(actual) == len(reference) and all(
                    isclose(x, y, abs_tol=1e-6, rel_tol=0) if isinstance(y, float) else x == y
                    for x, y in zip(actual, reference)), f"{name} {actual} vs {reference}")
        print(name, run["id"], usage, len(expected), "rows x 3 LIVE + Python OK", flush=True)


if __name__ == "__main__":
    main()
