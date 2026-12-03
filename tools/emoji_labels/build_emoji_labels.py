#!/usr/bin/env python3
"""生成表情搜索用的标签表：app/src/main/assets/expression/emoji_labels.tsv

数据来源（都在 sources/ 下，进仓库，重跑不用联网）：

* cldr-zh-annotations.xml —— Unicode 官方中文标注（CLDR common/annotations/zh.xml）。
  每个表情一条「名字」，一条到多条「关键词」。许可 Unicode License v3。
* rime-ice-emoji.txt —— 雾凇拼音的 emoji 别名表，格式是「词<TAB>词本身 若干表情」。
  方向是词找表情，这里反过来读，当口语别名用。许可 MIT。

输出格式：一行一个表情，第一列是要上屏的字符，后面是标签，全用制表符分隔。

    放声大哭\t😭\t大哭\t哭\t眼泪

几个要注意的地方：

* CLDR 的码位去掉了 FE0F（文件头有说明）。项目里的表情都带可变选择符，
  所以这里按「非 1F000 段的字符补 FE0F」还原成能上屏的样子，详见 to_display()。
* 肤色修饰符是组件不是表情，丢掉。带肤色、带性别组合的序列保留。
* 归一化键（去 FE0F/FE0E）单独算，用来跟 rime 别名和项目数据对齐。
"""

from __future__ import annotations

import argparse
import re
import sys
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict
from pathlib import Path

VS16 = "\ufe0f"
VS15 = "\ufe0e"
KEYCAP = "\u20e3"
SKIN_TONES = range(0x1F3FB, 0x1F400)


def normalize(text: str) -> str:
    """去掉可变选择符，用来做跨来源的键。"""
    return text.replace(VS16, "").replace(VS15, "")


def is_emoji_sequence(text: str) -> bool:
    """粗判是不是表情：任一字在表情区段，或者带齐键帽组合。"""
    for ch in text:
        cp = ord(ch)
        if cp >= 0x1F000 or 0x2190 <= cp <= 0x2BFF:
            return True
        if cp == KEYCAP:
            return True
    return False


def is_skin_tone_only(text: str) -> bool:
    return len(text) == 1 and ord(text) in SKIN_TONES



def parse_cldr(path: Path) -> tuple[dict[str, str], dict[str, list[str]]]:
    """返回 (名字表, 关键词表)，键都是归一化后的表情。"""
    names: dict[str, str] = {}
    keywords: dict[str, list[str]] = defaultdict(list)
    root = ET.parse(path).getroot()
    for node in root.iter("annotation"):
        cp = node.get("cp")
        if not cp:
            continue
        text = (node.text or "").strip()
        if not text:
            continue
        key = normalize(cp)
        if is_skin_tone_only(key) or not is_emoji_sequence(key):
            continue
        if node.get("type") == "tts":
            names[key] = text
        else:
            for word in text.split("|"):
                word = word.strip()
                if word:
                    keywords[key].append(word)
    return names, keywords


def parse_rime_aliases(path: Path) -> dict[str, list[str]]:
    """「表情 → 口语别名」：别名表方向是词找表情，这里反过来。"""
    aliases: dict[str, list[str]] = defaultdict(list)
    for raw in path.read_text(encoding="utf-8").splitlines():
        if not raw.strip() or "\t" not in raw:
            continue
        word, values = raw.split("\t", 1)
        word = word.strip()
        if not word:
            continue
        for value in values.split(" "):
            value = value.strip()
            if not value:
                continue
            key = normalize(value)
            if not is_emoji_sequence(key) or is_skin_tone_only(key):
                continue
            if word not in aliases[key]:
                aliases[key].append(word)
    return aliases


def parse_extra_aliases(path: Path) -> dict[str, list[str]]:
    """人工补充的别名：一行「词<TAB>表情 表情」，词在前，表情在后。"""
    aliases: dict[str, list[str]] = defaultdict(list)
    if not path.exists():
        return aliases
    for raw in path.read_text(encoding="utf-8").splitlines():
        if not raw.strip() or raw.lstrip().startswith("#") or "\t" not in raw:
            continue
        word, values = raw.split("\t", 1)
        word = word.strip()
        if not word:
            continue
        for value in values.split(" "):
            value = value.strip()
            if not value:
                continue
            key = normalize(value)
            if not is_emoji_sequence(key) or is_skin_tone_only(key):
                continue
            if word not in aliases[key]:
                aliases[key].append(word)
    return aliases


def project_emoji(path: Path) -> set[str]:
    """项目表情目录里已有的字符。既是交叉验证的依据，也是上屏字符的权威形式。"""
    if not path.exists():
        return set()
    text = path.read_text(encoding="utf-8")
    found: set[str] = set()
    for literal in re.findall(r'"([^"\\\n]{1,24})"', text):
        if is_emoji_sequence(normalize(literal)):
            found.add(literal)
    return found


def project_forms(path: Path) -> dict[str, str]:
    """归一化键 → 项目里那个字符。只有项目里存的那个带不带可变选择符是准确的。"""
    forms: dict[str, str] = {}
    for text in project_emoji(path):
        forms.setdefault(normalize(text), text)
    return forms


def build(cldr: Path, rime: Path, extra: Path, emoji_data: Path) -> tuple[list[tuple[str, list[str]]], int]:
    names, keywords = parse_cldr(cldr)
    aliases = parse_rime_aliases(rime)
    extra_aliases = parse_extra_aliases(extra)
    forms = project_forms(emoji_data)

    from_project = 0

    def display(key: str) -> str:
        """上屏字符：项目里有就用项目的，没有就留官方原样（不带可变选择符）。

        官方标注把 FE0F 抹掉了，光看码位分不出要不要补（✨ 默认就是彩色，☺ 不是）。
        项目里存的那份是实际能上屏的样子，所以优先信它；新表情项目还没有，按原样留，
        这些基本都是 1F000 以上、自带彩色呈现的字符。
        """
        nonlocal from_project
        hit = forms.get(key)
        if hit is not None:
            from_project += 1
            return hit
        return key

    rows: list[tuple[str, list[str]]] = []
    for key, name in names.items():
        tags: list[str] = [name]
        seen = {name}
        for word in keywords.get(key, []):
            if word not in seen:
                seen.add(word)
                tags.append(word)
        for word in aliases.get(key, []):
            if word not in seen:
                seen.add(word)
                tags.append(word)
        for word in extra_aliases.get(key, []):
            if word not in seen:
                seen.add(word)
                tags.append(word)
        rows.append((display(key), tags))

    # 别名表里有、官方标注里没有的表情（少见，但别丢），标签就是别名本身。
    known = set(names)
    for key, words in list(aliases.items()) + list(extra_aliases.items()):
        if key in known or is_skin_tone_only(key):
            continue
        known.add(key)
        tags: list[str] = []
        for word in words:
            if word not in tags:
                tags.append(word)
        if tags:
            rows.append((display(key), tags))

    rows.sort(key=lambda row: [ord(ch) for ch in row[0]])
    return rows, from_project


def report(rows: list[tuple[str, list[str]]], emoji_data: Path, from_project: int) -> None:
    total_tags = sum(len(tags) for _, tags in rows)
    tag_to_rows: Counter[str] = Counter()
    for _, tags in rows:
        for tag in set(tags):
            tag_to_rows[tag] += 1

    print(f"表情数        {len(rows)}")
    print(f"标签总数      {total_tags}")
    print(f"平均每表情    {total_tags / max(len(rows), 1):.1f} 个标签")
    print(f"不同标签      {len(tag_to_rows)}")
    print(f"一个标签平均命中 {total_tags / max(len(tag_to_rows), 1):.1f} 个表情")
    shared = [(tag, n) for tag, n in tag_to_rows.most_common(8) if n > 1]
    if shared:
        print("最常见的一对多：" + "、".join(f"{tag}({n})" for tag, n in shared))

    print(f"上屏字符取项目形式的有 {from_project} 个，其余按官方原样")

    project = project_emoji(emoji_data)
    if project:
        ours = {text for text, _ in rows}
        hit = len(project & ours)
        print(f"与项目现有表情交叉：项目 {len(project)} 个，能对上 {hit} 个"
              f"（{hit / len(project) * 100:.0f}%）")
        missing = sorted(project - ours)[:12]
        if missing:
            print("对不上的样例：" + " ".join(missing))


def main() -> int:
    root = Path(__file__).resolve().parent
    repo = root.parent.parent
    parser = argparse.ArgumentParser(description="生成表情搜索标签表")
    parser.add_argument("--cldr", type=Path, default=root / "sources" / "cldr-zh-annotations.xml")
    parser.add_argument("--rime", type=Path, default=root / "sources" / "rime-ice-emoji.txt")
    parser.add_argument("--extra", type=Path, default=root / "sources" / "cyime-extra-aliases.tsv")
    parser.add_argument("--out", type=Path,
                        default=repo / "app/src/main/assets/expression/emoji_labels.tsv")
    parser.add_argument("--emoji-data", type=Path,
                        default=repo / "app/src/main/java/com/kingzcheung/xime/data/EmojiData.kt")
    args = parser.parse_args()

    for path in (args.cldr, args.rime):
        if not path.exists():
            print(f"缺少数据源：{path}", file=sys.stderr)
            return 1

    rows, from_project = build(args.cldr, args.rime, args.extra, args.emoji_data)
    if not rows:
        print("没有生成任何一行，检查数据源格式", file=sys.stderr)
        return 1

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("w", encoding="utf-8", newline="\n") as handle:
        for text, tags in rows:
            handle.write(text)
            for tag in tags:
                handle.write("\t")
                handle.write(tag)
            handle.write("\n")

    report(rows, args.emoji_data, from_project)
    print(f"写出 {args.out}（{args.out.stat().st_size} 字节）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
