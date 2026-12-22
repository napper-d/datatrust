"""Live DeepSeek routing smoke test against the standard local movie-dw sample."""
import argparse
import json
from pathlib import Path
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4

from check_agent import check


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://127.0.0.1:15173")
    parser.add_argument("--evidence", type=Path)
    parser.add_argument("--stream", action="store_true")
    args = parser.parse_args()
    trace = []

    def api(path, data=None):
        started = time.monotonic()
        body = json.dumps(data).encode() if data is not None else None
        headers = {"Content-Type": "application/json", "Idempotency-Key": str(uuid4())}
        try:
            with urlopen(Request(args.base.rstrip("/") + "/api/agent/" + path, body, headers), timeout=240) as response:
                if not path.endswith("/stream"):
                    return json.load(response)
                steps, fragments = [], []
                first = None
                for line in response:
                    event = json.loads(line)
                    kind, value = event["type"], event["data"]
                    if first is None:
                        first = time.monotonic() - started
                        check(kind == "step", "expected progress before content")
                    if kind == "step":
                        steps.append(value)
                    elif kind == "delta":
                        fragments.append(value)
                    elif kind == "reply":
                        if value["action"] in ("CHAT", "SCHEMA", "EXPLAIN"):
                            check(len(fragments) > 1 and "".join(fragments).strip() == value["text"], "stream mismatch")
                        print(f"{first:.2f}s -> {time.monotonic()-started:.2f}s", len(fragments), steps, flush=True)
                        return value
                    else:
                        raise RuntimeError(value)
                raise RuntimeError("Incomplete stream")
        except HTTPError as error:
            raise RuntimeError(json.load(error).get("message")) from error

    def ask(prompt, expected, auto=True, **context):
        reply = api("messages/stream" if args.stream else "messages", dict(prompt=prompt, autoExecute=auto, **context))
        print(reply["action"], prompt, reply["text"][:90].replace("\n", " "), flush=True)
        trace.append(dict(prompt=prompt, reply=reply))
        if args.evidence:
            args.evidence.parent.mkdir(parents=True, exist_ok=True)
            args.evidence.write_text(json.dumps(trace, ensure_ascii=False, indent=2), encoding="utf8")
        check(reply["action"] == expected, f"expected {expected} got {reply['action']}")
        if expected not in ("RUN", "SAVE", "STATEMENTS", "CLARIFY"):
            usage = reply["usage"]
            check(usage["model"].lower().startswith("deepseek") and usage["completionTokens"] > 0, "missing usage")
        if expected != "PLAN":
            check(not reply.get("execute") and not reply.get("revision"), "unexpected query")
        return reply

    first = ask("你能做哪些测试？", "CHAT")
    recent = [dict(prompt="你能做哪些测试？", answer=first["text"][:800])]
    schema = ask("PostgreSQL 中有哪些表？哪些表与 entity 直接关联？", "SCHEMA", recent=recent)
    check(set(schema["schemas"]) == {"POSTGRES"}, "wrong engine scope")
    check("entity" in schema["schemas"]["POSTGRES"]["fields"], "no entity metadata")
    plan = ask("请在三库按作品年份核对 2000 到 2010 年（含）每年不同 entity_id 的作品数，"
               "输出 work_year 和 work_count，按年份升序。额外验证各年合计等于全段单独去重查询的总数。", "PLAN")
    check(plan["execute"], "not scheduled")
    revision = plan["revision"]
    pid = revision["id"]
    check(revision["plan"]["nativeSpec"]["audit"]["decision"] == "APPROVE", "missing audit")
    run = api(f"plans/{pid}/runs", {})
    deadline = time.monotonic()+180
    while run["status"] in ("QUEUED", "RUNNING") and time.monotonic() < deadline:
        time.sleep(0.7)
        run = api("runs/" + run["id"])
    check(run["status"] == "DONE", run["id"])
    report = run["report"]
    check(not report["incomplete"] and len(report["checks"]) == 3 and all(c["matched"] for c in report["checks"]),
          "expected three matching comparisons")
    check({r["engine"] for r in report["results"]} == {"POSTGRES", "HIVE", "NEO4J"}, "wrong engines")
    for result in report["results"]:
        check(result["source"] == "LIVE" and not result["truncated"] and len(result["rows"]) == 11, "not live")
        check(sum(r[1] for r in result["rows"]) == 852, "sample count")
    check(len(report["totals"]) == 3 and all(a["status"] == "PASS" for a in report["assertions"]), "bad assertions")
    context = dict(parentId=pid, runId=run["id"])
    before = api("plans")["plans"]
    intro = ask("请你介绍一下你自己", "CHAT", **context)
    check("DataTrust" in intro["text"], "missing assistant identity")
    explanation = ask("为什么刚才的结果是 852？", "EXPLAIN", **context)
    check("852" in explanation["text"], "missing count")
    ask("你觉得这个测试有什么不足？", "EXPLAIN", **context)
    ask("查看查询语句", "STATEMENTS", **context)
    ask("重新执行", "RUN", **context)
    check(ask("保存为 年度核对", "SAVE", **context)["name"] == "年度核对", "bad name")
    check(before == api("plans")["plans"] and api("runs/"+run["id"]) == run, "history changed")
    preview = ask("年份改为 2005 到 2008 年，只生成语句不要执行。", "PLAN", **context)
    check(preview["revision"]["parentId"] == pid and not preview["execute"], "preview changed context")
    check(not api("plans/" + preview["revision"]["id"] + "/runs"), "preview created a run")
    print("OK", run["id"], len(trace), "turns")


if __name__ == "__main__":
    main()
