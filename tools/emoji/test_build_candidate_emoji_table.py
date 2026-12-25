#!/usr/bin/env python3
"""tools/emoji/build_candidate_emoji_table.py 的离线单测（只写，不随生成器跑）。"""
from __future__ import annotations

import importlib.util
import tempfile
import unittest
from pathlib import Path

MODULE_PATH = Path(__file__).resolve().with_name("build_candidate_emoji_table.py")
SPEC = importlib.util.spec_from_file_location("build_candidate_emoji_table", MODULE_PATH)
assert SPEC and SPEC.loader
builder = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(builder)

WIDE_EMOJIS = [chr(0x1F600 + i) for i in range(13)]


class CandidateEmojiTableTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self._tmp.name)
        xml = [
            "<ldml><annotations>",
            '<annotation cp="😄">开心 | 笑脸</annotation>',
            '<annotation cp="😄" type="tts">哈哈</annotation>',
            '<annotation cp="🥰">可爱 | 爱</annotation>',
            '<annotation cp="🥰" type="tts">喜笑颜开</annotation>',
            '<annotation cp="❤">红心 | 心</annotation>',
            '<annotation cp="←">左箭头</annotation>',
        ]
        for emoji in WIDE_EMOJIS:
            xml.append(f'<annotation cp="{emoji}">泛滥</annotation>')
        xml.append("</annotations></ldml>")
        self.paths = {
            "cldr": self.dir / "cldr.xml",
            "rime": self.dir / "rime.txt",
            "extra": self.dir / "extra.tsv",
            "colloquial": self.dir / "colloquial.tsv",
            "frequency": self.dir / "frequency.tsv",
            "emoji_data": self.dir / "EmojiData.kt",
        }
        self.paths["cldr"].write_text("\n".join(xml), encoding="utf-8")
        self.paths["rime"].write_text(
            "奶茶\t奶茶 🧋\n"
            "新西兰\t新西兰 🥝 🇳🇿\n"
            "比心\t比心 🫰 🫶\n",
            encoding="utf-8",
        )
        self.paths["extra"].write_text(
            "开心\t😊 😁\n"
            "可爱\t🥰 😍 🐶\n"
            "含 空格\t😄\n"
            "手选\t" + " ".join(WIDE_EMOJIS) + "\n",
            encoding="utf-8",
        )
        self.paths["colloquial"].write_text("开心\t😄\n", encoding="utf-8")
        self.paths["frequency"].write_text(
            "0\t🥝\n"
            "0\t😍\n"
            "10\t🥰\n",
            encoding="utf-8",
        )
        self.paths["emoji_data"].write_text('val emojis = listOf("❤️", "😄")\n', encoding="utf-8")

    def tearDown(self):
        self._tmp.cleanup()

    def build(self):
        return builder.build_candidate_emoji_table(
            cldr_path=self.paths["cldr"],
            rime_path=self.paths["rime"],
            extra_path=self.paths["extra"],
            colloquial_path=self.paths["colloquial"],
            frequency_path=self.paths["frequency"],
            emoji_data_path=self.paths["emoji_data"],
        )

    def test_unknown_frequency_new_emoji_kept(self):
        table = self.build()
        self.assertIn("🧋", table["奶茶"])
        self.assertIn("🫰", table["比心"])
        self.assertIn("🫶", table["比心"])

    def test_flag_comes_first_even_with_more_common_emoji(self):
        table = self.build()
        self.assertEqual(table["新西兰"][0], "🇳🇿")
        self.assertIn("🥝", table["新西兰"])

    def test_broad_label_over_limit_dropped_but_manual_exempt(self):
        table = self.build()
        self.assertNotIn("泛滥", table)
        self.assertEqual(table["手选"], WIDE_EMOJIS[:4])

    def test_manual_order_kept_and_colloquial_first(self):
        table = self.build()
        self.assertEqual(table["开心"], ["😄", "😊", "😁"])
        self.assertEqual(table["可爱"][0], "🥰")

    def test_whitespace_label_rejected(self):
        table = self.build()
        self.assertNotIn("含 空格", table)
        self.assertTrue(all(not any(ch.isspace() for ch in word) for word in table))

    def test_project_display_form_and_non_emoji_symbols_rejected(self):
        table = self.build()
        self.assertEqual(table["红心"], ["❤️"])
        self.assertNotIn("左箭头", table)

    def test_every_output_emoji_is_strictly_valid(self):
        table = self.build()
        for word, emojis in table.items():
            self.assertTrue(1 <= len(emojis) <= builder.MAX_EMOJI_PER_WORD, word)
            for emoji in emojis:
                self.assertTrue(builder.is_strict_emoji(emoji), f"{word}: {emoji!r}")


if __name__ == "__main__":
    unittest.main()
