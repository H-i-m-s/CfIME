#!/usr/bin/env python3
"""生成候选里跟在中文词后面的表情表：app/data/emoji_candidate_words.tsv

每行「词<TAB>表情1 表情2 ...」，每词最多 4 个表情，按词的码位排序，UTF-8、LF。
数据全部来自仓库内离线文件：

* tools/expression_labels/sources/cyime-extra-aliases.tsv —— 人工精选（第 0 档，保持顺序）。
* app/data/emoji_colloquial_zh.tsv —— 常用口语指定（第 0 档，排人工精选前）。
* tools/expression_labels/sources/cldr-zh-annotations.xml —— 官方 tts 主名（第 1 档）与
  普通关键词（第 3 档），经 build_emoji_labels.parse_cldr 解析。
* tools/expression_labels/sources/rime-ice-emoji.txt —— 雾凇别名（第 2 档，取每行第一个词本身之后的表情）。
* app/data/emoji_frequency_unicode.tsv —— 只用于第 1–3 档内排序（查不到的表情按中性档 8），绝不硬删。
* app/src/main/java/com/kingzcheung/xime/data/EmojiData.kt —— 项目实际使用的表情写法（可变选择符）。

合法性按 app/src/main/jni/librime_jni/emoji_limit.h 的 IsEmoji 镜像校验，保证裸箭头、货币符号、
文字符号和纯肤色修饰符都不会混进候选表。宽标签（合计指向超过 12 个去重表情）整词不收，
人工精选源里的词豁免。去重后的表情里若有国旗，国旗排在所有非国旗表情之前。

正常构建由 app/build-logic/tasks-chinese.gradle.kts 在来源或脚本变化时自动重跑本脚本；也可手动运行：
conda run -n Agent python tools/emoji/build_candidate_emoji_table.py
"""
from __future__ import annotations

import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
REPO = SCRIPT_DIR.parents[1]
EXPRESSION_TOOLS = REPO / "tools" / "expression_labels"
if str(EXPRESSION_TOOLS) not in sys.path:
    sys.path.insert(0, str(EXPRESSION_TOOLS))

import build_emoji_labels as labels  # noqa: E402  (stdlib-only, main guarded)

SOURCES = REPO / "tools" / "expression_labels" / "sources"
DEFAULT_CLDR = SOURCES / "cldr-zh-annotations.xml"
DEFAULT_RIME = SOURCES / "rime-ice-emoji.txt"
DEFAULT_EXTRA = SOURCES / "cyime-extra-aliases.tsv"
DEFAULT_COLLOQUIAL = REPO / "app" / "data" / "emoji_colloquial_zh.tsv"
DEFAULT_FREQUENCY = REPO / "app" / "data" / "emoji_frequency_unicode.tsv"
DEFAULT_EMOJI_DATA = REPO / "app" / "src" / "main" / "java" / "com" / "kingzcheung" / "xime" / "data" / "EmojiData.kt"
DEFAULT_OUT = REPO / "app" / "data" / "emoji_candidate_words.tsv"

MAX_LABEL_CHARS = 12
MAX_LABEL_EMOJIS = 12
MAX_EMOJI_PER_WORD = 4
UNKNOWN_FREQUENCY_GROUP = 8

SKIN_TONES = range(0x1F3FB, 0x1F400)
BMP_EMOJI_PRESENTATION_SINGLE = frozenset({
    0x231A, 0x231B, 0x23F0, 0x23F3, 0x25FD, 0x25FE, 0x2614, 0x2615,
    0x267F, 0x2693, 0x26A1, 0x26AA, 0x26AB, 0x26BD, 0x26BE, 0x26C4,
    0x26C5, 0x26CE, 0x26D4, 0x26EA, 0x26F2, 0x26F3, 0x26F5, 0x26FA,
    0x26FD, 0x2705, 0x270A, 0x270B, 0x2728, 0x274C, 0x274E, 0x2753,
    0x2754, 0x2755, 0x2757, 0x2795, 0x2796, 0x2797, 0x27B0, 0x27BF,
    0x2B1B, 0x2B1C, 0x2B50, 0x2B55,
})


def bmp_emoji_presentation(cp: int) -> bool:
    if cp in BMP_EMOJI_PRESENTATION_SINGLE:
        return True
    return (0x23E9 <= cp <= 0x23EC) or (0x2648 <= cp <= 0x2653)


def pictographic(cp: int) -> bool:
    return (0x1F000 <= cp <= 0x1FAFF) or cp in (0xFE0F, 0x20E3) or bmp_emoji_presentation(cp)


def emoji_part(cp: int) -> bool:
    return (
        pictographic(cp)
        or cp == 0x200D
        or cp == 0xFE0E
        or 0xE0020 <= cp <= 0xE007F
        or 0x2000 <= cp <= 0x2BFF
        or cp in (0x3030, 0x303D, 0x3297, 0x3299, 0x00A9, 0x00AE)
        or ord("0") <= cp <= ord("9")
        or cp in (ord("#"), ord("*"))
    )


def mirror_is_emoji(text: str) -> bool:
    """emoji_limit.h 的 IsEmoji 的 Python 镜像。"""
    if not text:
        return False
    has_pictographic = False
    for ch in text:
        cp = ord(ch)
        if not emoji_part(cp):
            return False
        if pictographic(cp):
            has_pictographic = True
    return has_pictographic


def is_flag_emoji(text: str) -> bool:
    plain = labels.normalize(text)
    return len(plain) == 2 and all(0x1F1E6 <= ord(ch) <= 0x1F1FF for ch in plain)


def is_strict_emoji(text: str) -> bool:
    """候选表情的严格校验：满足 IsEmoji，并排除纯肤色修饰符/无基字符/半个国旗/错位键帽。"""
    if not text or not mirror_is_emoji(text):
        return False
    cps = [ord(ch) for ch in text]
    if all(cp in SKIN_TONES for cp in cps):
        return False
    has_base = any(
        cp not in (0xFE0E, 0xFE0F, 0x20E3, 0x200D)
        and not (0xE0020 <= cp <= 0xE007F)
        and cp not in SKIN_TONES
        for cp in cps
    )
    if not has_base:
        return False
    # 区域指示符必须成对（国旗正好两个）。
    run = 0
    for cp in cps:
        if 0x1F1E6 <= cp <= 0x1F1FF:
            run += 1
        else:
            if run % 2:
                return False
            run = 0
    if run % 2:
        return False
    # 键帽标记只能是数字/#/* 加可选 FE0F 再跟 U+20E3。
    if 0x20E3 in cps and not re.fullmatch(r"[0-9#*]\uFE0F?\u20E3", text):
        return False
    # ZWJ 不能在首尾或连续出现。
    if cps[0] == 0x200D or cps[-1] == 0x200D:
        return False
    if any(cps[i] == 0x200D and cps[i + 1] == 0x200D for i in range(len(cps) - 1)):
        return False
    return True


def load_frequency(path: Path) -> dict[str, int]:
    groups: dict[str, int] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        fields = line.split("\t")
        if len(fields) != 2:
            continue
        group, emoji = fields
        groups.setdefault(labels.normalize(emoji), int(group))
    return groups


def usage_group(emoji: str, groups: dict[str, int]) -> int:
    """频率档（0–17）；肤色、性别、男女/人的同一组合并后查。查不到的新表情按中性档 8 排序。"""
    plain = labels.normalize(emoji)
    untoned = "".join(ch for ch in plain if not (0x1F3FB <= ord(ch) <= 0x1F3FF))
    neutral = re.sub("\u200D[\u2640\u2642]", "", untoned)
    for form in (
        plain,
        untoned,
        neutral,
        neutral.replace("\U0001F468", "\U0001F469"),
        neutral.replace("\U0001F9D1", "\U0001F469"),
    ):
        if form in groups:
            return groups[form]
    return UNKNOWN_FREQUENCY_GROUP


def normalize_word(raw: str) -> str | None:
    # 含任何空白的标签不收：OpenCC 文本表的值列用空格分隔候选值，词里带空格会把词段拆碎。
    word = raw.strip()
    if not word or any(ch.isspace() for ch in word):
        return None
    if len(word) > MAX_LABEL_CHARS:
        return None
    if len(word) == 1 and word.isascii() and word.isalpha():
        return None
    return word


def canonical_emoji(raw: str, forms: dict[str, str]) -> tuple[str, str] | None:
    """(去重键, 项目里的写法) ；项目里没有的表情保留源字符串。不合法返回 None。"""
    if not raw or any(ch in raw for ch in "\t\r\n"):
        return None
    raw = raw.strip()
    if not raw:
        return None
    key = labels.normalize(raw)
    if not key:
        return None
    display = forms.get(key, raw)
    if not is_strict_emoji(display):
        return None
    return key, display


def add_entry(entries, widths, manual_words, raw_word, raw_emoji, tier, forms, manual=False):
    word = normalize_word(raw_word)
    if word is None:
        return
    canon = canonical_emoji(raw_emoji, forms)
    if canon is None:
        return
    key, display = canon
    entries[word][tier].append((key, display))
    widths[word].add(key)
    if manual:
        manual_words.add(word)


def read_tsv_lines(path: Path):
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.lstrip().startswith("#") or "\t" not in line:
            continue
        yield line


def build_candidate_emoji_table(
    cldr_path: Path = DEFAULT_CLDR,
    rime_path: Path = DEFAULT_RIME,
    extra_path: Path = DEFAULT_EXTRA,
    colloquial_path: Path = DEFAULT_COLLOQUIAL,
    frequency_path: Path = DEFAULT_FREQUENCY,
    emoji_data_path: Path = DEFAULT_EMOJI_DATA,
) -> dict[str, list[str]]:
    forms = labels.project_forms(emoji_data_path)
    frequency = load_frequency(frequency_path)
    entries: dict[str, dict[int, list[tuple[str, str]]]] = defaultdict(
        lambda: {0: [], 1: [], 2: [], 3: []}
    )
    widths: dict[str, set[str]] = defaultdict(set)
    manual_words: set[str] = set()

    # 第 0 档：人工口语指定在前，人工精选别名在后。
    for line in read_tsv_lines(colloquial_path):
        word, values = line.split("\t", 1)
        for value in values.split():
            add_entry(entries, widths, manual_words, word, value, 0, forms, manual=True)
    for line in read_tsv_lines(extra_path):
        word, values = line.split("\t", 1)
        for value in values.split():
            add_entry(entries, widths, manual_words, word, value, 0, forms, manual=True)

    # 第 1 / 3 档：CLDR 官方 tts 主名与普通关键词。
    names, keywords = labels.parse_cldr(cldr_path)
    for key, name in names.items():
        canon = canonical_emoji(key, forms)
        if canon is None:
            continue
        emoji_key, _ = canon
        add_entry(entries, widths, manual_words, name, emoji_key, 1, forms)
    for key, words in keywords.items():
        canon = canonical_emoji(key, forms)
        if canon is None:
            continue
        emoji_key, _ = canon
        for word in words:
            add_entry(entries, widths, manual_words, word, emoji_key, 3, forms)

    # 第 2 档：雾凇别名（每行第一个值写词本身，后面是表情）。
    for line in read_tsv_lines(rime_path):
        word, values = line.split("\t", 1)
        tokens = [value.strip() for value in values.split(" ") if value.strip()]
        for value in tokens[1:]:
            add_entry(entries, widths, manual_words, word, value, 2, forms)

    table: dict[str, list[str]] = {}
    for word, tiers in entries.items():
        if len(widths[word]) > MAX_LABEL_EMOJIS and word not in manual_words:
            continue

        def ranked(tier: int, sort_by_frequency: bool) -> list[tuple[str, str]]:
            items = tiers[tier]
            if not sort_by_frequency:
                return items
            return [
                (key, display)
                for _, _, key, display in sorted(
                    ((usage_group(display, frequency), index, key, display)
                     for index, (key, display) in enumerate(items)),
                    key=lambda row: (row[0], row[1]),
                )
            ]

        ordered: list[tuple[str, str]] = []
        seen: set[str] = set()
        for tier in (0, 1, 2, 3):
            for key, display in ranked(tier, tier != 0):
                if key in seen:
                    continue
                seen.add(key)
                ordered.append((key, display))
        if not ordered:
            continue
        flags = [item for item in ordered if is_flag_emoji(item[1])]
        others = [item for item in ordered if not is_flag_emoji(item[1])]
        chosen = (flags + others)[:MAX_EMOJI_PER_WORD]
        table[word] = [display for _, display in chosen]
    return table


def render(table: dict[str, list[str]]) -> str:
    lines = []
    for word in sorted(table, key=lambda text: [ord(ch) for ch in text]):
        emojis = table[word]
        assert word and not any(ch.isspace() for ch in word), f"标签含空白：{word!r}"
        assert 1 <= len(emojis) <= MAX_EMOJI_PER_WORD, f"{word}: {emojis}"
        for emoji in emojis:
            assert emoji and not any(ch.isspace() for ch in emoji), f"{word}: 表情含空白 {emoji!r}"
            assert is_strict_emoji(emoji), f"{word}: invalid candidate emoji {emoji!r}"
        lines.append(word + "\t" + " ".join(emojis))
    return "".join(line + "\n" for line in lines)


def verify(table: dict[str, list[str]]) -> None:
    assert 6000 <= len(table) <= 9500, f"候选词数异常：{len(table)}"
    flags = sum(1 for emojis in table.values() if any(is_flag_emoji(e) for e in emojis))
    assert flags > 0, "候选表里没有国旗"
    assert table.get("新西兰", [None])[0] == "🇳🇿", f"新西兰：{table.get('新西兰')}"
    assert "🧋" in table.get("奶茶", []), f"奶茶：{table.get('奶茶')}"
    assert "🥰" in table.get("可爱", []), f"可爱：{table.get('可爱')}"
    assert table.get("比心") and ({"🫰", "🫶"} & set(table["比心"])), f"比心：{table.get('比心')}"
    assert table.get("黑脸", [None])[0] == "🌚", f"黑脸：{table.get('黑脸')}"
    assert table.get("开心"), "开心为空"
    assert table.get("破防"), "破防为空"
    for word, emojis in table.items():
        assert word and not any(ch.isspace() for ch in word), f"标签含空白：{word!r}"
        assert 1 <= len(emojis) <= MAX_EMOJI_PER_WORD, f"{word}：{emojis}"
        for emoji in emojis:
            assert emoji and not any(ch.isspace() for ch in emoji), f"{word}：表情含空白 {emoji!r}"
            assert is_strict_emoji(emoji), f"{word}：{emoji!r}"


def main() -> int:
    table = build_candidate_emoji_table()
    verify(table)
    output = render(table)
    DEFAULT_OUT.parent.mkdir(parents=True, exist_ok=True)
    with DEFAULT_OUT.open("w", encoding="utf-8", newline="\n") as handle:
        handle.write(output)

    flags = sum(1 for emojis in table.values() if any(is_flag_emoji(e) for e in emojis))
    sample_words = ["新西兰", "奶茶", "可爱", "比心", "开心", "破防", "黑脸"]
    print(f"候选词 {len(table)} 个，含国旗 {flags} 个，写出 {DEFAULT_OUT}")
    for word in sample_words:
        print(f"  {word}\t{' '.join(table.get(word, []))}")
    tier_counts = Counter(len(emojis) for emojis in table.values())
    print("每词表情数分布：" + "，".join(f"{count}个:{n}词" for count, n in sorted(tier_counts.items())))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
