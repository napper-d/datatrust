#!/usr/bin/env python3
"""兼容入口：等价于 `python scripts/check_pack.py movie-dw`。

通用校验逻辑在 `scripts/check_pack.py`；本文件只保留旧命令，避免已有文档和习惯失效。
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from check_pack import main  # noqa: E402

if __name__ == "__main__":
    raise SystemExit(main(["movie-dw"]))
