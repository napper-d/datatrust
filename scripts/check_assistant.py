"""Check user-facing answers against actual movie-dw results, including follow-ups."""
import argparse
import json
import re
import time
from urllib.request import Request, urlopen
from uuid import uuid4
from check_agent import check


def agent_api(base, progress=None):
    def api(path, body=None):
        with urlopen(Request(base + "/api/agent/" + path,
                             json.dumps(body).encode() if body is not None else None,
                             {"Content-Type": "application/json", "Idempotency-Key": str(uuid4())}), timeout=210) as r:
            if not path.endswith("/stream"):
                return json.load(r)
            for line in r:
                event = json.loads(line)
                if progress and event["type"] == "step":
                    progress(event["data"])
                if event["type"] == "error":
                    raise RuntimeError(event["data"])
                if event["type"] == "reply":
                    return event["data"]
            raise RuntimeError("Response incomplete")

    return api


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://127.0.0.1:15173")
    args = parser.parse_args()

    api = agent_api(args.base)

    def ask(prompt, run=None, action="EXPLAIN"):
        body = dict(prompt=prompt, autoExecute=True)
        if run:
            body.update(parentId=run["planId"], runId=run["id"])
        reply = api("messages/stream", body)
        print(prompt, reply["action"], reply["text"][:190], flush=True)
        check(reply["action"] == action, "wrong action")
        if action != "PLAN":
            check(not reply.get("execute") and not reply.get("revision"), "unexpected plan")
        return reply

    def query(prompt, verify=False):
        reply = ask(prompt, action="PLAN")
        check(reply["execute"], "execution disabled")
        run = api("plans/" + reply["revision"]["id"] + "/runs", {})
        deadline = time.monotonic()+180
        while run["status"] in ("QUEUED", "RUNNING") and time.monotonic() < deadline:
            time.sleep(.5)
            run = api("runs/" + run["id"])
        print(run["id"], run.get("answer"), flush=True)
        check(run["status"] == "DONE" and not run["answer"]["attention"], "failed or incomplete")
        check(run["answer"]["verification"] == verify, "wrong presentation")
        return run, run["report"]["results"][0]["rows"]

    run, rows = query("请你帮我看看数据库中有几个电影")
    check(rows == [[4056]] and "4056" in run["answer"]["text"], "count mismatch")
    explanation = ask("解释一下刚才的结果", run)["text"]
    check(explanation.startswith(run["answer"]["text"]) and re.findall(r"\d+", explanation) == ["4056"]
          and not any(k in explanation for k in ("断言", "Golden", "计划口径")), "bad explanation")
    ask("你觉得这个测试有什么不足？", run)
    run, rows = query("仅在 PostgreSQL 查一下，有时长记录的电影平均时长是多少分钟？")
    check(len(rows) == 1 and str(rows[0][0])[:5] in run["answer"]["text"], "average mismatch")
    run, rows = query("按作品年份列出 2000 到 2010 年每年有多少部不同作品，输出 work_year 和 work_count，按年份升序。")
    check(len(rows) == 11, "expected 11 groups")
    before = api("plans/" + run["planId"] + "/runs")
    for prompt, numbers in [("这几年的数量相加是多少？", [852]), ("上面哪年作品最多？", [2006, 96]),
                            ("上面 2001 年有多少部？", [77])]:
        reply = ask(prompt, run)
        check(all(str(n) in reply["text"] for n in numbers), "wrong local calculation")
    check(before == api("plans/" + run["planId"] + "/runs"), "follow-up started a new run")
    run, rows = query("仅在 PostgreSQL 查出 2000 到 2010 年执导不同作品数量最多的前五名导演，显示姓名，作品数和 person_id，同数按人员编号升序。")
    check(len(rows) == 5, "missing ranking")
    reply = ask("第二名是谁？", run)
    check(any(str(c) in reply["text"] for c in rows[1] if isinstance(c, str)), "missing name")
    ask("将我给的数据按从小到大排列并算平均值：5、8、2", run, "CHAT")
    run, rows = query("请在三库核对 2000 到 2010 年的作品总数是否一致，按 entity_id 去重。", True)
    check(rows == [[852]] and len(run["report"]["checks"]) == 3, "cross-engine verification")
    print("OK")


if __name__ == "__main__":
    main()
