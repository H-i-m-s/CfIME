"""生成符号名短叫法触发键表：app/data/cyime_symbol_short_triggers.lua。

    E:\Conda\envs_dirs\Agent\python.exe tools/symbols/build_symbol_short_triggers.py --weights-dir E:\CfIME\app\build\generated\chinese-assets\rime_ice

源表两个（都只读不改）：
- app/src/main/assets/rime_chinese/opencc/cyime_symbols.txt：正式符号名（每行「名字<TAB>名字 符号 符号…」），
  产品层「打符号名出符号」只认整词等于符号名的候选；
- app/data/cyime_symbol_aliases.tsv：人工口语别名（叫法<TAB>符号…[<TAB>额外触发键,逗号分隔]），
  只进这张短触发表和 Lua 短触发层，不写进 OpenCC 表（所以不占第 2 位、统一放第 3 位，开关同 cyime_symbol_names）。
这里给这批名字算出更短的叫法和简拼，供候选过滤器按输入查：
打 jia 出 +（加号），打 jj 出 ±（加减号），打 jh 出 句号、加号…（按常用度排），打 nan 出 ♂（口语别名 男）。

正式名的短叫法：名字去掉末尾的「符号」或「号」一次，去掉后必须非空；不以它们结尾的（摄氏度、平方、三角形）短叫法就是原名。
正式名生成的触发键（小写拼音，不含空格和声调，至少两个字母）：
  a. 短叫法的全拼，仅当短叫法与原名不同（加号→加→jia）；原名的全拼由已有的符号名路径负责，不在这里重复。
  b. 短叫法的首字母简拼，短叫法音节数 ≥ 2 时（加减号→加减→jj）。
  c. 原名的首字母简拼，音节数 ≥ 2 时（加号→jh、加减号→jjh）。
  d. 单字母的简拼一律不收。
口语别名生成的触发键：
  - 全拼一律收（单音节也收，如 男→nan、女→nv），全拼键不受下面「不抢老键」限制，同名也可共享参与排序；
  - 音节数 ≥ 2 时再收首字母简拼（男女→nannv、nn；爱心→aixin、ax），但原表 462 个正式名的触发键集合里
    已有的键不生成（不抢老用户习惯的缩写键：错号的 ch、打叉的 dc、星星的 xx、正比的 zb、打勾的 dg 跳过）；
  - 第 3 列额外触发键原样收（女 的 nu），同样不抢原表已有的键。
拼音用 pypinyin（含词组词典，多音字按词组读音；无调，ü 写作 v）。

同一个键命中多个名字时的先后：
  1. 全拼精确命中该键的名字排在只靠首字母简拼命中的名字前面（别名 男 的 nan 是真全拼，压过把 nan 当简拼的别名/名字）；
     全拼精确键是名字的全拼（''.join(syllables(name))），正式名额外把规则 a 的短叫法全拼（如 男性符号→nanxing）也算；
  2. 权重降序：--weights-dir 下递归读取雾凇词典 *.dict.yaml，取该名字词条的最大权重；
     名字不在词库里记 0，和权重为 0 的名字一起排在后面。每行词条取最后一列能读成数字的那一列作权重
     （三列「词 编码 权重」和腾讯两列「词 权重」都行，没带权重的行忽略）。权重目录默认是仓库里构建时生成的
     app/build/generated/chinese-assets/rime_ice；目录不存在时全部按 0 排（仍按规定顺序），并在输出里说明；
  3. 同权重按名次：正式名在前（源表原顺序），口语别名按别名表顺序排在正式名之后。

同一个键下同一个符号（同一个字形字符串）只保留排名靠前的名字的那个；名字的符号被前一个名字占完时，整个名字丢掉。
符号名在源表里的多种写法（伽马、伽玛）各占一项，按上面的权重与源表顺序排。

输出 app/data/cyime_symbol_short_triggers.lua：按触发键字典序，每个键一项 `{ "名字", "符号", … }` 的列表。
"""
import argparse
import re
from pathlib import Path

from pypinyin import Style, lazy_pinyin

ROOT = Path(__file__).resolve().parents[2]

DEFAULT_SOURCE = ROOT / "app/src/main/assets/rime_chinese/opencc/cyime_symbols.txt"
DEFAULT_ALIASES = ROOT / "app/data/cyime_symbol_aliases.tsv"
DEFAULT_WEIGHTS = ROOT / "app/build/generated/chinese-assets/rime_ice"
DEFAULT_OUTPUT = ROOT / "app/data/cyime_symbol_short_triggers.lua"

SUFFIXES = ("符号", "号")
EXTRA_KEY = re.compile(r"[a-z]{2,}")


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


def read_aliases(path: Path, formal_names: set[str]) -> list[tuple[str, list[str], list[str]]]:
    """口语别名表读成有序的 (叫法, [符号…], [额外触发键…])，校验格式与重名。"""
    aliases = []
    seen = set()
    for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        fields = line.split("\t")
        if len(fields) not in (2, 3):
            raise ValueError(f"{path}:{number}: 不是 2 或 3 列: {line!r}")
        name = fields[0]
        if not name:
            raise ValueError(f"{path}:{number}: 别名为空: {line!r}")
        if name in formal_names:
            raise ValueError(f"{path}:{number}: 别名与正式符号名重复: {name!r}")
        if name in seen:
            raise ValueError(f"{path}:{number}: 别名重复: {name!r}")
        seen.add(name)
        tokens = fields[1].split(" ")
        if not 1 <= len(tokens) <= 3 or not all(tokens):
            raise ValueError(f"{path}:{number}: 符号要 1–3 个、用单个空格隔开: {line!r}")
        glyphs = []
        for glyph in tokens:
            if any(ch.isspace() or ord(ch) >= 0x10000 for ch in glyph):
                raise ValueError(f"{path}:{number}: 符号必须是 BMP 内不含空白的纯符号: {glyph!r}")
            if glyph not in glyphs:
                glyphs.append(glyph)
        extra_keys = []
        if len(fields) == 3:
            for key in fields[2].split(","):
                key = key.strip()
                if not EXTRA_KEY.fullmatch(key):
                    raise ValueError(f"{path}:{number}: 额外触发键要是至少两个小写字母: {key!r}")
                if key not in extra_keys:
                    extra_keys.append(key)
        aliases.append((name, glyphs, extra_keys))
    return aliases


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


def alias_triggers(name: str, extra_keys=()) -> list[str]:
    """口语别名的触发键：全拼（单音节也收）+ 音节数 ≥ 2 时的首字母简拼 + 额外触发键，去重保序。"""
    readings = syllables(name)
    keys = ["".join(readings)]
    if len(readings) >= 2:
        keys.append("".join(reading[0] for reading in readings))
    keys.extend(extra_keys)
    return list(dict.fromkeys(key for key in keys if len(key) >= 2))


def alias_keys(name: str, extra_keys, taken_keys: set[str]) -> list[str]:
    """口语别名实际生成的键：全拼总收；首字母简拼与额外键不抢正式名已有的键。"""
    full = "".join(syllables(name))
    return [key for key in alias_triggers(name, extra_keys) if key == full or key not in taken_keys]


def full_keys_of(name: str, formal: bool) -> set[str]:
    """名字的全拼精确键：名字本身的全拼；正式名再加上短叫法的全拼（triggers 规则 a）。"""
    texts = [name]
    if formal and short_name(name) != name:
        texts.append(short_name(name))
    keys = set()
    for text in texts:
        joined = "".join(syllables(text))
        if len(joined) >= 2:
            keys.add(joined)
    return keys


def name_tables(rows, aliases):
    """聚合正式名与别名：名字 → 符号，名字 → 名次（正式名在前、别名在后），名字 → 全拼精确键。"""
    forms_of, ranked, full_keys = {}, {}, {}
    for index, (name, forms) in enumerate(rows):
        forms_of[name] = forms
        ranked[name] = index
        full_keys[name] = full_keys_of(name, True)
    offset = len(rows)
    for index, (name, forms, _) in enumerate(aliases):
        if name in forms_of:
            raise ValueError(f"名字重复（别名撞正式名或别名重名）: {name!r}")
        forms_of[name] = forms
        ranked[name] = offset + index
        full_keys[name] = full_keys_of(name, False)
    return forms_of, ranked, full_keys


def sorter_for(key: str, full_keys, weights: dict[str, float], ranked):
    """给定触发键，返回名字排序键：全拼精确命中优先，其次权重降序，再按名次。"""
    def sort_key_for(name: str) -> tuple[int, float, int]:
        return (0 if key in full_keys.get(name, ()) else 1, -weights.get(name, 0), ranked[name])
    return sort_key_for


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


def build(rows, weights: dict[str, float], aliases=None) -> dict[str, list[tuple[str, list[str]]]]:
    """触发键 → 排好序、去过重符号的 [(名字, [符号…])…]；aliases 是口语别名表的有序项。"""
    aliases = aliases or []
    forms_of, ranked, full_keys = name_tables(rows, aliases)
    formal_keys = {key for name, _ in rows for key in triggers(name)}
    hits: dict[str, list[str]] = {}
    for name, _ in rows:
        for key in triggers(name):
            hits.setdefault(key, []).append(name)
    for name, _, extra_keys in aliases:
        for key in alias_keys(name, extra_keys, formal_keys):
            hits.setdefault(key, []).append(name)
    table = {}
    for key, names in sorted(hits.items()):
        names.sort(key=sorter_for(key, full_keys, weights, ranked))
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


def write_table(path: Path, text: str) -> None:
    """写出 Lua 表：目标文件已有 CRLF 就沿用 CRLF，否则 LF；text 本身是纯 \\n 文本，不会重复转义。"""
    if path.is_file() and b"\r\n" in path.read_bytes():
        text = text.replace("\n", "\r\n")
    path.write_text(text, encoding="utf-8", newline="")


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


def validate(table, rows, weights, aliases=None) -> None:
    aliases = aliases or []
    forms_of, ranked, full_keys = name_tables(rows, aliases)
    for key, entries in table.items():
        if not (len(key) >= 2 and key.isascii() and key.isalpha() and key.islower()):
            raise ValueError(f"触发键不是至少两个小写字母: {key!r}")
        if not entries:
            raise ValueError(f"触发键没有命中项: {key!r}")
        seen_forms, seen_names = set(), set()
        for name, forms in entries:
            if name not in forms_of or name in seen_names:
                raise ValueError(f"{key}: 名字重复或不在源表: {name!r}")
            seen_names.add(name)
            if not forms or set(forms) - set(forms_of[name]):
                raise ValueError(f"{key}: {name} 的符号不对: {forms!r}")
            if seen_forms & set(forms):
                raise ValueError(f"{key}: 符号重复: {seen_forms & set(forms)!r}")
            seen_forms.update(forms)
        sort_key_for = sorter_for(key, full_keys, weights, ranked)
        order = [sort_key_for(name) for name, _ in entries]
        if order != sorted(order):
            raise ValueError(f"{key}: 没有按全拼优先、权重降序、同权按正式名/别名顺序排: {[name for name, _ in entries]!r}")


def report(rows, weights, table, weights_dir: Path, aliases=None) -> None:
    aliases = aliases or []
    short_changed = [name for name, _ in rows if short_name(name) != name]
    no_keys = [name for name, _ in rows if not triggers(name)]
    no_weight = [name for name, _ in rows if name not in weights]
    alias_no_weight = [name for name, _, _ in aliases if name not in weights]
    formal_keys = {key for name, _ in rows for key in triggers(name)}
    new_keys = sorted(set(table) - formal_keys)
    skipped = sorted({
        key
        for name, _, extra_keys in aliases
        for key in alias_triggers(name, extra_keys)
        if key != "".join(syllables(name)) and key in formal_keys
    })
    entries = sum(len(items) for items in table.values())
    multi = sum(1 for items in table.values() if len(items) > 1)
    print(f"源表符号名: {len(rows)}")
    print(f"口语别名: {len(aliases)}（只进短触发层，不进 OpenCC 表）")
    print(f"短叫法与原名不同: {len(short_changed)}")
    print(f"权重目录: {weights_dir}（{'读取' if weights_dir.is_dir() else '不存在，全部按权重 0'}）")
    print(f"词库里查不到的名字（权重 0）: {len(no_weight)}")
    print(f"口语别名里词库查不到（权重 0）: {len(alias_no_weight)}: {'、'.join(alias_no_weight) or '无'}")
    print(f"触发键: {len(table)}，命中项: {entries}，命中两个以上名字的键: {multi}")
    print(f"口语别名简拼或额外键不抢原表已有键而跳过: {len(skipped)}: {'、'.join(skipped) or '无'}")
    print(f"口语别名新增的触发键（原表没有）: {len(new_keys)}: {'、'.join(new_keys) or '无'}")
    print(f"短叫法等于原名且不足两个音节、没有触发键的名字（靠原路径）: {len(no_keys)}: {'、'.join(no_keys)}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE, help="符号名源表（只读）")
    parser.add_argument("--aliases", type=Path, default=DEFAULT_ALIASES, help="口语别名表（只读；每行 叫法<TAB>符号…[<TAB>额外触发键]）")
    parser.add_argument(
        "--weights-dir",
        type=Path,
        default=DEFAULT_WEIGHTS,
        help="雾凇词典目录（递归找 *.dict.yaml）；不存在时权重全部按 0 排",
    )
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT, help="生成的 Lua 数据表")
    args = parser.parse_args()

    rows = read_table(args.source)
    aliases = read_aliases(args.aliases, {name for name, _ in rows})
    weights = load_weights(args.weights_dir, {name for name, _ in rows} | {name for name, _, _ in aliases})
    table = build(rows, weights, aliases)
    validate(table, rows, weights, aliases)
    header = [
        "CyIME：符号名短叫法触发键（打 jia 出 +，打 jj 出 ±，打 jh 出 句号、加号…），候选过滤器读这张表。",
        f"由 {Path(__file__).resolve().relative_to(ROOT).as_posix()} 从 {args.source.name} 和 {args.aliases.name} 生成，不要手改。",
        "每个键是一个触发键（小写拼音，至少两个字母），按全拼精确命中优先、常用度降序排：",
        "每项头一个字符串是符号名（正式名或口语别名），后面是它的符号；同一个键下同一个符号只留排名靠前的那个名字。",
        "常用度取雾凇词典里该名字的词条权重，查不到记 0、排在后面；同权正式名在前、别名按表序在后；名字和符号的写法与源表一致。",
    ]
    write_table(args.output, render(table, header))
    report(rows, weights, table, args.weights_dir, aliases)
    print(f"写出 {args.output}")


if __name__ == "__main__":
    main()
