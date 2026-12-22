"""极简 YAML 子集解析器（仅标准库）。

用途：让 `scripts/check_pack.py` 等脚本在未安装 PyYAML 的环境里读取 pack 配置。
支持范围（覆盖 `packs/*` 里的 `suite.yaml`、`rules.yaml`、`gate.yaml`、`engines/*.yaml`、
`bootstrap.yaml`）：

- 缩进嵌套的映射与列表（`- key: value` 与后续同缩进条目）
- 行内 flow 映射 `{a: 1, b: [x, y]}` 与 flow 列表 `[a, b]`
- 单引号 / 双引号字符串、整数、小数、布尔、null
- 整行注释与行尾 `#` 注释（引号内与前面无空白的 `#` 保留）

不支持：块标量（`|` / `>`）、锚点/别名、多文档、Tab 缩进。遇到这些会抛出 YamlError。
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Any


class YamlError(ValueError):
    """YAML 语法或超出支持范围。"""


@dataclass(frozen=True)
class _Line:
    indent: int
    content: str
    lineno: int


_INT = re.compile(r"^[-+]?[0-9]+$")
_FLOAT = re.compile(
    r"^[-+]?(?:[0-9]+\.[0-9]*|\.[0-9]+)(?:[eE][-+]?[0-9]+)?$|^[-+]?[0-9]+[eE][-+]?[0-9]+$"
)


def load_file(path: Path | str) -> Any:
    return load(Path(path).read_text(encoding="utf-8"))


def load(text: str) -> Any:
    lines = _tokenize(text)
    if not lines:
        return None
    value, index = _parse_node(lines, 0, lines[0].indent)
    if index != len(lines):
        line = lines[index]
        raise YamlError(f"第 {line.lineno} 行缩进无法归属：{line.content}")
    return value


# ---------------------------------------------------------------------------
# 词法：去注释、去空行、记录缩进
# ---------------------------------------------------------------------------


def _strip_comment(raw: str) -> str:
    out: list[str] = []
    quote: str | None = None
    i = 0
    while i < len(raw):
        ch = raw[i]
        if quote == "'":
            out.append(ch)
            if ch == "'":
                if i + 1 < len(raw) and raw[i + 1] == "'":
                    out.append("'")
                    i += 2
                    continue
                quote = None
        elif quote == '"':
            out.append(ch)
            if ch == '"':
                backslashes = 0
                j = i - 1
                while j >= 0 and raw[j] == "\\":
                    backslashes += 1
                    j -= 1
                if backslashes % 2 == 0:
                    quote = None
        else:
            if ch in ("'", '"'):
                quote = ch
                out.append(ch)
            elif ch == "#" and (i == 0 or raw[i - 1] in " \t"):
                break
            else:
                out.append(ch)
        i += 1
    return "".join(out).rstrip()


def _tokenize(text: str) -> list[_Line]:
    lines: list[_Line] = []
    normalized = text.replace("\r\n", "\n").replace("\r", "\n")
    for lineno, raw in enumerate(normalized.split("\n"), 1):
        leading = raw[: len(raw) - len(raw.lstrip(" \t"))]
        if "\t" in leading:
            raise YamlError(f"第 {lineno} 行使用了 Tab 缩进")
        stripped = _strip_comment(raw)
        if not stripped.strip():
            continue
        if stripped.strip() in ("---", "..."):
            continue
        indent = len(stripped) - len(stripped.lstrip(" "))
        lines.append(_Line(indent, stripped.strip(), lineno))
    return lines


# ---------------------------------------------------------------------------
# 语法：块映射 / 块列表
# ---------------------------------------------------------------------------


def _is_sequence(line: _Line) -> bool:
    return line.content == "-" or line.content.startswith("- ")


def _parse_node(lines: list[_Line], index: int, indent: int) -> tuple[Any, int]:
    if _is_sequence(lines[index]):
        return _parse_sequence(lines, index, indent)
    return _parse_mapping(lines, index, indent)


def _parse_mapping(
    lines: list[_Line], index: int, indent: int
) -> tuple[dict[str, Any], int]:
    mapping: dict[str, Any] = {}
    while index < len(lines):
        line = lines[index]
        if line.indent < indent:
            break
        if line.indent > indent:
            raise YamlError(f"第 {line.lineno} 行缩进过深：{line.content}")
        if _is_sequence(line):
            break
        if _split_key_value(line.content) is None:
            raise YamlError(f"第 {line.lineno} 行应为 key: value，实际为 {line.content!r}")
        key, value, index = _parse_entry(lines, index, indent, line.content)
        mapping[key] = value
    return mapping, index


def _parse_entry(
    lines: list[_Line], index: int, indent: int, content: str
) -> tuple[str, Any, int]:
    line = lines[index]
    split = _split_key_value(content)
    if split is None:
        raise YamlError(f"第 {line.lineno} 行应为 key: value，实际为 {content!r}")
    key_raw, value_raw = split
    key = _parse_key(key_raw, line.lineno)
    index += 1
    if value_raw == "":
        if index < len(lines) and lines[index].indent > indent:
            value, index = _parse_node(lines, index, lines[index].indent)
        else:
            value = None
    else:
        value = _parse_inline(value_raw, line.lineno)
        if index < len(lines) and lines[index].indent > indent:
            raise YamlError(
                f"第 {lines[index].lineno} 行存在无法归属的缩进：{lines[index].content}"
            )
    return key, value, index


def _parse_sequence(
    lines: list[_Line], index: int, indent: int
) -> tuple[list[Any], int]:
    items: list[Any] = []
    while index < len(lines):
        line = lines[index]
        if line.indent != indent or not _is_sequence(line):
            break
        content = line.content
        rest = content[1:].strip()
        if not rest:
            index += 1
            if index < len(lines) and lines[index].indent > indent:
                value, index = _parse_node(lines, index, lines[index].indent)
            else:
                value = None
            items.append(value)
            continue
        # 列表项内容（"- " 之后）的列位置，后续同缩进的条目属于同一个映射。
        item_indent = indent + len(content) - len(content[1:].lstrip(" "))
        if _split_key_value(rest) is not None:
            mapping: dict[str, Any] = {}
            key, value, index = _parse_entry(lines, index, item_indent, rest)
            mapping[key] = value
            while (
                index < len(lines)
                and lines[index].indent == item_indent
                and not _is_sequence(lines[index])
            ):
                key, value, index = _parse_entry(
                    lines, index, item_indent, lines[index].content
                )
                mapping[key] = value
            if index < len(lines) and lines[index].indent > item_indent:
                raise YamlError(
                    f"第 {lines[index].lineno} 行缩进无法归属：{lines[index].content}"
                )
            items.append(mapping)
        else:
            value = _parse_inline(rest, line.lineno)
            index += 1
            if index < len(lines) and lines[index].indent > indent:
                raise YamlError(
                    f"第 {lines[index].lineno} 行缩进无法归属：{lines[index].content}"
                )
            items.append(value)
    return items, index


# ---------------------------------------------------------------------------
# 行内：flow 映射 / flow 列表 / 标量
# ---------------------------------------------------------------------------


def _split_key_value(content: str) -> tuple[str, str] | None:
    quote: str | None = None
    depth = 0
    i = 0
    while i < len(content):
        ch = content[i]
        if quote == "'":
            if ch == "'":
                if i + 1 < len(content) and content[i + 1] == "'":
                    i += 2
                    continue
                quote = None
        elif quote == '"':
            if ch == '"':
                backslashes = 0
                j = i - 1
                while j >= 0 and content[j] == "\\":
                    backslashes += 1
                    j -= 1
                if backslashes % 2 == 0:
                    quote = None
        else:
            if ch in ("'", '"'):
                quote = ch
            elif ch in "{[(":
                depth += 1
            elif ch in "}])":
                depth -= 1
            elif ch == ":" and depth == 0:
                if i + 1 == len(content) or content[i + 1] in " \t":
                    key = content[:i].strip()
                    if not key:
                        return None
                    return key, content[i + 1 :].strip()
        i += 1
    return None


def _parse_inline(raw: str, lineno: int) -> Any:
    value = raw.strip()
    if not value:
        return None
    if value[0] in "|>":
        raise YamlError(f"第 {lineno} 行使用了不支持的块标量：{value!r}")
    if value[0] == "{":
        if not value.endswith("}"):
            raise YamlError(f"第 {lineno} 行 flow 映射缺少右花括号：{value!r}")
        inner = value[1:-1].strip()
        if not inner:
            return {}
        result: dict[str, Any] = {}
        for part in _split_flow(inner, lineno):
            split = _split_key_value(part)
            if split is None:
                raise YamlError(f"第 {lineno} 行 flow 映射条目缺少冒号：{part!r}")
            key = _parse_key(split[0], lineno)
            result[key] = _parse_inline(split[1], lineno) if split[1] else None
        return result
    if value[0] == "[":
        if not value.endswith("]"):
            raise YamlError(f"第 {lineno} 行 flow 列表缺少右方括号：{value!r}")
        inner = value[1:-1].strip()
        if not inner:
            return []
        return [_parse_inline(part, lineno) for part in _split_flow(inner, lineno)]
    return _parse_scalar(value)


def _split_flow(inner: str, lineno: int) -> list[str]:
    parts: list[str] = []
    start = 0
    depth = 0
    quote: str | None = None
    i = 0
    while i < len(inner):
        ch = inner[i]
        if quote == "'":
            if ch == "'":
                if i + 1 < len(inner) and inner[i + 1] == "'":
                    i += 2
                    continue
                quote = None
        elif quote == '"':
            if ch == '"':
                backslashes = 0
                j = i - 1
                while j >= 0 and inner[j] == "\\":
                    backslashes += 1
                    j -= 1
                if backslashes % 2 == 0:
                    quote = None
        else:
            if ch in ("'", '"'):
                quote = ch
            elif ch in "{[(":
                depth += 1
            elif ch in "}])":
                depth -= 1
                if depth < 0:
                    raise YamlError(f"第 {lineno} 行括号不匹配：{inner!r}")
            elif ch == "," and depth == 0:
                parts.append(inner[start:i].strip())
                start = i + 1
        i += 1
    if quote is not None or depth != 0:
        raise YamlError(f"第 {lineno} 行 flow 结构未闭合：{inner!r}")
    tail = inner[start:].strip()
    if tail:
        parts.append(tail)
    return parts


def _parse_key(raw: str, lineno: int) -> str:
    key = raw.strip()
    if len(key) >= 2 and key[0] == key[-1] and key[0] in ("'", '"'):
        parsed = _parse_scalar(key)
        return str(parsed)
    if not key:
        raise YamlError(f"第 {lineno} 行存在空 key")
    return key


def _parse_scalar(raw: str) -> Any:
    value = raw.strip()
    if len(value) >= 2 and value[0] == "'" and value[-1] == "'":
        return value[1:-1].replace("''", "'")
    if len(value) >= 2 and value[0] == '"' and value[-1] == '"':
        try:
            return json.loads(value)
        except json.JSONDecodeError:
            return value[1:-1]
    lowered = value.lower()
    if lowered in ("null", "~"):
        return None
    if lowered == "true":
        return True
    if lowered == "false":
        return False
    if _INT.match(value):
        return int(value)
    if _FLOAT.match(value):
        return float(value)
    return value
