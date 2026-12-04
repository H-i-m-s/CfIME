#!/usr/bin/env python3
"""生成标签的全拼表：app/src/main/assets/expression/label_pinyin.tsv

表情搜索按拼音找人时，标签的全拼串原先是一个字一个字取拼音。逐字取不知道词在哪儿断，
多音字就按最常见的那个读音走：「银行」的「行」拿到 xing，打 yinhang 反而搜不到。

这里改用 pypinyin（0.55.0）整条转写。它自带词组库（47111 条）和分词，按词取音：

    银行        → yin hang        → yinhang
    长大        → zhang da        → zhangda
    国际复兴开发银行 → guo ji fu xing kai fa yin hang → guojifuxingkaifayinhang

输出格式：一行一条，标签、制表符、连写的全拼（音节直接连写、不带空格、不带声调、小写）。

    快乐\tkuaile

全量写：去重后的每个标签都写，不筛。转写完之后一个 a-z 都不剩的标签（「100」「？」这类
纯数字、纯标点）没法写，跳过，运行时自己逐字兜底。

依赖：pypinyin 0.55.0。换版本产物会变（词库、分词都会动），所以版本号记在这里和 README，
重跑前先确认版本，diff 出来才说得清是数据变了还是库变了。
"""

from __future__ import annotations

import argparse
import sys
from collections import Counter
from pathlib import Path

# 产物可追溯：换版本重跑会改变输出，这个数字要跟着 README 一起改。
PYPINYIN_VERSION = "0.55.0"


def read_labels(paths: list[Path]) -> list[str]:
    """两份标签表里出现过的标签，去重、保序（表情表在前，表内照文件顺序）。"""
    seen: set[str] = set()
    labels: list[str] = []
    for path in paths:
        for line in path.read_text(encoding="utf-8").splitlines():
            cells = line.split("\t")
            # 第一列为空的行（空行、只剩标签的行）不是条目，和 Kotlin 那边一样跳过
            if not cells or not cells[0].strip():
                continue
            for cell in cells[1:]:
                label = cell.strip()
                if label and label not in seen:
                    seen.add(label)
                    labels.append(label)
    return labels


def to_pinyin(label: str) -> str:
    """整条标签转成全拼：音节连写、小写、只留 a-z。"""
    from pypinyin import Style, lazy_pinyin

    syllables = lazy_pinyin(label, style=Style.NORMAL, errors="default")
    return "".join(ch for ch in "".join(syllables).lower() if "a" <= ch <= "z")


def build(labels: list[str]) -> tuple[list[tuple[str, str]], Counter[str]]:
    rows: list[tuple[str, str]] = []
    stats: Counter[str] = Counter()
    for label in labels:
        stats["labels"] += 1
        pinyin = to_pinyin(label)
        if not pinyin:
            stats["skipped"] += 1
            continue
        stats["syllables"] += len(pinyin)
        rows.append((label, pinyin))
    # 按标签码位排序，产物稳定：同样的输入跑两次字节一致
    rows.sort(key=lambda row: [ord(ch) for ch in row[0]])
    return rows, stats


def main() -> int:
    root = Path(__file__).resolve().parent
    repo = root.parent.parent
    assets = repo / "app/src/main/assets"
    parser = argparse.ArgumentParser(description="生成表情标签的全拼表")
    parser.add_argument("--emoji", type=Path, default=assets / "expression" / "emoji_labels.tsv")
    parser.add_argument("--kaomoji", type=Path, default=assets / "expression" / "kaomoji_labels.tsv")
    parser.add_argument("--out", type=Path, default=assets / "expression" / "label_pinyin.tsv")
    args = parser.parse_args()

    for path in (args.emoji, args.kaomoji):
        if not path.exists():
            print(f"缺少数据源：{path}", file=sys.stderr)
            return 1

    try:
        import pypinyin
    except ImportError:
        print("没装 pypinyin，先 conda run -n Agent pip install pypinyin==0.55.0", file=sys.stderr)
        return 1
    if pypinyin.__version__ != PYPINYIN_VERSION:
        print(f"pypinyin 版本是 {pypinyin.__version__}，脚本按 {PYPINYIN_VERSION} 写的；"
              f"换版本产物会变，确认要换就把脚本头和 README 里的版本号一起改掉",
              file=sys.stderr)
        return 1

    labels = read_labels([args.emoji, args.kaomoji])
    rows, stats = build(labels)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("w", encoding="utf-8", newline="\n") as handle:
        for label, pinyin in rows:
            handle.write(label)
            handle.write("\t")
            handle.write(pinyin)
            handle.write("\n")

    print(f"pypinyin      {pypinyin.__version__}")
    print(f"处理标签      {stats['labels']}")
    print(f"写出          {len(rows)} 条")
    print(f"跳过          {stats['skipped']} 条（转写完没有 a-z，纯数字或纯标点）")
    print(f"全拼总长      {stats['syllables']} 字节，平均每标签 "
          f"{stats['syllables'] / max(len(rows), 1):.1f}")
    print(f"写出 {args.out}（{args.out.stat().st_size} 字节）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
