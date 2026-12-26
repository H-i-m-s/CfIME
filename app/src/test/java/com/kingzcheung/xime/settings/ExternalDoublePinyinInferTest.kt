package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 外部导入双拼的键位推断（[DoublePinyinSchemes.inferExternalDoublePinyin]）。
 * 只调纯函数，不依赖 Android Context 与文件系统；YAML 片段取自 Rime 方案 speller/algebra 的常见写法。
 */
class ExternalDoublePinyinInferTest {
    /** 首道双拼的声母（zh→V、ch→I、sh→E）和几个特征韵母（ing→G、ang→Y、eng→F、ong→H）。 */
    @Test fun infersShoudaoFromExternalAuxSchemaYaml() {
        val yaml = """
            schema:
              schema_id: wanxiang_pro_aux
              name: 万象首道辅助码
            speller:
              algebra:
                - xform/^zh/V/
                - xform/^ch/I/
                - xform/^sh/E/
                - xform/ing$/G/
                - xform/ang$/Y/
                - xform/eng$/F/
                - xform/ong$/H/
        """.trimIndent()
        val inferred = DoublePinyinSchemes.inferExternalDoublePinyin(
            schemaId = "wanxiang_pro_aux",
            schemaName = "自定义方案",
            yamlText = yaml,
        )
        assertEquals(DoublePinyinScheme.SHOUDAO_ID, inferred?.id)
    }

    /** 小鹤与自然码声母相同（zh→V、ch→I、sh→U），靠 ing 的键位（小鹤 K、自然码 Y）区分。 */
    @Test fun infersFlypyAndZiranmaByDistinctFinals() {
        val flypyYaml = """
            speller:
              algebra:
                - xform/^zh/V/
                - xform/^ch/I/
                - xform/^sh/U/
                - xform/ing$/K/
                - xform/ang$/H/
                - xform/eng$/G/
                - xform/ong$/S/
        """.trimIndent()
        assertEquals(
            "double_pinyin_flypy",
            DoublePinyinSchemes.inferExternalDoublePinyin("ext_aux", "外部方案", flypyYaml)?.id,
        )

        val zrmYaml = """
            speller:
              algebra:
                - xform/^zh/V/
                - xform/^ch/I/
                - xform/^sh/U/
                - xform/ing$/Y/
                - xform/ang$/H/
                - xform/eng$/G/
                - xform/ong$/S/
        """.trimIndent()
        assertEquals(
            DoublePinyinScheme.ZIRANMA_ID,
            DoublePinyinSchemes.inferExternalDoublePinyin("ext_aux2", "外部方案", zrmYaml)?.id,
        )
    }

    /**
     * 微软双拼的 ing 在分号键（xform/ing$/;/）：推断出微软键位表，且它的 usesSemicolon 为真，
     * 拆字的分号键才自动作为编码键收进来。方案 id / 名字里没有关键词，只能靠 algebra 特征推出来。
     */
    @Test fun infersMicrosoftAndKeepsSemicolonFinal() {
        val yaml = """
            speller:
              algebra:
                - xform/^zh/V/
                - xform/^ch/I/
                - xform/^sh/U/
                - xform/ing$/;/
                - xform/ang$/H/
                - xform/eng$/G/
                - xform/ong$/S/
        """.trimIndent()
        val inferred = DoublePinyinSchemes.inferExternalDoublePinyin("ext_ms", "外部方案", yaml)
        assertEquals(DoublePinyinScheme.MICROSOFT_ID, inferred?.id)
        val microsoft = inferred!!
        assertTrue(microsoft.usesSemicolon)
        assertNull(microsoft.ownLayout)
    }

    /** algebra 被引到别处（只留头部引用行）时，按方案名里的关键词回退。 */
    @Test fun infersShoudaoFromSchemaNameWhenAlgebraIncludedExternally() {
        val inferred = DoublePinyinSchemes.inferExternalDoublePinyin(
            schemaId = "custom_ext_1",
            schemaName = "首道双拼辅助码",
            yamlText = "schema:\n  schema_id: custom_ext_1\n",
        )
        assertEquals(DoublePinyinScheme.SHOUDAO_ID, inferred?.id)
    }

    /** 关键词回退：方案 id 里的 mspy、方案名里的「微软双拼」都命中微软键位表。 */
    @Test fun fallsBackToKeywordsInSchemaIdAndName() {
        val byId = DoublePinyinSchemes.inferExternalDoublePinyin(
            schemaId = "double_pinyin_mspy",
            schemaName = "",
            yamlText = "",
        )
        assertEquals(DoublePinyinScheme.MICROSOFT_ID, byId?.id)

        val byName = DoublePinyinSchemes.inferExternalDoublePinyin(
            schemaId = "custom_ext_2",
            schemaName = "微软双拼",
            yamlText = "schema:\n  schema_id: custom_ext_2\n  name: 微软双拼\n",
        )
        assertEquals(DoublePinyinScheme.MICROSOFT_ID, byName?.id)
    }

    /** 推断结果仍是内置键位表本身：id 是它的 26 键方案 id，ownLayout 为空，键盘才能按它出双拼布局。 */
    @Test fun inferredSchemeKeepsBuiltinIdWithoutOwnLayout() {
        val inferred = DoublePinyinSchemes.inferExternalDoublePinyin(
            schemaId = "ext_flypy_like",
            schemaName = "小鹤双拼",
            yamlText = "",
        )
        assertEquals("double_pinyin_flypy", inferred?.id)
        assertNull(inferred?.ownLayout)
    }

    /** 全拼方案（只有 abbrev 规则，没有声韵母映射）不是双拼，推断不出。 */
    @Test fun returnsNullForFullPinyinSchema() {
        val fullYaml = """
            schema:
              schema_id: wanxiang_pinyin
              name: 万象全拼
            speller:
              algebra:
                - abbrev/^([a-z]).+$/$1/
        """.trimIndent()
        assertNull(DoublePinyinSchemes.inferExternalDoublePinyin("wanxiang_pinyin", "万象全拼", fullYaml))
    }

    /** 声母特征在几套双拼间并列（小鹤、自然码、微软都是 zh→V、ch→I、sh→U），没有唯一胜者又没有关键词时返回 null。 */
    @Test fun returnsNullWhenScoresHaveNoUniqueWinner() {
        val ambiguousYaml = """
            speller:
              algebra:
                - xform/^zh/V/
                - xform/^ch/I/
                - xform/^sh/U/
        """.trimIndent()
        assertNull(DoublePinyinSchemes.inferExternalDoublePinyin("ext_ambiguous", "外部方案", ambiguousYaml))
    }

    /** 自带键盘的乱序十七（ownLayout 不为空）不参与推断：只给它当候选时直接返回 null。 */
    @Test fun skipsOwnLayoutBuiltin() {
        assertNull(
            DoublePinyinSchemes.inferExternalDoublePinyin(
                schemaId = "double_pinyin_lxsq17",
                schemaName = "乱序十七",
                yamlText = "",
                candidates = listOf(DoublePinyinScheme.LXSQ17),
            )
        )
    }
}
