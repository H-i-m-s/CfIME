package com.kingzcheung.xime.expression

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 表情搜索的纯逻辑与加载/释放：不碰 assets，不碰 android.*，假的取首字母、取全拼自己写。
 */
class ExpressionSearchTest {

    /** 假的取首字母：只认这几个字，别的字当取不到（记空格），和真实现取不到时的处理一样。 */
    private val initials = mapOf(
        '开' to 'k', '心' to 'x', '笑' to 'x', '脸' to 'l',
        '大' to 'd', '哭' to 'k', '伤' to 's', '难' to 'n', '过' to 'g',
        '猫' to 'm', '咪' to 'm', '生' to 's', '日' to 'r',
        '不' to 'b', '得' to 'd', '每' to 'm', '天' to 't',
        '一' to 'y', '点' to 'd', '想' to 'x', '果' to 'g', '微' to 'w',
        '酷' to 'k', '啊' to 'a', '行' to 'h',
    )
    private val initialOf: (Char) -> Char? = { initials[it] }

    /** 假的取全拼：同一个字集，一个字给一整段拼音；没列的字当取不到。 */
    private val fullPinyin = mapOf(
        '开' to "kai", '心' to "xin", '笑' to "xiao", '脸' to "lian",
        '大' to "da", '哭' to "ku", '伤' to "shang", '难' to "nan", '过' to "guo",
        '猫' to "mao", '咪' to "mi", '生' to "sheng", '日' to "ri",
        '不' to "bu", '得' to "de", '每' to "mei", '天' to "tian",
        '一' to "yi", '点' to "dian", '想' to "xiang", '果' to "guo", '微' to "wei",
        '酷' to "ku", '啊' to "a", '行' to "hang",
    )
    private val fullPinyinOf: (Char) -> String? = { fullPinyin[it] }

    private fun tableOf(vararg emoji: String): ExpressionTable =
        ExpressionIndex.build(emoji.asSequence(), emptySequence(), initialOf, fullPinyinOf)

    // ---- 解析与建表 ----

    @Test fun parseReadsEveryColumnAndSkipsTheBlankOnes() {
        val entries = ExpressionIndex.parseLines(
            sequenceOf(
                "😀\t开心\t笑脸",
                "🀄",
                "",
                "   ",
                "😭\t大哭\t\t伤心\t  ",
            ),
            ExpressionKind.Emoji,
            firstOrder = 0,
            initialOf = initialOf,
            fullPinyinOf = fullPinyinOf,
        )
        assertEquals(3, entries.size)
        assertEquals("😀", entries[0].text)
        assertEquals(listOf("开心", "笑脸"), entries[0].labels)
        assertEquals(listOf("kx", "xl"), entries[0].initials)
        assertEquals(listOf("kaixin", "xiaolian"), entries[0].fullPinyin)
        assertEquals("🀄", entries[1].text)
        assertEquals(emptyList<String>(), entries[1].labels)
        assertEquals(emptyList<String>(), entries[1].initials)
        assertEquals(emptyList<String>(), entries[1].fullPinyin)
        assertEquals("😭", entries[2].text)
        assertEquals(listOf("大哭", "伤心"), entries[2].labels)
        assertEquals(listOf("dk", "sx"), entries[2].initials)
        assertEquals(listOf("daku", "shangxin"), entries[2].fullPinyin)
        assertEquals(listOf(0, 1, 2), entries.map { it.order })
    }

    @Test fun kaomojiComeAfterEveryEmoji() {
        val table = ExpressionIndex.build(
            emoji = sequenceOf("😀\t开心", "😊\t微笑"),
            kaomoji = sequenceOf("(´・ω・`)\t难过"),
            initialOf = initialOf,
            fullPinyinOf = fullPinyinOf,
        )
        assertEquals(listOf(0, 1, 2), table.entries.map { it.order })
        assertEquals(
            listOf(ExpressionKind.Emoji, ExpressionKind.Emoji, ExpressionKind.Kaomoji),
            table.entries.map { it.kind },
        )
    }

    // ---- 五档匹配 ----

    @Test fun hitsComeInTiersFromTightToLoose() {
        val table = tableOf("😀\t开心", "😊\t开心果", "😄\t每天开心一点", "😁\t哭笑不得")

        val hits = ExpressionIndex.search(table, "开心")
        assertEquals(listOf("😀", "😊", "😄"), hits.map { it.text })
        assertEquals(
            listOf(ExpressionTier.Exact, ExpressionTier.Prefix, ExpressionTier.Contains),
            hits.map { it.tier },
        )

        // 第四档只在输入全是字母数字时启用：用标签的首字母串找。「哭笑不得」是四个字（哭/笑/不/得），首字母串是 kxbd。
        val byInitials = ExpressionIndex.search(table, "kxbd")
        assertEquals(listOf("😁"), byInitials.map { it.text })
        assertEquals(ExpressionTier.Initials, byInitials[0].tier)
    }

    // ---- 全拼档 ----

    @Test fun fullPinyinFindsLabelsTheInitialsCannot() {
        val table = tableOf("😀\t开心", "😊\t每天")
        // 整段拼音：开心 = kaixin
        assertEquals(listOf("😀"), ExpressionIndex.search(table, "kaixin").map { it.text })
        assertEquals(ExpressionTier.FullPinyin, ExpressionIndex.search(table, "kaixin")[0].tier)
        // 只打到一截也算命中，和原文那几档一样越打越窄
        assertEquals(listOf("😊"), ExpressionIndex.search(table, "mei").map { it.text })
        assertEquals(ExpressionTier.FullPinyin, ExpressionIndex.search(table, "mei")[0].tier)
    }

    @Test fun fullPinyinRanksAfterTheLiteralAndInitialHits() {
        // 打 ka：原文相同（标签"ka"）最前，其次首字母（酷啊 = ka），最后才是全拼（开心 = kaixin）
        val table = tableOf("😀\t开心", "😊\t酷啊", "😄\tka")
        val hits = ExpressionIndex.search(table, "ka")
        assertEquals(listOf("😄", "😊", "😀"), hits.map { it.text })
        assertEquals(
            listOf(ExpressionTier.Exact, ExpressionTier.Initials, ExpressionTier.FullPinyin),
            hits.map { it.tier },
        )
    }

    @Test fun twoLettersStillRelyOnTheInitials() {
        val table = tableOf("😀\t开心", "😊\t每天")
        // kx 是「开心」的首字母，全拼 kaixin 并不以 kx 开头：两字母时命中只该来自首字母档
        val hits = ExpressionIndex.search(table, "kx")
        assertEquals(listOf("😀"), hits.map { it.text })
        assertEquals(listOf(ExpressionTier.Initials), hits.map { it.tier })
        assertTrue(hits.none { it.tier == ExpressionTier.FullPinyin })
    }

    @Test fun oneLetterNeverUsesTheFullPinyinTier() {
        val table = tableOf("😀\t开心", "😊\t酷啊")
        // 一个字母能开头的拼音太多，全拼档不放开，命中只可能来自首字母串的开头
        val single = ExpressionIndex.search(table, "k")
        assertEquals(listOf("😀", "😊"), single.map { it.text })
        assertTrue(single.all { it.tier == ExpressionTier.Initials })

        // 打到两个字母才放开：ku 是「酷啊」全拼 kua 的开头
        val two = ExpressionIndex.search(table, "ku")
        assertEquals(listOf("😊"), two.map { it.text })
        assertEquals(ExpressionTier.FullPinyin, two[0].tier)
    }

    @Test fun aPolyphoneKeepsTheOneReadingItWasGiven() {
        val table = tableOf("😀\t一行")
        // 行：注入方给的是 hang，索引就只存这一份，不自己展开别的读音
        assertEquals("yihang", table.entries.single().fullPinyin.single())
        assertEquals(listOf("😀"), ExpressionIndex.search(table, "yihang").map { it.text })
        assertTrue(ExpressionIndex.search(table, "yixing").isEmpty())
    }

    // ---- 标签全拼表（按词标音，修多音字） ----

    /** 逐字取音：只见树木不见林，「行」只能拿到最常见那个读音。 */
    private val charByChar = mapOf(
        '银' to "yin", '行' to "xing", '开' to "kai", '心' to "xin",
    )
    private val charByCharOf: (Char) -> String? = { charByChar[it] }

    @Test fun aMappedLabelTakesItsSpellingFromTheTableNotTheCharFunction() {
        val table = ExpressionIndex.build(
            emoji = sequenceOf("🏦\t银行"),
            kaomoji = emptySequence(),
            initialOf = initialOf,
            fullPinyinOf = charByCharOf,
            labelPinyin = mapOf("银行" to "yinhang"),
        )
        // 逐字会给 yinxing，表里给的是 yinhang：以表为准
        assertEquals("yinhang", table.entries.single().fullPinyin.single())
        assertEquals(listOf("🏦"), ExpressionIndex.search(table, "yinhang").map { it.text })
        assertTrue(ExpressionIndex.search(table, "yinxing").isEmpty())
        // 档位不变：拼音命中仍然只有全拼那一档，且要两个字母以上才放开
        assertEquals(ExpressionTier.FullPinyin, ExpressionIndex.search(table, "yinhang")[0].tier)
        assertTrue(ExpressionIndex.search(table, "y").none { it.tier == ExpressionTier.FullPinyin })
    }

    @Test fun aLabelMissingFromTheTableStillUsesTheCharFunction() {
        val table = ExpressionIndex.build(
            emoji = sequenceOf("😀\t开心"),
            kaomoji = emptySequence(),
            initialOf = initialOf,
            fullPinyinOf = fullPinyinOf,
            labelPinyin = mapOf("银行" to "yinhang"),
        )
        // 「开心」不在表里：逐字照旧，兜底没丢
        assertEquals("kaixin", table.entries.single().fullPinyin.single())
        assertEquals(listOf("😀"), ExpressionIndex.search(table, "kaixin").map { it.text })
    }

    @Test fun oneEntryCanMixMappedAndUnmappedLabels() {
        // 映射是整条标签对整条全拼，一条标签不会一半靠表一半靠逐字；
        // 混合出现在同一个词条的多条标签之间，两条都要对，命中的档位都要正常。
        val table = ExpressionIndex.build(
            emoji = sequenceOf("🏦\t银行\t开心"),
            kaomoji = emptySequence(),
            initialOf = initialOf,
            fullPinyinOf = charByCharOf,
            labelPinyin = mapOf("银行" to "yinhang"),
        )
        assertEquals(listOf("yinhang", "kaixin"), table.entries.single().fullPinyin)
        val byMapped = ExpressionIndex.search(table, "yinhang")
        assertEquals(listOf("🏦"), byMapped.map { it.text })
        assertEquals("银行", byMapped[0].label)
        assertEquals(ExpressionTier.FullPinyin, byMapped[0].tier)
        val byFallback = ExpressionIndex.search(table, "kaixin")
        assertEquals(listOf("🏦"), byFallback.map { it.text })
        assertEquals("开心", byFallback[0].label)
        assertEquals(ExpressionTier.FullPinyin, byFallback[0].tier)
    }

    @Test fun theTableIsReadAsLabelToFullSpelling() {
        val map = ExpressionIndex.parseLabelPinyin(
            sequenceOf(
                "银行\tyinhang",
                "重庆\tchongqing",
                "",
                "半行",
                "\t空标签",
                " 快乐 \t kuaile",
            ),
        )
        assertEquals(mapOf("银行" to "yinhang", "重庆" to "chongqing", "快乐" to "kuaile"), map)
    }

    @Test fun theFullSpellingFollowsTheSameRuleAsTheInitials() {
        val spelled = mapOf('开' to "kai", '心' to "xin", '快' to "kuai", '乐' to "le")
        val of: (Char) -> String? = { spelled[it] }
        // 汉字换成整段拼音直接拼上，ASCII 字母与数字原样小写
        assertEquals("a1kaixin", ExpressionIndex.fullPinyinKey("A1开心", of))
        assertEquals("cloud", ExpressionIndex.fullPinyinKey("Cloud", of))
        // 其余字符记空格，连续空格压成一个、去首尾
        assertEquals("kaixin kuaile", ExpressionIndex.fullPinyinKey("（开心） 快乐", of))
        assertEquals("kai xin", ExpressionIndex.fullPinyinKey("  开 心  ", of))
        // 取不到拼音的汉字也记空格
        assertEquals("kai", ExpressionIndex.fullPinyinKey("开椰", of))
    }

    @Test fun insideOneTierTheShorterLabelWins() {
        // 同一档里两条标签都命中：短的在前
        val prefix = tableOf("😀\t开开心心", "😊\t开心")
        assertEquals(listOf("😊", "😀"), ExpressionIndex.search(prefix, "开").map { it.text })

        val contains = tableOf("😀\t每天开心一点", "😊\t一点开心")
        val hits = ExpressionIndex.search(contains, "开心")
        assertEquals(listOf("😊", "😀"), hits.map { it.text })
        assertEquals("一点开心", hits[0].label)
    }

    @Test fun oneEntryHitBySeveralLabelsShowsUpOnceWithItsBestTier() {
        val table = tableOf("😢\t伤心\t伤心欲绝")

        val exact = ExpressionIndex.search(table, "伤心欲绝")
        assertEquals(1, exact.size)
        assertEquals("伤心欲绝", exact[0].label)
        assertEquals(ExpressionTier.Exact, exact[0].tier)

        val near = ExpressionIndex.search(table, "伤心")
        assertEquals(1, near.size)
        assertEquals("伤心", near[0].label)
        assertEquals(ExpressionTier.Exact, near[0].tier)
    }

    // ---- 短查询收紧 ----

    @Test fun aSingleLetterLooksAtInitialsFromTheirStart() {
        val table = tableOf("😀\t开心", "😊\t心情")
        // 打一个字母：标签都是汉字，字母不会出现在标签原文里，只能靠首字母；
        // 而且只认「以它开头」，不把含 k 的全捞上来。
        assertEquals(listOf("😀"), ExpressionIndex.search(table, "k").map { it.text })
        assertEquals(listOf("😊"), ExpressionIndex.search(table, "x").map { it.text })
        assertTrue(ExpressionIndex.search(table, "q").isEmpty())
    }

    @Test fun aSingleHanCharStillFindsLabelsThatOnlyContainIt() {
        val table = tableOf("😀\t开心", "😄\t放声大哭")
        // 单汉字不收紧：打「哭」要能搜到「放声大哭」。
        assertEquals(listOf("😄"), ExpressionIndex.search(table, "哭").map { it.text })
    }

    // ---- 归一化与稳定 ----

    @Test fun theQueryIsTrimmedLowercasedAndCollapsed() {
        assertEquals("kx", ExpressionIndex.normalize("  KX  "))
        assertEquals("k x", ExpressionIndex.normalize("k\t\n X"))
    }

    @Test fun anEmptyQueryFindsNothing() {
        assertTrue(ExpressionIndex.search(tableOf("😀\t开心"), "   ").isEmpty())
    }

    @Test fun theSameQueryKeepsTheSameOrder() {
        val table = ExpressionIndex.build(
            emoji = sequenceOf("😀\t猫", "😊\t猫咪", "😄\t猫猫"),
            kaomoji = sequenceOf("(=^･ω･^=)\t猫"),
            initialOf = initialOf,
            fullPinyinOf = fullPinyinOf,
        )
        // 两条「猫」都是完全命中，按源文件先后（表情表在前）；两条前缀按标签长度、再按先后
        val expected = listOf("😀", "(=^･ω･^=)", "😊", "😄")
        assertEquals(expected, ExpressionIndex.search(table, "猫").map { it.text })
        repeat(5) { assertEquals(expected, ExpressionIndex.search(table, "猫").map { it.text }) }
        assertEquals(
            listOf(ExpressionKind.Emoji, ExpressionKind.Kaomoji, ExpressionKind.Emoji, ExpressionKind.Emoji),
            ExpressionIndex.search(table, "猫").map { it.kind },
        )
    }

    // ---- 加载、释放 ----

    @Test fun releaseDropsTheTableAtOnce() {
        val search = ExpressionSearch(initialOf, fullPinyinOf, schedule = { _, _ -> })
        search.loadUntil { tableOf("😀\t开心") }
        assertEquals(listOf("😀"), search.search("开心").map { it.text })

        search.release()
        assertTrue(search.search("开心").isEmpty())
    }

    @Test fun revisionMovesForwardEveryTimeTheTableIsRead() {
        val search = ExpressionSearch(initialOf, fullPinyinOf, schedule = { _, _ -> })
        assertEquals(0, search.revision)

        search.loadUntil { tableOf("😀\t开心") }
        assertEquals(1, search.revision)

        search.release()
        search.loadUntil { tableOf("😀\t开心") }
        assertEquals(2, search.revision)
    }

    @Test fun aLaterLoadCancelsThePendingRelease() {
        val pending = ArrayList<() -> Unit>()
        val search = ExpressionSearch(initialOf, fullPinyinOf) { _, action -> pending += action }
        search.loadUntil { tableOf("😀\t开心") }

        search.scheduleRelease(5_000)
        search.loadTable { tableOf("😀\t开心") }   // 延迟里又打开面板
        pending.single()()                          // 延迟到点

        assertEquals(listOf("😀"), search.search("开心").map { it.text })
    }

    @Test fun theScheduledReleaseTakesEffectWhenNothingLoadsAgain() {
        val pending = ArrayList<() -> Unit>()
        val search = ExpressionSearch(initialOf, fullPinyinOf) { _, action -> pending += action }
        search.loadUntil { tableOf("😀\t开心") }

        search.scheduleRelease(5_000)
        pending.single()()

        assertTrue(search.search("开心").isEmpty())
    }

    @Test fun theDefaultSchedulerReleasesAfterTheDelay() {
        val search = ExpressionSearch(initialOf, fullPinyinOf)
        search.loadUntil { tableOf("😀\t开心") }

        search.scheduleRelease(20)
        await { !search.isLoaded }

        assertTrue(search.search("开心").isEmpty())
    }

    @Test fun aFailedReadCanBeTriedAgain() {
        val search = ExpressionSearch(initialOf, fullPinyinOf, schedule = { _, _ -> })
        search.loadTable { error("表读不到") }

        search.loadUntil { tableOf("😀\t开心") }
        assertEquals(listOf("😀"), search.search("开心").map { it.text })
    }

    /** 反复要表，直到读进来为止（失败时下一次会重读）。 */
    private fun ExpressionSearch.loadUntil(read: () -> ExpressionTable) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (!isLoaded) {
            loadTable(read)
            if (isLoaded) return
            if (System.nanoTime() > deadline) fail("表一直没读进来")
            Thread.sleep(5)
        }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (!condition()) {
            if (System.nanoTime() > deadline) fail("等太久，条件一直没成立")
            Thread.sleep(5)
        }
    }
}
