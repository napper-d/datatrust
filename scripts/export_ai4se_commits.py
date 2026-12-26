#!/usr/bin/env python3
"""把仓库里每个 commit 的 `git show` 输出保存到 docs/ai4se/commits/。

Assignment B 要求：源码文件夹里要包含 AI4SE 的 Markdown 日志，以及每个被引用 commit 的改动
（例如保存下来的 git show 输出）。本脚本在 DataTrust 仓库根目录运行：

    python scripts/export_ai4se_commits.py

生成：
    docs/ai4se/commits/<7位短哈希>.txt   每个 commit 一份完整 git show（含 stat 与 patch）
    docs/ai4se/commits/INDEX.md          提交清单、日期、主题，以及被哪份 AI4SE 日志引用

合并提交使用 `git show -m --first-parent`，展示相对第一父提交带进来的改动。
交付前重新运行一次即可把新提交补进来（脚本会清掉旧的 .txt 再生成）。
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
AI4SE = ROOT / "docs" / "ai4se"
OUT = AI4SE / "commits"
HASH_RE = re.compile(r"\b[0-9a-f]{7,40}\b")


def git(*args: str) -> str:
    result = subprocess.run(
        ["git", "-C", str(ROOT), *args],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    if result.returncode != 0:
        sys.stderr.write(result.stderr.decode("utf-8", "replace"))
        raise SystemExit(result.returncode)
    return result.stdout.decode("utf-8", "replace")


def commits() -> list[dict[str, str]]:
    raw = git("log", "--reverse", "--date=short", "--pretty=format:%H%x09%ad%x09%an%x09%s")
    out = []
    for line in raw.splitlines():
        if not line.strip():
            continue
        full, date, author, subject = line.split("\t", 3)
        out.append({"full": full, "short": full[:7], "date": date, "author": author, "subject": subject})
    return out


def cited_by(hashes: set[str]) -> dict[str, list[str]]:
    """扫描 docs/ai4se 下的 Markdown（不含 commits/ 与 inputs/），记录每个 commit 被哪些日志引用。"""
    cited: dict[str, list[str]] = {h: [] for h in hashes}
    for path in sorted(AI4SE.glob("*.md")):
        text = path.read_text(encoding="utf-8", errors="replace")
        for token in sorted(set(HASH_RE.findall(text))):
            for full in hashes:
                if full.startswith(token):
                    if path.name not in cited[full]:
                        cited[full].append(path.name)
    return cited


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.txt"):
        old.unlink()

    items = commits()
    hashes = {c["full"] for c in items}
    refs = cited_by(hashes)
    # 只导出被 docs/ai4se/*.md 实际引用的提交，避免把仅改存档/无关提交也卷进来。
    items = [c for c in items if refs[c["full"]]]
    total = 0
    for c in items:
        # 排除存档目录本身：否则后续存档提交会把上一版存档文件再次打进 patch，
        # 造成体积指数级膨胀。--encoding=UTF-8 同时避免提交信息里的中文变成 U+FFFD。
        body = git(
            "-c",
            "i18n.logOutputEncoding=UTF-8",
            "show",
            "--encoding=UTF-8",
            "-m",
            "--first-parent",
            "--no-color",
            "--format=fuller",
            "--stat",
            "--patch",
            c["full"],
            "--",
            ".",
            ":(exclude)docs/ai4se/commits",
        )
        if not body.strip():
            # 仅改动存档目录的提交（如刷新 INDEX 的存档提交）在排除路径后没有 diff，
            # 退回为只导出提交头与说明，避免出现 0 字节的存档文件。
            body = (
                git("-c", "i18n.logOutputEncoding=UTF-8", "show", "-s",
                    "--encoding=UTF-8", "--format=fuller", c["full"])
                + "（该提交仅改动 docs/ai4se/commits 存档目录，按脚本约定不重复导出 diff。）\n"
            )
        target = OUT / f"{c['short']}.txt"
        target.write_text(body, encoding="utf-8", newline="\n")
        total += len(body)

    lines = [
        "# 被引用 commit 的 `git show` 存档",
        "",
        "> 由 `scripts/export_ai4se_commits.py` 生成，请勿手改；交付前重新运行即可刷新。",
        f"> 覆盖范围：被 `docs/ai4se/*.md` 引用的 {len(items)} 个 commit（截至生成时）。",
        "> 每个文件是对应 commit 的 `git show --format=fuller --stat --patch` 输出（已排除 `docs/ai4se/commits` 自身）；",
        "> 合并提交使用 `-m --first-parent`，展示相对第一父提交带进来的改动。",
        "",
        "| Commit | 日期 | 主题 | 被引用于 |",
        "|---|---|---|---|",
    ]
    for c in items:
        subject = c["subject"].replace("|", "\\|")
        refs_text = "、".join(refs[c["full"]]) or "—"
        lines.append(f"| [`{c['short']}`]({c['short']}.txt) | {c['date']} | {subject} | {refs_text} |")
    lines.append("")
    (OUT / "INDEX.md").write_text("\n".join(lines), encoding="utf-8", newline="\n")

    print(f"exported {len(items)} commits ({total / 1024:.0f} KiB) -> {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
