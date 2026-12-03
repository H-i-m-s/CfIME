#!/usr/bin/env python3
"""生成颜文字搜索用的标签表：app/src/main/assets/expression/kaomoji_labels.tsv

颜文字没有名字，能当标签用的只有它所属的分类。所以这张表是按分类展开的：
一个颜文字一行，标签是分类名加上这份分类的同义词。

    哭泣\t(´；ω；`)\t哭\t泪\t伤心\t难过\t泪目

分类和颜文字从 KaomojiData.kt 里读，同义词表在 sources/kaomoji-category-aliases.tsv。
改颜文字或加分类之后重跑一次，产物跟着变。
"""

from __future__ import annotations

import argparse
import re
import sys
from collections import defaultdict
from pathlib import Path

# Kotlin 里的分类构造：KaomojiCategory("名字", listOf("…", "…"))。
# data class 的定义不匹配，因为那里括号后面不是引号。
CATEGORY = re.compile(r'KaomojiCategory\("')
LITERAL = re.compile(r'"((?:[^"\\]|\\.)*)"')


def unescape(text: str) -> str:
    """Kotlin 字符串字面量的转义还原：\\" \\\\ \\n \\t \\uXXXX。"""
    out: list[str] = []
    index = 0
    while index < len(text):
        ch = text[index]
        if ch != "\\" or index + 1 >= len(text):
            out.append(ch)
            index += 1
            continue
        nxt = text[index + 1]
        if nxt == "u" and index + 5 < len(text):
            out.append(chr(int(text[index + 2:index + 6], 16)))
            index += 6
            continue
        out.append({"n": "\n", "t": "\t", "r": "\r", "\\": "\\", '"': '"', "'": "'"}.get(nxt, nxt))
        index += 2
    return "".join(out)


def parse_kaomoji(source: Path) -> list[tuple[str, list[str]]]:
    """返回 [(分类名, [颜文字…])]，保持源码里的顺序。"""
    text = source.read_text(encoding="utf-8")
    starts = [match.start() for match in CATEGORY.finditer(text)]
    categories: list[tuple[str, list[str]]] = []
    for index, start in enumerate(starts):
        end = starts[index + 1] if index + 1 < len(starts) else len(text)
        literals = [unescape(match.group(1)) for match in LITERAL.finditer(text[start:end])]
        if not literals:
            continue
        name, faces = literals[0], literals[1:]
        faces = [face for face in faces if face.strip()]
        if name and faces:
            categories.append((name, faces))
    return categories


def parse_category_aliases(path: Path) -> dict[str, list[str]]:
    aliases: dict[str, list[str]] = defaultdict(list)
    if not path.exists():
        return aliases
    for raw in path.read_text(encoding="utf-8").splitlines():
        if not raw.strip() or raw.lstrip().startswith("#") or "\t" not in raw:
            continue
        name, values = raw.split("\t", 1)
        name = name.strip()
        if not name:
            continue
        for word in values.split(" "):
            word = word.strip()
            if word and word not in aliases[name]:
                aliases[name].append(word)
    return aliases


def build(source: Path, alias_file: Path) -> tuple[list[tuple[str, list[str]]], list[str]]:
    categories = parse_kaomoji(source)
    aliases = parse_category_aliases(alias_file)

    known = {name for name, _ in categories}
    unknown = [name for name in aliases if name not in known]

    rows: list[tuple[str, list[str]]] = []
    seen: set[str] = set()
    for name, faces in categories:
        tags = [name] + [word for word in aliases.get(name, []) if word != name]
        for face in faces:
            # 同一串颜文字可能同时出现在两个分类里（比如猫脸既在动物也在微笑），
            # 合并到一行，标签取并集，搜哪个分类的词都能出来。
            if face in seen:
                for row in rows:
                    if row[0] == face:
                        for tag in tags:
                            if tag not in row[1]:
                                row[1].append(tag)
                        break
                continue
            seen.add(face)
            rows.append((face, list(tags)))
    return rows, unknown


def main() -> int:
    root = Path(__file__).resolve().parent
    repo = root.parent.parent
    parser = argparse.ArgumentParser(description="生成颜文字搜索标签表")
    parser.add_argument("--source", type=Path,
                        default=repo / "app/src/main/java/com/kingzcheung/xime/data/KaomojiData.kt")
    parser.add_argument("--aliases", type=Path,
                        default=root / "sources" / "kaomoji-category-aliases.tsv")
    parser.add_argument("--out", type=Path,
                        default=repo / "app/src/main/assets/expression/kaomoji_labels.tsv")
    args = parser.parse_args()

    if not args.source.exists():
        print(f"缺少数据源：{args.source}", file=sys.stderr)
        return 1

    rows, unknown = build(args.source, args.aliases)
    if not rows:
        print("没有解析出任何颜文字，检查源文件格式", file=sys.stderr)
        return 1
    if unknown:
        print("这些分类名在 KaomojiData 里不存在，同义词没生效：" + "、".join(unknown), file=sys.stderr)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("w", encoding="utf-8", newline="\n") as handle:
        for face, tags in rows:
            handle.write(face)
            for tag in tags:
                handle.write("\t")
                handle.write(tag)
            handle.write("\n")

    total_tags = sum(len(tags) for _, tags in rows)
    print(f"颜文字数      {len(rows)}")
    print(f"标签总数      {total_tags}")
    print(f"平均每个      {total_tags / max(len(rows), 1):.1f} 个标签")
    print(f"写出 {args.out}（{args.out.stat().st_size} 字节）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
