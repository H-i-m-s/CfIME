package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 符号名短叫法（打 jia 出 +、打 jj 出 ±、打 jh 出 。 +）：app/data/cyime_symbol_short.lua 读上一单生成的
 * 触发键表 app/data/cyime_symbol_short_triggers.lua，开关同「打符号名出符号」cyime_symbol_names。
 * 26 键雾凇和小鹤双拼由 tasks-chinese.gradle.kts 插在 simplifier@cyime_symbols 之后；九键、14 键的静态方案留给下一单。
 */
class SymbolShortSchemaTest {
    private val chinese = File("src/main/assets/rime_chinese")
    private val generated = File("build/generated/chinese-assets/rime_ice")
    private val filter = "    - lua_filter@*cyime_symbol_short\n"
    private val triggers = File("data/cyime_symbol_short_triggers.lua")
    private val lua = File("data/cyime_symbol_short.lua")

    @Test fun fullPinyinAndDoublePinyinGetTheFilterRightAfterSymbolNames() {
        for (name in listOf("rime_ice", "double_pinyin_flypy")) {
            val text = File(generated, "$name.schema.yaml").readText()
            assertEquals(name, 2, text.split(filter).size)
            // 紧跟在 OpenCC 符号名滤镜之后（要认出它刚补的同字形符号），繁体转换之前。
            assertTrue(name, text.indexOf("    - simplifier@cyime_symbols\n") < text.indexOf(filter))
            assertTrue(name, text.indexOf(filter) < text.indexOf("    - simplifier@traditionalize"))
            // 方案开关里不登记，选项只由设置写（cyime_symbol_names），这个滤镜没有自己的选项。
            assertFalse(name, text.contains("- name: cyime_symbol_names"))
            assertFalse(name, text.contains("- name: cyime_symbol_short"))
        }
    }

    @Test fun generatedBuildCopiesBothLuaFiles() {
        assertTrue(File(generated, "lua/cyime_symbol_short.lua").isFile)
        assertTrue(File(generated, "lua/cyime_symbol_short_triggers.lua").isFile)
        val gradle = File("build-logic/tasks-chinese.gradle.kts").readText()
        assertTrue(gradle.contains("val symbolShort = file(\"data/cyime_symbol_short.lua\")"))
        assertTrue(gradle.contains("val symbolShortTriggers = file(\"data/cyime_symbol_short_triggers.lua\")"))
        assertTrue(gradle.contains("symbolShort.copyTo(File(root, \"lua/cyime_symbol_short.lua\"), overwrite = true)"))
        assertTrue(gradle.contains("symbolShortTriggers.copyTo(File(root, \"lua/cyime_symbol_short_triggers.lua\"), overwrite = true)"))
        assertTrue(gradle.contains("\\n    - lua_filter@*cyime_symbol_short\\n"))
        assertTrue(gradle.contains("withSymbolNames(withDatetimeHints(it))"))
        assertTrue(gradle.contains("withGreekLetters(withChemicalFormulas(withSymbolNames(withDatetimeHints(it))))"))
    }

    @Test fun staticSchemasDoNotCarryTheFilterYet() {
        // 本单只接 26 键全拼与双拼；九键、14 键（全拼和双拼）的静态方案留给下一单。
        for (name in listOf("t9_pinyin", "pinyin_14jian", "double_pinyin_flypy_14jian")) {
            val text = File(chinese, "$name.schema.yaml").readText()
            assertFalse(name, text.contains("cyime_symbol_short"))
        }
    }

    @Test fun triggersTableKeepsTheRankingAnchors() {
        val rows = triggers.readLines(Charsets.UTF_8).filter { it.startsWith("  [\"") }.associate { line ->
            val key = Regex("^  \\[\"([a-z]+)\"\\] = \\{ (.*) \\},$").find(line)?.groupValues?.get(1)
                ?: error("触发键行格式不对: $line")
            key to line.substringAfter(" = ")
        }
        // jia 只有 加号 的 +，不得含 ±；不同符号名的短叫法各查各的。
        assertEquals("{ { \"加号\", \"+\" } },", rows.getValue("jia"))
        assertFalse(rows.getValue("jia").contains("±"))
        assertTrue(rows.getValue("jiajian").contains("{ \"加减号\", \"±\" }"))
        assertTrue(rows.getValue("zhengfu").contains("{ \"正负号\", \"±\" }"))
        // jh 前两个符号名是 句号、加号（按词库权重），后面还有其余 jh 命中项。
        assertTrue(rows.getValue("jh").startsWith("{ { \"句号\", \"。\", \".\" }, { \"加号\", \"+\" }, "))
        // 没有任何单字母键。
        assertTrue(rows.keys.all { it.length >= 2 })
    }

    @Test fun filterLooksUpTheExactKeyAndKeepsItsTypesApart() {
        val text = lua.readText()
        assertTrue(text.contains("require(\"cyime_symbol_short_triggers\")"))
        assertTrue(text.contains("local OPTION = \"cyime_symbol_names\""))
        assertTrue(text.contains("local SYMBOL_TYPE = \"cyime_symbol\""))
        assertTrue(text.contains("local EXTRA_TYPE = \"cyime_symbol_extra\""))
        assertTrue(text.contains("return { init = init, func = filter, tags_match = tags_match }"))
    }
}
