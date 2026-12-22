"""Run against a local DataTrust instance with the movie-dw sample loaded in all three engines."""
import argparse
import json
import time
import uuid
from urllib.request import Request, urlopen


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="http://127.0.0.1:8080")
    parser.add_argument("--require-llm", action="store_true", help="reject offline plans and print model usage")
    args = parser.parse_args()

    def request(path, data=None, **headers):
        body = json.dumps(data).encode() if data is not None else None
        url = args.base.rstrip("/") + "/api/agent/" + path
        with urlopen(Request(url, body, {"Content-Type": "application/json", **headers}), timeout=55) as response:
            return json.load(response)

    def run(plan):
        if args.require_llm:
            check(plan["plan"]["planner"] == "LLM", "offline planner")
            usage = plan["plan"].get("usage", {})
            check(usage.get("model") and usage.get("completionTokens", 0) > 0, "missing model evidence")
            print(usage)
        key = str(uuid.uuid4())
        path = f"plans/{plan['id']}/runs"
        for _ in range(2):
            result = request(path, {}, **{"Idempotency-Key": key})
            check(result["id"] == key, "duplicate submission created a second run")
        deadline = time.monotonic() + 420
        while result["status"] in ("QUEUED", "RUNNING") and time.monotonic() < deadline:
            time.sleep(0.75)
            result = request("runs/" + key)
        check(result["status"] == "DONE", f"{key}: {result['status']}")
        report = result["report"]
        rows = report["results"]
        check(not report["incomplete"], f"{key}: {[e.get('error') for e in rows]}")
        check(len(rows) == len(plan["plan"]["units"]), "missing data")
        check(all(e["source"] == "LIVE" and not e["truncated"] for e in rows), "non-live or truncated")
        check(report["checks"] and all(c["matched"] for c in report["checks"]), f"{key}: discrepancy")
        main_results = [e["rows"] for e in rows if e["step"] == "MAIN"]
        check(len(main_results) == 3, "expected three engines")
        print(key, len(rows), "queries,", len(report["checks"]), "checks")
        return main_results

    if args.require_llm:
        check(request("plans")["mode"] == "LLM", "model gateway disabled")
    first = request("plans", {"prompt": "核对三个库 2000 到 2010 年每年的剧情类作品数量"})
    expected = [[year, count] for year, count in enumerate([34,36,33,31,29,24,40,26,40,30,33], 2000)]
    check(all(rows == expected for rows in run(first)), "unexpected annual counts")
    detail = request("plans", {"prompt": "只看 2008 年作品 ID 明细", "parentId": first["id"]})
    check(all(len(rows) == 40 for rows in run(detail)), "unexpected ID count")
    check(request("plans/" + first["id"])["plan"] == first["plan"], "parent plan mutated")
    review = request("plans", {"prompt": "比较三库 2010 年每月的电影评论数、平均评分与评分总和"})
    check(review["plan"]["units"][0]["columns"] == ["year", "month", "review_count", "avg_rating", "rating_sum"],
          "unexpected review projection")
    for rows in run(review):
        check(len(rows) == 12 and sum(r[2] for r in rows) == 5169, "unexpected review counts")
    print("movie-dw live smoke passed")


if __name__ == "__main__":
    main()
