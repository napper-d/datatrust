"""Live checks for autonomous analysis with the standard movie-dw sample."""
import argparse
from check_agent import check
from check_assistant import agent_api


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://127.0.0.1:15173")
    api = agent_api(parser.parse_args().base, lambda step: print(step, flush=True))

    def ask(prompt, mode="AUTO", execute=True):
        result = api("messages/stream", dict(prompt=prompt, analysisMode=mode, autoExecute=execute))
        print(prompt, result["action"], result["text"], flush=True)
        return result

    def verified(reply, count):
        check(reply["action"] == "ANALYSIS" and not reply["execute"], "unexpected re-submission")
        evidence = reply["evidence"]
        check(len(evidence) == count, "unexpected number of executions")
        for item in evidence:
            run = item["run"]
            check(run["status"] == "DONE" and not run["answer"]["attention"], "incomplete evidence")
            check(api("plans/" + item["revision"]["id"] + "/runs") == [run["id"]], "duplicate run")
        return evidence

    result = ask("在 2000 到 2010 年（含）中先找出作品数最多的年份，按作品编号去重，并列取较早的年份。再查这个年份中有多少部电影（IMDb 类型 movie），计算电影占该年作品总数的百分比。")
    first, second = verified(result, 2)
    for item in (first, second):
        check({r["engine"] for r in item["run"]["report"]["results"] if r["source"] == "LIVE"}
              == {"POSTGRES", "HIVE", "NEO4J"}, "missing live engines")
    check(second["revision"]["plan"]["input"]["runId"] == first["run"]["id"], "wrong evidence reference")
    check(all("2006" in u["body"] for u in second["revision"]["plan"]["units"]), "unbound filter")
    check(all(s in result["text"] for s in ("2006", "96", "68", "70.83")), "wrong answer")

    result = ask("仅查询 PostgreSQL，先统计所有电影数量，然后统计 2000 年的电影数量，最后计算后者占前者的百分比。", "DEEP")
    parts = verified(result, 2)
    check(all(not p["revision"]["plan"].get("input") for p in parts), "unnecessary dependency")
    check(any("2000" in p["revision"]["plan"]["units"][0]["body"] for p in parts), "fixed year lost")
    check("4056" in result["text"] and "47" in result["text"] and "1.16%" in result["text"], "missing percentage")

    result = ask("仅查 PostgreSQL，统计电影数量。只有数量超过 9000 部才继续查最长的电影，否则直接告诉我数量没有超过阈值。", "DEEP")
    verified(result, 1)
    check("4056" in result["text"], "no count")
    for enabled in (True, False):
        result = ask("只生成语句，不执行。统计电影总数。", "DEEP", enabled)
        check(not result.get("execute") and not result.get("evidence"), "executed a preview")
    print("OK")


if __name__ == "__main__":
    main()
