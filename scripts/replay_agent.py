"""Replay named local test plans with no model calls. Nonzero exit on missing or failed checks."""
import argparse
import json
from pathlib import Path
import sys
import time
from urllib.request import Request, urlopen
from uuid import UUID, uuid4


def validate(plan, run):
    if run["status"] != "DONE":
        return False
    report = run["report"]
    units = plan["units"]
    rows = report.get("results", [])
    if report.get("incomplete", True) or len(rows) != len(units) or report.get("repairs"):
        return False
    if any(r.get("error") or r.get("truncated") or r.get("source") != "LIVE" or not r["rows"] for r in rows):
        return False
    checks = report.get("checks", [])
    assertions = report.get("assertions", [])
    expected = 0
    for step in ("MAIN", "TOTAL"):
        count = sum(u["step"] == step for u in units)
        expected += count * (count - 1) // 2
        if step == "TOTAL":
            expected += count
    tests = ((plan.get("nativeSpec") or {}).get("audit") or {}).get("tests", [])
    return (bool(checks or assertions) and len(checks) == expected and all(c["matched"] for c in checks)
            and len(assertions) == len(tests)*len(units) and all(a["status"] == "PASS" for a in assertions))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://127.0.0.1:15173")
    parser.add_argument("--evidence", type=Path)
    parser.add_argument("plans", nargs="+", type=UUID)
    args = parser.parse_args()

    def request(path, submit=False):
        url = args.base.rstrip("/") + "/api/agent/" + path
        req = Request(url, b"{}" if submit else None, {"Idempotency-Key": str(uuid4())} if submit else {})
        with urlopen(req, timeout=60) as response:
            return json.load(response)

    failures = 0
    for plan_id in args.plans:
        try:
            revision = request(f"plans/{plan_id}")
            if not revision.get("savedName"):
                raise ValueError("plan must be named before CI replay")
            run = request(f"plans/{plan_id}/runs?adaptive=false", True)
            deadline = time.monotonic() + 420
            while run["status"] in ("QUEUED", "RUNNING") and time.monotonic() < deadline:
                time.sleep(0.75)
                run = request("runs/" + run["id"])
            if args.evidence:
                args.evidence.mkdir(parents=True, exist_ok=True)
                (args.evidence / (run["id"] + ".json")).write_text(
                    json.dumps(dict(revision=revision, run=run), ensure_ascii=False, indent=2), encoding="utf8")
            passed = validate(revision["plan"], run)
            print("PASS" if passed else "FAIL", plan_id, run["id"], run["report"].get("verdict", run["status"]))
            failures += int(not passed)
        except (OSError, ValueError, KeyError) as error:
            print("ERROR", plan_id, error, file=sys.stderr)
            failures += 1
    return int(failures > 0)


if __name__ == "__main__":
    sys.exit(main())
