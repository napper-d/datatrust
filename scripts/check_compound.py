"""Exercise multi-question planning and follow-ups on the live movie-dw dataset."""
import argparse
import time

from check_assistant import agent_api
from check_agent import check


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://127.0.0.1:15173")
    api = agent_api(parser.parse_args().base)

    def ask(prompt, **context):
        body = dict(prompt=prompt, autoExecute=True)
        reply = api("messages/stream", {**body, **context})
        print(prompt, reply["action"], reply["text"][:160], flush=True)
        return reply

    def run_all(reply, count):
        parts = reply.get("parts") or [reply.get("revision")]
        check(reply["execute"] and len(parts) == count and all(parts), "wrong number of executable plans")
        runs = [api("plans/" + p["id"] + "/runs", {}) for p in parts]
        for i, run in enumerate(runs):
            deadline = time.monotonic() + 180
            while run["status"] in ("QUEUED", "RUNNING") and time.monotonic() < deadline:
                time.sleep(.5)
                run = api("runs/" + run["id"])
            runs[i] = run
            print(run["id"], run["status"], run.get("answer"), flush=True)
            check(run["status"] == "DONE" and not run["answer"]["attention"], "failed or incomplete")
            results = [r for r in run["report"]["results"] if r["step"] == "MAIN"]
            check({r["engine"] for r in results if r["source"] == "LIVE"} == {"POSTGRES", "HIVE", "NEO4J"},
                  "missing live engine")
        return runs

    def verify(average, longest):
        check("96.74" in average["answer"]["text"], "wrong average")
        check(all(value in longest["answer"]["text"] for value in ["Hitler", "442"]), "wrong longest film")

    original = "电影的评论时长是多少，以及哪部电影时长最多"
    reply = ask(original)
    check(reply["action"] in ("CHAT", "CLARIFY") and not reply["execute"], "ambiguous request executed")
    clarified = ask("对，是平均片长，两个问题都查。", recent=[dict(prompt=original, answer=reply["text"][:800])])
    verify(*run_all(clarified, 2))
    combined = ask("电影的平均时长是多少，以及哪部电影时长最多")
    verify(*run_all(combined, 2))
    average, = run_all(ask("电影的平均片长是多少分钟？"), 1)
    follow = ask("那哪一部最长？", parentId=average["planId"], runId=average["id"])
    longest, = run_all(follow, 1)
    verify(average, longest)
    preview = ask("只生成语句，不要执行。统计电影总数，再列出时长最长的前三部电影。")
    check(not preview["execute"] and len(preview.get("parts", [])) == 2, "incorrect preview")
    print("OK")


if __name__ == "__main__":
    main()
