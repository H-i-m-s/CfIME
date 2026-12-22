"""生成符号名短叫法触发键表：app/data/cyime_symbol_short_triggers.lua。

    uv run python tools/symbols/build_symbol_short_triggers.py

源表 app/src/main/assets/rime_chinese/opencc/cyime_symbols.txt（每行「名字<TAB>名字 符号 符号…」，只读不改）。
产品层「打符号名出符号」只认整词等于符号名的候选；这里给同一张表算出更短的叫法和简拼，供候选过滤器按输入查：
打 jia 出 +（加号），打 jj 出 ±（加减号），打 jh 出 句号、加号…（按常用度排）。

短叫法：名字去掉末尾的「符号」或「号」一次，去掉后必须非空；不以它们结尾的（摄氏度、平方、三角形）短叫法就是原名。
每个名字生成的触发键（小写拼音，不含空格和声调，至少两个字母）：
  a. 短叫法的全拼，仅当短叫法与原名不同（加号→加→jia）；原名的全拼由已有的符号名路径负责，不在这里重复。
  b. 短叫法的首字母简拼，短叫法音节数 ≥ 2 时（加减号→加减→jj）。
  c. 原名的首字母简拼，音节数 ≥ 2 时（加号→jh、加减号→jjh）。
  d. 单字母的简拼一律不收。
拼音用 pypinyin（含词组词典，多音字按词组读音；无调，ü 写作 v）。

常用度（同一个键命中多个名字时的先后）：--weights-dir 下递归读取雾凇词典 *.dict.yaml，取该名字词条的最大权重；
名字不在词库里记 0，和权重为 0 的名字一起按源表原顺序排在最后。每行词条取最后一列能读成数字的那一列作权重
（三列「词 编码 权重」和腾讯两列「词 权重」都行，没带权重的行忽略）。权重目录默认是主仓库构建时生成的
app/build/generated/chinese-assets/rime_ice；目录不存在时全部按 0 排（仍按源表原顺序），并在输出里说明。

同一个键下同一个符号（同一个字形字符串）只保留排名靠前的名字的那个；名字的符号被前一个名字占完时，整个名字丢掉。
符号名在源表里的多种写法（伽马、伽玛）各占一项，按上面的权重与源表顺序排。

输出 app/data/cyime_symbol_short_triggers.lua：按触发键字典序，每个键一项 `{ "名字", "符号", … }` 的列表。
"""
import argparse
from pathlib import Path

from pypinyin import Style, lazy_pinyin

ROOT = Path(__file__).resolve().parents[2]

DEFAULT_SOURCE = ROOT / "app/src/main/assets/rime_chinese/opencc/cyime_symbols.txt"
DEFAULT_WEIGHTS = ROOT / "app/build/generated/chinese-assets/rime_ice"
DEFAULT_OUTPUT = ROOT / "app/data/cyime_symbol_short_triggers.lua"

SUFFIXES = ("符号", "号")


def short_name(name: str) -> str:
    """去掉末尾的「符号」或「号」一次；去掉后为空时保留原名。"""
    for suffix in SUFFIXES:
        if name.endswith(suffix) and len(name) > len(suffix):
            return name[: -len(suffix)]
    return name


def read_table(path: Path) -> list[tuple[str, list[str]]]:
    """源表逐行读成 (名字, 符号列表)，保持原表顺序。"""
    rows = []
    for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line:
            continue
        fields = line.split("\t")
        if len(fields) != 2:
            raise ValueError(f"{path}:{number}: 不是两列: {line!r}")
        name, values = fields
        forms = values.split(" ")
        if forms[0] != name or len(forms) < 2 or not all(forms):
            raise ValueError(f"{path}:{number}: 值列不是「名字 符号…」: {line!r}")
        rows.append((name, forms[1:]))
    names = [name for name, _ in rows]
    if len(names) != len(set(names)):
        raise ValueError(f"{path}: 有重复的符号名")
    return rows


def syllables(text: str) -> list[str]:
    reading = [s.lower() for s in lazy_pinyin(text, style=Style.NORMAL)]
    if not reading or not all(s.isascii() and s.isalpha() for s in reading):
        raise ValueError(f"拼音不是纯小写字母: {text!r} → {reading!r}")
    return reading


def triggers(name: str) -> list[str]:
    """一个符号名的全部触发键（去重，保持 a→b→c 的顺序）。"""
    short = short_name(name)
    keys = []
    if short != name:
        joined = "".join(syllables(short))
        if len(joined) >= 2:
            keys.append(joined)
    short_syllables = syllables(short)
    if len(short_syllables) >= 2:
        keys.append("".join(s[0] for s in short_syllables))
    name_syllables = syllables(name)
    if len(name_syllables) >= 2:
        keys.append("".join(s[0] for s in name_syllables))
    return list(dict.fromkeys(key for key in keys if len(key) >= 2))


def load_weights(directory: Path, names: set[str]) -> dict[str, float]:
    """名字 → 雾凇词典里的最大权重；目录不在或有名字查不到都记 0。"""
    weights: dict[str, float] = {}
    if not directory.is_dir():
        return weights
    for path in sorted(directory.rglob("*.dict.yaml")):
        in_body = False
        for line in path.read_text(encoding="utf-8-sig").splitlines():
            if not in_body:
                in_body = line.strip() == "..."
                continue
            if not line or line.startswith("#"):
                continue
            fields = line.split("\t")
            if len(fields) < 2 or fields[0] not in names:
                continue
            try:
                weight = float(fields[-1])
            except ValueError:
                continue
            if weight > weights.get(fields[0], 0):
                weights[fields[0]] = weight
    return weights


def build(rows, weights: dict[str, float]) -> dict[str, list[tuple[str, list[str]]]]:
    """触发键 → 排好序、去过重符号的 [(名字, [符号…])…]。"""
    ranked = {name: index for index, (name, _) in enumerate(rows)}
    forms_of = dict(rows)
    hits: dict[str, list[str]] = {}
    for name, _ in rows:
        for key in triggers(name):
            hits.setdefault(key, []).append(name)
    table = {}
    for key, names in sorted(hits.items()):
        names.sort(key=lambda name: (-weights.get(name, 0), ranked[name]))
        taken = set()
        entries = []
        for name in names:
            forms = [form for form in forms_of[name] if form not in taken]
            if not forms:
                continue
            taken.update(forms)
            entries.append((name, forms))
        table[key] = entries
    return table


def lua_string(text: str) -> str:
    out = []
    for ch in text:
        if ch in '\\"':
            out.append("\\" + ch)
        elif ord(ch) < 0x20:
            out.append(f"\\{ord(ch):03d}")
        else:
            out.append(ch)
    return '"' + "".join(out) + '"'


def render(table: dict[str, list[tuple[str, list[str]]]], header: list[str]) -> str:
    lines = ["--[[", *("  " + line if line else "" for line in header), "--]]", "return {"]
    for key, entries in table.items():
        body = ", ".join(
            "{ " + ", ".join(lua_string(text) for text in [name, *forms]) + " }" for name, forms in entries
        )
        lines.append(f"  [{lua_string(key)}] = {{ {body} }},")
    lines.append("}")
    return "\n".join(lines) + "\n"


def validate(table, rows, weights) -> None:
    names = {name for name, _ in rows}
    forms_of = dict(rows)
    ranked = {name: index for index, (name, _) in enumerate(rows)}
    for key, entries in table.items():
        if not (len(key) >= 2 and key.isascii() and key.isalpha() and key.islower()):
            raise ValueError(f"触发键不是至少两个小写字母: {key!r}")
        if not entries:
            raise ValueError(f"触发键没有命中项: {key!r}")
        seen_forms, seen_names = set(), set()
        for name, forms in entries:
            if name not in names or name in seen_names:
                raise ValueError(f"{key}: 名字重复或不在源表: {name!r}")
            seen_names.add(name)
            if not forms or set(forms) - set(forms_of[name]):
                raise ValueError(f"{key}: {name} 的符号不对: {forms!r}")
            if seen_forms & set(forms):
                raise ValueError(f"{key}: 符号重复: {seen_forms & set(forms)!r}")
            seen_forms.update(forms)
        order = [(-weights.get(name, 0), ranked[name]) for name, _ in entries]
        if order != sorted(order):
            raise ValueError(f"{key}: 没有按权重降序、同权按源表顺序排: {[name for name, _ in entries]!r}")


def report(rows, weights, table, weights_dir: Path) -> None:
    short_changed = [name for name, _ in rows if short_name(name) != name]
    no_keys = [name for name, _ in rows if not triggers(name)]
    no_weight = [name for name, _ in rows if name not in weights]
    entries = sum(len(items) for items in table.values())
    multi = sum(1 for items in table.values() if len(items) > 1)
    print(f"源表符号名: {len(rows)}")
    print(f"短叫法与原名不同: {len(short_changed)}")
    print(f"权重目录: {weights_dir}（{'读取' if weights_dir.is_dir() else '不存在，全部按权重 0'}）")
    print(f"词库里查不到的名字（权重 0）: {len(no_weight)}")
    print(f"触发键: {len(table)}，命中项: {entries}，命中两个以上名字的键: {multi}")
    print(f"短叫法等于原名且不足两个音节、没有触发键的名字（靠原路径）: {len(no_keys)}: {'、'.join(no_keys)}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE, help="符号名源表（只读）")
    parser.add_argument(
        "--weights-dir",
        type=Path,
        default=DEFAULT_WEIGHTS,
        help="雾凇词典目录（递归找 *.dict.yaml）；不存在时权重全部按 0 排",
    )
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT, help="生成的 Lua 数据表")
    args = parser.parse_args()

    rows = read_table(args.source)
    weights = load_weights(args.weights_dir, {name for name, _ in rows})
    table = build(rows, weights)
    validate(table, rows, weights)
    header = [
        "CyIME：符号名短叫法触发键（打 jia 出 +，打 jj 出 ±，打 jh 出 句号、加号…），候选过滤器读这张表。",
        f"由 {Path(__file__).resolve().relative_to(ROOT).as_posix()} 从 {args.source.name} 生成，不要手改。",
        "每个键是一个触发键（小写拼音，至少两个字母），按常用度从高到低排：",
        "每项头一个字符串是符号名，后面是它的符号；同一个键下同一个符号只留排名靠前的那个名字。",
        "常用度取雾凇词典里该名字的词条权重，查不到记 0、按源表顺序排后；名字和符号的写法与源表一致。",
    ]
    args.output.write_text(render(table, header), encoding="utf-8")
    report(rows, weights, table, args.weights_dir)
    print(f"写出 {args.output}")


if __name__ == "__main__":
    main()
