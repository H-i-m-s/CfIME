"""build_symbol_short_triggers 的纯函数单测（不跑 Gradle、不读词库）。

    E:\\Conda\\envs_dirs\\Agent\\python.exe tools/symbols/test_build_symbol_short_triggers.py
"""
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import build_symbol_short_triggers as build_script  # noqa: E402


class ReadAliasesTest(unittest.TestCase):
    def write(self, text: str) -> Path:
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        path = Path(directory.name) / "aliases.tsv"
        path.write_text(text, encoding="utf-8", newline="\n")
        return path

    def test_parses_valid_rows_and_dedupes_glyphs(self):
        path = self.write(
            "# 注释行\n"
            "\n"
            "男\t♂\n"
            "女\t♀\tnu, nv\n"
            "爱心\t♥ ♡ ♥\n"
        )
        aliases = build_script.read_aliases(path, {"加号"})
        self.assertEqual(
            aliases,
            [
                ("男", ["♂"], []),
                ("女", ["♀"], ["nu", "nv"]),
                ("爱心", ["♥", "♡"], []),
            ],
        )

    def test_rejects_invalid_rows(self):
        cases = {
            "non_bmp": "星星\t★ 😀\n",
            "duplicate_alias": "男\t♂\n男\t♂\n",
            "collides_with_formal": "加号\t+\n",
            "too_many_glyphs": "四心\t♥ ♡ ★ ☆\n",
            "empty_glyph": "爱心\t♥  ♡\n",
            "empty_glyph_column": "男\t\n",
            "empty_alias": "\t♂\n",
            "bad_extra_key_short": "女\t♀\tn\n",
            "bad_extra_key_case": "女\t♀\tnu,Nu\n",
            "bad_extra_key_empty": "女\t♀\tnu,\n",
            "too_many_columns": "女\t♀\tnu\tx\n",
        }
        for name, text in cases.items():
            with self.subTest(name):
                path = self.write(text)
                with self.assertRaises(ValueError):
                    build_script.read_aliases(path, {"加号"})


class AliasTriggersTest(unittest.TestCase):
    def test_single_syllable_gets_full_pinyin_only(self):
        self.assertEqual(build_script.alias_triggers("男"), ["nan"])
        self.assertEqual(build_script.alias_triggers("女", ["nu"]), ["nv", "nu"])
        self.assertEqual(build_script.alias_triggers("勾"), ["gou"])

    def test_multi_syllable_gets_full_pinyin_and_initials(self):
        self.assertEqual(build_script.alias_triggers("男女"), ["nannv", "nn"])
        self.assertEqual(build_script.alias_triggers("爱心"), ["aixin", "ax"])
        self.assertEqual(build_script.alias_triggers("打勾"), ["dagou", "dg"])

    def test_extra_keys_are_appended_and_deduped(self):
        self.assertEqual(build_script.alias_triggers("女", ["nv", "nu", "nu"]), ["nv", "nu"])
        self.assertEqual(build_script.alias_triggers("爱心", ["ax", "aixin"]), ["aixin", "ax"])


class FormalTriggersTest(unittest.TestCase):
    def test_unchanged_behavior(self):
        self.assertEqual(build_script.triggers("零"), [])
        self.assertEqual(build_script.triggers("加号"), ["jia", "jh"])
        self.assertEqual(build_script.triggers("男性符号"), ["nanxing", "nx", "nxfh"])


class BuildAndValidateTest(unittest.TestCase):
    def test_full_pinyin_beats_initials_regardless_of_weight(self):
        rows = [("矮男", ["⊕"])]
        aliases = [("安", ["©"], [])]
        weights = {"矮男": 1000, "安": 1}
        table = build_script.build(rows, weights, aliases)
        # 安 的 an 是全拼精确命中，矮男 的 an 只是首字母简拼；权重再高也排在后面。
        self.assertEqual(table["an"], [("安", ["©"]), ("矮男", ["⊕"])])
        self.assertEqual(set(table), {"an"})
        build_script.validate(table, rows, weights, aliases)

    def test_tampered_order_is_rejected(self):
        rows = [("矮男", ["⊕"])]
        aliases = [("安", ["©"], [])]
        weights = {"矮男": 1000, "安": 1}
        table = {"an": [("矮男", ["⊕"]), ("安", ["©"])]}
        with self.assertRaises(ValueError):
            build_script.validate(table, rows, weights, aliases)

    def test_same_key_dedupes_glyphs_by_rank(self):
        rows = [("对勾", ["✓", "√"]), ("电狗", ["✓"])]
        weights = {"对勾": 10, "电狗": 1}
        table = build_script.build(rows, weights)
        # dg 下 对勾 排前，✓ 已被占了，电狗 整项丢掉。
        self.assertEqual(table["dg"], [("对勾", ["✓", "√"])])
        build_script.validate(table, rows, weights)

    def test_alias_initials_and_extra_do_not_claim_formal_keys(self):
        rows = [("对勾", ["✓", "√"])]
        weights = {"对勾": 10, "打勾": 100}
        baseline = build_script.build(rows, weights)
        aliases = [("打勾", ["✓"], ["dg", "dag"])]
        table = build_script.build(rows, weights, aliases)
        # dg 是正式名已有的键：别名 打勾 权重更高、初字母简拼也是 dg，也不得插队，老键逐项不变。
        self.assertEqual(table["dg"], baseline["dg"])
        self.assertEqual(table["dg"], [("对勾", ["✓", "√"])])
        # 全拼键与非冲突额外键正常生成；撞老键的额外键 dg 不生效。
        self.assertEqual(table["dagou"], [("打勾", ["✓"])])
        self.assertEqual(table["dag"], [("打勾", ["✓"])])
        build_script.validate(table, rows, weights, aliases)

    def test_write_table_keeps_existing_crlf_and_defaults_to_lf(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        crlf = Path(directory.name) / "crlf.lua"
        crlf.write_bytes(b"-- x\r\nreturn {}\r\n")
        build_script.write_table(crlf, "-- y\nreturn {}\n")
        self.assertEqual(crlf.read_bytes(), b"-- y\r\nreturn {}\r\n")
        lf = Path(directory.name) / "lf.lua"
        build_script.write_table(lf, "-- y\nreturn {}\n")
        self.assertEqual(lf.read_bytes(), b"-- y\nreturn {}\n")

    def test_aliases_default_none_keeps_old_calls_working(self):
        rows = [("加号", ["+"]), ("男性符号", ["♂"])]
        weights = {}
        self.assertEqual(build_script.build(rows, weights), build_script.build(rows, weights, None))
        table = build_script.build(rows, weights)
        self.assertEqual(table["jia"], [("加号", ["+"])])
        build_script.validate(table, rows, weights)


if __name__ == "__main__":
    unittest.main()
