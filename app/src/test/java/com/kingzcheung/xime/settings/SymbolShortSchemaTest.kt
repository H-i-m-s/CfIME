package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 符号名短叫法（打 jia 出 +、打 jj 出 ±、打 jh 出 。 +）：app/data/cyime_symbol_short.lua 读第一单生成的
 * 触发键表 app/data/cyime_symbol_short_triggers.lua，开关同「打符号名出符号」cyime_symbol_names。
 * 生成方案的过滤链由 tasks-chinese.gradle.kts 插入（26 键雾凇、26 键双拼），九键双拼由 DoublePinyinScheme.t9Schema 生成；
 * 九键全拼、14 键（全拼和双拼）、五笔拼音（86 简繁两支）的静态方案直接写着这一行，紧跟 simplifier@cyime_symbols。
 * 非拼音方案（笔画、五笔字形、仓颉、速成、注音）不接。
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

    @Test fun staticPinyinSchemasCarryTheFilterRightAfterSymbolNames() {
        for (name in listOf("pinyin_14jian", "double_pinyin_flypy_14jian", "t9_pinyin", "wubi86_pinyin", "wubi86_trad_pinyin")) {
            val text = File(chinese, "$name.schema.yaml").readText()
            assertEquals(name, 2, text.split(filter).size)
            assertTrue(name, text.indexOf("    - simplifier@cyime_symbols\n") < text.indexOf(filter))
            // 五笔繁体拼音的转繁体滤镜叫 simplifier@tradition，其余都叫 simplifier@traditionalize。
            val after = if (name == "wubi86_trad_pinyin") "    - simplifier@tradition\n" else "    - simplifier@traditionalize"
            assertTrue(name, text.indexOf(filter) < text.indexOf(after))
            // 仍是同一个符号名开关，不带自己的选项。
            assertTrue(name, text.contains("\ncyime_symbols:\n  option_name: cyime_symbol_names\n"))
            assertFalse(name, text.contains("- name: cyime_symbol_short"))
        }
    }

    @Test fun nineKeyDoublePinyinTemplateCarriesTheFilterAfterSymbolNames() {
        for (scheme in DoublePinyinScheme.BUILTINS) {
            val text = scheme.t9Schema()
            assertEquals(scheme.id, 2, text.split(filter).size)
            assertTrue(scheme.id, text.contains("    - simplifier@emoji\n    - simplifier@cyime_symbols\n    - lua_filter@*cyime_symbol_short\n    - simplifier@cyime_chemistry\n"))
            assertTrue(scheme.id, text.indexOf("    - simplifier@cyime_symbols\n") < text.indexOf(filter))
            assertTrue(scheme.id, text.indexOf(filter) < text.indexOf("    - simplifier@traditionalize"))
        }
    }

    @Test fun nonPinyinSchemasDoNotCarryTheFilter() {
        // 笔画、五笔字形（86/98/传统）、仓颉、速成、注音不接短叫法；它们的符号名全名路径照常可用。
        for (name in listOf("stroke", "stroke_phrase", "wubi86", "wubi98", "wubi86_trad", "cyime_cangjie", "cyime_quick", "cyime_zhuyin")) {
            val text = File(chinese, "$name.schema.yaml").readText()
            assertFalse(name, text.contains("cyime_symbol_short"))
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

    @Test fun aliasesReachTheTriggerTableWithWholePinyinFirst() {
        val rows = triggers.readLines(Charsets.UTF_8).filter { it.startsWith("  [\"") }.associate { line ->
            val key = Regex("^  \\[\"([a-z]+)\"\\] = \\{ (.*) \\},$").find(line)?.groupValues?.get(1)
                ?: error("触发键行格式不对: $line")
            key to line.substringAfter(" = ")
        }
        // 单字口语别名也走全拼（男→nan、女→nv），女另有额外键 nu；顶条取第 3 位由过滤器负责。
        assertEquals("{ { \"男\", \"♂\" } },", rows.getValue("nan"))
        assertEquals("{ { \"女\", \"♀\" } },", rows.getValue("nv"))
        assertEquals("{ { \"女\", \"♀\" } },", rows.getValue("nu"))
        // 双音节别名全拼与首字母简拼都在，第一个写法与其余写法原样进表。
        assertEquals("{ { \"爱心\", \"♥\", \"♡\" } },", rows.getValue("aixin"))
        assertTrue(rows.getValue("ax").contains("{ \"爱心\", \"♥\", \"♡\" }"))
        assertEquals("{ { \"温度\", \"℃\" } },", rows.getValue("wendu"))
        // 没有任何单字母键。
        assertTrue(rows.keys.all { it.length >= 2 })
    }

    @Test fun filterBuffersCandidatesForNineKeyAndDoublePinyinLookups() {
        val text = lua.readText()
        assertTrue(text.contains("local LOOKUP_BUFFER = 8"))
        assertTrue(text.contains("local function process(cand)"))
        assertTrue(text.contains("require(\"cyime_symbol_short_triggers\")"))
        assertTrue(text.contains("local OPTION = \"cyime_symbol_names\""))
    }

    @Test fun filterLooksUpTheExactKeyAndKeepsItsTypesApart() {
        val text = lua.readText()
        assertTrue(text.contains("require(\"cyime_symbol_short_triggers\")"))
        assertTrue(text.contains("local OPTION = \"cyime_symbol_names\""))
        assertTrue(text.contains("local SYMBOL_TYPE = \"cyime_symbol\""))
        assertTrue(text.contains("local EXTRA_TYPE = \"cyime_symbol_extra\""))
        // 双拼的识别有三种标记：26 键双拼、14 键双拼与九键双拼的 input_scheme、九键双拼的 t9/double_pinyin；
        // 候选的 preedit 只有 26 键双拼能当全拼读。
        for (mark in listOf("\"cyime_rare_double_pinyin\"", "\"schema/input_scheme\"", "\"double_pinyin\"",
            "\"t9/double_pinyin\"", "\"translator/preedit_format\"", "\"cyime_rare_merged_keys\"",
            "\"cyime_double_pinyin_reading\"")) {
            assertTrue(mark, text.contains(mark))
        }
        assertTrue(text.contains("return { init = init, func = filter, tags_match = tags_match }"))
    }
}
